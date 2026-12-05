import importlib.util
import json
from pathlib import Path
import tomllib
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/skillet-compat"
SPEC = importlib.util.spec_from_file_location("skillet_audit", SOURCE / "audit.py")
AUDIT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(AUDIT)


class SkilletRecipeAuditTest(unittest.TestCase):
    def test_report_matches_installed_recipe_catalog(self):
        report = AUDIT.audit()
        stored = json.loads((SOURCE / "recipe-audit.json").read_text())
        self.assertEqual(stored, report)
        self.assertEqual(report["candidate_count"], len(report["recipes"]))
        self.assertGreater(report["candidate_count"], 0)
        self.assertEqual(report["unique_edible_outputs"],
                         len({item for entry in report["recipes"] for item in entry["outputs"]}))
        self.assertTrue(all(entry["decision"] in ("move", "keep") and entry["decision_reason"]
                            for entry in report["recipes"]))
        self.assertGreater(sum(entry["decision"] == "move" for entry in report["recipes"]), 0)

    def test_crafting_grid_fits_skillet_capacity(self):
        report = AUDIT.audit()
        oversized = [entry["id"] for entry in report["recipes"]
                     for variant in entry["variants"] if variant["ingredient_slots"] > 9]
        self.assertEqual(oversized, [])

    def test_bbq_feast_assets_are_packaged(self):
        with ZipFile(ROOT / "mods/skillet-compat-1.20.1-1.0.0.jar") as jar:
            blockstate = json.loads(jar.read("assets/skillet_compat/blockstates/bbq_ribs_feast.json"))
            model = json.loads(jar.read("assets/skillet_compat/models/block/bbq_ribs_feast.json"))
            item_model = json.loads(jar.read("assets/skillet_compat/models/item/bbq_ribs_feast.json"))
            serving_model = json.loads(jar.read("assets/skillet_compat/models/item/bbq_ribs_serving.json"))
            lang = json.loads(jar.read("assets/skillet_compat/lang/en_us.json"))
            texture = jar.read("assets/skillet_compat/textures/item/bbq_ribs_feast.png")
        self.assertEqual(len(blockstate["variants"]), 20)
        self.assertEqual(model["textures"]["feast"], "skillet_compat:item/bbq_ribs_feast")
        self.assertEqual(item_model["textures"]["layer0"], "skillet_compat:item/bbq_ribs_feast")
        self.assertEqual(serving_model["textures"]["layer0"], "skillet_compat:item/bbq_ribs_feast")
        self.assertEqual(lang["block.skillet_compat.bbq_ribs_feast"], "BBQ Ribs Feast")
        self.assertEqual(texture[:8], b"\x89PNG\r\n\x1a\n")
        self.assertEqual((int.from_bytes(texture[16:20], "big"), int.from_bytes(texture[20:24], "big")), (16, 16))

    def test_ultimate_cookbook_recipe_and_tabs_are_packaged(self):
        catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())["items"]
        with ZipFile(ROOT / "mods/skillet-compat-1.20.1-1.0.0.jar") as jar:
            recipe = json.loads(jar.read("data/skillet_compat/recipes/ultimate_cookbook.json"))
            tabs = {tab: {value["id"] for value in json.loads(
                        jar.read(f"data/skillet_compat/tags/items/cookbook/{tab}.json"))["values"]}
                    for tab in ("tier_1", "tier_2", "tier_3", "tier_4", "drinks", "monster_foods", "excluded")}
            self.assertIn("serverfixes/skillet/UltimateCookbookItem.class", jar.namelist())
        self.assertEqual(recipe["pattern"], ["LPP", "KSC", "LPP"])
        self.assertEqual(recipe["key"], {
            "L": {"item": "minecraft:leather"}, "P": {"item": "minecraft:paper"},
            "K": {"item": "farmersdelight:skillet"}, "S": {"tag": "forge:salt"},
            "C": {"item": "farmersdelight:cooking_pot"}})
        self.assertEqual(recipe["result"], {"item": "skillet_compat:ultimate_cookbook"})
        tab_of = {item_id: tab for tab, ids in tabs.items() for item_id in ids}
        self.assertEqual(sum(map(len, tabs.values())), len(tab_of), "an item is in more than one tab")
        for item in catalog:
            expected = {"drink": "drinks", "excluded": "excluded"}.get(item["tier"], item["tier"])
            if item["id"].startswith("dungeonsdelight:") and item["tier"].startswith("tier_"):
                expected = "monster_foods"
            self.assertEqual(tab_of[item["id"]], expected, item["id"])
        self.assertEqual(tab_of["kubejs:butter_chicken"], "tier_4")

    def test_recipe_reversals_and_food_ingredients_stay_in_crafting(self):
        decisions = {entry["id"]: entry["decision"] for entry in AUDIT.audit()["recipes"]}
        for recipe_id in (
            "farmersdelight:apple_pie_from_slices",
            "farmersdelight:cake_from_slices",
            "unusualend:chorus_petals_block_uncraft",
            "alexscaves:block_of_frosting",
        ):
            self.assertEqual(decisions[recipe_id], "keep")

    def test_conditional_recipe_branches_are_preserved(self):
        wrapped = {
            "type": "forge:conditional",
            "recipes": [
                {"conditions": [{"type": "forge:mod_loaded", "modid": "example"}],
                 "recipe": {"type": "minecraft:crafting_shapeless", "ingredients": [],
                            "result": {"item": "minecraft:apple"}}},
                {"conditions": [{"type": "forge:not", "value": {"type": "forge:mod_loaded", "modid": "example"}}],
                 "recipe": {"type": "minecraft:crafting_shapeless", "ingredients": [],
                            "result": {"item": "minecraft:bread"}}},
            ],
        }
        variants = AUDIT._conditional_recipe(wrapped)
        self.assertEqual(len(variants), 2)
        self.assertEqual([conditions for _, conditions in variants],
                         [entry["conditions"] for entry in wrapped["recipes"]])

    def test_prepared_food_is_skillet_only(self):
        entries = AUDIT.audit()["recipes"]
        decisions = {entry["id"]: entry["decision"] for entry in entries}
        for recipe_id in (
            "minecraft:bread",
            "minecraft:mushroom_stew",  # Fits the 2x2 inventory grid, still skillet-only.
            "minecraft:pumpkin_pie",
            "minecraft:suspicious_stew",
            "biomeswevegone:green_apple_pie",
            "festive_delight:festive_chiken_block_craft",
            "mynethersdelight:crafting/hot_wings_bucket",
        ):
            self.assertEqual(decisions[recipe_id], "move", recipe_id)
        self.assertEqual(decisions["minecraft:honey_bottle"], "keep")
        self.assertEqual(decisions["minecraft:dried_kelp"], "keep")
        self.assertEqual(decisions["alexscaves:frosted_gingerbread_door"], "keep")
        self.assertEqual(decisions["farmersdelight:wheat_dough_from_water"], "keep")
        self.assertNotIn("supplementaries:pancake", decisions)  # Disabled, so no recipe to route.
        for path in ("server-config/config/supplementaries-common.toml",
                     "client-config/config/supplementaries-common.toml"):
            self.assertIs(tomllib.loads((ROOT / path).read_text())["building"]["pancake"], False)
        hidden = json.loads((ROOT / "server-config/new-world/datapacks/modpack-fixes/data/c/tags/items/"
                             "hidden_from_recipe_viewers.json").read_text())
        self.assertIn("supplementaries:pancake", hidden["values"])
        source = (SOURCE / "src/serverfixes/skillet/SkilletCompat.java").read_text()
        self.assertNotIn("m_8004_(2, 2)", source)
        reviewed = json.loads((ROOT / "tools/food-catalog/reviewed_tiers.json").read_text())
        experience = {"tier_1": 0.25, "tier_2": 0.75, "tier_3": 1.25, "tier_4": 1.75}
        with ZipFile(ROOT / "mods/skillet-compat-1.20.1-1.0.0.jar") as jar:
            catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())
            food_items = {item["id"]: item for item in catalog["items"]}
            expected_routes = {}
            for entry in entries:
                if entry["decision"] == "keep":
                    continue
                outputs = {}
                for item_id in entry["outputs"]:
                    item = food_items.get(item_id)
                    if item and item["experience_per_cook"] is not None:
                        outputs[item_id] = item["experience_per_cook"]
                    elif not item and item_id in reviewed:
                        outputs[item_id] = experience[reviewed[item_id]]
                if outputs:
                    expected_routes[entry["id"]] = outputs
            routes = json.loads(jar.read("skillet_meals.json"))
            self.assertEqual(routes, expected_routes)
            # A moved recipe without a route would vanish from both the grid and the skillet.
            self.assertEqual({entry["id"] for entry in entries if entry["decision"] == "move"} - set(routes), set())
            self.assertEqual(routes["minecraft:pumpkin_pie"], {"minecraft:pumpkin_pie": 1.25})
            for entry in entries:
                if entry["decision"] == "keep":
                    continue
                for item_id in entry["outputs"]:
                    if item_id not in food_items:
                        continue
                    self.assertIn(food_items[item_id]["tier"], {"tier_1", "tier_2", "tier_3", "tier_4"})
                    self.assertEqual(food_items[item_id]["experience_per_cook"],
                                     experience[food_items[item_id]["tier"]])
            self.assertEqual([name for name in jar.namelist() if "/recipes/" in name],
                             ["data/skillet_compat/recipes/ultimate_cookbook.json"])
        drinks = {row["id"] for row in json.loads(
            (ROOT / "tools/food-catalog/registry_snapshot.json").read_text())["items"]
                  if row["use_animation"] == "DRINK"}
        configured = tomllib.loads(
            (ROOT / "server-config/config/thirst/item_settings.toml").read_text())
        drinks.update(entry[0] for entry in configured["Drinks"]["drinks"])
        for entry in entries:
            if entry["decision"] == "move":
                self.assertFalse(drinks.intersection(entry["outputs"]), entry["id"])
            elif drinks.intersection(entry["outputs"]):
                self.assertEqual(entry["decision"], "keep", entry["id"])


if __name__ == "__main__":
    unittest.main()
