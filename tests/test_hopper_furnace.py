from pathlib import Path
import glob
import importlib.util
import os
import subprocess
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/hopper-furnace"
spec = importlib.util.spec_from_file_location("hopper_build", SOURCE / "build.py")
BUILD = importlib.util.module_from_spec(spec)
spec.loader.exec_module(BUILD)


class HopperFurnaceTest(unittest.TestCase):
    def test_jars_match_sources(self):
        server = ROOT / "mods" / BUILD.JAR_NAME
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / BUILD.JAR_NAME).read_bytes())
        with ZipFile(server) as jar:
            names = set(jar.namelist())
            classes = {name for name in names if name.endswith(".class")}
            self.assertEqual(names - classes, set(BUILD.resources()))
            for name, data in BUILD.resources().items():
                self.assertEqual(jar.read(name), data, name)
            self.assertIn("serverfixes/hopperfurnace/Hooks.class", classes)

    def test_panels_have_a_frame_for_every_slot(self):
        from PIL import Image
        layouts = {"furnace_plain": [(30, 12), (30, 48), (30, 86), (5, 108)],
                   "furnace_hopper": [(3, 13), (21, 13), (39, 13), (57, 13), (30, 46), (30, 84), (4, 108)]}
        for name, slots in layouts.items():
            image = Image.open(SOURCE / f"assets/hopper_furnace/textures/gui/{name}.png").convert("RGB")
            self.assertEqual(image.size, (78, 130))
            for x, y in slots:
                with self.subTest(panel=name, x=x, y=y):
                    self.assertLess(sum(image.getpixel((x - 1, y - 1))), 200)
                    self.assertGreater(sum(image.getpixel((x + 16, y + 16))), 700)

    def test_actual_better_inventory_bytecode_transform(self):
        classpath = os.environ.get("DRAWER_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set DRAWER_TEST_CLASSPATH to Nashorn and ASM JARs for bytecode execution")
        jar, = glob.glob(str(ROOT / "mods/betterinventory-*.jar"))
        result = subprocess.run(["java", "-cp", classpath, str(ROOT / "tests/HopperFurnaceCoremodTest.java"),
                                 str(SOURCE / "coremods/hopper_queue.js"), jar],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
