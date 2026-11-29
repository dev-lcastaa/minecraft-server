"""Generate the Farmer's Contracts compatibility datapack and add-on jar.

Contract tags are derived from installed jars and the pack's audited food lists (Cravings, Thirst),
then filtered with the raw/ingredient rules ported from craving_foods.js. Run after mod updates.
"""
import importlib.util
import json
from pathlib import Path
import re
import shutil
import subprocess
import tomllib
import uuid
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "contracts-compat-1.20.1-1.0.0.jar"
DATAPACK = ROOT / "server-config/new-world/datapacks/contracts-compat"
CONTRACTS_JAR = "farmerscontracts-1.0.3-forge-1.20.1.jar"
SPENT_NBT = "{CookingCompatPlaced:1b}"

ADDONS = ("farmersdelight", "farmersrespite", "abnormals_delight", "alexsdelight", "butchersdelight",
          "butchersdelightfoods", "delightful", "dungeonsdelight", "endersdelight", "festive_delight",
          "mekanismdelight", "miners_delight", "mynethersdelight", "oceanic_delight", "sons_of_sins")

# Reward tuning (documented in the README): contracts pay mostly emeralds because cooking already
# grants 2.5 levels per eligible serving and 5 levels per fresh feast placement.
CURRENCY_UNIT_WORTH = 0.9
XP_PER_WORTH = 0.25  # mirrored by serverfixes.contracts.Compat.XP_PER_WORTH (upstream 1.0)
EXTRA_POOLS = {
    "tavern_drinks": ("contracts_compat:drinks", [(4, 8), (6, 12), (10, 18), (16, 28)]),
    "bakery_desserts": ("contracts_compat:desserts", [(4, 8), (6, 13), (10, 20), (16, 32)]),
}
EXTRA_CUSTOMER_POOLS = {"local_tavern": "tavern_drinks", "village_bakery": "bakery_desserts"}

# Ported from server-config/kubejs/server_scripts/craving_foods.js (CRAVING_EXCLUDED and cravingConsumable).
EXCLUDED = {
    "delightful:venison_chops", "delightful:aged_roe", "delightful:green_tea_leaf",
    "abnormals_delight:duck_fillet", "abnormals_delight:perch_slice", "abnormals_delight:pike_slice",
    "abnormals_delight:venison_shanks", "alexsdelight:bison_mince", "alexsdelight:kangaroo_shank",
    "alexsdelight:loose_moose_rib", "endersdelight:shulker_mollusk",
    "dungeonsdelight:ghast_calamari", "dungeonsdelight:ghast_tentacle", "dungeonsdelight:silverfish_abdomen",
    "dungeonsdelight:sniffer_shank", "dungeonsdelight:snifferwurst", "dungeonsdelight:spider_meat",
    "dungeonsdelight:rotten_tripe", "dungeonsdelight:spider_extract",
    "miners_delight:arthropod", "miners_delight:bat_wing", "miners_delight:glow_squid",
    "miners_delight:silverfish_eggs", "miners_delight:spider_leg", "miners_delight:squid",
    "miners_delight:tentacles", "miners_delight:moss",
    "mynethersdelight:bleeding_tartar", "mynethersdelight:hoglin_loin", "mynethersdelight:hoglin_sausage",
    "mynethersdelight:strider_slice", "mynethersdelight:ghasmati", "mynethersdelight:ghasta",
    "oceanic_delight:ancient_fish_eggs", "oceanic_delight:glow_squid_tentacles", "oceanic_delight:salmon_eggs",
    "oceanic_delight:shrimp", "oceanic_delight:shrimp_slices", "oceanic_delight:squid_tentacles",
    "farmersdelight:chicken_cuts", "farmersdelight:bacon", "farmersdelight:cod_slice",
    "farmersdelight:salmon_slice", "farmersdelight:mutton_chops", "farmersdelight:ham",
    "farmersdelight:tomato_sauce", "farmersdelight:pie_crust", "festive_delight:sugar_cane",
}
RAW_NAME = re.compile(r"(^|_)(raw|uncooked|minced|mince|dough|flour|batter)(_|$)|tea_lea(f|ves)$")
PREPARED = re.compile(r"cooked|coocked|smoked|roasted|baked|grilled|fried|steamed|boiled|seared|candied|glazed|"
                      r"dried|jerky|sandwich|burger|wrap|pie|cookie|bar$|roll|sushi|skewer|barbecue|hotdog|"
                      r"chilidog|snuffledog|rangoon|takoyaki|tokayaki|meatloaf|meatball|nugget|cutlet")
RAW_TAGS = re.compile(r"^forge:raw_|^forge:pasta/raw_pasta$|^[a-z_]+:raw_(meats?|insect_meat|ghast)$|"
                      r"^forge:meat_uncooked$|^forge:foods/(raw_squid|squid|glow_squid|tentacles|bat_wing)$")
# Bucket-style cups that Thirst deliberately does not treat as drinks, and crops without produce tags.
NOT_PREPARED = {"miners_delight:water_cup", "miners_delight:milk_cup", "oceanic_delight:sea_grape",
                "dungeonsdelight:sculk_apple", "miners_delight:copper_carrot"}
PRODUCE_TAGS = re.compile(r"^forge:(crops|vegetables|fruits|nuts|pumpkins|sea_pickles|berries|salad_ingredients|"
                          r"mushrooms)(/|$)|^farmersdelight:wild_crops$")
CONDIMENT = re.compile(r"(^|_)(oil|mayo|chutney|reduction|jam|butter|sauce|paste|syrup|vinegar|crust|seasoning)"
                       r"(_bottle|_jar)?$|^dog_food$|(^|_)cheese$|wardenzola")
COOKED_CUT = re.compile(r"^(cooked|coocked|smoked|roasted|grilled|seared|baked|fried|dried|boiled)_")
# Remaining non-food items with food-adjacent evidence: partial feast states, crafting intermediates.
NOT_PRODUCTS = re.compile(r"_stage_\d+$|_leftover$|_bites?_\d+$|(^|_)(powder|icing|base|cutter|seeds?|crate|bag|"
                          r"sapling|pot|kettle|skillet|board|knife|block_of)(_|$)")

BIG_DISH = re.compile(r"stew|soup|pasta|noodle|curry|paella|risotto|stroganoff|lasagna|platter|feast|stuffed|"
                      r"shepherd|steak_and|steak_with|breakfast|sinigang|ghoulash|goulash|ossobuco|rubaboo|"
                      r"salmagundi|terrine|chili|congee|ramen|porridge|gumbo|chowder|bisque|hotpot|casserole|"
                      r"dumplings|fried_rice|bowl|cereal|plate|meal|dinner|roast")
BEVERAGE = re.compile(r"(^|_)(tea|coffee|juice|cider|milk|latte|soda|beer|wine|shake|milkshake|cocoa|smoothie|"
                      r"lemonade|espresso|drink|nog|eggnog|punch|brew|tonic)(_|$)")
DESSERT = re.compile(r"cookie|candy|gummy|chocolate|cake|ice_cream|popsicle|pudding|custard|jelly|gelatin|eclair|"
                     r"smore|licorice|donut|doughnut|cream_cone|sweet_puff|sugar|caramel|frosting|peppermint|"
                     r"lollipop|gumball|sundae|sprinkles|parfait|mousse|trifle|cobbler|crumble|sorbet|"
                     r"marshmallow|fudge|toffee|brittle|cheesecake|tart|pie_slice|slice_of|_slice$|fruit_salad|"
                     r"glazed_walnut|rock_candy|muffin")
BAKED = re.compile(r"cookies?($|_)|bread|muffin|(^|_)buns?($|_)|donut|doughnut|cupcake|brownie|croissant|biscuit|"
                   r"scone|bagel|loaf|baguette|pretzel|gingerbread|pastry|strudel|pancake|waffle|(^|_)pie$|_pie_|"
                   r"(^|_)tart$|quiche|toast|cracker")
SNACK = re.compile(r"sandwich|burger|wrap|(^|_)rolls?($|_)|skewer|kebab|hotdog|chilidog|taco|sushi|rangoon|"
                   r"takoyaki|nugget|cutlet|meatball|barbecue|fries|stick|pizza|onigiri|dumpling|bun|egg|"
                   r"sausage|patty|jerky|kabob|chips|snack|bites|spring_rolls|verrines|tartare|carpaccio")
SIMPLE = re.compile(r"^(cooked|coocked|smoked|roasted|grilled|fried|seared|baked|dried)_?|_(cooked|roasted|"
                    r"grilled|smoked)$|salad|steak|chop|fillet|cut|slice|loin|ribs|shank|rack|leg|wing|thigh|"
                    r"tenderloin|ham$|bacon|cooked")

STATIONS = {"farmersdelight:cooking", "dungeonsdelight:monster_cooking", "farmersrespite:kettle_pouring",
            "minecraft:smoking", "minecraft:campfire_cooking"}
FOOD_TAGS = re.compile(r"^farmersdelight:(meals|snacks|drinks|sweets|feasts|pies)$|^forge:(cooked_|drinks$|bread$|"
                       r"foods/cooked|meat_cooked$)|^nethersdelight:meal_item$|^brewinandchewin:fermented_drinks$|"
                       r"^diet:special_food$|^serverfixes:lunch_basket_foods$|^[a-z_]+:cooked_")
CATEGORIES = ("fancy_goods", "baked_goods", "drinks", "desserts", "hearty_meals", "kitchen_dishes", "simple_dishes")
CATEGORY_TAG = {
    "fancy_goods": "farmerscontracts:fancy_goods", "baked_goods": "farmerscontracts:baked_goods",
    "hearty_meals": "farmerscontracts:hearty_meals", "kitchen_dishes": "farmerscontracts:kitchen_dishes",
    "simple_dishes": "farmerscontracts:simple_dishes", "drinks": "contracts_compat:drinks",
    "desserts": "contracts_compat:desserts",
}


def classpath():
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    cp = module.classpath()
    if cp is None:
        return None
    jars = [ROOT / "mods" / CONTRACTS_JAR, *(ROOT / "mods").glob("FarmersDelight-1.20.1-*.jar"),
            *(ROOT / "mods").glob("farmersrespite-1.20.1-*.jar")]
    return cp + ":" + ":".join(str(path) for path in jars)


def compile_to(classes, *extra):
    cp = classpath()
    if cp is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", cp, "-d", str(classes),
                    *map(str, (SOURCE / "src").rglob("*.java")), *map(str, extra)], check=True, cwd=ROOT)


def recipe_outputs(data):
    if not isinstance(data, dict):
        return []
    if data.get("type") == "forge:conditional":
        return [out for branch in data.get("recipes", []) for out in recipe_outputs(branch.get("recipe"))]
    outputs = []
    for key in ("result", "output", "results"):
        values = data.get(key)
        for value in values if isinstance(values, list) else [values]:
            ident = value if isinstance(value, str) else value.get("item", value.get("id")) if isinstance(value, dict) else None
            if isinstance(ident, dict):
                ident = ident.get("item")
            if isinstance(ident, str):
                outputs.append((str(data.get("type")), ident))
    return outputs


def scan():
    """Return (existing addon item ids, evidence per item id, tag values per tag id)."""
    items, evidence, tags = set(), {}, {}

    def add(item, kind):
        evidence.setdefault(item, set()).add(kind)

    def read(name, data):
        match = re.match(r"assets/([a-z0-9_]+)/models/item/([a-z0-9_/]+)\.json$", name)
        if match and match.group(1) in ADDONS:
            items.add(f"{match.group(1)}:{match.group(2)}")
        match = re.match(r"assets/([a-z0-9_]+)/blockstates/([a-z0-9_/]+)\.json$", name)
        if match and match.group(1) in ADDONS:
            text = data()
            if b"servings=" in text:
                add(f"{match.group(1)}:{match.group(2)}", "feast_block")
            if b"bites=" in text:
                add(f"{match.group(1)}:{match.group(2)}", "bites_block")
        if name.startswith("data/") and "/recipes/" in name and name.endswith(".json"):
            try:
                recipe = json.loads(data())
            except ValueError:
                return
            for kind, ident in recipe_outputs(recipe):
                add(ident, "recipe")
                if kind in STATIONS:
                    add(ident, "station:" + kind)
        match = re.match(r"data/([a-z0-9_]+)/tags/items/(.+)\.json$", name)
        if match:
            try:
                values = json.loads(data()).get("values", [])
            except ValueError:
                return
            tag = f"{match.group(1)}:{match.group(2)}"
            for value in values:
                ident = value if isinstance(value, str) else value.get("id", "")
                tags.setdefault(tag, set()).add(ident)
                if not ident.startswith("#"):
                    add(ident, "tag:" + tag)

    for path in sorted((ROOT / "mods").glob("*.jar")):
        if path.name == JAR_NAME:
            continue
        with ZipFile(path) as jar:
            for name in jar.namelist():
                read(name, lambda name=name, jar=jar: jar.read(name))
    for pack in sorted((ROOT / "server-config/new-world/datapacks").iterdir()):
        if pack.is_dir() and pack != DATAPACK:
            for path in pack.rglob("*.json"):
                read(path.relative_to(pack).as_posix(), path.read_bytes)
    cravings = tomllib.loads((ROOT / "server-config/new-world/serverconfig/Cravings/cravings-foods.toml").read_text())
    for section in cravings.values():
        for values in section.values():
            if isinstance(values, list):
                for ident in values:
                    add(ident, "cravings")
    thirst = tomllib.loads((ROOT / "server-config/config/thirst/item_settings.toml").read_text())
    for ident, *_ in thirst["Drinks"]["drinks"]:
        add(ident, "thirst_drink")
    for ident, *_ in thirst["Foods"]["foods"]:
        add(ident, "thirst_food")
    return items, evidence, tags


def resolve_tag(tags, tag, seen=None):
    seen = set() if seen is None else seen
    if tag in seen:
        return set()
    seen.add(tag)
    out = set()
    for value in tags.get(tag, ()):
        out |= resolve_tag(tags, value[1:], seen) if value.startswith("#") else {value}
    return out


def exclusion(ident, evidence, raw):
    path = ident.split(":", 1)[1]
    kinds = evidence.get(ident, set())
    if ident in EXCLUDED:
        return "craving_excluded"
    if RAW_NAME.search(path):
        return "raw_or_ingredient_name"
    if ident.startswith("butchersdelightfoods:") and not re.match(r"(cooked|coocked)", path):
        return "butchers_uncooked"
    if ident in raw and not PREPARED.search(path):
        return "raw_tag"
    if ident in NOT_PREPARED or CONDIMENT.search(path):
        return "container_crop_or_condiment"
    if not PREPARED.search(path) and not any(kind.startswith("station:") for kind in kinds) and \
            any(kind.startswith("tag:") and PRODUCE_TAGS.search(kind[4:]) for kind in kinds):
        return "raw_produce"
    if NOT_PRODUCTS.search(path) and not kinds & {"feast_block", "bites_block"}:
        return "not_a_product"
    if "recipe" not in kinds:
        return "not_craftable"
    food = kinds & {"cravings", "thirst_drink", "thirst_food", "feast_block", "bites_block"} or \
        any(kind.startswith("station:") for kind in kinds) or \
        any(kind.startswith("tag:") and FOOD_TAGS.search(kind[4:]) for kind in kinds)
    return None if food else "no_food_evidence"


def category(ident, evidence):
    path = ident.split(":", 1)[1]
    kinds = evidence.get(ident, set())
    if "feast_block" in kinds or "tag:farmersdelight:feasts" in kinds:
        return "fancy_goods"
    if "bites_block" in kinds or "tag:farmersdelight:pies" in kinds:
        return "baked_goods"
    if "station:farmersrespite:kettle_pouring" in kinds or "thirst_drink" in kinds or \
            "tag:farmersdelight:drinks" in kinds or (BEVERAGE.search(path) and not BIG_DISH.search(path)):
        return "drinks"
    pot = kinds & {"station:farmersdelight:cooking", "station:dungeonsdelight:monster_cooking"}
    if COOKED_CUT.search(path) and not pot and not BIG_DISH.search(path):
        return "simple_dishes"
    if "tag:farmersdelight:meals" in kinds or BIG_DISH.search(path):
        return "hearty_meals"
    if BAKED.search(path) and not re.search(r"pie_slice|slice", path):
        return "baked_goods"
    if "tag:farmersdelight:sweets" in kinds or DESSERT.search(path):
        return "desserts"
    if "tag:farmersdelight:snacks" in kinds or SNACK.search(path):
        return "kitchen_dishes"
    if pot:
        return "hearty_meals"
    if SIMPLE.search(path) or kinds & {"station:minecraft:smoking", "station:minecraft:campfire_cooking"}:
        return "simple_dishes"
    return "kitchen_dishes"


def classify():
    items, evidence, tags = scan()
    raw = set()
    for tag in tags:
        if RAW_TAGS.search(tag):
            raw |= resolve_tag(tags, tag)
    upstream = {}
    with ZipFile(ROOT / "mods" / CONTRACTS_JAR) as jar:
        for name in jar.namelist():
            match = re.match(r"data/farmerscontracts/tags/items/(.+)\.json$", name)
            if match:
                upstream[match.group(1)] = json.loads(jar.read(name))["values"]
    covered = set()
    for values in upstream.values():
        for value in values:
            covered |= resolve_tag(tags, value[1:]) if value.startswith("#") else {value}
    covered |= resolve_tag(tags, "farmersdelight:drinks") | resolve_tag(tags, "farmersdelight:sweets")
    result = {name: [] for name in CATEGORIES}
    excluded = {}
    for ident in sorted(items):
        reason = exclusion(ident, evidence, raw)
        if reason:
            excluded[ident] = reason
        elif ident not in covered:
            result[category(ident, evidence)].append(ident)
    feasts = resolve_tag(tags, "farmersdelight:feasts") | {
        ident for ident, kinds in evidence.items() if "feast_block" in kinds and ident in items}
    return result, excluded, sorted(covered & items), feasts


def entry(ident):
    return {"id": ident, "required": False}


def pool(tag, ranges):
    return {"entries": [{"item": {"tag": tag}, "amount": {"min": low, "max": high}, "weight": 1.0, "rarity": rarity}
                        for rarity, (low, high) in zip(("common", "uncommon", "rare", "special"), ranges)]}


def spent(ident):
    return {"type": "forge:nbt", "item": ident, "nbt": SPENT_NBT}


def datapack_files(result, feasts):
    files = {}
    with ZipFile(ROOT / "mods" / CONTRACTS_JAR) as jar:
        def upstream(path):
            return json.loads(jar.read("data/farmerscontracts/" + path))
        for name in CATEGORIES:
            namespace, tag = CATEGORY_TAG[name].split(":")
            values = [entry(ident) for ident in result[name]]
            if name == "drinks":
                values.insert(0, entry("#farmersdelight:drinks"))
            if name == "desserts":
                values.insert(0, entry("#farmersdelight:sweets"))
            files[f"data/{namespace}/tags/items/{tag}.json"] = {"replace": False, "values": values}
        currency = upstream("contract_pool/currency.json")
        currency["entries"][0]["unit_worth"] = CURRENCY_UNIT_WORTH
        files["data/farmerscontracts/contract_pool/currency.json"] = currency
        for name, tag in (("feast_drinks", "contracts_compat:drinks"), ("feast_desserts", "contracts_compat:desserts")):
            data = upstream(f"contract_pool/{name}.json")
            for item in data["entries"]:
                item["item"] = {"tag": tag}
            files[f"data/farmerscontracts/contract_pool/{name}.json"] = data
        for name in jar.namelist():
            match = re.match(r"data/farmerscontracts/contract_pool/(bonus_[a-z_]+)\.json$", name)
            if not match:
                continue
            data = json.loads(jar.read(name))
            changed = False
            for item in data["entries"]:
                ident = item["item"].get("item")
                # Reward feasts arrive already "placed" so they cannot mint feast-placement levels.
                if ident in feasts:
                    item["item"] = spent(ident)
                    changed = True
            if changed:
                files[name] = data
        for customer, extra in EXTRA_CUSTOMER_POOLS.items():
            data = upstream(f"customer/{customer}.json")
            data["objectives"].append("contracts_compat:" + extra)
            files[f"data/farmerscontracts/customer/{customer}.json"] = data
    for name, (tag, ranges) in EXTRA_POOLS.items():
        files[f"data/contracts_compat/contract_pool/{name}.json"] = pool(tag, ranges)
    return files


def write_datapack(files):
    if DATAPACK.exists():
        shutil.rmtree(DATAPACK)
    for name, data in files.items():
        path = DATAPACK / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(data, indent=2) + "\n")
    (DATAPACK / "pack.mcmeta").write_bytes((SOURCE / "pack.mcmeta").read_bytes())


def build():
    result, excluded, covered, feasts = classify()
    write_datapack(datapack_files(result, feasts))
    manifest = {
        "contract_tags": {CATEGORY_TAG[name]: result[name] for name in CATEGORIES},
        "already_covered_by_upstream_tags": covered,
        "excluded": excluded,
        "tuning": {"currency_unit_worth": CURRENCY_UNIT_WORTH, "xp_per_worth": XP_PER_WORTH,
                   "extra_pools": {name: {"tag": tag, "ranges": ranges} for name, (tag, ranges) in EXTRA_POOLS.items()},
                   "extra_customer_pools": EXTRA_CUSTOMER_POOLS, "spent_reward_nbt": SPENT_NBT},
    }
    (SOURCE / "manifest.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
    work = SOURCE / (".build-" + uuid.uuid4().hex)
    work.mkdir()
    try:
        compile_to(work)
        contents = {"pack.mcmeta": (SOURCE / "pack.mcmeta").read_bytes()}
        contents.update({path.relative_to(SOURCE).as_posix(): path.read_bytes()
                         for folder in ("META-INF", "coremods") for path in (SOURCE / folder).rglob("*") if path.is_file()})
        contents.update({path.relative_to(DATAPACK).as_posix(): path.read_bytes()
                         for path in (DATAPACK / "data").rglob("*") if path.is_file()})
        contents.update({path.relative_to(work).as_posix(): path.read_bytes()
                         for path in (work / "serverfixes").rglob("*.class")})
        target = ROOT / "mods" / JAR_NAME
        with ZipFile(target, "w", ZIP_DEFLATED) as jar:
            for name, data in sorted(contents.items()):
                info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, data)
    finally:
        shutil.rmtree(work)
    (ROOT / "client-config/mods" / JAR_NAME).write_bytes(target.read_bytes())
    counts = ", ".join(f"{name}={len(result[name])}" for name in CATEGORIES)
    print(f"Built and mirrored {JAR_NAME}; added {counts}; excluded {len(excluded)}")


if __name__ == "__main__":
    build()
