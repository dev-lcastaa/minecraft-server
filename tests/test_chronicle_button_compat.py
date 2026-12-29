import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/chronicle-button-compat"
JAR = ROOT / "client-config/mods/chronicle-button-compat-1.20.1-1.0.0.jar"
LIBRARIES = Path(os.environ.get(
    "MC_LIBRARIES", Path.home() / ".local/share/ModrinthApp/meta/libraries"))


class ChronicleButtonCompatTest(unittest.TestCase):
    def test_jar_matches_sources_and_is_client_only(self):
        with ZipFile(JAR) as jar:
            for name in jar.namelist():
                self.assertEqual(jar.read(name), (SOURCE / name).read_bytes(), name)
            self.assertIn("coremods/chronicle_button.js", jar.namelist())
        self.assertFalse((ROOT / "mods" / JAR.name).exists())

    def test_patch_applies_to_installed_graveyard(self):
        jars = [LIBRARIES / "org/openjdk/nashorn/nashorn-core/15.4/nashorn-core-15.4.jar"]
        jars += [LIBRARIES / f"org/ow2/asm/{name}/9.9.1/{name}-9.9.1.jar"
                 for name in ("asm", "asm-tree", "asm-analysis", "asm-util", "asm-commons")]
        if not all(path.is_file() for path in jars):
            self.skipTest("Nashorn/ASM libraries not found; set MC_LIBRARIES")
        graveyard = next((ROOT / "mods").glob("graveyard-*.jar"))
        script = (SOURCE / "coremods/chronicle_button.js").read_text()
        # Forge supplies ASMAPI at runtime; names are already SRG, so mapping is the identity here.
        script = script.replace("Java.type('net.minecraftforge.coremod.api.ASMAPI')",
                                "({mapMethod: function(name) { return name; }})")
        with tempfile.TemporaryDirectory() as folder:
            patched = Path(folder) / "patch.js"
            patched.write_text(script)
            result = subprocess.run(
                ["java", "-cp", os.pathsep.join(map(str, jars)), str(SOURCE / "Verify.java"),
                 str(patched), str(graveyard)], capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
