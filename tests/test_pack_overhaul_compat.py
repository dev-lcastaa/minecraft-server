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
            self.assertIn("serverfixes/overhaul/BackroomsDeath.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/PhantomRest.class", jar.namelist())
            for relative in ("META-INF/coremods.json", "coremods/backrooms_death.js", "coremods/phantom_rest.js"):
                self.assertEqual(jar.read(relative), (SOURCE / relative).read_bytes())
            self.assertEqual(json.loads(jar.read("pack.mcmeta"))["pack"]["pack_format"], 15)
        for relative in ("kubejs/startup_scripts/bulk_storage.js", "kubejs/server_scripts/storage_drinks.js",
                         "config/easymagic-server.toml", "config/supplementaries-common.toml",
                         "config/mbackrooms/Mbackrooms-Config-Common.toml"):
            self.assertEqual((ROOT / "server-config" / relative).read_bytes(),
                             (ROOT / "client-config" / relative).read_bytes())

    def test_backrooms_death_preserves_inventory_extra_slots_and_exact_xp(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        stubs = {
            "net.minecraft.resources.ResourceLocation":
                'public record ResourceLocation(String namespace, String path) { '
                'public String m_135827_() {return namespace;} }',
            "net.minecraft.resources.ResourceKey":
                'public record ResourceKey<T>(ResourceLocation id) { public ResourceLocation m_135782_() {return id;} }',
            "net.minecraft.core.BlockPos": 'public record BlockPos(int x,int y,int z) {}',
            "net.minecraft.world.level.GameRules":
                'public class GameRules { public static class BooleanValue {} public static class Key<T> {} '
                'public static final Key<BooleanValue> f_46133_=new Key<>(), OTHER=new Key<>(); '
                'public boolean keep,other; public boolean m_46207_(Key<BooleanValue> key) {return key==f_46133_?keep:other;} }',
            "net.minecraft.world.level.Level":
                'public class Level { public static final net.minecraft.resources.ResourceKey<Level> f_46428_='
                'new net.minecraft.resources.ResourceKey<>(new net.minecraft.resources.ResourceLocation("minecraft","overworld")); '
                'public final net.minecraft.resources.ResourceKey<Level> dimension; public final GameRules rules; '
                'public Level(net.minecraft.resources.ResourceKey<Level> d,GameRules r) {dimension=d;rules=r;} '
                'public net.minecraft.resources.ResourceKey<Level> m_46472_() {return dimension;} '
                'public GameRules m_46469_() {return rules;} }',
            "net.minecraft.world.entity.Entity":
                'public class Entity { public net.minecraft.world.level.Level level; '
                'public net.minecraft.world.level.Level m_9236_() {return level;} }',
            "net.minecraft.world.entity.LivingEntity":
                'public class LivingEntity extends Entity { protected void m_5907_() {} }',
            "net.minecraft.world.item.ItemStack":
                'public record ItemStack(String id,int count,String nbt) { '
                'public static final ItemStack f_41583_=new ItemStack("air",0,""); }',
            "net.minecraft.nbt.CompoundTag":
                'public class CompoundTag { public Object value; public CompoundTag(Object v) {value=v;} }',
            "net.minecraft.world.entity.player.Inventory":
                'public class Inventory { public net.minecraft.world.item.ItemStack[] items=new net.minecraft.world.item.ItemStack[41]; '
                'public int dropped; public void m_36071_() {for(var item:items) if(item!=null) dropped++; '
                'java.util.Arrays.fill(items,null);} public void m_36006_(Inventory old) {items=old.items.clone();} }',
            "net.minecraft.world.entity.player.Player":
                'public class Player extends net.minecraft.world.entity.LivingEntity '
                'implements dev.fallingcloud.betterinventory.inv.LoadoutHolder { '
                'public Inventory f_36093_=new Inventory(); public int f_36078_,f_36079_,score; public float f_36080_; '
                'public boolean creative; public dev.fallingcloud.betterinventory.inv.PlayerLoadout loadout; '
                'public Inventory m_150109_() {return f_36093_;} public boolean m_5833_() {return creative;} '
                'public void m_36345_() {} public int m_36344_() {return score;} public void m_36397_(int s) {score=s;} '
                'public void betterinventory$setLoadout(dev.fallingcloud.betterinventory.inv.PlayerLoadout l) {loadout=l;} '
                'public void m_5907_() {} public int m_213860_() {return -1;} }',
            "net.minecraft.server.level.ServerPlayer":
                'public class ServerPlayer extends net.minecraft.world.entity.player.Player { '
                'public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> spawnDimension; '
                'public net.minecraft.core.BlockPos spawn; public int spawnChanges; '
                'public net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> m_8963_() {return spawnDimension;} '
                'public void m_9158_(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> d,'
                'net.minecraft.core.BlockPos p,float a,boolean forced,boolean notify) {spawnDimension=d;spawn=p;spawnChanges++;} '
                'public void m_9015_(ServerPlayer old,boolean alive) {} }',
            "dev.fallingcloud.betterinventory.inv.LoadoutHolder":
                'public interface LoadoutHolder {void betterinventory$setLoadout(PlayerLoadout loadout);}',
            "dev.fallingcloud.betterinventory.inv.handler.ItemStackHandler":
                'public class ItemStackHandler { public net.minecraft.world.item.ItemStack[] items=new net.minecraft.world.item.ItemStack[4]; '
                'public void setStackInSlot(int slot,net.minecraft.world.item.ItemStack stack) {items[slot]=stack;} }',
            "dev.fallingcloud.betterinventory.inv.PlayerLoadout":
                'public class PlayerLoadout { public net.minecraft.world.item.ItemStack[] gear=new net.minecraft.world.item.ItemStack[12]; '
                'public dev.fallingcloud.betterinventory.inv.handler.ItemStackHandler offhandStore='
                'new dev.fallingcloud.betterinventory.inv.handler.ItemStackHandler(); '
                'public int activeOffhand,lockedTool; public boolean dirty; '
                'public static PlayerLoadout existing(net.minecraft.world.entity.player.Player p) {return p.loadout;} '
                'public static PlayerLoadout of(net.minecraft.world.entity.player.Player p) {return p.loadout;} '
                'public net.minecraft.nbt.CompoundTag serializeNBT() {return new net.minecraft.nbt.CompoundTag(this);} '
                'public void deserializeNBT(net.minecraft.nbt.CompoundTag tag) {var old=(PlayerLoadout)tag.value; '
                'gear=old.gear.clone();offhandStore.items=old.offhandStore.items.clone();activeOffhand=old.activeOffhand;} }',
            "dev.fallingcloud.betterinventory.logic.PlayerHooks":
                'public class PlayerHooks {public static void onClone(net.minecraft.world.entity.player.Player old,'
                'net.minecraft.world.entity.player.Player replacement,boolean death) {}}',
        }
        fixture = """
import net.minecraft.resources.*;
import net.minecraft.world.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import dev.fallingcloud.betterinventory.inv.PlayerLoadout;
import dev.fallingcloud.betterinventory.logic.PlayerHooks;
import serverfixes.overhaul.BackroomsDeath;
class BackroomsRetentionTest {
  static void check(boolean value) {if(!value) throw new AssertionError();}
  static ServerPlayer player(ResourceKey<Level> dimension,GameRules rules) {
    var p=new ServerPlayer(); p.level=new Level(dimension,rules); p.spawnDimension=Level.f_46428_;
    p.spawn=new net.minecraft.core.BlockPos(10,65,20);p.loadout=new PlayerLoadout();return p;
  }
  public static void main(String[] args) {
    var rules=new GameRules();
    for(String level:new String[]{"level_zero","level_one","level_two","level_pools","level_stairs"}) {
      var dimension=new ResourceKey<Level>(new ResourceLocation("mbackrooms",level));
      var old=player(dimension,rules);
      for(int i=0;i<41;i++) old.f_36093_.items[i]=new ItemStack("slot"+i,64,"{custom:1}");
      for(int i=0;i<12;i++) old.loadout.gear[i]=new ItemStack("gear"+i,1,"{enchanted:1}");
      for(int i=0;i<4;i++) old.loadout.offhandStore.items[i]=new ItemStack("offhand"+i,1,"{custom:2}");
      old.loadout.activeOffhand=2;
      old.f_36078_=42;old.f_36079_=4547;old.f_36080_=0.625F;old.score=123;
      old.m_5907_();check(old.f_36093_.dropped==0 && old.f_36093_.items[40]!=null);
      check(old.m_213860_()==0);
      var replacement=player(Level.f_46428_,rules);
      replacement.m_9015_(old,false);
      check(java.util.Arrays.equals(old.f_36093_.items,replacement.f_36093_.items));
      check(replacement.f_36078_==42 && replacement.f_36079_==4547
          && replacement.f_36080_==0.625F && replacement.score==123);
      PlayerHooks.onClone(old,replacement,true);
      check(java.util.Arrays.equals(old.loadout.gear,replacement.loadout.gear));
      for(int i=0;i<4;i++) check(replacement.loadout.offhandStore.items[i].equals(
          i==2?ItemStack.f_41583_:old.loadout.offhandStore.items[i]));
      var bed=old.spawn;BackroomsDeath.prepareRespawn(old,false);
      check(old.spawn==bed && old.spawnChanges==0);
      old.spawnDimension=dimension;BackroomsDeath.prepareRespawn(old,true);
      check(old.spawnChanges==0);
      BackroomsDeath.prepareRespawn(old,false);
      check(old.spawnDimension.equals(Level.f_46428_) && old.spawn==null && old.spawnChanges==1);
      check(!rules.keep);
    }
    var outside=player(Level.f_46428_,rules);outside.f_36078_=42;
    outside.f_36093_.items[0]=new ItemStack("diamond",1,"");
    check(outside.m_213860_()==100);outside.m_5907_();check(outside.f_36093_.dropped==1);
    var replacement=player(Level.f_46428_,rules);replacement.m_9015_(outside,false);
    check(replacement.f_36078_==0 && replacement.f_36079_==0);
    check(!BackroomsDeath.protectedPlayer(new net.minecraft.world.entity.player.Player()));
    rules.keep=true;check(outside.m_213860_()==0);
    check(BackroomsDeath.keepInventory(rules,GameRules.f_46133_,outside));
    var protectedPlayer=player(new ResourceKey<>(new ResourceLocation("mbackrooms","level_zero")),rules);
    check(!BackroomsDeath.keepInventory(rules,GameRules.OTHER,protectedPlayer));
    System.out.println("Exact inventory, extra slots, XP and saved spawn retention passed");
  }
}
"""
        with tempfile.TemporaryDirectory(prefix="backrooms-death-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "BackroomsRetentionTest.java").write_text(fixture)
            jar_cp = str(ROOT / "mods" / JAR_NAME) + os.pathsep + cp
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17", "-proc:none",
                              "-cp", jar_cp, "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", cp, str(ROOT / "tests/BackroomsDeathCoremodTest.java"),
                              str(ROOT), str(folder)])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + jar_cp, "BackroomsRetentionTest"])

    def test_phantom_rest_counts_day_time_and_resets_everyone_after_sleep(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        self.run_checked(["java", "-cp", cp, str(ROOT / "tests/PhantomRestCoremodTest.java"), str(ROOT)])
        stubs = {
            "net.minecraft.resources.ResourceLocation": "public class ResourceLocation {}",
            "net.minecraft.stats.Stat": "public class Stat<T> { public final T value; public Stat(T v) {value=v;} }",
            "net.minecraft.stats.StatType":
                "public class StatType<T> { public Stat<T> m_12902_(T value) {return new Stat<>(value);} }",
            "net.minecraft.stats.Stats":
                "public class Stats { public static final net.minecraft.resources.ResourceLocation f_12992_="
                "new net.minecraft.resources.ResourceLocation(); public static final "
                "StatType<net.minecraft.resources.ResourceLocation> f_12988_=new StatType<>(); }",
            "net.minecraft.world.level.Level":
                "public class Level { public long dayTime; public long m_46468_() {return dayTime;} }",
            "net.minecraft.server.level.ServerLevel":
                "public class ServerLevel extends net.minecraft.world.level.Level { "
                "public java.util.List<ServerPlayer> players=new java.util.ArrayList<>(); "
                "public java.util.List<ServerPlayer> m_6907_() {return players;} }",
            "net.minecraft.world.entity.player.Player":
                "public class Player { public int rest; "
                "public void m_36220_(net.minecraft.resources.ResourceLocation s) {rest++;} "
                "public void m_36222_(net.minecraft.resources.ResourceLocation s,int n) {rest+=n;} }",
            "net.minecraft.server.level.ServerPlayer":
                "public class ServerPlayer extends net.minecraft.world.entity.player.Player { "
                "public net.minecraft.world.level.Level level; public net.minecraft.world.level.Level m_9236_() {return level;} "
                "public void m_7166_(net.minecraft.stats.Stat<?> s) "
                "{if(s.value==net.minecraft.stats.Stats.f_12992_) rest=0;} }",
        }
        fixture = """
import net.minecraft.server.level.*;
import net.minecraft.stats.Stats;
import serverfixes.overhaul.PhantomRest;
class PhantomRestBehaviorTest {
  static void check(boolean value) {if(!value) throw new AssertionError();}
  public static void main(String[] args) {
    var level=new ServerLevel();var sleeper=new ServerPlayer();var awake=new ServerPlayer();
    sleeper.level=level;awake.level=level;level.players.add(sleeper);level.players.add(awake);
    for(int tick=0;tick<9;tick++) {
      if(tick%3==0) level.dayTime++;
      PhantomRest.tickAwake(awake,Stats.f_12992_);
    }
    check(awake.rest==2);
    level.dayTime+=24000;PhantomRest.tickAwake(awake,Stats.f_12992_);check(awake.rest==3);
    level.dayTime-=100;PhantomRest.tickAwake(awake,Stats.f_12992_);check(awake.rest==3);
    sleeper.rest=50000;PhantomRest.sleepFinished(level);check(sleeper.rest==0 && awake.rest==0);
    var client=new net.minecraft.world.entity.player.Player();PhantomRest.tickAwake(client,Stats.f_12992_);
    check(client.rest==1);
    System.out.println("Phantom rest timing and sleep reset passed");
  }
}
"""
        with tempfile.TemporaryDirectory(prefix="phantom-rest-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "PhantomRestBehaviorTest.java").write_text(fixture)
            jar = ROOT / "mods" / JAR_NAME
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                              "-proc:none", "-cp", str(jar), "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + str(jar), "PhantomRestBehaviorTest"])
