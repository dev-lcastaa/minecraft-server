import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/pack-overhaul-compat"
JAR_NAME = "pack-overhaul-compat-1.20.1-1.0.0.jar"


class PackOverhaulTest(unittest.TestCase):
    def run_checked(self, command):
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        return result.stdout

    def test_actual_coremod_targets_and_guarded_changes(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        self.run_checked(["java", "-cp", cp, str(ROOT / "tests/PackOverhaulCoremodTest.java"), str(ROOT)])

    def test_compiled_enchantment_selection_distribution_and_eligibility(self):
        stubs = {
            "net.minecraft.resources.ResourceLocation":
                'public record ResourceLocation(String namespace) { public String m_135827_() {return namespace;} }',
            "net.minecraft.util.RandomSource":
                'public interface RandomSource { int m_188503_(int n); float m_188501_(); }',
            "net.minecraft.world.item.Item":
                'public class Item { public int m_6473_() {return 1;} }',
            "net.minecraft.world.item.ItemStack":
                'public class ItemStack { public final Item item; public ItemStack(Item i) {item=i;} '
                'public Item m_41720_() {return item;} public boolean m_150930_(Item i) {return item==i;} }',
            "net.minecraft.world.item.Items":
                'public class Items { public static final Item f_42517_=new Item(); }',
            "net.minecraft.world.item.enchantment.Enchantment":
                'public class Enchantment { public final String namespace; public final int min; '
                'public boolean treasure, discoverable=true, applicable=true, books=true; '
                'public Enchantment(String ns,int m) {namespace=ns;min=m;} '
                'public int m_6586_() {return 1;} public int m_44702_() {return 1;} '
                'public int m_6183_(int l) {return min;} public int m_6175_(int l) {return min+50;} '
                'public boolean m_6591_() {return treasure;} public boolean m_6592_() {return discoverable;} '
                'public boolean canApplyAtEnchantingTable(net.minecraft.world.item.ItemStack s) {return applicable;} '
                'public boolean m_6081_(net.minecraft.world.item.ItemStack s) {return applicable;} '
                'public boolean isAllowedOnBooks() {return books;} '
                'public boolean m_44695_(Enchantment e) {return false;} }',
            "net.minecraft.world.item.enchantment.EnchantmentInstance":
                'public class EnchantmentInstance { public final Enchantment f_44947_; public final int f_44948_; '
                'public EnchantmentInstance(Enchantment e,int l) {f_44947_=e; f_44948_=l;} }',
            "net.minecraftforge.registries.IForgeRegistry":
                'public interface IForgeRegistry<T> extends Iterable<T> { '
                'net.minecraft.resources.ResourceLocation getKey(T value); }',
            "net.minecraftforge.registries.ForgeRegistries":
                'public class ForgeRegistries { '
                'public static final java.util.List<net.minecraft.world.item.enchantment.Enchantment> values=new java.util.ArrayList<>(); '
                'public static final IForgeRegistry<net.minecraft.world.item.enchantment.Enchantment> ENCHANTMENTS='
                'new IForgeRegistry<>() { public java.util.Iterator<net.minecraft.world.item.enchantment.Enchantment> iterator() {return values.iterator();} '
                'public net.minecraft.resources.ResourceLocation getKey(net.minecraft.world.item.enchantment.Enchantment e) '
                '{return new net.minecraft.resources.ResourceLocation(e.namespace);} }; }',
        }
        fixture = """
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.util.RandomSource;
import net.minecraftforge.registries.ForgeRegistries;
import serverfixes.overhaul.Compat;
class SelectionTest {
  static void check(boolean value) {if (!value) throw new AssertionError();}
  public static void main(String[] args) {
    var vanilla=new Enchantment("minecraft",1);
    var mod=new Enchantment("mod",1); mod.treasure=true; mod.discoverable=false;
    var costly=new Enchantment("mod",100);
    var treasure=new Enchantment("minecraft",1); treasure.treasure=true;
    var unsuitable=new Enchantment("mod",1); unsuitable.applicable=false; unsuitable.books=false;
    ForgeRegistries.values.addAll(java.util.List.of(vanilla,mod,costly,treasure,unsuitable));
    var book=new ItemStack(Items.f_42517_);
    check(Compat.candidates(book,30,true,false).size()==3);
    check(Compat.candidates(book,5,false,false).size()==2);
    var gear=new ItemStack(new Item());
    check(Compat.candidates(gear,30,true,false).size()==3);
    int[] counts=new int[3]; var rng=new java.util.Random(12345);
    var random=new RandomSource() {
      public int m_188503_(int n) {return rng.nextInt(n);}
      public float m_188501_() {return rng.nextFloat();}
    };
    for(int i=0;i<30000;i++) {
      var result=Compat.select(random,book,30,false);
      check(result.size()==1);
      var e=result.get(0).f_44947_;
      counts[e==vanilla?0:e==mod?1:2]++;
    }
    for(int n:counts) check(n>9600 && n<10400);
    System.out.println("Table eligibility and equal distribution passed: "+java.util.Arrays.toString(counts));
  }
}
"""
        with tempfile.TemporaryDirectory(prefix="overhaul-selection-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "SelectionTest.java").write_text(fixture)
            cp = str(ROOT / "mods" / JAR_NAME)
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                              "-cp", cp, "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + cp, "SelectionTest"])

    def test_drinks_and_compacting_execute_with_registered_items_only(self):
        fixture = r"""
const assert = require('node:assert/strict'), fs = require('node:fs'), vm = require('node:vm');
let data, recipes, loaded; const written = {}, created = [];
const drinks = {
 'farmersrespite:green_tea': ['DRINK','minecraft:glass_bottle'],
 'farmersdelight:melon_juice': ['DRINK','minecraft:glass_bottle'],
 'festive_delight:christmas_tea': ['DRINK',null],
 'abnormals_delight:cherry_cream_soda': ['DRINK','minecraft:glass_bottle'],
 'oceanic_delight:nautilus_juice': ['DRINK',null],
 'endersdelight:raw_food': ['EAT','minecraft:bowl'],
 'minecraft:potion': ['DRINK','minecraft:glass_bottle'],
 'unrelated:potion': ['DRINK','minecraft:glass_bottle'],
 'farmersrespite:broken_drink': ['DRINK',null]
};
let warnings=[];
const registry = {
 getKeys: () => ({iterator:() => {const keys=Object.keys(drinks); let i=0; return {hasNext:()=>i<keys.length,next:()=>keys[i++]};}}),
 getKey: item => item
};
const context = {
 ServerEvents: {recipes:fn=>recipes=fn,highPriorityData:fn=>data=fn,loaded:fn=>loaded=fn},
 Java: {loadClass:name=>name.endsWith('ForgeRegistries')?{ITEMS:registry}:
  name.endsWith('SoftFluidStack')?{fromItem:stack=>stack.id==='farmersrespite:broken_drink'?null:
   {getFirst:()=>({isEmpty:()=>false,getFoodProvider:()=>({isEmpty:()=>false})})}}:{DRINK:'DRINK'}},
 Item: {getTypeList:()=>Object.keys(drinks),of:id=>({id,getUseAnimation:()=>drinks[id][0], item:{
  hasCraftingRemainingItem:()=>drinks[id][1]!==null,
  getCraftingRemainingItem:()=>({isEmpty:()=>false,getItem:()=>drinks[id][1]})
 }})},
 console:{warn:message=>warnings.push(message),info:()=>{}}
};
vm.runInNewContext(fs.readFileSync(process.argv[1],'utf8'),context);
data({addJson:(id,value)=>written[id]=JSON.parse(JSON.stringify(value))});
assert.equal(Object.keys(written).length,3);
assert(!Object.values(written).some(value => value.food.item === 'farmersrespite:green_tea'));
assert.equal(warnings.length,1);
for(const definition of Object.values(written)) {
 assert.equal(definition.food.divider,1);
 assert.equal(definition.food.item,definition.containers[0].filled[0]);
 assert.equal(definition.containers[0].empty,definition.food.item==='oceanic_delight:nautilus_juice'?
  'minecraft:nautilus_shell':'minecraft:glass_bottle');
 assert(definition.preserved_tags_from_item.includes('Purity'));
}
recipes({
 shaped:(output,pattern,key)=>({id:id=>created.push({output,pattern,key,id})}),
 shapeless:(output,input)=>({id:id=>created.push({output,input,id})})
});
assert.equal(created[0].pattern.join('').length,9);
assert.equal(created[0].key.A,'sons_of_sins:ether_ashes');
assert.equal(created[1].output,'9x sons_of_sins:ether_ashes');
assert.equal(created[1].input[0],created[0].output);
assert.throws(()=>loaded(),/Goblet drink coverage failed: farmersrespite:broken_drink/);
delete drinks['farmersrespite:broken_drink'];
loaded();
"""
        self.run_checked(["node", "-e", fixture,
                          str(ROOT / "server-config/kubejs/server_scripts/storage_drinks.js")])

    def test_client_artifacts_and_scripts_match(self):
        self.assertEqual((ROOT / "mods" / JAR_NAME).read_bytes(),
                         (ROOT / "client-config/mods" / JAR_NAME).read_bytes())
        with ZipFile(ROOT / "mods" / JAR_NAME) as jar:
            self.assertIn("serverfixes/overhaul/Compat.class", jar.namelist())
            self.assertEqual(json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"], 15)
        for relative in ("kubejs/startup_scripts/bulk_storage.js", "kubejs/server_scripts/storage_drinks.js",
                         "config/easymagic-server.toml", "config/supplementaries-common.toml"):
            self.assertEqual((ROOT / "server-config" / relative).read_bytes(),
                             (ROOT / "client-config" / relative).read_bytes())
