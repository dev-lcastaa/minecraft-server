from pathlib import Path
import glob
import importlib.util
import os
import subprocess
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/drawer-compat"
spec = importlib.util.spec_from_file_location("drawer_build", SOURCE / "build.py")
BUILD = importlib.util.module_from_spec(spec)
spec.loader.exec_module(BUILD)


class DrawerCompatTest(unittest.TestCase):
    def test_jars_match_sources(self):
        server = ROOT / "mods" / BUILD.JAR_NAME
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / BUILD.JAR_NAME).read_bytes())
        with ZipFile(server) as jar:
            self.assertEqual({name: jar.read(name) for name in jar.namelist()}, BUILD.contents())

    def test_screen_has_a_frame_for_every_slot(self):
        from PIL import Image
        image = Image.open(SOURCE / "assets/drawer_compat/textures/gui/drawer_gui.png").convert("RGB")
        self.assertEqual(image.size, (176, 166))
        for y in (26, 44):
            for x in range(44, 117, 18):
                with self.subTest(x=x, y=y):
                    self.assertLess(sum(image.getpixel((x - 1, y - 1))), 200)
                    self.assertGreater(sum(image.getpixel((x + 16, y + 16))), 700)

    def test_actual_cozy_home_bytecode_transform(self):
        classpath = os.environ.get("DRAWER_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set DRAWER_TEST_CLASSPATH to Nashorn and ASM JARs for bytecode execution")
        jar, = glob.glob(str(ROOT / "mods/cozy_home-*.jar"))
        result = subprocess.run(["java", "-cp", classpath, str(ROOT / "tests/DrawerCoremodTest.java"),
                                 str(SOURCE / "coremods/drawer_slots.js"), jar],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
