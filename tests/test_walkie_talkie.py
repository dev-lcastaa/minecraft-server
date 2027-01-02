import importlib.util
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/walkie-talkie"
JAR = "walkie-talkie-1.20.1-1.0.0.jar"

ROUTING = """
import serverfixes.walkietalkie.Radio;
class Routing {
  static Radio.State at(int held, int carried, String dimension, double x) {
    return new Radio.State(held, carried, dimension, x, 64, 0);
  }
  static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) {
    var speaker = at(3, 1 << 3, "overworld", 0);
    check(Radio.overTheAir(speaker, at(0, 1 << 3, "overworld", 500)));
    check(Radio.overTheAir(speaker, at(0, 1 << 3, "nether", 0)));
    check(!Radio.overTheAir(speaker, at(0, 1 << 4, "overworld", 500)));
    check(!Radio.overTheAir(speaker, at(0, 0, "overworld", 500)));
    // Nearby players talk through ordinary voice chat.
    check(!Radio.overTheAir(speaker, at(0, 1 << 3, "overworld", 10)));
    // A radio that is carried but not in hand does not transmit.
    check(!Radio.overTheAir(at(0, 1 << 3, "overworld", 0), at(3, 1 << 3, "overworld", 500)));
    check(Radio.next(1, false) == 2 && Radio.next(12, false) == 1 && Radio.next(1, true) == 12);
  }
}
"""


class WalkieTalkieTest(unittest.TestCase):
    def test_jar_is_mirrored_and_complete(self):
        self.assertEqual((ROOT / "mods" / JAR).read_bytes(), (ROOT / "client-config/mods" / JAR).read_bytes())
        with ZipFile(ROOT / "mods" / JAR) as jar:
            names = jar.namelist()
            for name in ("serverfixes/walkietalkie/WalkiePlugin.class", "META-INF/mods.toml",
                         "assets/walkie_talkie/textures/item/walkie_talkie.png",
                         "assets/walkie_talkie/models/item/walkie_talkie.json"):
                self.assertIn(name, names)
            recipe = json.loads(jar.read("data/walkie_talkie/recipes/walkie_talkie.json"))
        self.assertEqual(recipe["pattern"], ["ICI", "RGR", "IRI"])
        self.assertEqual(recipe["key"]["C"], {"item": "minecraft:lightning_rod"})
        self.assertEqual(recipe["key"]["G"], {"item": "minecraft:gold_block"})

    def test_channel_routing(self):
        if not shutil.which("java"):
            self.skipTest("A JDK is required")
        with tempfile.TemporaryDirectory() as temporary:
            folder = Path(temporary)
            (folder / "Routing.java").write_text(ROUTING)
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", temporary,
                            str(SOURCE / "src/serverfixes/walkietalkie/Radio.java"), str(folder / "Routing.java")],
                           check=True, capture_output=True)
            result = subprocess.run(["java", "-cp", temporary, "Routing"], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)


if __name__ == "__main__":
    unittest.main()
