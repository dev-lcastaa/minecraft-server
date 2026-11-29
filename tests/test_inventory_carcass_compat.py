import json
import os
from pathlib import Path
import shutil
import struct
import subprocess
import tomllib
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/inventory-carcass-compat"
JAR = "inventory-carcass-compat-1.20.1-1.0.0.jar"
SCRIPT = Path("kubejs/startup_scripts/inventory_carcass_stacks.js")


class InventoryCarcassCompatTest(unittest.TestCase):
    def test_addon_packaging_and_mirrored_overlay(self):
        server = ROOT / "mods" / JAR
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / JAR).read_bytes())
        with ZipFile(server) as jar:
            metadata = tomllib.loads(jar.read("META-INF/mods.toml").decode())
            self.assertEqual(metadata["modLoader"], "lowcodefml")
            dependencies = {d["modId"]: d for d in metadata["dependencies"]["inventory_carcass_compat"]}
            self.assertEqual(dependencies["butchersdelight"]["versionRange"], "[1.20.12.1.0]")
            self.assertEqual(dependencies["betterinventory"]["versionRange"], "[2.1.0]")
            self.assertEqual(dependencies["carryon"]["versionRange"], "[2.1.2.7]")
            self.assertEqual(dependencies["cold_sweat"]["versionRange"], "[2.4.5]")
            self.assertTrue(dependencies["cold_sweat"]["mandatory"])
            self.assertEqual(json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"], 15)
            for folder in ("META-INF", "coremods"):
                for path in (SOURCE / folder).rglob("*"):
                    if path.is_file():
                        self.assertEqual(jar.read(path.relative_to(SOURCE).as_posix()), path.read_bytes())
            pack = ROOT / "server-config/new-world/datapacks/butchers-delight-compat"
            tags = list((pack / "data").rglob("*.json"))
            self.assertEqual(len(tags), 3)
            for path in tags:
                self.assertEqual(jar.read(path.relative_to(pack).as_posix()), path.read_bytes(),
                                 "Singleplayer must receive every carcass knife/cleaver tag from the mirrored JAR")
            for name in ("CarryOnPermissionProbeEvent", "ButcherDrops"):
                helper = jar.read(f"net/serverfixes/inventory/{name}.class")
                self.assertEqual(struct.unpack(">H", helper[6:8])[0], 61, "Helper must run on Java 17")
            self.assertFalse(any(n.startswith(("net/minecraft/", "net/minecraftforge/")) for n in jar.namelist()))
        self.assertEqual(
            (ROOT / "server-config" / SCRIPT).read_bytes(),
            (ROOT / "client-config" / SCRIPT).read_bytes(),
        )
        for scope in ("server_scripts", "client_scripts"):
            script = Path("kubejs") / scope / "butchers_cleaver_compat.js"
            self.assertEqual((ROOT / "server-config" / script).read_bytes(),
                             (ROOT / "client-config" / script).read_bytes())

    def test_stack_script_executes_against_installed_item_ids(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js is required for the startup event fixture")
        with ZipFile(ROOT / "mods/Butchersdelight beta 1.20.1 2.1.0.jar") as jar:
            ids = [
                "butchersdelight:" + Path(n).stem for n in jar.namelist()
                if n.startswith("assets/butchersdelight/models/item/") and n.endswith(".json")
            ]
        expected = [i for i in ids if i.split(":")[1].startswith(("dead", "hooked", "hoked", "roasted"))]
        self.assertEqual(len(expected), 87)
        fixture = r"""
const fs = require('fs'), vm = require('vm'), assert = require('assert/strict');
const ids = JSON.parse(process.argv[1]);
const items = Object.fromEntries([...ids, 'minecraft:chicken', 'new_mod:dead_animal']
  .map(id => [id, {maxStackSize: 8}]));
vm.runInNewContext(fs.readFileSync(process.argv[2], 'utf8'), {
  ItemEvents: {modification: callback => callback({modify: (pattern, change) => {
    Object.keys(items).filter(id => pattern.test(id)).forEach(id => change(items[id]));
  }})}
});
let changed = 0;
for (const [id, item] of Object.entries(items)) {
  const carcass = /^butchersdelight:(dead|hooked|hoked|roasted)/.test(id);
  assert.equal(item.maxStackSize, carcass ? 16 : 8, id);
  if (carcass) changed++;
}
assert.equal(changed, 87);
"""
        subprocess.run(
            [node, "-e", fixture, json.dumps(ids), str(ROOT / "server-config" / SCRIPT)],
            cwd=ROOT, check=True, capture_output=True, text=True,
        )

    def test_every_installed_butcher_break_callback_is_guarded(self):
        script = (SOURCE / "coremods/inventory_carcass.js").read_text()
        with ZipFile(ROOT / "mods/Butchersdelight beta 1.20.1 2.1.0.jar") as jar:
            callbacks = [
                Path(name).stem.removesuffix("DestroyedByPlayerProcedure")
                for name in jar.namelist()
                if name.endswith(".class") and b"BlockEvent$BreakEvent" in jar.read(name)
            ]
        self.assertEqual(len(callbacks), 11)
        for callback in callbacks:
            self.assertIn("'" + callback + "'", script)

    def test_actual_installed_bytecode_and_serialized_inventory(self):
        classpath = os.environ.get("INVENTORY_CARCASS_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set INVENTORY_CARCASS_TEST_CLASSPATH to Nashorn and ASM JARs")
        result = subprocess.run(
            [os.environ.get("JAVA", "java"), "-cp", classpath,
             str(SOURCE / "BytecodeTest.java"), str(ROOT)],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("inventory/carcass bytecode cases passed", result.stdout)

    def test_retired_recipe_and_jei_scripts_execute(self):
        fixture = r"""
const fs=require('fs'),vm=require('vm'),assert=require('assert/strict');
const removed=[],hidden=[],tags=[];
const cleavers=['flint','iron','golden','diamond','netherite','stained','fiery','ironwood','knightmetal','steeleaf']
  .map(t=>'dungeonsdelight:'+t+'_cleaver');
const resolved=Object.fromEntries(['forge:tools/knives','farmersdelight:tools/knives']
  .map(t=>[t,new Set(['butchersdelight:cleaver','farmersdelight:iron_knife'])]));
let recipes=[{output:'butchersdelight:cleaver'},{output:'dungeonsdelight:iron_cleaver'}];
const events={ServerEvents:{
  recipes: f=>f({remove: v=>{removed.push(v);recipes=recipes.filter(r=>r.output!==v.output);}}),
  tags: (type,f)=>f({remove:(tag,id)=>{tags.push(['remove',tag,id]);resolved[tag].delete(id);},
                    add:(tag,id)=>{tags.push(['add',tag,id]);assert.equal(id,'#dungeonsdelight:cleavers');
                                  cleavers.forEach(c=>resolved[tag].add(c));}})},
  JEIEvents:{hideItems:f=>f({hide:id=>hidden.push(id)})}};
for(const path of process.argv.slice(1))vm.runInNewContext(fs.readFileSync(path,'utf8'),events);
assert.equal(JSON.stringify(removed),JSON.stringify([{output:'butchersdelight:cleaver'}]));
assert.deepEqual(hidden,['butchersdelight:cleaver']);
assert.equal(tags.length,4);
assert.ok(tags.every(v=>v[2] === (v[0]==='remove'?'butchersdelight:cleaver':'#dungeonsdelight:cleavers')));
assert.deepEqual(recipes,[{output:'dungeonsdelight:iron_cleaver'}]);
for(const knives of Object.values(resolved)){
  assert.ok(!knives.has('butchersdelight:cleaver'));
  assert.ok(knives.has('farmersdelight:iron_knife'));
  assert.ok(cleavers.every(c=>knives.has(c)));
}
"""
        result = subprocess.run(["node", "-e", fixture,
            str(ROOT / "server-config/kubejs/server_scripts/butchers_cleaver_compat.js"),
            str(ROOT / "server-config/kubejs/client_scripts/butchers_cleaver_compat.js")],
            cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)

    def test_all_installed_carcass_stages_use_preserved_knife_hooks(self):
        with ZipFile(ROOT / "mods/Butchersdelight beta 1.20.1 2.1.0.jar") as jar:
            knife_hooks = {Path(n).stem for n in jar.namelist()
                           if n.endswith(".class") and b"forge:tools/knives" in jar.read(n)}
            self.assertEqual(knife_hooks, {
                f"Prohooked{animal}Procedure" for animal in
                ("chiken", "cow", "goat", "hoglin", "llama", "pig", "rabbit", "sheep", "strider")
            })
            hardcoded = {Path(n).stem for n in jar.namelist()
                         if n.endswith(".class") and b"cleaver" in jar.read(n).lower()}
            self.assertEqual(hardcoded, {
                "ButchersdelightModItems", "ButchersdelightModJeiInformation", "ButchersdelightModTabs",
                "CleaverItem", "CleaverItem$1", "CleaverLivingEntityIsHitWithToolProcedure"
            }, "A new hardcoded cleaver hook requires review, not just an extra tag")
            references = {}
            for name in jar.namelist():
                if name.startswith("data/") and name.endswith(".json") and b"butchersdelight:cleaver" in jar.read(name):
                    references[name] = json.loads(jar.read(name))
            self.assertEqual(set(references), {
                "data/butchersdelight/recipes/cleaver_recipe.json",
                "data/forge/tags/items/tools/knives.json"
            })
            self.assertEqual(references["data/butchersdelight/recipes/cleaver_recipe.json"]["result"]["item"],
                             "butchersdelight:cleaver",
                             "The only legacy recipe is removed by the mirrored output filter")

    def test_actual_cleaver_bytecode_and_saved_item_migration(self):
        classpath = os.environ.get("INVENTORY_CARCASS_TEST_CLASSPATH")
        minecraft = os.environ.get("MINECRAFT_SRG_JAR")
        if not classpath or not minecraft:
            self.skipTest("Set INVENTORY_CARCASS_TEST_CLASSPATH and MINECRAFT_SRG_JAR for native cleaver verification")
        result = subprocess.run(["java", "-cp", classpath, str(SOURCE / "CleaverTest.java"),
                                 str(ROOT), minecraft], cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("serialized migration passed", result.stdout)

    def test_cold_sweat_butchery_drops_target_installed_items(self):
        with ZipFile(ROOT / "mods/ColdSweat-2.4.5.jar") as jar:
            self.assertIn('modId="cold_sweat"', jar.read("META-INF/mods.toml").decode())
            for item in ("goat_fur", "hoglin_hide"):
                jar.getinfo(f"assets/cold_sweat/models/item/{item}.json")
        classpath = os.environ.get("INVENTORY_CARCASS_TEST_CLASSPATH")
        if not classpath:
            self.skipTest("Set INVENTORY_CARCASS_TEST_CLASSPATH to Nashorn and ASM JARs")
        minecraft = os.environ.get("MINECRAFT_SRG_JAR")
        result = subprocess.run(
            ["java", "-cp", classpath, str(SOURCE / "ButcherDropsTest.java"), str(ROOT),
             *([minecraft] if minecraft else [])],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("butchery drops passed", result.stdout)


if __name__ == "__main__":
    unittest.main()
