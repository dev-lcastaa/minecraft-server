import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
PACK = ROOT / "server-config/new-world/datapacks/loot-compat"


class LootCompatTest(unittest.TestCase):
    def test_pack_format(self):
        metadata = json.loads((PACK / "pack.mcmeta").read_text())
        self.assertEqual(metadata["pack"]["pack_format"], 15)

    def test_only_schema_changes(self):
        paths = sorted((PACK / "data").rglob("*.json"))
        self.assertEqual(len(paths), 2)
        with ZipFile(ROOT / "mods/forge-dungeonsdelight-1.20.1-1.3.1.jar") as mod:
            registration = json.loads(
                mod.read("data/forge/loot_modifiers/global_loot_modifiers.json")
            )["entries"]
            for path in paths:
                with self.subTest(path=path):
                    relative = path.relative_to(PACK).as_posix()
                    original = json.loads(mod.read(relative))
                    original["lootTable"] = original.pop("table")
                    override = json.loads(path.read_text())
                    self.assertEqual(override, original)
                    modifier_id = "dungeonsdelight:" + path.relative_to(
                        PACK / "data/dungeonsdelight/loot_modifiers"
                    ).with_suffix("").as_posix()
                    self.assertIn(modifier_id, registration)

    def test_image_includes_pack_for_config_sync(self):
        dockerfile = (ROOT / "Dockerfile").read_text()
        self.assertIn(
            "COPY server-config/new-world/datapacks/ /config/new-world/datapacks/",
            dockerfile,
        )
        self.assertIn("level-name=new-world", (ROOT / "server.properties").read_text())

    def test_butchering_tags_extend_every_dungeons_cleaver_without_overriding_loot(self):
        pack = ROOT / "server-config/new-world/datapacks/butchers-delight-compat"
        self.assertEqual(json.loads((pack / "pack.mcmeta").read_text())["pack"]["pack_format"], 15)
        self.assertEqual(len(list((pack / "data").rglob("*.json"))), 3)
        for namespace in ("forge", "farmersdelight"):
            tag = json.loads((pack / f"data/{namespace}/tags/items/tools/knives.json").read_text())
            self.assertFalse(tag["replace"], "Preserve every other mod's knives")
            self.assertEqual(tag["values"], ["#dungeonsdelight:cleavers"])
        with ZipFile(ROOT / "mods/forge-dungeonsdelight-1.20.1-1.3.1.jar") as jar:
            cleavers = json.loads(jar.read("data/dungeonsdelight/tags/items/cleavers.json"))["values"]
            models = {Path(n).stem for n in jar.namelist()
                      if n.startswith("assets/dungeonsdelight/models/item/") and n.endswith("_cleaver.json")}
            self.assertEqual(len(models), 10)
            values = {v if isinstance(v, str) else v["id"] for v in cleavers}
            extension = json.loads((pack / "data/dungeonsdelight/tags/items/cleavers.json").read_text())
            self.assertFalse(extension["replace"])
            self.assertTrue(all(not entry["required"] for entry in extension["values"]))
            values.update(entry["id"] for entry in extension["values"])
            self.assertEqual({f"dungeonsdelight:{model}" for model in models}, values)


if __name__ == "__main__":
    unittest.main()
