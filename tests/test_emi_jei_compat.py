import os
from pathlib import Path
import subprocess
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/emi-jei-compat"
JAR = ROOT / "client-config/mods/emi-jei-compat-1.20.1-1.0.0.jar"


class EmiJeiCompatTest(unittest.TestCase):
    def test_jar_matches_sources_and_is_client_only(self):
        with ZipFile(JAR) as jar:
            expected = {p.relative_to(SOURCE).as_posix(): p.read_bytes()
                        for d in ("META-INF", "coremods", "assets")
                        for p in (SOURCE / d).rglob("*") if p.is_file()}
            expected["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
            plugin_classes = {name for name in jar.namelist()
                              if name.startswith("clientfixes/emi/") and name.endswith(".class")}
            plugin = "clientfixes/emi/SkilletEmiPlugin.class"
            self.assertIn("clientfixes/emi/CookbookScreen.class", plugin_classes)
            self.assertIn(b"serverfixes/skillet/UltimateCookbookItem", jar.read(plugin))
            self.assertIn(plugin, plugin_classes)
            plugin_class = jar.read(plugin)
            self.assertTrue(plugin_class.startswith(b"\xca\xfe\xba\xbe"))
            self.assertIn(b"dev/emi/emi/api/EmiEntrypoint", plugin_class)
            self.assertNotIn(b"emi_jei_compat.info.thirst_nourishment", plugin_class)
            self.assertEqual(set(jar.namelist()), set(expected) | plugin_classes)
            for name, data in expected.items():
                self.assertEqual(jar.read(name), data, name)
        mods_toml = (SOURCE / "META-INF/mods.toml").read_text()
        self.assertIn('modId="skillet_compat"', mods_toml)
        self.assertIn('side="CLIENT"', mods_toml)
        self.assertFalse((ROOT / "mods" / JAR.name).exists(), "EMI/JEI bridge fix is client-only")
        installed = {p.name for p in (ROOT / "mods").glob("*.jar")}
        self.assertIn("emi-1.1.24+1.20.1+forge.jar", installed)
        self.assertIn("jei-1.20.1-forge-15.74.0.234.jar", installed)
        self.assertIn("skillet-compat-1.20.1-1.0.0.jar", installed)

    def test_long_effect_descriptions_scroll_inside_the_page(self):
        import importlib.util
        import re
        import tempfile
        spec = importlib.util.spec_from_file_location("emi_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = os.pathsep.join([str(JAR), module.classpath()])
        fixture = """
class ScrollTest {
  static void check(boolean value, String message) {if (!value) throw new AssertionError(message);}
  public static void main(String[] args) throws Exception {
    Class<?> info = Class.forName("clientfixes.emi.ScrollingEffectInfo");
    var clamp = info.getDeclaredMethod("clamp", int.class, int.class);
    var thumb = info.getDeclaredMethod("thumb", int.class, int.class, int.class);
    var visible = info.getDeclaredField("VISIBLE");
    clamp.setAccessible(true); thumb.setAccessible(true); visible.setAccessible(true);
    int shown = visible.getInt(null), track = shown * 9;
    check((int) clamp.invoke(null, -3, 36) == 0, "no scrolling above the first line");
    check((int) clamp.invoke(null, 99, 36) == 36 - shown, "last page ends on the last line");
    check((int) clamp.invoke(null, 5, shown) == 0, "short text never scrolls");
    int[] top = (int[]) thumb.invoke(null, 0, 36, track), bottom = (int[]) thumb.invoke(null, 36 - shown, 36, track);
    check(top[0] == 0 && top[1] >= 8 && top[1] < track, "thumb starts at the top and shows the visible share");
    check(bottom[0] + bottom[1] == track, "thumb reaches the bottom at the end");
  }
}
"""
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "ScrollTest.java"
            path.write_text(fixture)
            result = subprocess.run(["java", "-cp", cp, str(path)], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        plugin = (SOURCE / "src/clientfixes/emi/EffectInfoScrollPlugin.java").read_text()
        self.assertIn("registry.removeRecipes", plugin)
        self.assertIn("ScrollingEffectInfo::onMouseScrolled", plugin)
        # EMIffect is a client-only download; check the reflected names against it when the local profile has it.
        profile = Path.home() / ".local/share/ModrinthApp/profiles/Forge 1.20.1/mods"
        emiffect = next(iter(sorted(profile.glob("emiffect-forge-*.jar"))), None)
        if emiffect:
            with ZipFile(emiffect) as jar:
                names = set(jar.namelist())
            for constant in re.findall(r'"(io\.github\.prismwork\.emiffect\.[\w.]+)"', plugin):
                self.assertIn(constant.replace(".", "/") + ".class", names)

    def test_coremod_applies_to_installed_emi_and_jei(self):
        classpath = os.environ.get("EMI_JEI_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set EMI_JEI_TEST_CLASSPATH to Nashorn 15.4 and ASM (incl. commons) jars")
        result = subprocess.run(["java", "-cp", classpath, str(SOURCE / "Verify.java"),
                                 str(SOURCE / "coremods/emi_jei.js"), str(ROOT / "mods/emi-1.1.24+1.20.1+forge.jar"),
                                 str(ROOT / "mods/jei-1.20.1-forge-15.74.0.234.jar")],
                                cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("getAllIngredientsList verified", result.stdout)


if __name__ == "__main__":
    unittest.main()
