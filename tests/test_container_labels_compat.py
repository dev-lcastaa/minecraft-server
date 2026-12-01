import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/container-label-compat"
SPEC = importlib.util.spec_from_file_location("container_labels_build", SOURCE / "build.py")
BUILD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(BUILD)
JAR = ROOT / "client-config/mods" / BUILD.JAR_NAME


class ContainerLabelsCompatTest(unittest.TestCase):
    def test_patch_preserves_status_controls_and_nonrendering_logic(self):
        cp = BUILD.classpath()
        with tempfile.TemporaryDirectory(prefix="container-label-test-") as temporary:
            result = subprocess.run(
                ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                 "-cp", cp, "-d", temporary, str(SOURCE / "FindTargets.java"),
                 str(ROOT / "tests/ContainerLabelsCoremodTest.java")],
                capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            result = subprocess.run(
                ["java", "-cp", temporary + os.pathsep + cp, "ContainerLabelsCoremodTest",
                 str(JAR), *BUILD.scan_inputs(cp)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("verified renderers", result.stdout)
            print(result.stdout.strip())

    def test_packaged_targets_cover_base_and_custom_renderers(self):
        with ZipFile(JAR) as jar:
            script = jar.read("coremods/container_labels.js").decode()
            targets = json.JSONDecoder().raw_decode(script.split("var targets = ", 1)[1])[0]
            self.assertEqual(
                script, (SOURCE / "coremods/container_labels.js").read_text().replace(
                    "__TARGETS__", json.dumps(targets, sort_keys=True)))
            for name in ("META-INF/mods.toml", "META-INF/coremods.json", "pack.mcmeta"):
                self.assertEqual(jar.read(name), (SOURCE / name).read_bytes())
        self.assertEqual(targets, BUILD.find_targets(BUILD.classpath()))
        self.assertIn("net/minecraft/client/gui/screens/inventory/AbstractContainerScreen", targets)
        self.assertIn("net/minecraft/client/gui/screens/inventory/CreativeModeInventoryScreen", targets)
        self.assertIn("vectorwing/farmersdelight/client/gui/CookingPotScreen", targets)
        self.assertIn("mekanism/client/gui/GuiMekanism", targets)
        self.assertIn("com/simibubi/create/foundation/gui/menu/AbstractSimiContainerScreen", targets)
        self.assertFalse((ROOT / "mods" / BUILD.JAR_NAME).exists())
