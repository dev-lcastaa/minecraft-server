from pathlib import Path
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]


class WaterAndTotemScripts(unittest.TestCase):
    def test_scripts_behave(self):
        result = subprocess.run(["node", str(ROOT / "tests/water_totem_fixture.js")],
                                capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main()
