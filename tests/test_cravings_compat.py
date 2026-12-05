import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tomllib
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/cravings-compat"
JAR_NAME = "cravings-compat-1.20.1-1.0.0.jar"


class CravingsCompatTest(unittest.TestCase):
    def test_built_overlays_match_sources(self):
        server = ROOT / "mods" / JAR_NAME
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / JAR_NAME).read_bytes())
        with ZipFile(server) as jar:
            expected = {path.relative_to(SOURCE).as_posix(): path.read_bytes()
                        for folder in ("META-INF", "coremods")
                        for path in (SOURCE / folder).rglob("*") if path.is_file()}
            expected["pack.mcmeta"] = (SOURCE / "pack.mcmeta").read_bytes()
            self.assertEqual(set(jar.namelist()), set(expected))
            for name, content in expected.items():
                self.assertEqual(jar.read(name), content, name)
            self.assertEqual(json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"], 15)
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            self.assertEqual(metadata["modLoader"], "lowcodefml")
            self.assertEqual(metadata["loaderVersion"], "[47,48)")
            dependencies = metadata["dependencies"]["cravings_compat"]
            self.assertEqual({dependency["modId"] for dependency in dependencies},
                             {"cravings", "kubejs", "lunch_basket_compat"})
            self.assertTrue(all(dependency["mandatory"] for dependency in dependencies))
        for name in ("server_scripts/craving_foods.js",):
            path = Path("kubejs") / name
            self.assertEqual((ROOT / "server-config" / path).read_bytes(),
                             (ROOT / "client-config" / path).read_bytes())
        tier_file = Path("kubejs/config/craving_reward_tiers.json")
        self.assertEqual((ROOT / "server-config" / tier_file).read_bytes(),
                         (ROOT / "client-config" / tier_file).read_bytes())

    def test_reward_tier_map_follows_reviewed_catalog_tiers(self):
        tiers = json.loads((ROOT / "server-config/kubejs/config/craving_reward_tiers.json").read_text())
        catalog = json.loads((ROOT / "tools/food-catalog/catalog.json").read_text())
        reviewed = json.loads((ROOT / "tools/food-catalog/reviewed_tiers.json").read_text())
        for item in catalog["items"]:
            if item["tier"] in {"tier_1", "tier_2", "tier_3", "tier_4"}:
                self.assertEqual(tiers[item["id"]], item["tier"], item["id"])
        for item_id, tier in reviewed.items():
            if tier in {"tier_1", "tier_2", "tier_3", "tier_4"}:
                self.assertEqual(tiers[item_id], tier, item_id)
        self.assertEqual(tiers["kubejs:butter_chicken"], "tier_4")
        self.assertEqual(tiers["kubejs:chicken_alfredo"], "tier_4")
        self.assertEqual(tiers["skillet_compat:bbq_ribs_serving"], "tier_4")

    def test_registry_coverage_tiers_and_feedback(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js is required for the KubeJS execution fixture")
        result = subprocess.run(
            [node, str(ROOT / "tests/cravings_fixture.js"), str(ROOT)],
            check=True, cwd=ROOT, capture_output=True, text=True,
        )
        self.assertIn("Craving registry and client feedback fixtures passed", result.stdout)

    def test_native_categories_and_installed_raw_ingredients(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js is required for the registry audit")
        with ZipFile(ROOT / "mods/cravings-1.2.1-forge-1.20.1.jar") as jar:
            native = jar.read("net/dyrohc/cravings/ConfigFileFoods$Server.class")
        categories = sorted({match.decode() for match in
                             re.findall(rb"CFG_(sweet|healthy|meaty|fishy|gross|fancy|hearty|raw)_foods", native)})
        self.assertEqual(categories, sorted(["sweet", "healthy", "meaty", "fishy", "gross", "fancy", "hearty", "raw"]))
        raw_ids = set()
        raw_tags = {}
        registered = set()
        for path in (ROOT / "mods").glob("*.jar"):
            with ZipFile(path) as jar:
                for name in jar.namelist():
                    model = re.fullmatch(r"assets/([^/]+)/models/item/(.+)\.json", name)
                    if model:
                        registered.add(f"{model[1]}:{model[2]}")
                    tag = re.fullmatch(r"data/(?:forge|alexscaves|miners_delight)/tags/items/(.+)\.json", name)
                    if not tag or not (tag[1].startswith(("raw_meat", "raw_fish")) or
                                       tag[1] in ("raw_beef", "raw_pork", "raw_mutton", "raw_chicken",
                                                  "raw_rabbit", "raw_bacon", "raw_crab", "raw_crab_meat",
                                                  "raw_insect_meat", "pasta/raw_pasta")):
                        continue
                    for value in json.loads(jar.read(name)).get("values", []):
                        value = value["id"] if isinstance(value, dict) else value
                        if not value.startswith("#"):
                            raw_ids.add(value)
                            namespace = re.match(r"data/([^/]+)/", name)[1]
                            raw_tags.setdefault(value, set()).add(f"#{namespace}:{tag[1]}")
        # Miner's Delight tags its prepared crunchy bar as raw insect meat; keep that snack.
        raw_ids = sorted((raw_ids & registered) - {"miners_delight:crunchy_bar"})
        self.assertGreater(len(raw_ids), 40)
        with ZipFile(ROOT / "mods/Butchersdelight Foods beta 1.20.1 1.0.3.jar") as jar:
            butcher_cuts = sorted(
                "butchersdelightfoods:" + Path(name).stem for name in jar.namelist()
                if re.fullmatch(r"assets/butchersdelightfoods/models/item/(?!cook|coock)[^/]+\.json", name))
        # Every raw cut the carcass procedures summon, plus Farmer's Delight ham from pig/hoglin carcasses.
        self.assertGreaterEqual(len(butcher_cuts), 15)
        self.assertIn("butchersdelightfoods:llamma_ribs", butcher_cuts)
        config = tomllib.loads((ROOT / "server-config/new-world/serverconfig/Cravings/cravings-foods.toml").read_text())
        for section in config.values():
            self.assertEqual(section["Raw Foods"], [])
            for key, ids in section.items():
                if key.endswith(" Foods"):
                    self.assertFalse(set(ids) & set(raw_ids), key)
        script = """
const assert = require('node:assert/strict'), fs = require('node:fs'), vm = require('node:vm');
const input = JSON.parse(fs.readFileSync(0, 'utf8'));
const context = {JsonIO: {read: () => new Map(Object.entries(input.rewardTiers))},
  Java: {loadClass: () => ({})}, ServerEvents: {tags: () => {}, loaded: () => {}},
  Ingredient: {of: () => ({test: () => true})}, global: {lunchBasketPlaceableFood: () => false}};
vm.createContext(context);
vm.runInContext(fs.readFileSync('server-config/kubejs/server_scripts/craving_foods.js', 'utf8'), context);
function rawStack(id, meat) {
  const food = {getNutrition: () => 5, isMeat: () => meat};
  return {id, item: {isEdible: () => true, getFoodProperties: () => food}, getUseAnimation: () => 'EAT'};
}
context.Ingredient.of = tag => ({test: stack => (input.tags[stack.id] || []).includes(tag)});
for (const id of input.raw) {
  const stack = rawStack(id, false);
  assert.equal(context.cravingConsumable(stack), false, id);
  const meatTagged = input.tags[id].some(tag => tag !== '#forge:pasta/raw_pasta');
  assert.equal(context.cravingRaw(stack), meatTagged && !context.CRAVING_NOT_RAW.test(id.split(':')[1]),
    id + ' raw craving');
}
for (const id of [...input.butcher, 'farmersdelight:ham', 'minecraft:porkchop', 'minecraft:beef', 'minecraft:cod']) {
  assert.equal(context.cravingConsumable(rawStack(id, true)), false, id);
  assert.equal(context.cravingRaw(rawStack(id, true)), true, id + ' must satisfy Raw');
}
for (const id of ['minecraft:rotten_flesh', 'farmersdelight:tomato_sauce', 'farmersdelight:pie_crust',
    'alexsmobs:fish_oil', 'alexsmobs:emu_egg', 'create:dough', 'farmersrespite:green_tea_leaves']) {
  assert.equal(context.cravingRaw(rawStack(id, id === 'minecraft:rotten_flesh')), false, id + ' is not raw meat');
}
// Native lists must agree with the audited categories; they are an OR path in upstream bytecode.
context.Ingredient.of = () => ({test: () => false});
context.global.lunchBasketPlaceableFood = () => true;
for (const section of Object.values(input.config)) {
  const configured = {};
  for (const category of context.CRAVING_CATEGORIES) {
    for (const id of section[category[0].toUpperCase() + category.slice(1) + ' Foods']) {
      (configured[id] ||= []).push(category);
    }
  }
  for (const [id, categories] of Object.entries(configured)) {
    const food = {getNutrition: () => 6, isMeat: () => false};
    const stack = {id, item: {isEdible: () => true, getFoodProperties: () => food}, getUseAnimation: () => 'EAT'};
    assert.equal(context.cravingConsumable(stack), true, id + ' is excluded but still configured');
    const rules = context.cravingFoodRules(id, food, categories);
    for (const category of categories) assert.ok(rules.categories.includes(category), id + ': ' + category);
  }
}
"""
        result = subprocess.run([node, "-e", script], cwd=ROOT, capture_output=True, text=True,
                                input=json.dumps({"raw": raw_ids, "config": config, "butcher": butcher_cuts,
                                               "rewardTiers": json.loads((ROOT / "server-config/kubejs/config/craving_reward_tiers.json").read_text()),
                                               "tags": {k: sorted(v) for k, v in raw_tags.items()}}))
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_installed_mod_bytecode_transforms(self):
        classpath = os.environ.get("CRAVINGS_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set CRAVINGS_TEST_CLASSPATH to Nashorn and ASM JARs for bytecode execution")
        java = shutil.which("java")
        self.assertTrue(java, "A JDK is required for the bytecode fixture")
        result = subprocess.run(
            [java, "-cp", classpath, str(ROOT / "tests/CravingsCoremodTest.java"),
             str(SOURCE / "coremods/craving_foods.js"), str(ROOT / "mods")],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("Cravings installed-bytecode and reward tests passed", result.stdout)


if __name__ == "__main__":
    unittest.main()
