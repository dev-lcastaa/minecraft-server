import importlib.util
import json
import os
from pathlib import Path
import re
import unittest
from zipfile import ZipFile
import zlib


ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "server-config/new-world/datapacks/modpack-fixes"
DATA = PACK / "data"
TOTEM_SCRIPT = ROOT / "server-config/kubejs/startup_scripts/htn_extra_totems.js"



def read_png_rgba(data):
    """Decodes a non-interlaced 8-bit RGBA PNG into (width, height, rows of raw bytes)."""
    position, chunks = 8, b""
    while position < len(data):
        length = int.from_bytes(data[position:position + 4], "big")
        kind = data[position + 4:position + 8]
        body = data[position + 8:position + 8 + length]
        if kind == b"IHDR":
            width, height = int.from_bytes(body[:4], "big"), int.from_bytes(body[4:8], "big")
            assert body[8] == 8 and body[9] == 6 and body[12] == 0, "expected 8-bit RGBA"
        elif kind == b"IDAT":
            chunks += body
        position += 12 + length
    raw, stride, rows, previous = zlib.decompress(chunks), width * 4, [], bytes(width * 4)
    for y in range(height):
        kind, line = raw[y * (stride + 1)], bytearray(raw[y * (stride + 1) + 1:(y + 1) * (stride + 1)])
        for x in range(stride):
            left = line[x - 4] if x >= 4 else 0
            up, corner = previous[x], previous[x - 4] if x >= 4 else 0
            if kind == 1:
                line[x] = (line[x] + left) & 255
            elif kind == 2:
                line[x] = (line[x] + up) & 255
            elif kind == 3:
                line[x] = (line[x] + (left + up) // 2) & 255
            elif kind == 4:
                estimate = left + up - corner
                pa, pb, pc = abs(estimate - left), abs(estimate - up), abs(estimate - corner)
                line[x] = (line[x] + (left if pa <= pb and pa <= pc else up if pb <= pc else corner)) & 255
        rows.append(bytes(line))
        previous = line
    return width, height, rows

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

    def test_mutant_more_trader_map_disabled(self):
        tag = load("mutantmore/tags/worldgen/structure/on_suspicious_entrance_maps.json")
        self.assertEqual(tag, {"replace": True, "values": []})

    def test_blade_organ_slicing_reverted(self):
        # Sons of Sins slicing stays exclusive to its own slicers; the kept file unregisters the old modifier
        # on servers where the deleted JSON still lingers in the world datapack.
        registration = load("forge/loot_modifiers/global_loot_modifiers.json")
        self.assertEqual(registration, {"replace": False, "entries": []})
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

    def test_effect_descriptions_fit_emiffect_page(self):
        # EMIffect wraps descriptions at 110 px and grows its page 9 px per line, but EMI clips the
        # page to the window, so anything past 12 lines hangs out of the panel.
        spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        srg = next((Path(entry) for entry in (cp or "").split(os.pathsep) if entry.endswith("-srg.jar")), None)
        extra = srg and srg.with_name(srg.name.replace("-srg.jar", "-extra.jar"))
        if not extra or not extra.exists():
            self.skipTest("Minecraft client extra jar not found")
        with ZipFile(extra) as jar:
            providers = json.loads(jar.read("assets/minecraft/font/include/default.json"))["providers"]
            chars = next(p for p in providers if p["file"].endswith("font/ascii.png"))["chars"]
            width, height, rows = read_png_rgba(jar.read("assets/minecraft/textures/font/ascii.png"))
        cell = width // 16
        advance = {" ": 4}
        for row, line in enumerate(chars):
            for column, char in enumerate(line):
                if char == "\0" or char == " ":
                    continue
                columns = [x for x in range(cell) if any(rows[row * cell + y][(column * cell + x) * 4 + 3]
                                                         for y in range(cell))]
                advance[char] = (max(columns) + 1 if columns else 0) + 1

        def lines(text):
            count = 0
            for paragraph in re.sub("\u00a7.", "", text).split("\n"):
                current = 0
                count += 1
                for word in paragraph.split(" "):
                    size = sum(advance.get(char, 6) for char in word)
                    if current and current + 4 + size > 110:
                        count += 1
                        current = size
                    else:
                        current = current + 4 + size if current else size
            return count

        descriptions = {}
        for jar_path in sorted([*(ROOT / "mods").glob("*.jar"), *(ROOT / "client-config/mods").glob("*.jar")]):
            with ZipFile(jar_path) as jar:
                for name in jar.namelist():
                    if re.fullmatch(r"assets/[^/]+/lang/en_us\.json", name):
                        try:
                            entries = json.loads(jar.read(name).decode("utf-8-sig"))
                        except ValueError:
                            continue
                        descriptions.update({key: value for key, value in entries.items()
                                             if key.startswith("effect.") and key.endswith(".description")})
        for path in (ROOT / "client-config/kubejs/assets").glob("*/lang/en_us.json"):
            descriptions.update({key: value for key, value in json.loads(path.read_text()).items()
                                 if key.startswith("effect.") and key.endswith(".description")})
        self.assertIn("effect.the_bumblezone.wrath_of_the_hive.description", descriptions)
        too_long = {key: lines(text) for key, text in descriptions.items() if lines(text) > 12}
        self.assertEqual(too_long, {})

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
