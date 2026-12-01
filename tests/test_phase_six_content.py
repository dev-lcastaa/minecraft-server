import json
from pathlib import Path
import struct
import unittest


ROOT = Path(__file__).resolve().parents[1]


class PhaseSixContentTest(unittest.TestCase):
    def test_client_overlay_contains_models_and_textures_for_new_content(self):
        assets = ROOT / "client-config/kubejs/assets/kubejs"
        for item in ("unbottled_liquid_smoke", "liquid_smoke", "bbq_sauce", "chicken_alfredo"):
            with self.subTest(item=item):
                model = json.loads((assets / "models/item" / f"{item}.json").read_text())
                namespace, path = model["textures"]["layer0"].split(":")
                texture = (assets.parent / namespace / "textures" / f"{path}.png").read_bytes()
                self.assertEqual(struct.unpack_from(">II", texture, 16), (16, 16))
        for effect in ("thirst", "thirst_nourishment"):
            with self.subTest(effect=effect):
                texture = (assets / "textures/mob_effect" / f"{effect}.png").read_bytes()
                self.assertEqual(struct.unpack_from(">II", texture, 16), (18, 18))

    def test_bbq_and_alfredo_recipes_preserve_bottle_and_bucket_containers(self):
        bbq = (ROOT / "server-config/kubejs/server_scripts/bbq_ingredients.js").read_text()
        foods = (ROOT / "server-config/kubejs/server_scripts/phase_six_foods.js").read_text()
        startup = (ROOT / "server-config/kubejs/startup_scripts/phase_six_foods.js").read_text()
        ingredients = (ROOT / "server-config/kubejs/startup_scripts/bbq_ingredients.js").read_text()

        self.assertIn("result: { item: 'kubejs:bbq_sauce', count: 3 }", bbq)
        self.assertIn("container: { item: 'minecraft:glass_bottle' }", bbq)
        self.assertIn("kubejs:liquid_smoke", bbq)
        self.assertIn("minecraft:honey_bottle", bbq)
        self.assertIn("event.create('kubejs:liquid_smoke')", ingredients)
        self.assertIn(".containerItem('minecraft:glass_bottle')", ingredients)
        self.assertIn("container: { item: 'minecraft:bowl' }", foods)
        self.assertIn(".containerItem('minecraft:bowl')", startup)

        alfredo = foods.split("}).id('kubejs:chicken_alfredo')", 1)[0]
        for item in ("ad_astra:cheese", "farmersdelight:raw_pasta", "minecraft:milk_bucket",
                     "minecraft:chicken", "mekanism:salt"):
            self.assertIn(item, alfredo)

        feast = foods.split("}).id('kubejs:bbq_ribs_feast')", 1)[0].split(
            "event.custom({", 1)[1]
        self.assertEqual(feast.count("butchersdelightfoods:cookedporkribs"), 4)
        self.assertIn("kubejs:bbq_sauce", feast)
        self.assertIn("skillet_compat:bbq_ribs_feast", feast)

    def test_salt_reworks_use_mekanism_salt_and_keep_original_results(self):
        pack = ROOT / "server-config/new-world/datapacks/cooking-compat/data"
        nut_data = json.loads(
            (pack / "delightful/recipes/food/cooking/nut_butter_bottle_from_salt.json").read_text())
        rice_data = json.loads((pack / "mekanismdelight/recipes/salted_rice_ball.json").read_text())
        nut = nut_data["recipes"][0]["recipe"] if nut_data["type"] == "forge:conditional" else nut_data
        rice = rice_data["recipes"][0]["recipe"] if rice_data["type"] == "forge:conditional" else rice_data

        self.assertIn({"item": "mekanism:salt"}, nut["ingredients"])
        self.assertNotIn({"tag": "forge:salt"}, nut["ingredients"])
        self.assertEqual(nut["result"]["item"], "delightful:nut_butter_bottle")
        self.assertIn({"item": "mekanism:salt"}, rice["ingredients"])
        self.assertNotIn({"tag": "forge:dusts/salt"}, rice["ingredients"])
        self.assertEqual(rice["result"], {"count": 2, "item": "mekanismdelight:salted_rice_ball"})

        script = (ROOT / "server-config/kubejs/server_scripts/cooking_compat.js").read_text()
        serialized = script.split("const COOKING_COMPAT_RECIPES = ", 1)[1].split(
            "\nconst COOKING_COMPAT_REMOVALS", 1)[0]
        generated = json.loads(serialized)
        self.assertIn({"item": "mekanism:salt"},
                      generated["delightful:food/cooking/nut_butter_bottle_from_salt"]["ingredients"])
        self.assertIn({"item": "mekanism:salt"},
                      generated["mekanismdelight:salted_rice_ball"]["ingredients"])


if __name__ == "__main__":
    unittest.main()
