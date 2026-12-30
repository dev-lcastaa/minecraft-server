import importlib.util
import json
import os
from pathlib import Path
import shutil
import subprocess
import tomllib
import uuid
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

SOURCE = Path(__file__).resolve().parent
ROOT = SOURCE.parents[1]
JAR_NAME = "hydration-compat-1.20.1-1.0.0.jar"
DATAPACK = ROOT / "server-config/new-world/datapacks/water-compat"
MOD_JARS = ("farmersrespite-1.20.1-2.1.2.jar", "FarmersDelight-1.20.1-1.3.4.jar", "ThirstWasTaken-1.20.1-1.4.0.jar")
PHASE_SIX_MEAL_TIERS = {
    "kubejs:rack_roast": "tier_3",
    "kubejs:rib_mushroom_pot": "tier_4",
    "kubejs:lobster_mac_and_cheese": "tier_3",
    "kubejs:ham_and_potato_hash": "tier_3",
    "alexsmobs:shrimp_fried_rice": "tier_3",
    "kubejs:mushroom_stuffed_baked_potato": "tier_2",
    "kubejs:brisket_mac_and_cheese": "tier_3",
    "kubejs:butter_chicken": "tier_4",
    "kubejs:banana_pine_nut_bread": "tier_2",
    "kubejs:surf_and_turf_platter": "tier_4",
    "kubejs:seafood_chowder": "tier_3",
    "kubejs:bison_tacos": "tier_2",
    "kubejs:meat_lovers_pizza": "tier_4",
    "kubejs:trail_jerky": "tier_1",
    "kubejs:green_tea_mochi": "tier_1",
    "kubejs:southern_fried_catfish_plate": "tier_3",
    "kubejs:crab_cakes": "tier_2",
    "kubejs:reef_poke_bowl": "tier_3",
    "kubejs:owlbear_pot_roast": "tier_4",
    "kubejs:bunfungus_ramen": "tier_3",
    "kubejs:cactus_fajitas": "tier_2",
    "kubejs:primal_kebab": "tier_2",
    "kubejs:moose_chili": "tier_4",
    "kubejs:duck_dumpling_soup": "tier_3",
    "kubejs:cave_fish_and_chips": "tier_2",
    "kubejs:minishrimp_fritters": "tier_2",
    "kubejs:ghast_tentacle_takoyaki": "tier_3",
    "kubejs:baobab_berry_parfait": "tier_2",
    "kubejs:yucca_fries": "tier_1",
    "kubejs:ancient_fish_egg_roll": "tier_2",
    "kubejs:ancient_fish_egg_roll_slice": "tier_1",
    "kubejs:golden_carrot_apple_tonic": "drink",
    "kubejs:sweetened_golden_carrot_apple_tonic": "drink",
    "kubejs:prickly_peach_smoothie": "drink",
    "kubejs:bolloom_fizz": "drink",
    "kubejs:acorn_mocha": "drink",
    "kubejs:banana_milkshake": "drink",
    "kubejs:cantaloupe_cooler": "drink",
    "kubejs:salmonberry_lemonade": "drink",
    "kubejs:glow_berry_spritz": "drink",
    "kubejs:spiced_apple_cider": "drink",
    "kubejs:green_apple_iced_tea": "drink",
    "kubejs:blueberry_pine_nut_milk": "drink",
    "kubejs:chorus_fizz": "drink",
    "kubejs:rice_horchata": "drink",
    "kubejs:cactus_agua_fresca": "drink",
    "kubejs:sweet_berry_soda": "drink",
    "kubejs:carrot_apple_tonic": "drink",
    "kubejs:roasted_acorn_latte": "drink",
    "kubejs:yucca_root_beer": "drink",
    "kubejs:honey_green_tea": "drink",
    "kubejs:sea_grape_refresher": "drink",
}

# The butchering cuts and dishes for Alex's Mobs are tiered where they are defined.
_butcher = importlib.util.spec_from_file_location("butcher_foods", ROOT / "tools/butcher-alex-compat/foods.py")
butcher_foods = importlib.util.module_from_spec(_butcher)
_butcher.loader.exec_module(butcher_foods)
PHASE_SIX_MEAL_TIERS.update(butcher_foods.reward_tiers())


def classpath():
    """Real SRG Minecraft/Forge classes (see jade-season-compat) plus the kettle's mods; None if unavailable."""
    spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
    season = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(season)
    base = season.classpath()
    return None if base is None else os.pathsep.join([base, *(str(ROOT / "mods" / jar) for jar in MOD_JARS)])


def compile_to(classes, *extra):
    cp = classpath()
    if cp is None:
        raise SystemExit("Forge 1.20.1 SRG libraries not found; set MC_LIBRARIES")
    subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                    "-proc:none", "-nowarn", "-cp", cp, "-d", str(classes),
                    *map(str, (SOURCE / "src").rglob("*.java")), *map(str, extra)], check=True, cwd=ROOT)


def food_rebalance():
    spec = importlib.util.spec_from_file_location(
        "food_catalog_build", ROOT / "tools/food-catalog/build.py")
    catalog_builder = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(catalog_builder)
    catalog = catalog_builder.build()
    rebalance = {
        item["id"]: {
            "tier": item["tier"],
            "nutrition": item["target_nutrition"],
            "saturation": item["target_saturation"],
            "experience": item["experience_per_cook"],
        }
        for item in catalog["items"]
        if item["experience_per_cook"] is not None or item["tier"] == "drink"
    }
    drinks = tomllib.loads(
        (ROOT / "server-config/config/thirst/item_settings.toml").read_text()
    )["Drinks"]["drinks"]
    for item_id, _, _ in drinks:
        rebalance.setdefault(item_id, {
            "tier": "drink", "nutrition": None, "saturation": None, "experience": None,
        })
    # Placeable pies and feasts without item food values still need their tier for XP and stacking.
    for item_id, tier in catalog_builder.reviewed_tiers().items():
        rebalance.setdefault(item_id, {
            "tier": tier, "nutrition": None, "saturation": None,
            "experience": catalog_builder.XP_PER_COOK[tier],
        })
    rebalance.update({
        "kubejs:chicken_alfredo": {
            "tier": "tier_4", "nutrition": 10, "saturation": 14.0, "experience": 1.75,
        },
        "skillet_compat:bbq_ribs_serving": {
            "tier": "tier_4", "nutrition": 10, "saturation": 14.0, "experience": 1.75,
        },
    })
    targets = {
        "tier_1": {"nutrition": 2, "saturation": 1.5},
        "tier_2": {"nutrition": 4, "saturation": 3.0},
        "tier_3": {"nutrition": 8, "saturation": 8.5},
        "tier_4": {"nutrition": 10, "saturation": 14.0},
    }
    rebalance.update({
        item_id: {"tier": tier, **targets[tier], "experience": catalog_builder.XP_PER_COOK[tier]}
        for item_id, tier in PHASE_SIX_MEAL_TIERS.items() if tier != "drink"
    })
    rebalance.update({
        item_id: {"tier": tier, "nutrition": None, "saturation": None, "experience": None}
        for item_id, tier in PHASE_SIX_MEAL_TIERS.items() if tier == "drink"
    })
    return rebalance


def build():
    work = SOURCE / (".build-" + uuid.uuid4().hex)
    work.mkdir()
    try:
        compile_to(work)
        entries = [SOURCE / "pack.mcmeta"]
        entries += [path for folder in ("META-INF", "coremods", "assets")
                    for path in (SOURCE / folder).rglob("*") if path.is_file()]
        target = ROOT / "mods" / JAR_NAME
        contents = {path.relative_to(SOURCE).as_posix(): path.read_bytes() for path in entries}
        contents["food_rebalance.json"] = json.dumps(
            food_rebalance(), sort_keys=True).encode()
        contents["stackable_ingredients.json"] = (ROOT / "tools/food-catalog/stackable_ingredients.json").read_bytes()
        contents.update({path.relative_to(DATAPACK).as_posix(): path.read_bytes()
                         for path in (DATAPACK / "data").rglob("*") if path.is_file()})
        contents.update({path.relative_to(work).as_posix(): path.read_bytes()
                         for path in (work / "serverfixes").rglob("*.class")})
        with ZipFile(target, "w", compression=ZIP_DEFLATED) as jar:
            for name, data in sorted(contents.items()):
                info = ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                info.compress_type = ZIP_DEFLATED
                info.external_attr = 0o100644 << 16
                jar.writestr(info, data)
    finally:
        shutil.rmtree(work)
    (ROOT / "client-config/mods" / JAR_NAME).write_bytes(target.read_bytes())
    for name in ("startup_scripts/hydration_hooks.js", "server_scripts/hydration_recipes.js",
                 "startup_scripts/cooking_rewards.js", "startup_scripts/bbq_ingredients.js",
                 "server_scripts/bbq_ingredients.js", "startup_scripts/phase_six_foods.js",
                 "server_scripts/phase_six_foods.js", "startup_scripts/chef_specials.js",
                 "server_scripts/chef_specials.js"):
        relative = Path("kubejs") / name
        client = ROOT / "client-config" / relative
        client.parent.mkdir(parents=True, exist_ok=True)
        client.write_bytes((ROOT / "server-config" / relative).read_bytes())
    print("Built hydration compatibility and mirrored client scripts")


if __name__ == "__main__":
    build()
