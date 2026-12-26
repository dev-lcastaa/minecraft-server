import importlib.util
import json
from pathlib import Path
import re
import tomllib
import unittest


ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = ("startup_scripts/chef_specials.js", "server_scripts/chef_specials.js")


class ChefSpecialsTest(unittest.TestCase):
    def test_every_dish_has_a_recipe_tier_model_and_mirrored_script(self):
        spec = importlib.util.spec_from_file_location("hydration_build", ROOT / "tools/hydration-compat/build.py")
        hydration = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(hydration)
        startup, server = ((ROOT / "server-config/kubejs" / name).read_text() for name in SCRIPTS)
        items = re.findall(r"""(?:\[|add\()'([a-z_]+)', (?:'[^']*'|"[^"]*")""", startup)
        # 21 foods, 19 drinks, the roll and its slice, and the two golden tonics.
        self.assertEqual(len(items), 44)
        kettle = json.loads((ROOT / "tools/cooking-compat/chef_drinks.json").read_text())["drinks"]
        manifest = json.loads((ROOT / "tools/cooking-compat/manifest.json").read_text())
        upgrades = {v["base_item"]: v for v in manifest["thirst_nourished_variants"] if not v["strong"]}
        for name in kettle:
            if name != "spiced_apple_cider":
                self.assertIn(f"kubejs:{name}", upgrades)
        self.assertEqual(upgrades["kubejs:honey_green_tea"]["ingredient"], "festive_delight:cinnamon_powder")
        self.assertEqual(upgrades["kubejs:carrot_apple_tonic"]["ingredient"], "minecraft:sugar")
        self.assertEqual(kettle["rice_horchata"], ["farmersdelight:rice", "minecraft:sugar",
                                                    "festive_delight:cinnamon_sticks", "minecraft:ice"])
        drinks = {row[0] for row in tomllib.loads(
            (ROOT / "server-config/config/thirst/item_settings.toml").read_text())["Drinks"]["drinks"]}
        assets = ROOT / "client-config/kubejs/assets/kubejs"
        for item in items:
            with self.subTest(item=item):
                item_id = f"kubejs:{item}"
                self.assertIn(item_id, hydration.PHASE_SIX_MEAL_TIERS)
                self.assertEqual(item_id in drinks, hydration.PHASE_SIX_MEAL_TIERS[item_id] == "drink")
                if item not in kettle and "golden" not in item:
                    self.assertRegex(server, rf"(craft|pot|skillet)\('{item}'|result\('{item}'[,)]")
                self.assertTrue(json.loads((assets / "models/item" / f"{item}.json").read_text()))
        for name in SCRIPTS:
            self.assertEqual((ROOT / "server-config/kubejs" / name).read_bytes(),
                             (ROOT / "client-config/kubejs" / name).read_bytes())
        self.assertIn("['minecraft:conduit_power', 120]", startup)


if __name__ == "__main__":
    unittest.main()
