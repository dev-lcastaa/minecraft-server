from pathlib import Path
import importlib.util
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/backpack-tabs"
spec = importlib.util.spec_from_file_location("tabs_build", SOURCE / "build.py")
BUILD = importlib.util.module_from_spec(spec)
spec.loader.exec_module(BUILD)


class BackpackTabsTest(unittest.TestCase):
    def test_jars_match_sources(self):
        server = ROOT / "mods" / BUILD.JAR_NAME
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / BUILD.JAR_NAME).read_bytes())
        with ZipFile(server) as jar:
            names = set(jar.namelist())
            for name, data in BUILD.resources().items():
                self.assertEqual(jar.read(name), data, name)
            for source in (SOURCE / "src").rglob("*.java"):
                self.assertIn(source.relative_to(SOURCE / "src").with_suffix(".class").as_posix(), names)


if __name__ == "__main__":
    unittest.main()
