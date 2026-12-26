import json
import importlib.util
import os
from pathlib import Path
import shutil
import subprocess
import struct
import tomllib
import unittest
import uuid
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/hydration-compat"
JAR = "hydration-compat-1.20.1-1.0.0.jar"


class HydrationCompatTest(unittest.TestCase):
    def test_installed_vendor_recipe_coverage(self):
        spec = importlib.util.spec_from_file_location("hydration_audit", SOURCE / "audit.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        report = module.audit()
        config = tomllib.loads((ROOT / "server-config/config/thirst/item_settings.toml").read_text())
        self.assertEqual(report["configured_drink_ids"], len(config["Drinks"]["drinks"]))
        self.assertNotIn("minecraft:honey_bottle", {row[0] for row in config["Drinks"]["drinks"]})
        self.assertEqual(report["unsupported_output_shapes"], [])
        self.assertEqual(report["drink_ids_with_declared_recipes"], report["drink_ids_with_supported_output_shapes"])
        self.assertGreater(report["conditional_drink_ids"], 10)

    def test_reproducible_jars_and_client_scripts(self):
        self.assertEqual((ROOT / "mods" / JAR).read_bytes(), (ROOT / "client-config/mods" / JAR).read_bytes())
        with ZipFile(ROOT / "mods" / JAR) as jar:
            expected = {path.relative_to(SOURCE).as_posix(): path.read_bytes()
                        for folder in ("META-INF", "coremods", "assets")
                        for path in (SOURCE / folder).rglob("*") if path.is_file()}
            expected["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
            catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())
            expected_food = {
                item["id"]: {
                    "tier": item["tier"],
                    "nutrition": item["target_nutrition"],
                    "saturation": item["target_saturation"],
                    "experience": item["experience_per_cook"],
                }
                for item in catalog["items"]
                if item["experience_per_cook"] is not None or item["tier"] == "drink"
            }
            expected_food.update({
                "kubejs:chicken_alfredo": {
                    "tier": "tier_4", "nutrition": 10, "saturation": 14.0, "experience": 1.75,
                },
                "skillet_compat:bbq_ribs_serving": {
                    "tier": "tier_4", "nutrition": 10, "saturation": 14.0, "experience": 1.75,
                },
            })
            meal_targets = {
                "tier_2": (4, 3.0, 0.75), "tier_3": (8, 8.5, 1.25), "tier_4": (10, 14.0, 1.75),
            }
            for item_id, tier in {
                "kubejs:rack_roast": "tier_3", "kubejs:rib_mushroom_pot": "tier_4",
                "kubejs:lobster_mac_and_cheese": "tier_3", "kubejs:ham_and_potato_hash": "tier_3",
                "alexsmobs:shrimp_fried_rice": "tier_3", "kubejs:mushroom_stuffed_baked_potato": "tier_2",
                "kubejs:brisket_mac_and_cheese": "tier_3", "kubejs:butter_chicken": "tier_4",
            }.items():
                nutrition, saturation, experience = meal_targets[tier]
                expected_food[item_id] = {
                    "tier": tier, "nutrition": nutrition, "saturation": saturation, "experience": experience,
                }
            spec = importlib.util.spec_from_file_location("hydration_build", SOURCE / "build.py")
            build = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(build)
            chef_targets = {"tier_1": (2, 1.5, 0.25), **meal_targets}
            for item_id, tier in build.PHASE_SIX_MEAL_TIERS.items():
                if tier != "drink":
                    nutrition, saturation, experience = chef_targets[tier]
                    expected_food[item_id] = {
                        "tier": tier, "nutrition": nutrition, "saturation": saturation, "experience": experience,
                    }
            for item_id, _, _ in tomllib.loads(
                    (ROOT / "server-config/config/thirst/item_settings.toml").read_text()
            )["Drinks"]["drinks"]:
                expected_food.setdefault(item_id, {
                    "tier": "drink", "nutrition": None, "saturation": None, "experience": None,
                })
            xp = {"tier_1": 0.25, "tier_2": 0.75, "tier_3": 1.25, "tier_4": 1.75}
            for item_id, tier in json.loads(
                    (ROOT / "tools/food-catalog/reviewed_tiers.json").read_text()).items():
                expected_food.setdefault(item_id, {
                    "tier": tier, "nutrition": None, "saturation": None, "experience": xp[tier],
                })
            expected["food_rebalance.json"] = json.dumps(expected_food, sort_keys=True).encode()
            ingredients = json.loads((ROOT / "tools/food-catalog/stackable_ingredients.json").read_text())
            expected["stackable_ingredients.json"] = json.dumps(ingredients, indent=2).encode() + b"\n"
            self.assertEqual(ingredients, sorted(set(ingredients)))
            for item_id in ("minecraft:beef", "farmersdelight:wheat_dough", "farmersdelight:tomato", "minecraft:apple"):
                self.assertIn(item_id, ingredients)
            for item_id in ("minecraft:cooked_beef", "farmersdelight:tomato_sauce", "kubejs:chicken_alfredo"):
                self.assertNotIn(item_id, ingredients)
            packaged_food = json.loads(jar.read("food_rebalance.json"))
            drink_ids = {item["id"] for item in catalog["items"] if item["tier"] == "drink"}
            configured_drinks = {
                item_id for item_id, _, _ in tomllib.loads(
                    (ROOT / "server-config/config/thirst/item_settings.toml").read_text()
                )["Drinks"]["drinks"]
            }
            excluded_ids = {item["id"] for item in catalog["items"] if item["tier"] == "excluded"}
            self.assertTrue(drink_ids)
            self.assertTrue(drink_ids.union(configured_drinks).issubset(packaged_food))
            self.assertTrue(all(packaged_food[item_id]["tier"] == "drink"
                                and packaged_food[item_id]["nutrition"] is None
                                and packaged_food[item_id]["saturation"] is None
                                and packaged_food[item_id]["experience"] is None
                                for item_id in drink_ids.union(configured_drinks)))
            self.assertFalse(excluded_ids.intersection(packaged_food))
            datapack = ROOT / "server-config/new-world/datapacks/water-compat"
            expected.update({path.relative_to(datapack).as_posix(): path.read_bytes()
                             for path in (datapack / "data").rglob("*") if path.is_file()})
            self.assertEqual({n for n in jar.namelist() if not n.endswith(".class")}, set(expected))
            self.assertIn("serverfixes/hydration/KettleBoil.class", jar.namelist())
            self.assertIn("coremods/thirst_hud.js", json.loads(jar.read("META-INF/coremods.json")).values())
            for name in ("thirst_icons.png", "thirst_nourishment_icons.png"):
                texture = jar.read(f"assets/hydration_compat/textures/gui/{name}")
                self.assertEqual(struct.unpack_from(">II", texture, 16), (25, 9))
            for path, contents in expected.items():
                self.assertEqual(jar.read(path), contents)
            self.assertEqual(json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"], 15)
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            self.assertEqual(metadata["modLoader"], "lowcodefml")
            respite = next(d for d in metadata["dependencies"]["hydration_compat"] if d["modId"] == "farmersrespite")
            self.assertEqual(respite["versionRange"], "[1.20.1-2.1,1.20.1-2.2)")
        for name in ("startup_scripts/hydration_hooks.js", "server_scripts/hydration_recipes.js",
                     "startup_scripts/bbq_ingredients.js", "server_scripts/bbq_ingredients.js",
                     "startup_scripts/phase_six_foods.js", "server_scripts/phase_six_foods.js",
                     "startup_scripts/chef_specials.js", "server_scripts/chef_specials.js"):
            self.assertEqual((ROOT / "server-config/kubejs" / name).read_bytes(),
                             (ROOT / "client-config/kubejs" / name).read_bytes())
        self.assertEqual((ROOT / "server-config/kubejs/startup_scripts/cooking_rewards.js").read_bytes(),
                         (ROOT / "client-config/kubejs/startup_scripts/cooking_rewards.js").read_bytes())
        rewards = (ROOT / "server-config/kubejs/startup_scripts/cooking_rewards.js").read_text()
        self.assertIn("kubejs:thirst", rewards)
        self.assertIn("kubejs:thirst_nourishment", rewards)
        self.assertNotIn("liquid_nourishment", rewards)
        for name in ("thirst.png", "thirst_nourishment.png"):
            icon = ROOT / "client-config/kubejs/assets/kubejs/textures/mob_effect" / name
            data = icon.read_bytes()
            self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
            self.assertEqual((int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")), (18, 18))
        for name in ("unbottled_liquid_smoke.png", "liquid_smoke.png", "bbq_sauce.png", "chicken_alfredo.png"):
            texture = ROOT / "client-config/kubejs/assets/kubejs/textures/item" / name
            data = texture.read_bytes()
            self.assertEqual(data[:8], b"\x89PNG\r\n\x1a\n")
            self.assertEqual((int.from_bytes(data[16:20], "big"), int.from_bytes(data[20:24], "big")), (16, 16))

    def test_purification_conserves_containers_and_fluid(self):
        recipes = ROOT / "server-config/new-world/datapacks/water-compat/data/water_compat/recipes"
        pot = json.loads((recipes / "pot_water.json").read_text())
        kettle = json.loads((recipes / "kettle_water.json").read_text())
        self.assertEqual(pot["container"], {"item": "minecraft:glass_bottle"})
        self.assertIn("Purity:3", pot["result"]["nbt"])
        self.assertTrue(all(i["type"] == "forge:nbt" for i in pot["ingredients"][0]))
        self.assertTrue(all("Potion:'minecraft:water'" in i["nbt"] for i in pot["ingredients"][0]))
        self.assertEqual(kettle["base"], kettle["result"])
        self.assertEqual(kettle["brewingtime"], 200)
        self.assertNotIn("cookingtime", kettle)
        pouring = json.loads((recipes / "kettle_pouring_water.json").read_text())
        self.assertEqual((pouring["fluid"], pouring["amount"], pouring["container"]),
                         ("minecraft:water", 250, {"item": "minecraft:glass_bottle"}))
        # Thirst's kettle mixin copies the tank's purity onto the poured bottle; the recipe must not fix one.
        self.assertEqual(pouring["output"]["item"], "minecraft:potion")
        self.assertNotIn("Purity", pouring["output"]["nbt"])

    def test_sugar_water_purifies_to_purified(self):
        recipes = ROOT / "server-config/new-world/datapacks/water-compat/data/thirst/recipes"
        for kind, steps in (("campfire_cooking", {0: 1, 1: 2, 2: 3}), ("smelting", {0: 2, 1: 3, 2: 3})):
            found = {}
            for path in recipes.glob(f"sugar_water_bottle_from_{kind}_*.json"):
                recipe = json.loads(path.read_text())
                self.assertEqual(recipe["type"], "minecraft:" + kind)
                self.assertEqual(recipe["result"]["item"], "the_bumblezone:sugar_water_bottle")
                found[int(recipe["ingredient"][0]["nbt"].strip("{}").split(":")[1])] = recipe["result"]["nbt"]["Purity"]
            self.assertEqual(found, steps)

    def test_kettle_boils_plain_water(self):
        spec = importlib.util.spec_from_file_location("hydration_build", SOURCE / "build.py")
        build = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(build)
        classpath = build.classpath()
        if classpath is None:
            self.skipTest("Forge 1.20.1 SRG libraries needed; set MC_LIBRARIES")
        recipe = json.loads((ROOT / "server-config/new-world/datapacks/water-compat/data/water_compat/recipes"
                             / "kettle_water.json").read_text())
        with ZipFile(ROOT / "mods/farmersrespite-1.20.1-2.1.2.jar") as jar:
            native_pour = json.loads(jar.read("data/farmersrespite/recipes/pouring/melon_juice.json"))
        alternate_pour = json.loads((ROOT / "server-config/new-world/datapacks/cooking-compat/data"
                                     / "cooking_compat/recipes/pouring/farmersdelight_melon_juice.json").read_text())
        self.assertEqual(native_pour["output"]["item"], alternate_pour["output"]["item"])
        work = SOURCE / (".test-" + uuid.uuid4().hex)
        work.mkdir()
        try:
            # Compiling against the real SRG Minecraft/Forge, Farmer's Respite and Farmer's Delight jars checks the API.
            build.compile_to(work)
            test = work / "KettleBoilTest.java"
            test.write_text(f"""
import serverfixes.hydration.DrinkTags;
import serverfixes.hydration.KettleBoil;
import serverfixes.hydration.KettlePouring;
import umpaz.farmersrespite.common.crafting.KettlePouringRecipe;
import net.minecraft.resources.ResourceLocation;
import java.util.stream.Stream;
class KettleBoilTest {{ public static void main(String[] a) {{
  if (KettleBoil.BOIL_TICKS != {recipe["brewingtime"]}) throw new AssertionError("boil time must match the shown recipe");
  if (!KettleBoil.shouldBoil(true, 1000, -1, true, true)) throw new AssertionError("untagged water boils");
  if (!KettleBoil.shouldBoil(true, 250, 0, true, true)) throw new AssertionError("dirty water boils");
  if (KettleBoil.shouldBoil(true, 1000, 3, true, true)) throw new AssertionError("pure water is left alone");
  if (KettleBoil.shouldBoil(true, 1000, 0, false, true)) throw new AssertionError("unheated kettle must not boil");
  if (KettleBoil.shouldBoil(true, 1000, 0, true, false)) throw new AssertionError("real brews keep Farmer's Respite logic");
  if (KettleBoil.shouldBoil(false, 1000, 0, true, true)) throw new AssertionError("only water boils");
  if (KettleBoil.shouldBoil(true, 0, 0, true, true)) throw new AssertionError("empty tank does nothing");
  if (serverfixes.hydration.SugarWater.worldPurity(3) != 2) throw new AssertionError("Bumblezone sugar water caps at Acceptable");
  if (serverfixes.hydration.SugarWater.worldPurity(1) != 1) throw new AssertionError("dirtier sugar water stays dirty");
  if (serverfixes.hydration.SugarWater.worldPurity(-1) != 0) throw new AssertionError("purity never goes negative");
  var nativePour = new KettlePouringRecipe(new ResourceLocation("farmersrespite", "pouring/melon_juice"),
      null, null, null, {native_pour["amount"]});
  var alternate = new KettlePouringRecipe(new ResourceLocation("cooking_compat", "pouring/melon_juice"),
      null, null, null, {alternate_pour["amount"]});
  for (var order : java.util.List.of(java.util.List.of(alternate, nativePour), java.util.List.of(nativePour, alternate))) {{
    var selected = KettlePouring.preferBottleServing(order.stream(), true).findFirst().orElseThrow();
    if (selected != nativePour || selected.getAmount() != 250)
      throw new AssertionError("Purchased melon juice must insert as 250 mB regardless of recipe order");
  }}
  if (KettlePouring.preferBottleServing(Stream.of(alternate), false).findFirst().orElseThrow() != alternate)
    throw new AssertionError("An existing alternate-fluid tank keeps its 1000 mB pouring recipe");
  if (KettlePouring.preferBottleServing(Stream.of(alternate), true).findFirst().orElseThrow() != alternate)
    throw new AssertionError("Drinks without a smaller alternate retain their original serving");
  if (KettlePouring.preferBottleServing(Stream.empty(), true).findFirst().isPresent())
    throw new AssertionError("No matching fluid recipe stays unmatched");
  if (serverfixes.hydration.KettleBrewing.validBase(0)) throw new AssertionError("0 mB bases would divide by zero");
  if (!serverfixes.hydration.KettleBrewing.validBase(1000)) throw new AssertionError("Normal bases still brew");
  var emptied = new net.minecraft.nbt.CompoundTag();
  if (DrinkTags.cleanTag(emptied, false) != null) throw new AssertionError("Kettle melon juice must not keep an empty tag");
  var brewed = new net.minecraft.nbt.CompoundTag();
  brewed.m_128405_("Purity", 3);
  if (DrinkTags.cleanTag(brewed, false) != null) throw new AssertionError("Purity on non-water drinks only blocks stacking");
  var named = new net.minecraft.nbt.CompoundTag();
  named.m_128405_("Purity", 3);
  named.m_128359_("Note", "kept");
  if (DrinkTags.cleanTag(named, false) != named || named.m_128441_("Purity") || !named.m_128441_("Note"))
    throw new AssertionError("Other drink data is kept");
  var water = new net.minecraft.nbt.CompoundTag();
  water.m_128405_("Purity", 3);
  if (DrinkTags.cleanTag(water, true) != water || water.m_128451_("Purity") != 3)
    throw new AssertionError("Water containers keep their purity");
}} }}""")
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-nowarn", "-proc:none",
                            "-cp", os.pathsep.join([str(work), classpath]), "-d", str(work), str(test)],
                           check=True, cwd=ROOT, capture_output=True)
            result = subprocess.run(["java", "-cp", os.pathsep.join([str(work), classpath]), "KettleBoilTest"],
                                    cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        finally:
            shutil.rmtree(work)

    def test_client_guidance_syntax(self):
        node = shutil.which("node")
        self.assertTrue(node)
        subprocess.run([node, "--check", str(ROOT / "client-config/kubejs/client_scripts/hydration_tooltips.js")],
                       cwd=ROOT, check=True, capture_output=True)

    def test_actual_installed_bytecode(self):
        classpath = os.environ.get("HYDRATION_TEST_CLASSPATH")
        if not classpath:
            libraries = Path(os.environ.get("MC_LIBRARIES", Path.home() / ".local/share/ModrinthApp/meta/libraries"))
            jars = sorted((libraries / "org/openjdk/nashorn").rglob("*.jar")) + sorted((libraries / "org/ow2/asm").rglob("*.jar"))
            if not jars:
                self.skipTest("Set HYDRATION_TEST_CLASSPATH to local Nashorn/ASM jars")
            classpath = os.pathsep.join(map(str, jars))
        java = shutil.which("java") or "/usr/lib/jvm/java-25-openjdk-amd64/bin/java"
        result = subprocess.run([java, "-cp", classpath, str(SOURCE / "Verify.java"), str(ROOT)],
                                cwd=ROOT, text=True, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("hydration_pot: installed bytecode verified", result.stdout)
        self.assertIn("hydration_kettle: installed bytecode verified", result.stdout)
        self.assertIn("hydration_monster_pot: installed bytecode verified", result.stdout)
        self.assertIn("hydration_create: installed bytecode verified", result.stdout)
        for key in ("kettle_pour_use", "kettle_pour_recipe", "kettle_boil", "skillet_block", "skillet_item", "purity_tags",
                    "kettle_brew_guard"):
            self.assertIn(f"hydration_{key}: installed bytecode verified", result.stdout)
        for key in ("food", "cake_bite", "pot_hand", "pot_slot", "skillet_owner", "skillet_output",
                    "skillet_hand", "kettle_brew", "kettle_hand", "kettle_pour_credit", "kettle_slot", "feast_place", "feast_drops",
                    "thirst_exhaustion", "thirst_tick", "smoker_bottle", "smoker_pickup", "smoker_automation", "smoker_break",
                    "pot_points", "kettle_points", "monster_hand", "monster_slot", "monster_points",
                    "pot_credit", "monster_credit", "pot_save_credit", "monster_save_credit"):
            self.assertIn(f"cooking_{key}: installed bytecode verified", result.stdout)
        self.assertIn("hydration_thirst_hud: installed bytecode verified", result.stdout)
        for key in ("container", "fill", "haste"):
            self.assertIn(f"sugar_water_{key}: installed bytecode verified", result.stdout)
        for key in ("handler", "changed", "has_input", "brew", "drops", "load", "matches", "json", "insert",
                    "extract", "menu", "quick_move", "clear", "result_index", "grid_width", "menu_size", "screen",
                    "recipe_book", "jei_transfer", "jei_background", "jei_layout", "jei_draw", "jei_tooltip"):
            self.assertIn(f"kettle_slots_{key}: installed bytecode verified", result.stdout)
    def test_recipe_and_brewing_runtime_fixture(self):
        node = shutil.which("node")
        self.assertTrue(node, "Node is required for the script execution fixture")
        result = subprocess.run([node, str(SOURCE / "fixture.js"), str(ROOT)],
                                cwd=ROOT, text=True, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_actual_rhino_hooks(self):
        classpath = os.environ.get("HYDRATION_RHINO_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set HYDRATION_RHINO_TEST_CLASSPATH to Gson and Commons Lang JARs")
        java = shutil.which("java")
        self.assertTrue(java, "Java is required for Rhino hydration verification")
        result = subprocess.run(
            [java, "-cp", str(ROOT / "mods/rhino-forge-2001.2.3-build.10.jar") + os.pathsep + classpath,
             str(ROOT / "tests/HydrationHooksRhinoTest.java"),
             str(ROOT / "server-config/kubejs/startup_scripts/hydration_hooks.js")],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("Rhino hydration hooks passed", result.stdout)


if __name__ == "__main__":
    unittest.main()
