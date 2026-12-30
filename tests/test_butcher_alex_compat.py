import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SERVER = ROOT / "server-config/kubejs"
CLIENT = ROOT / "client-config/kubejs"
SCRIPTS = tuple(f"{side}_scripts/butcher_alex_compat.js" for side in ("startup", "server", "client"))

spec = importlib.util.spec_from_file_location("bac_build", ROOT / "tools/butcher-alex-compat/build.py")
build = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build)


class ButcherAlexCompatTest(unittest.TestCase):
    def test_scripts_are_mirrored(self):
        for name in SCRIPTS:
            self.assertEqual((SERVER / name).read_bytes(), (CLIENT / name).read_bytes(), name)

    def test_every_referenced_item_exists(self):
        known = {"minecraft:beef", "minecraft:bone", "minecraft:leather", "minecraft:mutton",
                 "minecraft:porkchop", "minecraft:snowball", "minecraft:saddle", "minecraft:potato", "minecraft:carrot",
                 "minecraft:sweet_berries", "minecraft:honey_bottle", "minecraft:stick", "minecraft:string",
                 "minecraft:egg", "minecraft:cooked_beef", "minecraft:cooked_porkchop", "minecraft:cooked_mutton",
                 "minecraft:cooked_rabbit", "minecraft:cooked_chicken"}
        for jar in (ROOT / "mods").glob("*.jar"):
            with ZipFile(jar) as archive:
                for name in archive.namelist():
                    parts = name.split("/")
                    if len(parts) == 5 and parts[0] == "assets" and parts[2:4] == ["models", "item"]:
                        known.add(f"{parts[1]}:{parts[4][:-5]}")
        known |= set(build.foods.item_ids()) | {f"kubejs:{n}" for n in build.roast.CRATES}
        known |= {build.item_id(a) for a in build.ANIMALS}
        for recipe in build.foods.recipes()[0].values():
            ingredients = recipe.get("ingredients", [recipe.get("ingredient")])
            ingredients = list(recipe["key"].values()) if "key" in recipe else ingredients
            self.assertLessEqual({i["item"] for i in ingredients}, known)
        for animal, data in build.ANIMALS.items():
            for drops in [data["floor"], *data["hooked"]]:
                self.assertLessEqual(set(drops), known, animal)
        self.assertLessEqual(set(build.KEEPS), known)
        for mob, (_, carcasses, _, _, stages) in build.roast.MOBS.items():
            self.assertLessEqual(set(carcasses), known, mob)
            for drops in stages:
                self.assertLessEqual(set(drops), known, mob)

    def test_every_block_has_loot_and_its_own_model(self):
        assets = CLIENT / "assets/kubejs"
        stages = {b: s for b, s in build.runtime_data()["stages"].items() if s.get("below") or "carcass" in b}
        shapes = set()
        for block in [*stages, *build.runtime_data()["carcasses"]]:
            name = block.split(":")[1]
            if block in stages:
                self.assertTrue((SERVER / f"data/kubejs/loot_tables/blocks/{name}.json").is_file(), name)
                self.assertTrue((assets / f"blockstates/{name}.json").is_file(), name)
            folder = "block" if block in stages else "item"
            model = json.loads((assets / f"models/{folder}/{name}.json").read_text())
            # Nothing is borrowed from another animal, and no two are alike.
            self.assertNotIn("parent", model, name)
            shapes.add(json.dumps([model["elements"], model["textures"]], sort_keys=True))
            if block in stages:
                animal, = (a for a in build.ANIMALS if a in name.split("_"))
                self.assertEqual(model["transform"]["scale"], build.shapes.SIZE[animal], name)
            for element in model["elements"]:
                for low, high in zip(element["from"], element["to"]):
                    self.assertTrue(-16 <= low < high <= 32, name)
            for value in model["textures"].values():
                namespace, path = value.split(":")
                if namespace == "kubejs":
                    self.assertTrue((assets / f"textures/{path}.png").is_file(), value)
        self.assertEqual(len(shapes), len(stages) + len(build.ANIMALS))

    def test_every_roast_has_loot_and_its_own_model(self):
        assets = CLIENT / "assets/kubejs"
        roast = build.roast
        blocks = roast.models()
        self.assertEqual(len({json.dumps(m, sort_keys=True) for m in blocks.values()}), len(blocks))
        for block, model in blocks.items():
            name = block.split(":")[1]
            self.assertTrue((SERVER / f"data/kubejs/loot_tables/blocks/{name}.json").is_file(), name)
            self.assertTrue((assets / f"blockstates/{name}.json").is_file(), name)
            written = json.loads((assets / f"models/block/{name}.json").read_text())
            for element in written["elements"]:
                for low, high in zip(element["from"], element["to"]):
                    self.assertTrue(-16 <= low < high <= 32, name)
            for value in written["textures"].values():
                namespace, path = value.split(":")
                if namespace == "kubejs":
                    self.assertTrue((assets / f"textures/{path}.png").is_file(), value)
        for name in roast.CRATES:
            self.assertTrue((SERVER / f"data/kubejs/loot_tables/blocks/{name}.json").is_file(), name)

    def test_no_animal_gives_another_animals_meat(self):
        borrowed = ("minecraft:beef", "minecraft:mutton", "minecraft:porkchop", "butchersdelightfoods:")
        for animal, data in build.ANIMALS.items():
            for drops in [data["floor"], *data["hooked"]]:
                for item in drops:
                    self.assertFalse(item.startswith(borrowed), f"{animal}: {item}")

    def test_new_foods_have_icons_and_reward_tiers(self):
        tiers = json.loads((SERVER / "config/craving_reward_tiers.json").read_text())
        for ident, tier in build.foods.reward_tiers().items():
            self.assertEqual(tiers[ident], tier)
            self.assertTrue((CLIENT / f"assets/kubejs/textures/item/{ident.split(':')[1]}.png").is_file(), ident)

    @unittest.skipUnless(shutil.which("node"), "Node is required to drive the server script")
    def test_butchering_and_death_drops(self):
        result = subprocess.run(["node", str(ROOT / "tests/butcher_alex_fixture.js"), str(SERVER / SCRIPTS[1])],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        totals = json.loads(result.stdout)
        self.assertEqual(totals["kubejs:dead_bison"]["alexsdelight:raw_bison"], 7)


if __name__ == "__main__":
    unittest.main()
