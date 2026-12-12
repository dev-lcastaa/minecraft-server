import json
import os
from pathlib import Path
import subprocess
import tomllib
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
            self.assertEqual(json.loads(jar.read("META-INF/coremods.json"))[
                "emidelight_duplicate_tabs"], "coremods/emi_delight.js")
            self.assertEqual(set(jar.namelist()), set(expected) | plugin_classes)
            for name, data in expected.items():
                self.assertEqual(jar.read(name), data, name)
        mods_toml = tomllib.loads((SOURCE / "META-INF/mods.toml").read_text())
        dependencies = {dep["modId"]: dep for dep in mods_toml["dependencies"]["emi_jei_compat"]}
        self.assertTrue(dependencies["skillet_compat"]["mandatory"])
        self.assertFalse(dependencies["jei"]["mandatory"], "The EMI Delight fix also runs on EMI-only clients")
        self.assertEqual({dep["side"] for dep in dependencies.values()}, {"CLIENT"})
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

    def test_every_modded_item_has_an_emi_info_page(self):
        import importlib.util
        import json
        spec = importlib.util.spec_from_file_location("emi_info", ROOT / "tools/emi-info/build.py")
        info = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(info)
        known = info.inventory()
        pages = info.load_descriptions()
        described = [item for entries in pages.values() for entry in entries for item in entry["items"]]
        self.assertEqual(sorted(set(known) - set(described)), [], "modded items without an info page")
        self.assertEqual(sorted(set(described) - set(known)), [], "info pages for unknown items")
        self.assertEqual(len(described), len(set(described)), "an item is described twice")
        self.assertFalse(any(item.startswith("minecraft:") for item in described))
        with ZipFile(JAR) as jar:
            for namespace, entries in pages.items():
                self.assertEqual(json.loads(jar.read(f"assets/emi_jei_compat/emi_info/{namespace}.json")), entries)
            self.assertIn(b"dev/emi/emi/api/EmiEntrypoint", jar.read("clientfixes/emi/ItemInfoPlugin.class"))

    def test_cookbook_has_a_dog_food_tab_matching_dog_feeding(self):
        import json
        import re
        screen = (SOURCE / "src/clientfixes/emi/CookbookScreen.java").read_text()
        dog_food = (ROOT / "tools/pack-overhaul-compat/src/serverfixes/overhaul/DogFood.java").read_text()
        tabs = re.search(r"TABS = \{(.*?)\}", screen)[1].replace('"', "").replace(" ", "").split(",")
        self.assertEqual(tabs.index("dog_food"), int(re.search(r"DOG_TAB = (\d+)", screen)[1]))
        self.assertEqual(tabs[-1], "unsorted")
        self.assertIn('tag("serverfixes", "dog_food")', screen)
        self.assertEqual(re.search(r"DOG_HUNGER_PER_FOOD = (\d+)", screen)[1],
                         re.search(r"HUNGER_PER_FOOD = (\d+)", dog_food)[1])
        lang = json.loads((SOURCE / "assets/emi_jei_compat/lang/en_us.json").read_text())
        for tab in tabs:
            self.assertIn(f"emi_jei_compat.cookbook.tab.{tab}", lang)

    def test_coremod_applies_to_installed_emi_and_jei(self):
        classpath = os.environ.get("EMI_JEI_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set EMI_JEI_TEST_CLASSPATH to Nashorn 15.4 and ASM (incl. commons) jars")
        result = subprocess.run(["java", "-cp", classpath, str(SOURCE / "Verify.java"),
                                 str(SOURCE / "coremods/emi_jei.js"), str(ROOT / "mods/emi-1.1.24+1.20.1+forge.jar"),
                                 str(ROOT / "mods/jei-1.20.1-forge-15.74.0.234.jar"),
                                 str(SOURCE / "coremods/emi_delight.js"),
                                 *([os.environ["EMI_DELIGHT_TEST_JAR"]]
                                   if os.environ.get("EMI_DELIGHT_TEST_JAR") else [])],
                                cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("getAllIngredientsList verified", result.stdout)
        self.assertIn("EMI Delight duplicate categories suppressed", result.stdout)


if __name__ == "__main__":
    unittest.main()
