import importlib.util
import os
from pathlib import Path
import subprocess
import unittest


ROOT = Path(__file__).resolve().parents[1]


class GameplayFixesTest(unittest.TestCase):
    def test_coremods_apply_to_installed_classes(self):
        spec = importlib.util.spec_from_file_location("season_build", ROOT / "tools/jade-season-compat/build.py")
        season = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(season)
        cp = season.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        result = subprocess.run(["java", "-cp", cp, str(ROOT / "tests/GameplayFixCoremodTest.java"), str(ROOT)],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
