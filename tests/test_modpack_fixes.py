import json
from pathlib import Path
import re
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "server-config/new-world/datapacks/modpack-fixes"
DATA = PACK / "data"
TOTEM_SCRIPT = ROOT / "server-config/kubejs/startup_scripts/htn_extra_totems.js"


def load(relative):
    return json.loads((DATA / relative).read_text())


def mod_jar(prefix):
    matches = sorted((ROOT / "mods").glob(prefix + "*.jar"))
    if len(matches) != 1:
        raise AssertionError(f"expected one {prefix} jar, found {matches}")
    return ZipFile(matches[0])


class ModpackFixesTest(unittest.TestCase):
    def test_pack_format_and_json(self):
        metadata = json.loads((PACK / "pack.mcmeta").read_text())
        self.assertEqual(metadata["pack"]["pack_format"], 15)
        for path in DATA.rglob("*.json"):
            with self.subTest(path=path):
                json.loads(path.read_text())

    def test_bone_meal_from_bone(self):
        recipe = load("serverfixes/recipes/bone_meal_from_bone.json")
        self.assertEqual(recipe["type"], "minecraft:crafting_shapeless")
        self.assertEqual(recipe["ingredients"], [{"item": "minecraft:bone"}])
        self.assertEqual(recipe["result"], {"item": "minecraft:bone_meal", "count": 3})

    def test_hoes_harvest_farmer_delight_straw(self):
        tag = load("farmersdelight/tags/items/straw_harvesters.json")
        self.assertEqual(tag, {"replace": False, "values": ["#minecraft:hoes"]})
        with mod_jar("FarmersDelight-") as farmers_delight:
            original_tag = json.loads(farmers_delight.read(
                "data/farmersdelight/tags/items/straw_harvesters.json"))
            self.assertEqual(original_tag["values"], ["#farmersdelight:tools/knives"])
            for name in ("straw_from_grass", "straw_from_tall_grass", "straw_from_mature_wheat",
                         "straw_from_mature_rice", "straw_from_sandy_shrub"):
                modifier = json.loads(farmers_delight.read(f"data/farmersdelight/loot_modifiers/{name}.json"))
                self.assertEqual(modifier["item"], "farmersdelight:straw")
                self.assertIn({"condition": "minecraft:match_tool",
                               "predicate": {"tag": "farmersdelight:straw_harvesters"}},
                              modifier["conditions"])

    def test_quark_seed_pouch_holds_vegetables(self):
        tag = load("quark/tags/items/seed_pouch_holdable.json")
        self.assertEqual(tag, {"replace": False, "values": ["#forge:vegetables"]})
        with mod_jar("Quark-") as quark:
            original_tag = json.loads(quark.read(
                "data/quark/tags/items/seed_pouch_holdable.json"))
            self.assertIn("#forge:seeds", original_tag["values"])
            self.assertIn("#minecraft:villager_plantable_seeds", original_tag["values"])
        with mod_jar("FarmersDelight-") as farmers_delight:
            vegetables = json.loads(farmers_delight.read(
                "data/forge/tags/items/vegetables.json"))
            self.assertIn("#forge:vegetables/onion", vegetables["values"])
            self.assertIn("#forge:vegetables/tomato", vegetables["values"])

    def test_copper_equipment_recycling(self):
        entries = load("serverfixes/tags/items/copper_equipment.json")["values"]
        equipment = {e if isinstance(e, str) else e["id"] for e in entries}
        vanilla = {"minecraft:copper_" + part for part in (
            "sword", "pickaxe", "axe", "shovel", "hoe", "spear", "helmet", "chestplate",
            "leggings", "boots", "horse_armor", "nautilus_armor")}
        modded = {"create:copper_diving_helmet", "create:copper_diving_boots", "delightful:copper_knife"}
        self.assertEqual(equipment, vanilla | modded)
        self.assertTrue(all(isinstance(e, dict) and not e["required"]
                            for e in entries if not isinstance(e, str)))
        with mod_jar("VanillaBackport-") as backport:
            lang = json.loads(backport.read("assets/vanillabackport/lang/en_us.json"))
            for item in vanilla | {"minecraft:copper_nugget"}:
                self.assertIn("item." + item.replace(":", "."), lang)
        with mod_jar("create-1.") as create, mod_jar("Delightful-") as delightful:
            models = set(create.namelist()) | set(delightful.namelist())
            for item in modded:
                namespace, name = item.split(":")
                self.assertIn(f"assets/{namespace}/models/item/{name}.json", models)
        for kind, ticks in (("smelting", 200), ("blasting", 100)):
            recipe = load(f"serverfixes/recipes/copper_nugget_from_{kind}_equipment.json")
            self.assertEqual(recipe["type"], f"minecraft:{kind}")
            self.assertEqual(recipe["ingredient"], {"tag": "serverfixes:copper_equipment"})
            self.assertEqual(recipe["result"], "minecraft:copper_nugget")
            self.assertEqual(recipe["experience"], 0.1)
            self.assertEqual(recipe["cookingtime"], ticks)

    def test_iron_and_gold_spear_and_nautilus_armor_recycling(self):
        with mod_jar("VanillaBackport-") as backport:
            lang = json.loads(backport.read("assets/vanillabackport/lang/en_us.json"))
        for metal, prefix in (("iron", "iron"), ("gold", "golden")):
            entries = load(f"serverfixes/tags/items/{metal}_equipment.json")["values"]
            self.assertEqual(entries, [f"minecraft:{prefix}_spear",
                                       f"minecraft:{prefix}_nautilus_armor"])
            for item in entries:
                self.assertIn("item." + item.replace(":", "."), lang)
            for kind, ticks in (("smelting", 200), ("blasting", 100)):
                recipe = load(f"serverfixes/recipes/{metal}_nugget_from_{kind}_equipment.json")
                self.assertEqual(recipe["type"], f"minecraft:{kind}")
                self.assertEqual(recipe["ingredient"], {"tag": f"serverfixes:{metal}_equipment"})
                self.assertEqual(recipe["result"], f"minecraft:{metal}_nugget")
                self.assertEqual(recipe["experience"], 0.1)
                self.assertEqual(recipe["cookingtime"], ticks)

    def test_anvil_and_raw_block_smelting(self):
        for name, source, result, count, xp in (
                ("iron_block_from_{}_anvil", "anvil", "iron_block", 1, 6.3),
                ("iron_ingot_from_{}_chipped_anvil", "chipped_anvil", "iron_ingot", 6, 4.2),
                ("iron_ingot_from_{}_damaged_anvil", "damaged_anvil", "iron_ingot", 3, 2.1),
                ("iron_block_from_{}_raw_iron_block", "raw_iron_block", "iron_block", 1, 6.3),
                ("gold_block_from_{}_raw_gold_block", "raw_gold_block", "gold_block", 1, 9.0)):
            for kind, ticks in (("smelting", 200), ("blasting", 100)):
                recipe = load(f"serverfixes/recipes/{name.format(kind)}.json")
                output = "minecraft:" + result
                self.assertEqual(recipe["type"], "minecraft:" + kind)
                self.assertEqual(recipe["ingredient"], {"item": "minecraft:" + source})
                self.assertEqual(recipe["result"],
                                 {"item": output, "count": count} if count > 1 else output)
                self.assertEqual(recipe["experience"], xp)
                self.assertEqual(recipe["cookingtime"], ticks)

    def test_zombie_head_drop(self):
        modifier = load("serverfixes/loot_modifiers/zombie_head_drop.json")
        self.assertEqual(modifier["type"], "farmersdelight:add_item")
        self.assertEqual(modifier["item"], "minecraft:zombie_head")
        conditions = {c["condition"]: c for c in modifier["conditions"]}
        self.assertEqual(conditions["forge:loot_table_id"]["loot_table_id"], "minecraft:entities/zombie")
        self.assertIn("minecraft:killed_by_player", conditions)
        self.assertEqual(conditions["minecraft:random_chance"]["chance"], 0.01)
        held = conditions["minecraft:entity_properties"]["predicate"]["equipment"]["mainhand"]
        self.assertEqual(held["tag"], "minecraft:swords")
        self.assertEqual(held["enchantments"],
                         [{"enchantment": "minecraft:looting", "levels": {"min": 1}}])
        self.assertIn("serverfixes:zombie_head_drop",
                      load("forge/loot_modifiers/global_loot_modifiers.json")["entries"])

    def test_mutant_more_trader_map_disabled(self):
        tag = load("mutantmore/tags/worldgen/structure/on_suspicious_entrance_maps.json")
        self.assertEqual(tag, {"replace": True, "values": []})

    def test_blade_organ_slicing_reverted(self):
        # Sons of Sins slicing stays exclusive to its own slicers; the kept file unregisters the old modifier
        # on servers where the deleted JSON still lingers in the world datapack.
        registration = load("forge/loot_modifiers/global_loot_modifiers.json")
        self.assertEqual(registration, {"replace": False, "entries": ["serverfixes:zombie_head_drop"]})
        for relative in ("serverfixes/loot_modifiers/sons_of_sins_blade_slicing.json",
                         "serverfixes/loot_tables/sons_of_sins/blade_slicing.json",
                         "serverfixes/tags/items/tools/organ_slicers.json"):
            self.assertFalse((DATA / relative).exists(), relative)

    def test_graveyard_illagers_keep_corruption_and_add_loot(self):
        extra = {
            "corrupted_evoker": ["minecraft:entities/evoker", "illagerinvasion:entities/sorcerer"],
            "corrupted_vindicator": ["minecraft:entities/vindicator", "illagerinvasion:entities/basher"],
            "corrupted_pillager": ["minecraft:entities/pillager"],
        }
        with mod_jar("graveyard-FORGE") as graveyard, mod_jar("IllagerInvasion") as invasion:
            invasion_names = set(invasion.namelist())
            for mob, tables in extra.items():
                with self.subTest(mob=mob):
                    relative = f"graveyard/loot_tables/entities/{mob}.json"
                    original = json.loads(graveyard.read("data/" + relative))
                    override = load(relative)
                    self.assertEqual(override["pools"][: len(original["pools"])], original["pools"])
                    text = json.dumps(override)
                    for table in tables:
                        self.assertIn(table, text)
                        namespace, path = table.split(":")
                        if namespace == "illagerinvasion":
                            self.assertIn(f"data/{namespace}/loot_tables/{path}.json", invasion_names)

    def test_totem_nerf_script_covers_modded_totems(self):
        script = TOTEM_SCRIPT.read_text()
        self.assertIn("dev.spagurder.htn.PostTotemHandler", script)
        for totem in (
            "explosive",
            "stinging",
            "teleporting",
            "ghastly",
            "skeletal",
            "tentacled",
            "rotting",
        ):
            self.assertIn(f"moretotems:{totem}_totem_of_undying", script)
        self.assertIn("fangs_n_claws:totem_of_frost", script)
        self.assertIn("unusualend:void_totem", script)

    def test_client_lang_fixes(self):
        lang = ROOT / "client-config/kubejs/assets"
        tooltips = json.loads((lang / "farmersdelight/lang/en_us.json").read_text())
        self.assertIn("tooltip.farmersdelight.purulent_tea", tooltips)
        self.assertTrue(all(key.startswith("tooltip.farmersdelight.") for key in tooltips))
        descriptions = json.loads((lang / "enchdesc/lang/en_us.json").read_text())
        self.assertTrue(all(key.endswith(".desc") for key in descriptions))
        self.assertIn("enchantment.farmersdelight.backstabbing.desc", descriptions)
        names = json.loads((lang / "dawnoftimebuilder/lang/en_us.json").read_text())
        self.assertEqual(len(names), 134)

    def test_emi_effect_descriptions_fill_missing_effects(self):
        descriptions = {}
        for path in (ROOT / "client-config/kubejs/assets").glob("*/lang/en_us.json"):
            descriptions.update({key: value for key, value in json.loads(path.read_text()).items()
                                 if re.fullmatch(r"effect\.[a-z0-9_]+\.[a-z0-9_/]+\.description", key)})
        self.assertGreaterEqual(len(descriptions), 101)
        self.assertTrue(all(len(text) >= 15 for text in descriptions.values()))
        for key in ("effect.kubejs.thirst.description", "effect.kubejs.thirst_nourishment.description",
                    "effect.alexscaves.irradiated.description", "effect.mynethersdelight.b_pungent.description"):
            self.assertIn(key, descriptions)

    def test_spawn_balance_modifiers(self):
        modifiers = sorted((DATA / "serverfixes/forge/biome_modifier/spawn_balance").rglob("*.json"))
        self.assertGreater(len(modifiers), 80)
        for path in modifiers:
            with self.subTest(path=path):
                modifier = json.loads(path.read_text())
                self.assertEqual(modifier["type"], "forge:add_spawns")
                rel = path.relative_to(DATA / "serverfixes/forge/biome_modifier").with_suffix("")
                self.assertEqual(modifier["biomes"], f"#serverfixes:{rel.as_posix()}")
                tag = load(f"serverfixes/tags/worldgen/biome/{rel.as_posix()}.json")
                biome = f"{rel.parts[1]}:{rel.parts[2]}"
                self.assertEqual(tag["values"], [{"id": biome, "required": False}])
                self.assertTrue(modifier["spawners"])
                for spawner in modifier["spawners"]:
                    namespace = spawner["type"].split(":")[0]
                    self.assertIn(namespace, {"minecraft", "alexsmobs", "backported_animal_variants"})
                    self.assertGreater(spawner["weight"], 0)
                    self.assertLessEqual(1, spawner["minCount"])
                    self.assertLessEqual(spawner["minCount"], spawner["maxCount"])

    def test_alexs_mobs_dominant_weights_lowered(self):
        spawning = json.loads((ROOT / "server-config/config/amc.json").read_text())["spawning"]
        for key, weight in {
            "gazelleSpawnWeight": 20,
            "elephantSpawnWeight": 15,
            "kangarooSpawnWeight": 12,
            "tigerSpawnWeight": 21,
            "hummingbirdSpawnWeight": 10,
        }.items():
            self.assertEqual(spawning[key], weight, key)

    def test_client_stat_tooltips(self):
        script = (ROOT / "client-config/kubejs/client_scripts/item_stat_tooltips.js").read_text()
        self.assertIn("ItemEvents.tooltip", script)
        self.assertIn("addAdvancedToAll", script)
        for label in (
            "Durability: ",
            "Armor: ",
            "Enchantability: ",
            "Mining level: ",
            "Repair material: ",
            "Fuel: smelts ",
            "Hardness: ",
            "Blast resistance: ",
            "Stacks to ",
        ):
            self.assertIn(label, script)
        self.assertNotIn("const ", script)
        self.assertNotIn("Food: ", script)  # AppleSkin shows hunger and saturation.

    def test_clear_stray_lights_function(self):
        lines = [
            line
            for line in (DATA / "serverfixes/functions/clear_stray_lights.mcfunction").read_text().splitlines()
            if line and not line.startswith("#")
        ]
        self.assertEqual(len(lines), 2)
        self.assertTrue(lines[0].endswith("minecraft:water replace minecraft:light[waterlogged=true]"))
        self.assertTrue(lines[1].endswith("minecraft:air replace minecraft:light"))
        for line in lines:
            coords = [int(token[1:] or 0) for token in line.split()[1:7]]
            volume = 1
            for low, high in zip(coords[:3], coords[3:]):
                volume *= high - low + 1
            self.assertLessEqual(volume, 32768)
        with mod_jar("dynamiclights-") as jar:
            remover = jar.read("data/dynamiclights/functions/internal/remove_light.mcfunction").decode()
        self.assertIn("minecraft:air replace minecraft:light", remover)

    def test_dynamic_lights_scan_limited_to_nearby_entities(self):
        functions = "data/dynamiclights/functions/internal/"
        with mod_jar("dynamiclights-") as jar:
            original = jar.read(functions + "main.mcfunction").decode().splitlines()
            main_exec = jar.read(functions + "main_exec.mcfunction").decode()
        # The range check this override relies on must still be in main_exec.
        self.assertIn("if entity @p[gamemode=!spectator,distance=..55] run function "
                      "dynamiclights:internal/main_exec_pass", main_exec)
        scan = [line for line in original if "run function dynamiclights:internal/main_exec" in line
                and "as @e[" in line]
        self.assertEqual(len(scan), 1)
        guard = "execute if score $enable ts.dl.settings matches 1..2 unless score $global ts.dl.tnt.fuse matches 1 "
        self.assertTrue(scan[0].startswith(guard + "as @e["))
        selector = re.search(r"@e\[([^\]]*),limit=1000\]", scan[0]).group(1)

        override = (DATA / "dynamiclights/functions/internal/main.mcfunction").read_text().splitlines()
        code = [line for line in override if line and not line.startswith("#")]
        expected = [line for line in original if line and not line.startswith("#")]
        index = expected.index(scan[0])
        expected[index:index + 1] = [
            guard + "if score $unlimited ts.dl.settings matches 1..2 " + scan[0][len(guard):],
            guard + "unless score $unlimited ts.dl.settings matches 1..2 run function "
                    "serverfixes:dynamic_lights/limited",
        ]
        self.assertEqual(code, expected)

        limited = (DATA / "serverfixes/functions/dynamic_lights/limited.mcfunction").read_text()
        tagging = [line for line in limited.splitlines() if " add ts.dl.near" in line]
        self.assertEqual(len(tagging), 2)
        for line in tagging:
            self.assertIn("as @a[gamemode=!spectator] at @s run tag @e[" + selector + ",", line)
            self.assertIn("distance=..55,limit=1000]", line)
        self.assertIn("type=!minecraft:ghast", tagging[0])
        self.assertNotIn("minecraft:ghast", tagging[1])
        process = (DATA / "serverfixes/functions/dynamic_lights/process.mcfunction").read_text()
        self.assertIn("execute if entity @s[tag=ts.dl.near] run function dynamiclights:internal/main_exec",
                      process)
        self.assertIn("tag @s remove ts.dl.near", process)

    def test_vex_tick_functions_keep_stellarity_pixies_bounded(self):
        with mod_jar("dungeons-and-taverns-3") as jar:
            original_mobs = jar.read("data/nova_structures/functions/mobs.mcfunction").decode()
        with mod_jar("Stellarity-") as jar:
            pixie = "data/stellarity/functions/mobs/pixie/"
            original_check = jar.read(pixie + "check.mcfunction").decode()
            main = jar.read("data/stellarity/functions/mobs/main.mcfunction").decode()
        # The upstream bug: merging Tags replaces Stellarity's stellarity.pixie tag.
        self.assertIn('Tags:["vex"]', original_mobs)
        self.assertIn("run function stellarity:mobs/pixie/check", main)
        self.assertIn("if entity @e[type=vex,tag=stellarity.pixie]", original_check)
        self.assertIn("matches 40.. run function stellarity:mobs/pixie/spawn", original_check)
        self.assertIn("tp @s ~ -1000 ~", original_check)

        mobs = (DATA / "nova_structures/functions/mobs.mcfunction").read_text()
        code = [line for line in mobs.splitlines() if line and not line.startswith("#")]
        self.assertEqual(len(code), 2)
        self.assertNotIn("Tags:", code[0])
        self.assertTrue(code[0].startswith("execute as @e[type=vex,tag=!vex,tag=!stellarity.pixie] run data merge"))
        self.assertIn("Health:2.0f,LifeTicks:400", code[0])
        self.assertEqual(code[1], "tag @e[type=vex,tag=!vex,tag=!stellarity.pixie] add vex")

        check = (DATA / "stellarity/functions/mobs/pixie/check.mcfunction").read_text()
        counts = [line for line in check.splitlines() if "if entity @e[type=vex,tag=stellarity.pixie]" in line]
        self.assertEqual(len(counts), 1)
        self.assertIn("unless score #serverfixes.now stellarity.misc = #serverfixes.pixie_tick", counts[0])
        self.assertIn("matches 40.. run function serverfixes:stellarity/spawn_pixie", check)
        self.assertTrue(check.rstrip().endswith("tp @s ~ -1000 ~"))
        spawn = (DATA / "serverfixes/functions/stellarity/spawn_pixie.mcfunction").read_text().splitlines()
        self.assertEqual(spawn, ["function stellarity:mobs/pixie/spawn",
                                 "scoreboard players add #pixie_count stellarity.misc 1"])

    def test_bumblezone_is_warm_not_lethal(self):
        # Bumblezone biomes are vanilla temperature 1.85, which Cold Sweat reads as 115 °F,
        # above the 100 °F maximum habitable temperature.
        data = load("serverfixes/cold_sweat/world/biome_temp/bumblezone.json")
        self.assertEqual(data["biomes"], ["#the_bumblezone:the_bumblezone"])
        self.assertEqual(data["units"], "f")
        self.assertTrue(70 <= data["temperature"] < 100)
        self.assertEqual(data["required_mods"], ["the_bumblezone"])
        with mod_jar("the_bumblezone-") as jar:
            tag = json.loads(jar.read("data/the_bumblezone/tags/worldgen/biome/the_bumblezone.json"))
            biomes = {name[len("data/the_bumblezone/worldgen/biome/"):-len(".json")]
                      for name in jar.namelist()
                      if re.fullmatch(r"data/the_bumblezone/worldgen/biome/[a-z_]+\.json", name)}
        self.assertEqual(set(tag["values"]), {"the_bumblezone:" + biome for biome in biomes})
        with mod_jar("ColdSweat-") as jar:
            self.assertIn("data/cold_sweat/cold_sweat/world/dimension_temp/adastra/venus.json",
                          jar.namelist())

    def test_juices_cool_and_hot_drinks_warm_instantly(self):
        cooling = load("serverfixes/cold_sweat/item/food/cooling_drinks.json")
        warming = load("serverfixes/cold_sweat/item/food/warming_drinks.json")
        self.assertEqual(cooling["temperature"], -5)
        self.assertEqual(warming["temperature"], 5)
        for data in (cooling, warming):
            self.assertNotIn("duration", data)
        cool, warm = set(cooling["item"]["items"]), set(warming["item"]["items"])
        self.assertFalse(cool & warm)
        for item in ("farmersdelight:melon_juice", "kubejs:thirst_nourished_strong_endersdelight_chorus_juice",
                     "abnormals_delight:passion_aloe_nectar"):
            self.assertIn(item, cool)
        for item in ("farmersrespite:strong_green_tea", "farmersdelight:hot_cocoa", "farmersrespite:coffee",
                     "alexscaves:hot_chocolate_bottle", "mynethersdelight:hot_cream",
                     "kubejs:thirst_nourished_strong_farmersrespite_long_black_tea"):
            self.assertIn(item, warm)
        self.assertNotIn("farmersdelight:milk_bottle", cool | warm)

    def test_space_dimension_temperatures_follow_planet_data(self):
        # Without oxygen, a suited player feels the world 75% blended toward ~75 °F, so world
        # temperatures in [-25, 175] °F stay survivable in a suit but not without one.
        official, types = {}, {}
        for prefix in ("ad_astra-", "planets+-bv"):
            with mod_jar(prefix) as jar:
                for name in jar.namelist():
                    if re.fullmatch(r"data/[a-z_]+/planets/[a-z_]+\.json", name):
                        planet = json.loads(jar.read(name))
                        official[planet["dimension"]] = planet["temperature"]
                    match = re.fullmatch(r"data/([a-z_]+)/dimension/([a-z_]+)\.json", name)
                    if match:
                        types[f"{match[1]}:{match[2]}"] = json.loads(jar.read(name))["type"]
        ranges = {}
        for path in (DATA / "serverfixes/cold_sweat/world/dimension_temp").rglob("*.json"):
            data = json.loads(path.read_text())
            self.assertEqual(data["units"], "f")
            self.assertFalse(data.get("is_offset", False))
            self.assertEqual(data["required_mods"], [path.parent.name])
            low = data.get("min_temp", data.get("temperature"))
            high = data.get("max_temp", data.get("temperature"))
            for dimension_type in data["dimensions"]:
                self.assertTrue(dimension_type.startswith(path.parent.name + ":"))
                self.assertNotIn(dimension_type, ranges)
                ranges[dimension_type] = (low, high)
        # Cold Sweat's own Moon offset is already playable and stays as it is.
        kept = {"minecraft:overworld", "ad_astra:moon"}
        planets = {}
        for dimension, celsius in official.items():
            if dimension in kept:
                self.assertNotIn(types.get(dimension), ranges)
                continue
            with self.subTest(dimension=dimension):
                low, high = ranges[types[dimension]]
                self.assertTrue(-25 <= low <= high <= 175)
                self.assertTrue(low < 50 or high > 100)
                if dimension.endswith("_orbit"):
                    self.assertEqual((low, high), ranges["ad_astra:earth_orbit"])
                elif dimension != "ad_astra:mercury":  # airless day/night swing

                    planets[dimension] = (celsius, low, high)
        ordered = sorted(planets.values())
        for colder, warmer in zip(ordered, ordered[1:]):
            self.assertLessEqual(colder[2], warmer[2])

    def test_image_includes_fixes(self):
        dockerfile = (ROOT / "Dockerfile").read_text()
        self.assertIn("COPY server-config/new-world/datapacks/ /config/new-world/datapacks/", dockerfile)
        self.assertIn("COPY server-config/kubejs/ /config/kubejs/", dockerfile)


if __name__ == "__main__":
    unittest.main()
