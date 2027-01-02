import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/contracts-compat"
DATAPACK = ROOT / "server-config/new-world/datapacks/contracts-compat"


def load_build():
    spec = importlib.util.spec_from_file_location("contracts_build", SOURCE / "build.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class ContractsCompatTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.build = load_build()
        cls.items, cls.evidence, cls.tags = cls.build.scan()
        cls.result, cls.excluded, cls.covered, cls.feasts = cls.build.classify()
        cls.files = {str(path.relative_to(DATAPACK)): json.loads(path.read_text())
                     for path in DATAPACK.rglob("*.json")}

    def test_coremod_targets_real_classes_and_solver_prices_stations(self):
        cp = self.build.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        result = subprocess.run(
            ["java", "-cp", cp + ":" + str(ROOT / "mods" / self.build.JAR_NAME),
             str(ROOT / "tests/ContractsCoremodTest.java"), str(ROOT)],
            cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_harder_food_pays_more(self):
        source = """
import serverfixes.contracts.TierPay;
class Pay {
  static void check(boolean value) { if (!value) throw new AssertionError(); }
  public static void main(String[] args) {
    check(TierPay.factor(new int[] {1}, new double[] {10}) == 1.25);
    check(TierPay.factor(new int[] {4}, new double[] {10}) == 4.0);
    check(TierPay.factor(new int[] {1, 3}, new double[] {10, 30}) == (1.25 * 10 + 3.0 * 30) / 40);
    check(TierPay.diamonds(1, 60) == 0 && TierPay.diamonds(2, 60) == 0);
    check(TierPay.diamonds(3, 1) == 1 && TierPay.diamonds(3, 200) == 4);
    check(TierPay.diamonds(4, 1) == 2 && TierPay.diamonds(4, 200) == 8);
    check(TierPay.experienceBottles(2, 20) == 10 && TierPay.experienceBottles(3, 20) == 0);
  }
}
"""
        with tempfile.TemporaryDirectory() as temporary:
            (Path(temporary) / "Pay.java").write_text(source)
            subprocess.run(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-d", temporary,
                            str(SOURCE / "src/serverfixes/contracts/TierPay.java"),
                            str(Path(temporary) / "Pay.java")], check=True, capture_output=True)
            result = subprocess.run(["java", "-cp", temporary, "Pay"], capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)

    def test_generated_datapack_jar_and_manifest_are_reproducible(self):
        expected = self.build.datapack_files(self.result, self.feasts)
        self.assertEqual(self.files, expected)
        manifest = json.loads((SOURCE / "manifest.json").read_text())
        self.assertEqual(manifest["contract_tags"],
                         {self.build.CATEGORY_TAG[name]: self.result[name] for name in self.build.CATEGORIES})
        server, client = ROOT / "mods" / self.build.JAR_NAME, ROOT / "client-config/mods" / self.build.JAR_NAME
        self.assertEqual(server.read_bytes(), client.read_bytes())
        with ZipFile(server) as jar:
            bundled = {name: json.loads(jar.read(name)) for name in jar.namelist()
                       if name.startswith("data/") and name.endswith(".json")}
        self.assertEqual(bundled, expected)

    def test_tagged_ids_exist_and_are_prepared_food(self):
        tagged = [ident for name in self.build.CATEGORIES for ident in self.result[name]]
        self.assertGreater(len(tagged), 200)
        self.assertEqual(len(tagged), len(set(tagged)), "categories must be disjoint")
        raw = self.build.resolve_tag(self.tags, "forge:raw_meats") | self.build.resolve_tag(self.tags, "forge:raw_fishes")
        for ident in tagged:
            path = ident.split(":")[1]
            self.assertIn(ident, self.items, ident)
            self.assertNotIn(ident, self.build.EXCLUDED, ident)
            self.assertIsNone(self.build.RAW_NAME.search(path), ident)
            self.assertNotIn(ident, raw, ident)
            self.assertTrue(any(kind == "recipe" for kind in self.evidence[ident]), ident)
        for ident in ("farmersdelight:cabbage", "farmersdelight:tomato", "miners_delight:water_cup",
                      "delightful:jam_jar", "butchersdelightfoods:beef_tenderloin"):
            self.assertNotIn(ident, tagged)
        # Representative prepared foods from addons the upstream tags missed.
        for ident in ("endersdelight:chorus_stew", "festive_delight:gingerbread_man", "oceanic_delight:shrimp_stew",
                      "mekanismdelight:antimatter_stew", "farmersrespite:strong_green_tea",
                      "butchersdelightfoods:cooked_ham"):
            self.assertIn(ident, tagged)

    def test_tags_are_contract_specific_and_optional(self):
        for name, data in self.files.items():
            if "/tags/" not in name:
                continue
            self.assertTrue(name.startswith(("data/farmerscontracts/", "data/contracts_compat/")), name)
            self.assertFalse(data["replace"])
            for value in data["values"]:
                self.assertEqual(value["required"], False)

    def test_rewards_are_tuned_against_cooking_xp(self):
        self.assertEqual(self.build.XP_PER_WORTH, 0.25)
        compat = (SOURCE / "src/serverfixes/contracts/Compat.java").read_text()
        self.assertIn("XP_PER_WORTH = 0.25D", compat)
        currency = self.files["data/farmerscontracts/contract_pool/currency.json"]["entries"]
        self.assertEqual(currency[0]["unit_worth"], 0.9)
        for pool in ("feast_drinks", "feast_desserts"):
            for entry in self.files[f"data/farmerscontracts/contract_pool/{pool}.json"]["entries"]:
                self.assertTrue(entry["item"]["tag"].startswith("contracts_compat:"))
        tavern = self.files["data/farmerscontracts/customer/local_tavern.json"]
        self.assertIn("contracts_compat:tavern_drinks", tavern["objectives"])
        bakery = self.files["data/farmerscontracts/customer/village_bakery.json"]
        self.assertIn("contracts_compat:bakery_desserts", bakery["objectives"])
        drinks = self.files["data/contracts_compat/contract_pool/tavern_drinks.json"]["entries"]
        self.assertEqual([(e["rarity"], e["amount"]["min"], e["amount"]["max"]) for e in drinks],
                         [("common", 4, 8), ("uncommon", 6, 12), ("rare", 10, 18), ("special", 16, 28)])
        # Worked example: 12 beef stews (worth 69) pay 17 emeralds and 17 XP points instead of 15 + 69.
        worth = 69
        self.assertEqual(round(worth * 0.2222 / 0.9), 17)
        self.assertEqual(max(3, round(worth * self.build.XP_PER_WORTH)), 17)

    def test_reward_feasts_cannot_mint_placement_levels(self):
        with ZipFile(ROOT / "mods" / self.build.CONTRACTS_JAR) as jar:
            pools = {name: json.loads(jar.read(name)) for name in jar.namelist()
                     if "/contract_pool/bonus_" in name}
        pools.update({name: data for name, data in self.files.items() if "/contract_pool/bonus_" in name})
        self.assertIn("farmersdelight:honey_glazed_ham_block", self.feasts)
        for name, data in pools.items():
            for entry in data["entries"]:
                item = entry["item"]
                if item.get("item") in self.feasts:
                    self.assertEqual(item.get("type"), "forge:nbt", name)
                    self.assertEqual(item.get("nbt"), self.build.SPENT_NBT, name)


if __name__ == "__main__":
    unittest.main()
