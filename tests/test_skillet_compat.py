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
        self.assertTrue(all(entry["decision"] in ("move", "share", "keep") and entry["decision_reason"]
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

    def test_packaged_routes_distinguish_grid_shape_drinks_and_unpacking(self):
        entries = AUDIT.audit()["recipes"]
        decisions = {entry["id"]: entry["decision"] for entry in entries}
        self.assertEqual(decisions["minecraft:bread"], "move")  # Three slots in a row.
        self.assertEqual(decisions["minecraft:mushroom_stew"], "share")
        self.assertEqual(decisions["minecraft:honey_bottle"], "keep")
        self.assertEqual(decisions["minecraft:dried_kelp"], "keep")
        self.assertEqual(decisions["alexscaves:frosted_gingerbread_door"], "keep")
        with ZipFile(ROOT / "mods/skillet-compat-1.20.1-1.0.0.jar") as jar:
            catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())
            food_items = {item["id"]: item for item in catalog["items"]}
            expected_routes = {
                entry["id"]: {
                    item_id: food_items[item_id]["experience_per_cook"]
                    for item_id in entry["outputs"]
                    if item_id in food_items and food_items[item_id]["experience_per_cook"] is not None
                }
                for entry in entries if entry["decision"] != "keep"
            }
            expected_routes = {recipe_id: outputs for recipe_id, outputs in expected_routes.items() if outputs}
            self.assertEqual(json.loads(jar.read("skillet_meals.json")), expected_routes)
            for entry in entries:
                if entry["decision"] == "keep":
                    continue
                for item_id in entry["outputs"]:
                    if item_id not in food_items:
                        continue
                    self.assertIn(food_items[item_id]["tier"], {"tier_1", "tier_2", "tier_3", "tier_4"})
                    self.assertEqual(food_items[item_id]["experience_per_cook"],
                                     {"tier_1": 0.25, "tier_2": 0.75,
                                      "tier_3": 1.25, "tier_4": 1.75}[
                                          food_items[item_id]["tier"]])
            self.assertFalse(any("/recipes/" in name for name in jar.namelist()))
        drinks = {row["id"] for row in json.loads(
            (ROOT / "tools/food-catalog/registry_snapshot.json").read_text())["items"]
                  if row["use_animation"] == "DRINK"}
        configured = tomllib.loads(
            (ROOT / "server-config/config/thirst/item_settings.toml").read_text())
        drinks.update(entry[0] for entry in configured["Drinks"]["drinks"])
        for entry in entries:
            if entry["decision"] == "move":
                self.assertTrue(all(not AUDIT.fits_inventory(v["recipe"]) for v in entry["variants"]),
                                entry["id"])
                self.assertFalse(drinks.intersection(entry["outputs"]), entry["id"])
            elif entry["decision"] == "share":
                self.assertTrue(all(AUDIT.fits_inventory(v["recipe"]) for v in entry["variants"]),
                                entry["id"])
            elif drinks.intersection(entry["outputs"]):
                self.assertEqual(entry["decision"], "keep", entry["id"])


if __name__ == "__main__":
    unittest.main()
