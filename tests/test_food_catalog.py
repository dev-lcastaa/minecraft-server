import importlib.util
import json
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/food-catalog"
SPEC = importlib.util.spec_from_file_location("food_catalog_build", SOURCE / "build.py")
BUILD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(BUILD)


class FoodCatalogTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.snapshot = json.loads((SOURCE / "registry_snapshot.json").read_text())
        cls.catalog = json.loads((SOURCE / "catalog.json").read_text())
        cls.items = {item["id"]: item for item in cls.catalog["items"]}

    def test_manifest_rebuild_matches_the_checked_in_catalog(self):
        self.assertEqual(BUILD.build(), self.catalog)

    def test_human_readable_catalog_lists_every_item(self):
        markdown = BUILD.MARKDOWN.read_text()
        self.assertEqual(markdown, BUILD.render_markdown(self.catalog))
        self.assertIn("## Tier 3", markdown)
        self.assertIn("## Tier 4", markdown)
        self.assertIn("## Drinks", markdown)
        for item_id in self.items:
            self.assertEqual(markdown.count(f"(`{item_id}`)"), 1, item_id)

    def test_live_registry_and_configured_drinks_are_fully_catalogued(self):
        snapshot_ids = {item["id"] for item in self.snapshot["items"]}
        self.assertEqual(snapshot_ids, set(self.items))
        thirst = BUILD._load_drinks()
        generated = {
            item["id"] for item in json.loads(
                (ROOT / "tools/cooking-compat/manifest.json").read_text()
            )["thirst_nourished_variants"]
        }
        # Chef specials are newer than the live registry snapshot.
        chef = (ROOT / "server-config/kubejs/startup_scripts/chef_specials.js").read_text()
        generated.update(item_id for item_id in thirst
                         if item_id.startswith("kubejs:") and f"['{item_id[7:]}'," in chef)
        self.assertTrue((set(thirst) - generated).issubset(self.items))
        for item_id, values in thirst.items():
            if item_id in generated:
                self.assertNotIn(item_id, self.items)
                continue
            item = self.items[item_id]
            self.assertEqual(item["tier"], "drink")
            self.assertEqual(item["thirst"], values)

    def test_every_food_has_a_provisional_class_and_recipe_records_are_valid(self):
        for item in self.catalog["items"]:
            self.assertIn(item["tier"], {"tier_1", "tier_2", "tier_3", "tier_4", "drink", "excluded"})
            self.assertTrue(item["edible"] or item["placeable"] or item["use_animation"] == "DRINK")
            for recipe in item["recipes"]:
                self.assertTrue(recipe["id"])
                self.assertTrue(recipe["source"])
                self.assertIn("recipe_type", recipe)
                self.assertIn("station", recipe)
                self.assertGreaterEqual(recipe["ingredient_count"], 0)

    def test_skillet_recipe_carries_its_nine_input_shape(self):
        pie = self.items["farmersdelight:shepherds_pie_block"]
        skillet = [recipe for recipe in pie["recipes"] if recipe["station"] == "skillet"]
        self.assertEqual(len(skillet), 1)
        self.assertEqual(skillet[0]["ingredient_count"], 9)
        self.assertEqual(skillet[0]["cook_time"], 400)
        self.assertEqual(skillet[0]["experience"], 1.75)

    def test_tier_rules_handle_complexity_and_named_dish_families(self):
        self.assertEqual(self.items["minecraft:enchanted_golden_apple"]["tier"], "tier_1")
        simple = {
            "id": "minecraft:cooked_beef", "nutrition": 8, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 1}],
        }
        substantial = {
            "id": "example:shrimp_rice", "nutrition": 8, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 4}],
        }
        feast = {
            "id": "example:stuffed_squid", "nutrition": 8, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 5}],
        }
        self.assertEqual(BUILD.assign_tier(simple, set())[0], "tier_1")
        self.assertEqual(BUILD.assign_tier(substantial, set())[0], "tier_3")
        self.assertEqual(BUILD.assign_tier(feast, set())[0], "tier_4")

    def test_pies_are_tier_three_and_cakes_tier_four_even_when_complex(self):
        pie = {
            "id": "example:stuffed_pie", "nutrition": 12, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 9}],
        }
        cake = {
            "id": "example:cheesecake_slice", "nutrition": 3, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 1}],
        }
        crust = {
            "id": "example:pie_crust", "nutrition": 2, "use_animation": "EAT",
            "recipes": [{"ingredient_count": 2}],
        }
        self.assertEqual(BUILD.assign_tier(pie, set())[0], "tier_3")
        self.assertEqual(BUILD.assign_tier(cake, set())[0], "tier_1")
        self.assertEqual(BUILD.assign_tier(crust, set())[0], "tier_1")

        for item in self.catalog["items"]:
            if item["tier_reason"] == "reviewed tier list":
                continue
            path = item["id"].split(":", 1)[1]
            if BUILD.CAKE_NAMES.search(path):
                self.assertEqual(item["tier"], "tier_1" if "cake_slice" in path else "tier_4", item["id"])
            if item["id"].startswith(("butchersdelightfoods:", "butchersdelight:")):
                self.assertEqual(item["tier"], "tier_1", item["id"])
            if "rock_candy" in path:
                self.assertEqual(item["tier"], "tier_2", item["id"])
            if BUILD.PIE_NAMES.search(path) and not BUILD.PIE_INGREDIENT_NAMES.search(path):
                self.assertEqual(item["tier"], "tier_3", item["id"])

    def test_tier_targets_apply_the_confirmed_food_and_xp_values(self):
        experience = {"tier_1": 0.25, "tier_2": 0.75, "tier_3": 1.25, "tier_4": 1.75}
        for item in self.catalog["items"]:
            tier = item["tier"]
            if tier == "drink":
                self.assertIsNone(item["target_nutrition"], item["id"])
                self.assertIsNone(item["target_saturation"], item["id"])
                self.assertIsNone(item["experience_per_cook"], item["id"])
                continue
            if tier == "excluded":
                self.assertIsNone(item["target_nutrition"], item["id"])
                self.assertIsNone(item["target_saturation"], item["id"])
                self.assertIsNone(item["experience_per_cook"], item["id"])
                continue
            self.assertEqual(item["experience_per_cook"], experience[tier], item["id"])
            if item["nutrition"] is None or item["saturation"] is None:
                self.assertIsNone(item["target_nutrition"], item["id"])
                self.assertIsNone(item["target_saturation"], item["id"])
                continue
            if tier == "tier_1":
                expected = (2, 1.5)
            elif tier == "tier_2":
                expected = (min(4, max(3, item["nutrition"])), 3.0)
            elif tier == "tier_3":
                expected = (8, 8.5)
            else:
                expected = (item["nutrition"], round(item["saturation"] + 4, 4))
            self.assertEqual((item["target_nutrition"], item["target_saturation"]),
                             expected, item["id"])
            self.assertTrue(all(
                recipe["experience"] == experience[tier]
                for recipe in item["recipes"] if recipe["station"] == "skillet"), item["id"])

    def test_reviewed_tiers_override_the_automatic_rules(self):
        reviewed = BUILD.reviewed_tiers()
        self.assertTrue(set(reviewed.values()) <= {"tier_1", "tier_2", "tier_3", "tier_4"})
        for item_id, tier in reviewed.items():
            if item_id in self.items:
                self.assertEqual(self.items[item_id]["tier"], tier, item_id)
        self.assertEqual(self.items["farmersdelight:apple_pie"]["tier"], "tier_2")
        self.assertEqual(self.items["minecraft:golden_apple"]["tier"], "tier_3")
        self.assertEqual(self.items["miners_delight:copper_carrot"]["tier"], "tier_2")
        self.assertEqual(self.items["farmersdelight:shepherds_pie_block"]["tier"], "tier_4")

    def test_saturation_values_are_what_eating_restores(self):
        carrot = self.items["minecraft:golden_carrot"]
        self.assertEqual((carrot["nutrition"], carrot["saturation"]), (6, 14.4))

    def test_simple_tiers_do_not_contain_five_input_foods(self):
        simple_exceptions = {
            "minecraft:golden_apple",
            "minecraft:enchanted_golden_apple",
            "miners_delight:copper_carrot",
        }
        for item in self.catalog["items"]:
            if item["tier_reason"] == "reviewed tier list":
                continue
            largest_recipe = max(
                (recipe["ingredient_count"] for recipe in item["recipes"]),
                default=0,
            )
            if item["tier"] == "tier_1" and largest_recipe >= 5:
                self.assertTrue(
                    item["id"].startswith(("butchersdelightfoods:", "butchersdelight:"))
                    or "cake_slice" in item["id"]
                    or item["id"] in simple_exceptions,
                    item["id"])
            if item["tier"] == "tier_2" and largest_recipe >= 5:
                self.assertIn("rock_candy", item["id"], item["id"])


if __name__ == "__main__":
    unittest.main()
