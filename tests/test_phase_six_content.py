import json
from pathlib import Path
import struct
import unittest


ROOT = Path(__file__).resolve().parents[1]
NEW_MEALS = ("rack_roast", "rib_mushroom_pot", "lobster_mac_and_cheese", "ham_and_potato_hash",
             "mushroom_stuffed_baked_potato", "brisket_mac_and_cheese", "butter_chicken")


class PhaseSixContentTest(unittest.TestCase):
    def test_client_overlay_contains_models_and_textures_for_new_content(self):
        assets = ROOT / "client-config/kubejs/assets/kubejs"
        for item in ("unbottled_liquid_smoke", "liquid_smoke", "bbq_sauce", "chicken_alfredo", *NEW_MEALS):
            with self.subTest(item=item):
                model = json.loads((assets / "models/item" / f"{item}.json").read_text())
                namespace, path = model["textures"]["layer0"].split(":")
                texture = (assets.parent / namespace / "textures" / f"{path}.png").read_bytes()
                self.assertEqual(struct.unpack_from(">II", texture, 16), (16, 16))
        lang = json.loads((assets / "lang/en_us.json").read_text())
        for item in NEW_MEALS:
            self.assertIn(f"item.kubejs.{item}", lang)
        shrimp = (assets.parent / "alexsmobs/textures/item/shrimp_fried_rice.png").read_bytes()
        self.assertEqual(struct.unpack_from(">II", shrimp, 16), (16, 16))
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

    def test_new_meals_use_planned_stations_and_ingredients(self):
        foods = (ROOT / "server-config/kubejs/server_scripts/phase_six_foods.js").read_text()
        startup = (ROOT / "server-config/kubejs/startup_scripts/phase_six_foods.js").read_text()
        ribs = ("cookedbeefribs", "cookedporkribs", "cooked_llama_ribs", "cooked_goat_rack", "cookedsheeprack")
        for rib in ribs:
            self.assertIn(f"butchersdelightfoods:{rib}", foods.split("var hams", 1)[0])

        def call(name):
            line = next(part for part in foods.split("\n  pot")[1:] + foods.split("\n  skillet")[1:]
                        if part.startswith(f"Meal('kubejs:{name}'"))
            return line.split("\n\n", 1)[0]

        expected = {
            "rack_roast": ("pot", ["ribCuts", "minecraft:potato", "minecraft:carrot", "onion", "salt"], True),
            "rib_mushroom_pot": ("pot", ["ribCuts", "minecraft:brown_mushroom", "minecraft:red_mushroom",
                                         "minecraft:potato", "onion", "salt"], True),
            "lobster_mac_and_cheese": ("pot", ["alexsmobs:cooked_lobster_tail", "farmersdelight:raw_pasta",
                                               "ad_astra:cheese", "minecraft:milk_bucket", "salt"], True),
            "mushroom_stuffed_baked_potato": ("pot", ["minecraft:baked_potato", "minecraft:brown_mushroom",
                                                      "minecraft:red_mushroom", "ad_astra:cheese", "onion",
                                                      "salt"], False),
            "brisket_mac_and_cheese": ("pot", ["minecraft:cooked_beef", "farmersdelight:raw_pasta",
                                               "ad_astra:cheese", "minecraft:milk_bucket", "salt",
                                               "kubejs:bbq_sauce"], True),
            "butter_chicken": ("pot", ["minecraft:chicken", "delightful:animal_fat", "onion, onion",
                                       "minecraft:potato", "salt"], True),
            "ham_and_potato_hash": ("skillet", ["hams", "minecraft:potato", "minecraft:egg", "onion", "salt"],
                                    None),
            "shrimp_fried_rice": ("skillet", ["alexsmobs:shrimp_fried_rice", "oceanic_delight:shrimp",
                                              "farmersdelight:cooked_rice", "minecraft:egg", "onion",
                                              "minecraft:carrot"], None),
        }
        for name, (station, ingredients, bowl) in expected.items():
            with self.subTest(meal=name):
                recipe = call(name)
                self.assertTrue(foods.count(f"{station}Meal('kubejs:{name}'") == 1)
                for ingredient in ingredients:
                    self.assertIn(ingredient, recipe)
                if bowl is not None:
                    self.assertTrue(recipe.rstrip().endswith(f"{str(bowl).lower()})"))
        self.assertEqual(foods.split("var hams = ", 1)[1].split("\n", 1)[0],
                         "[{ item: 'butchersdelightfoods:cooked_ham' }, { item: 'farmersdelight:smoked_ham' }]")
        self.assertIn("type: 'skillet_compat:skillet_crafting'", foods)
        tiers = {"rack_roast": 3, "rib_mushroom_pot": 4, "lobster_mac_and_cheese": 3, "ham_and_potato_hash": 3,
                 "mushroom_stuffed_baked_potato": 2, "brisket_mac_and_cheese": 3, "butter_chicken": 4}
        for name, tier in tiers.items():
            self.assertRegex(startup, rf"\['{name}', '[^']+', {tier}, (true|false)\]")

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
