"""Build a food and drink catalog from a live registry snapshot and pack recipe data."""
import argparse
from datetime import datetime
import hashlib
import json
from pathlib import Path
import re
import sys
import tomllib


ROOT = Path(__file__).resolve().parents[2]
SOURCE = Path(__file__).resolve().parent
SNAPSHOT = SOURCE / "registry_snapshot.json"
CATALOG = SOURCE / "catalog.json"
MARKDOWN = SOURCE / "catalog.md"
REVIEWED_TIERS = SOURCE / "reviewed_tiers.json"
DRINK_CONFIG = ROOT / "server-config/config/thirst/item_settings.toml"
MODS = ROOT / "mods"
DERIVED_MOD_JARS = {
    "hydration-compat-1.20.1-1.0.0.jar",
    "skillet-compat-1.20.1-1.0.0.jar",
}
sys.path.insert(0, str(ROOT / "tools"))
from recipe_sources import recipe_sources

TIER_FOUR_NAMES = re.compile(
    r"feast|stuffed|platter|roast_chicken|roasted_chicken|salmagundi|shepherd")
TIER_THREE_NAMES = re.compile(
    r"spaghetti|pasta|noodle|risotto|paella|curry|stew|soup|lasagna|rice")
TIER_TWO_NAMES = re.compile(r"sandwich|burger|sushi|wrap|hotdog|hot_dog|roll")
PIE_NAMES = re.compile(r"(?:^|_)pie(?:_|$)")
PIE_INGREDIENT_NAMES = re.compile(r"(?:^|_)pie_(?:crust|dough)(?:_|$)")
CAKE_NAMES = re.compile(r"(?:^|_)(?:cheese)?cake(?:_|$)")
SIMPLE_NAMES = re.compile(
    r"bread|cooked_rice|cookie|candy|popsicle|^raw_|_raw$|(^|_)(cooked|smoked|roasted|grilled)_")
XP_PER_COOK = {
    "tier_1": 0.25,
    "tier_2": 0.75,
    "tier_3": 1.25,
    "tier_4": 1.75,
}
NON_FOOD_CONSUMABLES = {
    "dungeonsdelight:logo_item",
    "scp_ultimate:fine_syringe",
    "scp_ultimate:scp_008_syringe",
    "scp_ultimate:scp_420_j",
    "scp_ultimate:scp_500",
    "scp_ultimate:syringe",
    "scp_ultimate:very_fine_syringe",
    "supplementaries:soap",
}


def _read_registry_log(path):
    rows = []
    marker = "[FOOD_CATALOG_EXPORT_V3]"
    for line in Path(path).read_text().splitlines():
        match = re.search(re.escape(marker) + r"(\{.*\})", line)
        if match:
            rows.append(json.loads(match.group(1)))
    if not rows:
        raise ValueError(f"No {marker} records found in {path}")
    ids = [row["id"] for row in rows]
    if len(ids) != len(set(ids)):
        raise ValueError("Registry export contains duplicate item IDs")
    return {
        "captured_at": datetime.now().astimezone().isoformat(timespec="seconds"),
        "capture_method": "KubeJS Item registry; see export_registry.js",
        "items": sorted(rows, key=lambda row: row["id"]),
    }


def _conditional_variants(data, conditions=()):
    if not isinstance(data, dict):
        return
    if data.get("type") == "forge:conditional":
        for entry in data.get("recipes", []):
            if isinstance(entry, dict) and isinstance(entry.get("recipe"), dict):
                yield from _conditional_variants(
                    entry["recipe"], (*conditions, *entry.get("conditions", [])))
        return
    yield data, list(conditions)


def _output_ids(recipe):
    if isinstance(recipe.get("recipe"), dict) and not any(
            key in recipe for key in ("result", "results", "output")):
        return _output_ids(recipe["recipe"])
    values = []
    for key in ("result", "results", "output"):
        value = recipe.get(key)
        if isinstance(value, dict):
            values.append(value)
        elif isinstance(value, list):
            values.extend(value)
        elif isinstance(value, str):
            values.append({"item": value})
    return sorted({
        item_id
        for value in values
        if isinstance(value, dict)
        for item_id in (value.get("item"), value.get("id"))
        if isinstance(item_id, str) and ":" in item_id
    })


def _ingredient_count(recipe):
    if recipe.get("type", "").startswith("skillet_compat:") \
            and isinstance(recipe.get("recipe"), dict):
        return _ingredient_count(recipe["recipe"])
    if recipe.get("type") == "minecraft:crafting_shaped":
        return sum(char != " " for row in recipe.get("pattern", []) for char in row)
    if recipe.get("type") == "minecraft:smithing":
        return sum(key in recipe for key in ("base", "addition"))
    if recipe.get("type") == "mekanism:nucleosynthesizing":
        return int("itemInput" in recipe) + int("gasInput" in recipe)
    if recipe.get("type") == "mekanism:combining":
        return int("mainInput" in recipe) + int("extraInput" in recipe)
    if recipe.get("type") in {"farmersrespite:kettle_pouring", "brewinandchewin:keg_pouring"}:
        return int("fluid" in recipe) + int("container" in recipe)

    ingredients = recipe.get("ingredients")
    if isinstance(ingredients, list):
        return len(ingredients)
    if isinstance(ingredients, dict):
        return 1

    for key in ("ingredient", "input"):
        value = recipe.get(key)
        if isinstance(value, list):
            return len(value)
        if isinstance(value, dict):
            return 1
    return None


def _station(recipe_type):
    if recipe_type in {"minecraft:crafting_shaped", "minecraft:crafting_shapeless",
                       "kubejs:shaped", "kubejs:shapeless"}:
        return "crafting_table"
    if recipe_type.startswith("skillet_compat:"):
        return "skillet"
    stations = {
        "farmersdelight:cooking": "cooking_pot",
        "farmersdelight:cutting": "cutting_board",
        "farmersrespite:kettle_pouring": "kettle",
        "dungeonsdelight:monster_cooking": "monster_pot",
        "farmersrespite:brewing": "kettle",
        "brewinandchewin:keg_pouring": "keg",
        "brewinandchewin:fermenting": "fermentation",
        "toughasnails:water_purifying": "water_purifier",
        "minecraft:smelting": "furnace",
        "minecraft:blasting": "blast_furnace",
        "minecraft:smoking": "smoker",
        "minecraft:campfire_cooking": "campfire",
        "minecraft:stonecutting": "stonecutter",
        "minecraft:smithing": "smithing_table",
        "create:filling": "create_filling",
        "create:mixing": "create_mixer",
        "create:crushing": "create_crusher",
        "create:haunting": "create_haunting",
        "create:compacting": "create_compacting",
        "immersiveengineering:cloche": "cloche",
        "immersiveengineering:metal_press": "metal_press",
        "thermal:press": "thermal_press",
        "thermal:sawmill": "sawmill",
        "thermal:insolator": "insolator",
        "mekanism:nucleosynthesizing": "nucleosynthesizer",
        "mekanism:combining": "combiner",
        "unusualend:bolok_trading": "trading",
        "sons_of_sins:etheric_blood_imbibation": "blood_imbibation",
        "the_bumblezone:container_shapeless_recipe_bz": "crafting_table",
    }
    return stations.get(recipe_type, "other")


def _recipe_id(path):
    parts = path.split("/")
    return parts[1] + ":" + "/".join(parts[3:])[:-5]


def _recipes_by_output(item_ids):
    found = {item_id: [] for item_id in item_ids}
    audit = json.loads((ROOT / "tools/skillet-compat/recipe-audit.json").read_text())
    routes = {entry["id"]: entry for entry in audit["recipes"] if entry["decision"] != "keep"}
    routed = set()
    def skillet(record, ident, ingredients):
        routed.add(ident)
        return dict(record, station="skillet",
                    id=f"skillet_compat:{ident.replace(':', '/')}__skillet_01",
                    recipe_type="skillet_compat:skillet_crafting",
                    cook_time=100 if ingredients <= 2 else 200 if ingredients <= 4 else
                    300 if ingredients <= 6 else 400, experience=0.75)
    for source, path, wrapper in recipe_sources():
        ident = _recipe_id(path)
        for recipe, conditions in _conditional_variants(wrapper):
            recipe_type = recipe.get("type", "<missing>")
            ingredients = _ingredient_count(recipe)
            for output in _output_ids(recipe):
                if output not in found:
                    continue
                record = {
                    "id": ident,
                    "recipe_type": recipe_type,
                    "station": _station(recipe_type),
                    "ingredient_count": ingredients,
                    "conditions": conditions,
                    "source": source,
                    "cook_time": recipe.get("cook_time"),
                    "experience": recipe.get("experience"),
                }
                route = routes.get(ident)
                if record["station"] == "crafting_table" and route and output in route["outputs"]:
                    found[output].append(skillet(record, ident, ingredients))
                    if route["decision"] == "move":
                        continue
                found[output].append(record)
    # Special recipes (e.g. suspicious stew) declare no result, so only the audit knows their output.
    for ident, route in routes.items():
        if ident in routed:
            continue
        for variant in route["variants"]:
            for output in route["outputs"]:
                if output in found:
                    found[output].append(skillet({
                        "recipe_type": variant["type"], "ingredient_count": variant["ingredient_slots"],
                        "conditions": variant["conditions"], "source": variant["source"],
                    }, ident, variant["ingredient_slots"]))
    for recipes in found.values():
        recipes.sort(key=lambda recipe: (
            recipe["id"], recipe["source"], recipe["recipe_type"]))
    return found


def reviewed_tiers():
    return json.loads(REVIEWED_TIERS.read_text())


def assign_tier(item, drink_ids, reviewed=None):
    if item["id"] in drink_ids or item["use_animation"] == "DRINK":
        return "drink", "drink item or configured thirst drink"
    if item["id"] in NON_FOOD_CONSUMABLES:
        return "excluded", "non-food consumable or mod display item"
    if reviewed and item["id"] in reviewed:
        return reviewed[item["id"]], "reviewed tier list"

    path = item["id"].split(":", 1)[1]
    if item["id"] in {"miners_delight:copper_carrot", "minecraft:golden_apple",
                      "minecraft:enchanted_golden_apple"}:
        return "tier_1", "simple produce, not a multi-ingredient meal"
    if item["id"].startswith(("butchersdelightfoods:", "butchersdelight:")):
        return "tier_1", "Butcher's Delight meat"
    if re.search(r"(?:^|_)(?:cheese)?cake_slice(?:_|$)", path):
        return "tier_1", "cake slice"
    if re.search(r"(?:^|_)rock_candy(?:_|$)", path):
        return "tier_2", "rock candy"
    counts = [recipe["ingredient_count"] for recipe in item["recipes"]
              if recipe["ingredient_count"] is not None]
    max_inputs = max(counts, default=0)

    if CAKE_NAMES.search(path):
        return "tier_4", "cake family"
    if PIE_NAMES.search(path) and not PIE_INGREDIENT_NAMES.search(path):
        return "tier_3", "pie family"
    if max_inputs >= 5 or TIER_FOUR_NAMES.search(path):
        return "tier_4", "five or more recipe inputs or a feast/stuffed-dish name"
    if TIER_TWO_NAMES.search(path):
        return "tier_2", "sandwich, burger, sushi, wrap, or roll family"
    if TIER_THREE_NAMES.search(path) and path != "cooked_rice":
        return "tier_3", "substantial multi-ingredient dish family"
    if max_inputs >= 3 and item["nutrition"] is not None and item["nutrition"] >= 6:
        return "tier_3", "at least three recipe inputs and six or more current food points"
    if not counts and item["nutrition"] is not None and item["nutrition"] >= 10:
        return "tier_4", "high-nutrition food without a declared recipe"
    if (item["nutrition"] is not None and item["nutrition"] <= 2) \
            or (counts and max_inputs <= 1) \
            or SIMPLE_NAMES.search(path):
        return "tier_1", "simple food or at most two current food points"
    return "tier_2", "prepared food between the simple and substantial tiers"


def rebalance_values(item, tier):
    nutrition = item["nutrition"]
    saturation = item["saturation"]
    if tier in ("drink", "excluded") or nutrition is None or saturation is None:
        return None, None
    if tier == "tier_1":
        return 2, 1.5
    if tier == "tier_2":
        return min(4, max(3, nutrition)), 3.0
    if tier == "tier_3":
        return 8, 8.5
    return nutrition, round(saturation + 4, 4)


def _load_drinks():
    settings = tomllib.loads(DRINK_CONFIG.read_text())
    return {
        item_id: {"hydration": hydration, "quenching": quenching}
        for item_id, hydration, quenching in settings["Drinks"]["drinks"]
    }


def _mods_fingerprint():
    entries = []
    for path in sorted(MODS.glob("*.jar")):
        if path.name in DERIVED_MOD_JARS:
            continue
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        entries.append(f"{path.name} {digest}")
    return hashlib.sha256("\n".join(entries).encode()).hexdigest(), len(entries)


def _food_values(item, target=False):
    nutrition_key = "target_nutrition" if target else "nutrition"
    saturation_key = "target_saturation" if target else "saturation"
    nutrition = item[nutrition_key]
    saturation = item[saturation_key]
    if target and nutrition is None and item["tier"] == "drink":
        return "Unchanged in Phase 3"
    if target and item["tier"] == "excluded":
        return "Not a food item"
    if nutrition is None:
        return "Serving item/block-defined" if target else "No direct food values"
    return f'{nutrition} hunger / {saturation:g} saturation'


def _recipe_summary(item):
    grouped = {}
    for recipe in item["recipes"]:
        station = recipe["station"].replace("_", " ").title()
        inputs = recipe["ingredient_count"]
        grouped.setdefault(station, {})
        grouped[station][inputs] = grouped[station].get(inputs, 0) + 1
    if not grouped:
        return "No declared recipes"

    labels = []
    for station in sorted(grouped):
        counts = []
        for inputs, amount in sorted(
                grouped[station].items(), key=lambda entry: (entry[0] is None, entry[0] or 0)):
            input_label = "unknown inputs" if inputs is None else (
                f'{inputs} input{"s" if inputs != 1 else ""}')
            if amount > 1:
                input_label += f" ×{amount}"
            counts.append(input_label)
        labels.append(f"{station}: {', '.join(counts)}")
    return "; ".join(labels)


def render_markdown(catalog):
    summary = catalog["summary"]
    lines = [
        "# Food and Drink Catalog",
        "",
        f'Snapshot date: {catalog["source"]["registry_capture"][:10]}.',
        "",
        f'{summary["items"]:,} registered items; {summary["edible_items"]:,} edible, '
        f'{summary["placeable_foods"]:,} placeable-food items, and '
        f'{summary["drinks"]:,} drink-class items. These categories may overlap.',
        "",
        f'{summary["recipe_records"]:,} declared recipe records are summarized by station '
        "and ingredient count. Recipe IDs, sources and conditions are in `catalog.json`.",
        "",
        "Tier assignments and rebalance targets are now active. Foods in `reviewed_tiers.json` use "
        "their hand-reviewed tier; other foods use the automatic rules. Values use vanilla hunger points "
        "and effective saturation points (saturation actually restored). Tier 2 hunger keeps each item's current value clamped "
        "to 3–4; Tier 4 keeps current hunger and adds 4 saturation. Tiered foods stack to 32, 16, 8 "
        "and 4 for Tiers 1–4. Drinks are unchanged in Phase 3. "
        "Without a reviewed tier, copper carrots, golden apples (including enchanted), Butcher's Delight meats and cake slices are Tier 1. "
        "Rock candy is Tier 2, pies are Tier 3, and whole cakes "
        "are Tier 4. Items without direct food properties use their serving item's or block's food values.",
        "",
    ]

    def item_label(item):
        name = item["id"].split(":", 1)[1].rsplit("/", 1)[-1].replace("_", " ").title()
        return f'{name} (`{item["id"]}`)'

    for tier in ("tier_1", "tier_2", "tier_3", "tier_4"):
        tier_items = [item for item in catalog["items"] if item["tier"] == tier]
        lines.extend([
            f'## {tier.replace("_", " ").title()} ({len(tier_items):,})',
            "",
            "| Item | Current hunger / saturation | Target hunger / saturation | XP per cook | Placeable | Declared recipes |",
            "| --- | --- | --- | --- | --- | --- |",
        ])
        for item in tier_items:
            lines.append(
                f'| {item_label(item)} | {_food_values(item)} | {_food_values(item, target=True)} | '
                f'{item["experience_per_cook"]:g} | '
                f'{"Yes" if item["placeable"] else "No"} | {_recipe_summary(item)} |')
        lines.append("")

    drinks = [item for item in catalog["items"] if item["tier"] == "drink"]
    lines.extend([
        f"## Drinks ({len(drinks):,})",
        "",
        "| Item | Current hunger / saturation | Phase 3 food target | Thirst (hydration / quenching) | Placeable | Declared recipes |",
        "| --- | --- | --- | --- | --- | --- |",
    ])
    for item in drinks:
        thirst = item["thirst"]
        thirst_label = (f'{thirst["hydration"]} / {thirst["quenching"]}'
                        if thirst else "Not configured")
        lines.append(
            f'| {item_label(item)} | {_food_values(item)} | {_food_values(item, target=True)} | {thirst_label} | '
            f'{"Yes" if item["placeable"] else "No"} | {_recipe_summary(item)} |')
    lines.append("")

    excluded = [item for item in catalog["items"] if item["tier"] == "excluded"]
    lines.extend([
        f"## Excluded non-food consumables ({len(excluded):,})",
        "",
        "| Item | Current hunger / saturation | Reason |",
        "| --- | --- | --- |",
    ])
    for item in excluded:
        lines.append(
            f'| {item_label(item)} | {_food_values(item)} | {item["tier_reason"]} |')
    lines.append("")
    return "\n".join(lines)


def build():
    if not SNAPSHOT.exists():
        raise FileNotFoundError(f"Missing live registry snapshot: {SNAPSHOT}")
    registry = json.loads(SNAPSHOT.read_text())
    drink_settings = _load_drinks()
    registry_items = {item["id"]: item for item in registry["items"]}
    compat_manifest = json.loads((ROOT / "tools/cooking-compat/manifest.json").read_text())
    generated_drinks = {
        item["id"] for item in compat_manifest.get("thirst_nourished_variants", [])
    }
    # Chef specials are registered by KubeJS and are newer than the live registry snapshot.
    chef_script = (ROOT / "server-config/kubejs/startup_scripts/chef_specials.js").read_text()
    generated_drinks.update(item_id for item_id in drink_settings
                            if item_id.startswith("kubejs:") and f"['{item_id[7:]}'," in chef_script)
    missing_drinks = set(drink_settings) - set(registry_items) - generated_drinks
    if missing_drinks:
        raise ValueError("Thirst drinks missing from live registry: " + ", ".join(sorted(missing_drinks)))

    recipe_map = _recipes_by_output(registry_items)
    reviewed = reviewed_tiers()
    catalog_items = []
    for item_id, snapshot in sorted(registry_items.items()):
        record = {
            "id": item_id,
            "nutrition": snapshot["nutrition"],
            # The export records nutrition x modifier; eating restores twice that.
            "saturation": round(snapshot["saturation"] * 2, 4)
                if snapshot["saturation"] is not None else None,
            "edible": snapshot["edible"],
            "placeable": snapshot["placeable"],
            "use_animation": snapshot["use_animation"],
            "item_class": snapshot["item_class"],
            "block_class": snapshot["block_class"],
            "thirst": drink_settings.get(item_id),
            "recipes": recipe_map[item_id],
        }
        record["tier"], record["tier_reason"] = assign_tier(
            record, set(drink_settings), reviewed)
        record["target_nutrition"], record["target_saturation"] = rebalance_values(
            record, record["tier"])
        record["experience_per_cook"] = XP_PER_COOK.get(record["tier"])
        for recipe in record["recipes"]:
            if recipe["station"] == "skillet":
                recipe["experience"] = record["experience_per_cook"]
        catalog_items.append(record)

    fingerprint, mod_count = _mods_fingerprint()
    tiers = {f"tier_{tier}": 0 for tier in range(1, 5)}
    tiers["excluded"] = 0
    for item in catalog_items:
        if item["tier"] in tiers:
            tiers[item["tier"]] += 1
    catalog = {
        "schema_version": 1,
        "source": {
            "registry_capture": registry["captured_at"],
            "capture_method": registry["capture_method"],
            "registry_item_count": len(catalog_items),
            "mod_jar_count": mod_count,
            "mods_sha256": fingerprint,
            "recipe_scope": "Declared vanilla, mod and pack recipes with skillet routes applied; conditional variants are retained.",
            "nutrition_units": "vanilla food points; saturation is effective saturation points",
            "tier_status": "active; reviewed tier rules with explicit named overrides",
        },
        "summary": {
            "items": len(catalog_items),
            "edible_items": sum(item["edible"] for item in catalog_items),
            "placeable_foods": sum(item["placeable"] for item in catalog_items),
            "drinks": sum(item["tier"] == "drink" for item in catalog_items),
            "items_with_recipes": sum(bool(item["recipes"]) for item in catalog_items),
            "recipe_records": sum(len(item["recipes"]) for item in catalog_items),
            "tiers": tiers,
            "excluded_items": tiers["excluded"],
        },
        "items": catalog_items,
    }
    CATALOG.write_text(json.dumps(catalog, indent=2, sort_keys=True) + "\n")
    MARKDOWN.write_text(render_markdown(catalog))
    return catalog


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--registry-log", type=Path,
                        help="import a server log containing FOOD_CATALOG_EXPORT_V3 records")
    args = parser.parse_args()
    if args.registry_log:
        SNAPSHOT.write_text(json.dumps(_read_registry_log(args.registry_log),
                                       indent=2, sort_keys=True) + "\n")
    catalog = build()
    print(f"Wrote {CATALOG.relative_to(ROOT)} and {MARKDOWN.relative_to(ROOT)}: "
          f"{catalog['summary']['items']} items, "
          f"{catalog['summary']['recipe_records']} recipes, "
          f"{catalog['summary']['drinks']} drinks")


if __name__ == "__main__":
    main()
