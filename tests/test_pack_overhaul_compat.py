import importlib.util
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import unittest
from zipfile import ZipFile
import zlib

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/pack-overhaul-compat"
JAR_NAME = "pack-overhaul-compat-1.20.1-1.0.0.jar"


class PackOverhaulTest(unittest.TestCase):
    def run_checked(self, command):
        result = subprocess.run(command, cwd=ROOT, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        return result.stdout

    def test_zombification_brewing_effect_and_conversion(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = os.pathsep.join([str(ROOT / "mods" / JAR_NAME), module.classpath()])
        stubs = {
            "net.minecraftforge.registries.ForgeRegistries":
                "public class ForgeRegistries { public static final IForgeRegistry<?> MOB_EFFECTS=null, POTIONS=null; }",
            "net.minecraftforge.registries.DeferredRegister":
                "import java.util.function.Supplier; import net.minecraftforge.eventbus.api.IEventBus; "
                "public class DeferredRegister<T> { public static <T> DeferredRegister<T> create(IForgeRegistry<T> r,String id) "
                "{return new DeferredRegister<>();} public <I extends T> RegistryObject<I> register(String n,Supplier<I> s) "
                "{return new RegistryObject<>(s);} public void register(IEventBus b) {} }",
            "net.minecraftforge.registries.RegistryObject":
                "import java.util.function.Supplier; public class RegistryObject<T> { private final Supplier<T> supplier; "
                "private T value; public RegistryObject(Supplier<T> s) {supplier=s;} "
                "public T get() {if(value==null) value=supplier.get(); return value;} }",
            "net.minecraft.world.effect.MobEffect":
                "import net.minecraft.world.entity.LivingEntity; import net.minecraft.world.entity.ai.attributes.*; "
                "public class MobEffect { public double speed; public int hungerCalls, hungerAmplifier; "
                "protected MobEffect(MobEffectCategory c,int color) {} "
                "public MobEffect m_19472_(Attribute a,String uuid,double amount,AttributeModifier.Operation op) "
                "{speed=amount; return this;} public void m_6742_(LivingEntity e,int amp) {hungerCalls++; hungerAmplifier=amp;} "
                "public boolean m_6584_(int d,int a) {return false;} public void m_6386_(LivingEntity e,AttributeMap m,int a) {} }",
            "net.minecraft.world.effect.MobEffects":
                "public class MobEffects { public static final MobEffect f_19612_=new MobEffect(MobEffectCategory.HARMFUL,0); }",
            "net.minecraft.world.effect.MobEffectInstance":
                "public record MobEffectInstance(MobEffect effect,int duration) {}",
            "net.minecraft.world.entity.ai.attributes.Attributes":
                "public class Attributes { public static final Attribute f_22279_=new Attribute(); }",
            "net.minecraft.world.entity.ai.attributes.Attribute": "public class Attribute {}",
            "net.minecraft.world.entity.ai.attributes.AttributeMap": "public class AttributeMap {}",
            "net.minecraft.world.entity.ai.attributes.AttributeModifier":
                "public class AttributeModifier { public enum Operation { MULTIPLY_TOTAL } }",
            "net.minecraft.world.level.Level": "public class Level {}",
            "net.minecraft.server.level.ServerLevel":
                "import net.minecraft.world.level.Level; import net.minecraft.world.DifficultyInstance; "
                "import net.minecraft.core.BlockPos; import net.minecraft.world.entity.player.Player; "
                "public class ServerLevel extends Level { public int events; "
                "public DifficultyInstance m_6436_(BlockPos p) {return null;} "
                "public void m_5898_(Player p,int event,BlockPos pos,int data) {events++;} }",
            "net.minecraft.world.entity.LivingEntity":
                "import net.minecraft.nbt.CompoundTag; import net.minecraft.world.level.Level; "
                "import net.minecraft.server.level.ServerLevel; import net.minecraft.core.BlockPos; "
                "public class LivingEntity { public final CompoundTag data=new CompoundTag(); "
                "public Level level=new ServerLevel(); public boolean alive=true,baby; "
                "public CompoundTag getPersistentData() {return data;} public Level m_9236_() {return level;} "
                "public boolean m_6084_() {return alive;} public boolean m_6162_() {return baby;} "
                "public BlockPos m_20183_() {return null;} }",
            "net.minecraft.world.entity.Mob":
                "public class Mob extends LivingEntity { public Mob converted; public boolean keepEquipment; "
                "public <T extends Mob> T m_21406_(EntityType<T> type,boolean keep) "
                "{keepEquipment=keep; T result=type.create(); converted=result; return result;} "
                "public void m_6863_(boolean b) {baby=b;} }",
            "net.minecraft.world.entity.EntityType":
                "import java.util.function.Supplier; import net.minecraft.world.entity.monster.ZombieVillager; "
                "public class EntityType<T extends Mob> { private final Supplier<T> supplier; "
                "public EntityType(Supplier<T> s) {supplier=s;} public T create() {return supplier.get();} "
                "public static final EntityType<ZombieVillager> f_20530_=new EntityType<>(ZombieVillager::new); "
                "public static final EntityType<Mob> f_20531_=new EntityType<>(Mob::new), f_20500_=new EntityType<>(Mob::new); }",
            "net.minecraft.world.entity.monster.piglin.AbstractPiglin": "public class AbstractPiglin extends net.minecraft.world.entity.Mob {}",
            "net.minecraft.world.entity.monster.hoglin.Hoglin": "public class Hoglin extends net.minecraft.world.entity.Mob {}",
            "net.minecraft.world.entity.npc.VillagerData": "public class VillagerData {}",
            "net.minecraft.world.entity.ai.gossip.GossipContainer":
                "import com.mojang.serialization.DynamicOps; import net.minecraft.nbt.*; "
                "public class GossipContainer { public final CompoundTag data=new CompoundTag(); "
                "@SuppressWarnings(\"unchecked\") public <T> T m_262795_(DynamicOps<T> ops) {return (T)data;} }",
            "net.minecraft.world.item.trading.MerchantOffers":
                "import net.minecraft.nbt.CompoundTag; public class MerchantOffers { "
                "public final CompoundTag data=new CompoundTag(); public CompoundTag m_45388_() {return data;} }",
            "net.minecraft.world.entity.npc.Villager":
                "import net.minecraft.world.entity.Mob; import net.minecraft.world.entity.ai.gossip.GossipContainer; "
                "import net.minecraft.world.item.trading.MerchantOffers; "
                "public class Villager extends Mob { public final VillagerData profession=new VillagerData(); "
                "public final GossipContainer gossip=new GossipContainer(); public final MerchantOffers offers=new MerchantOffers(); "
                "public VillagerData m_7141_() {return profession;} public GossipContainer m_35517_() {return gossip;} "
                "public MerchantOffers m_6616_() {return offers;} public int m_7809_() {return 37;} }",
            "net.minecraft.world.entity.monster.ZombieVillager":
                "import net.minecraft.world.entity.*; import net.minecraft.world.entity.npc.VillagerData; "
                "import net.minecraft.world.level.ServerLevelAccessor; import net.minecraft.world.DifficultyInstance; "
                "import net.minecraft.nbt.*; public class ZombieVillager extends Mob { "
                "public VillagerData profession; public Tag gossip; public CompoundTag offers; public int xp; "
                "public SpawnGroupData m_6518_(ServerLevelAccessor l,DifficultyInstance d,MobSpawnType s,SpawnGroupData g,CompoundTag n) "
                "{return null;} public void m_34375_(VillagerData v) {profession=v;} public void m_34391_(Tag t) {gossip=t;} "
                "public void m_34411_(CompoundTag t) {offers=t;} public void m_34373_(int n) {xp=n;} }",
            "net.minecraftforge.event.ForgeEventFactory":
                "import net.minecraft.world.entity.*; import java.util.function.Consumer; "
                "public class ForgeEventFactory { public static boolean allowed=true; public static int conversions; "
                "public static boolean canLivingConvert(LivingEntity e,EntityType<? extends LivingEntity> t,Consumer<Integer> timer) "
                "{return allowed;} public static void onLivingConvert(LivingEntity s,LivingEntity t) {conversions++;} }",
            "net.minecraft.world.item.Item": "public class Item {}",
            "net.minecraft.world.item.PotionItem": "public class PotionItem extends Item {}",
            "net.minecraft.world.item.Items":
                "public class Items { public static final Item f_42589_=new PotionItem(), f_42736_=new PotionItem(), "
                "f_42739_=new PotionItem(), f_42681_=new Item(); }",
            "net.minecraft.world.item.ItemStack":
                "import net.minecraft.world.item.alchemy.Potion; import net.minecraft.nbt.CompoundTag; "
                "public class ItemStack { public static final ItemStack f_41583_=new ItemStack(new Item()); "
                "public final Item item; public Potion potion; public final CompoundTag data=new CompoundTag(); "
                "public ItemStack(Item i) {item=i;} public Item m_41720_() {return item;} "
                "public boolean m_150930_(Item i) {return item==i;} public ItemStack m_41777_() "
                "{var copy=new ItemStack(item); copy.potion=potion; copy.data.m_128391_(data); return copy;} }",
            "net.minecraft.world.item.alchemy.Potion":
                "import net.minecraft.world.effect.MobEffectInstance; "
                "public class Potion { public final MobEffectInstance[] effects; "
                "public Potion(MobEffectInstance... e) {effects=e;} }",
            "net.minecraft.world.item.alchemy.Potions":
                "public class Potions { public static final Potion f_43602_=new Potion(), f_43599_=new Potion(); }",
            "net.minecraft.world.item.alchemy.PotionUtils":
                "import net.minecraft.world.item.ItemStack; public class PotionUtils { "
                "public static Potion m_43579_(ItemStack s) {return s.potion;} "
                "public static ItemStack m_43549_(ItemStack s,Potion p) {s.potion=p; return s;} }",
        }
        # The converted villager's vanilla initialization accepts a ServerLevelAccessor.
        stubs["net.minecraft.server.level.ServerLevel"] = stubs["net.minecraft.server.level.ServerLevel"].replace(
            "extends Level {", "extends Level implements net.minecraft.world.level.ServerLevelAccessor {")
        stubs["net.minecraft.world.level.ServerLevelAccessor"] = "public interface ServerLevelAccessor {}"
        fixture = """
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.hoglin.Hoglin;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.ForgeEventFactory;
import serverfixes.overhaul.Zombification;
class ZombificationTest {
    static void check(boolean condition,String message) {if(!condition) throw new AssertionError(message);}
    static void tick(Zombification effect,LivingEntity entity,int count) {
        for(int i=0;i<count;i++) effect.m_6742_(entity,0);
    }
    public static void main(String[] args) {
        var effect=(Zombification)Zombification.EFFECT.get();
        check(effect.speed==-0.15, "Slowness I must reduce movement speed by 15 percent");
        check(effect.m_6584_(1200,0), "Effect must tick every game tick");
        check(Zombification.POTION.get().effects[0].duration()==1200, "Potion must last one minute");
        var recipe=new Zombification.Recipe();
        var head=new ItemStack(Items.f_42681_);
        for(var bottle:new Item[]{Items.f_42589_,Items.f_42736_,Items.f_42739_}) {
            var awkward=PotionUtils.m_43549_(new ItemStack(bottle),Potions.f_43602_);
            awkward.data.m_128359_("custom","preserved");
            var output=recipe.getOutput(awkward,head);
            check(output.item==bottle && output.potion==Zombification.POTION.get(), "Wrong brewing output");
            check(output.data.m_128461_("custom").equals("preserved"), "Brewing lost custom NBT");
            check(awkward.potion==Potions.f_43602_ && output!=awkward, "Brewing mutated input");
            check(Zombification.hasGlint(output) && !Zombification.hasGlint(awkward), "Potion-specific glint");
            var water=PotionUtils.m_43549_(new ItemStack(bottle),Potions.f_43599_);
            check(recipe.getOutput(water,head)==ItemStack.f_41583_, "Water must not skip nether wart");
            check(recipe.getOutput(awkward,new ItemStack(new Item()))==ItemStack.f_41583_, "Wrong ingredient accepted");
        }
        check(recipe.getOutput(PotionUtils.m_43549_(new ItemStack(new Item()),Potions.f_43602_),head)
            ==ItemStack.f_41583_, "Non-potion accepted");
        check(!Zombification.hasGlint(PotionUtils.m_43549_(new ItemStack(new Item()),Zombification.POTION.get())),
            "Non-potion acquired glint");
        var villager=new Villager(); villager.baby=true;
        tick(effect,villager,199);
        check(villager.converted==null, "Converted before ten seconds");
        tick(effect,villager,1);
        var zombie=(ZombieVillager)villager.converted;
        check(zombie!=null && zombie.baby && villager.keepEquipment, "Conversion or baby/equipment preservation failed");
        check(zombie.profession==villager.profession && zombie.gossip==villager.gossip.data
            && zombie.offers==villager.offers.data && zombie.xp==37, "Lost villager curing data");
        check(MobEffects.f_19612_.hungerAmplifier==4, "Hunger V must use amplifier four");
        for(var mob:new Mob[]{new AbstractPiglin(),new Hoglin()}) {
            tick(effect,mob,200); check(mob.converted!=null, "Supported mob did not convert");
        }
        var pigOrOtherMob=new Mob();
        tick(effect,pigOrOtherMob,1200);
        check(pigOrOtherMob.converted==null, "Unsupported mob converted");
        var interrupted=new Villager();
        tick(effect,interrupted,150);
        effect.m_6386_(interrupted,new AttributeMap(),0);
        tick(effect,interrupted,199);
        check(interrupted.converted==null, "Effect removal did not reset timer");
        tick(effect,interrupted,1); check(interrupted.converted!=null,"Reapplied effect never converted");
        var cancelled=new Villager();
        ForgeEventFactory.allowed=false;
        tick(effect,cancelled,200);
        check(cancelled.converted==null,"Ignored Forge conversion veto");
        ForgeEventFactory.allowed=true;
        tick(effect,cancelled,1); check(cancelled.converted!=null,"Conversion never retried");
        var client=new Villager(); client.level=new Level();
        int hungerCalls=MobEffects.f_19612_.hungerCalls;
        tick(effect,client,200);
        check(client.converted==null && hungerCalls==MobEffects.f_19612_.hungerCalls,"Client applied server effects");
        var dead=new Villager(); dead.alive=false;
        tick(effect,dead,200); check(dead.converted==null,"Dead mob converted");
    }
}
"""
        with tempfile.TemporaryDirectory(prefix="zombification-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "ZombificationTest.java").write_text(fixture)
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                              "-cp", cp, "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + cp, "ZombificationTest"])

    def test_zombification_resources_are_packaged_on_both_sides(self):
        server_jar = ROOT / "mods" / JAR_NAME
        self.assertEqual(server_jar.read_bytes(), (ROOT / "client-config/mods" / JAR_NAME).read_bytes())
        with ZipFile(server_jar) as jar:
            lang = json.loads(jar.read("assets/pack_overhaul_compat/lang/en_us.json"))
            for item in ("potion", "splash_potion", "lingering_potion"):
                self.assertIn("Zombification", lang[f"item.minecraft.{item}.effect.zombification"])
            icon = jar.read("assets/pack_overhaul_compat/textures/mob_effect/zombification.png")
            self.assertEqual(icon[:8], b"\x89PNG\r\n\x1a\n")
            self.assertEqual(struct.unpack(">II", icon[16:24]), (16, 16))
            compressed = bytearray()
            offset = 8
            while offset < len(icon):
                size = struct.unpack(">I", icon[offset:offset + 4])[0]
                kind = icon[offset + 4:offset + 8]
                data = icon[offset + 8:offset + 8 + size]
                if kind == b"IDAT":
                    compressed.extend(data)
                offset += size + 12
            pixels = zlib.decompress(compressed)
            self.assertEqual(len(pixels), 16 * (1 + 16 * 4))
            self.assertEqual(pixels[1:65], bytes(64), "Icon border should be transparent")
            self.assertGreater(len(set(pixels)), 4, "Icon must contain visible pixel art")

    def test_actual_coremod_targets_and_guarded_changes(self):
        coremods = json.loads((SOURCE / "META-INF/coremods.json").read_text())
        self.assertEqual(coremods["copper_pot_slots"], "coremods/copper_pot_slots.js")
        self.assertEqual(list(coremods.values()).count("coremods/copper_pot_slots.js"), 1)
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        cp = os.pathsep.join([cp, str(ROOT / "mods" / JAR_NAME)])
        self.run_checked(["java", "-cp", cp, str(ROOT / "tests/PackOverhaulCoremodTest.java"), str(ROOT)])

    def test_create_vault_reads_only_an_available_controller_chunk(self):
        stubs = {
            "net.minecraft.core.BlockPos":
                "public record BlockPos(int m_123341_, int y, int m_123343_) {}",
            "net.minecraft.core.SectionPos":
                "public class SectionPos { public static int m_123171_(int coord) {return coord >> 4;} }",
            "net.minecraft.world.level.block.entity.BlockEntity": "public class BlockEntity {}",
            "net.minecraft.world.level.Level":
                "import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity; "
                "public class Level { public final BlockEntity entity = new BlockEntity(); "
                "public BlockEntity m_7702_(BlockPos pos) {return entity;} }",
            "net.minecraft.server.level.ServerLevel":
                "import net.minecraft.core.BlockPos; import net.minecraft.world.level.Level; "
                "import net.minecraft.world.level.block.entity.BlockEntity; "
                "public class ServerLevel extends Level { public final ServerChunkCache cache = new ServerChunkCache(); "
                "public ServerChunkCache m_7726_() {return cache;} "
                "public boolean m_151570_(BlockPos pos) {return pos.y() >= 320;} "
                'public BlockEntity m_7702_(BlockPos pos) {throw new AssertionError("Blocking lookup");} }',
            "net.minecraft.server.level.ServerChunkCache":
                "import net.minecraft.world.level.chunk.LevelChunk; "
                "public class ServerChunkCache { public LevelChunk chunk; public int lookups; "
                "public LevelChunk m_7131_(int x, int z) {lookups++; return x == -2 && z == 2 ? chunk : null;} }",
            "net.minecraft.world.level.chunk.LevelChunk":
                "import net.minecraft.core.BlockPos; import net.minecraft.world.level.block.entity.BlockEntity; "
                "public class LevelChunk { public enum EntityCreationType { IMMEDIATE } "
                "public final BlockEntity entity = new BlockEntity(); public BlockPos queried; "
                "public BlockEntity m_5685_(BlockPos pos, EntityCreationType type) {queried = pos; return entity;} }",
        }
        fixture = """
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import serverfixes.overhaul.VaultController;
class VaultControllerTest {
    public static void main(String[] args) {
        var server = new ServerLevel();
        var pos = new BlockPos(-17, 64, 47);
        if (VaultController.getBlockEntityIfLoaded(server, pos) != null || server.cache.lookups != 1)
            throw new AssertionError("An unavailable controller must not load its chunk");
        var chunk = server.cache.chunk = new LevelChunk();
        if (VaultController.getBlockEntityIfLoaded(server, pos) != chunk.entity || !pos.equals(chunk.queried))
            throw new AssertionError("The next lookup must find the newly loaded controller");
        if (VaultController.getBlockEntityIfLoaded(server, new BlockPos(-17, 320, 47)) != null)
            throw new AssertionError("A controller outside the build height must remain unavailable");
        var client = new Level();
        if (VaultController.getBlockEntityIfLoaded(client, pos) != client.entity)
            throw new AssertionError("Non-server levels must keep the normal lookup");
    }
}
"""
        with tempfile.TemporaryDirectory(prefix="vault-controller-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "VaultControllerTest.java").write_text(fixture)
            jar = ROOT / "mods" / JAR_NAME
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                              "-cp", str(jar), "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + str(jar), "VaultControllerTest"])

    def test_carried_render_restores_saved_health_without_healing_or_editing_nbt(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = os.pathsep.join([str(ROOT / "mods" / JAR_NAME), module.classpath()])
        stubs = {
            "net.minecraft.world.level.Level":
                "public class Level { public boolean f_46443_ = true; }",
            "net.minecraft.world.entity.Entity":
                "import net.minecraft.world.level.Level; public class Entity { "
                "public final Level level = new Level(); public Level m_9236_() {return level;} }",
            "net.minecraft.world.entity.ai.attributes.AttributeMap":
                "import net.minecraft.nbt.ListTag; public class AttributeMap { public float max = 8; "
                "public void m_22168_(ListTag tags) {max = (float) tags.m_128728_(0).m_128459_(\"Base\");} }",
            "net.minecraft.world.entity.LivingEntity":
                "import net.minecraft.world.entity.ai.attributes.AttributeMap; "
                "public class LivingEntity extends Entity { public final AttributeMap attributes = new AttributeMap(); "
                "public float health = 8; public AttributeMap m_21204_() {return attributes;} "
                "public void m_21153_(float health) {this.health = Math.max(0, Math.min(health, attributes.max));} }",
        }
        fixture = """
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import serverfixes.overhaul.CarriedEntityHealth;
class CarriedEntityHealthTest {
    public static void main(String[] args) {
        var saved = new CompoundTag();
        var maxHealth = new CompoundTag();
        maxHealth.m_128359_("Name", "minecraft:generic.max_health");
        maxHealth.m_128347_("Base", 40);
        var attributes = new ListTag();
        attributes.add(maxHealth);
        saved.m_128365_("Attributes", attributes);
        saved.m_128350_("Health", 40);
        saved.m_128359_("mode", "docile");
        var before = saved.m_6426_();
        var healthy = new LivingEntity();
        if (CarriedEntityHealth.restore(healthy, saved) != healthy || healthy.health != 40
                || healthy.attributes.max != 40 || !saved.equals(before))
            throw new AssertionError("Healthy render must recover attributes before health, without editing saved NBT");
        saved.m_128350_("Health", 5);
        saved.m_128359_("mode", "incapacitated");
        before = saved.m_6426_();
        var injured = new LivingEntity();
        CarriedEntityHealth.restore(injured, saved);
        if (injured.health != 5 || injured.attributes.max != 40 || !saved.equals(before))
            throw new AssertionError("Genuine injuries and dog mode must survive");
        var server = new LivingEntity();
        server.level.f_46443_ = false;
        CarriedEntityHealth.restore(server, saved);
        if (server.health != 8 || server.attributes.max != 8)
            throw new AssertionError("Server entities must not change");
        var nonliving = new Entity();
        if (CarriedEntityHealth.restore(nonliving, saved) != nonliving)
            throw new AssertionError("Nonliving render changed");
        var missing = new LivingEntity();
        CarriedEntityHealth.restore(missing, new CompoundTag());
        CarriedEntityHealth.restore(missing, null);
        if (missing.health != 8 || missing.attributes.max != 8)
            throw new AssertionError("Absent optional NBT fields must not reset health");
    }
}
"""
        with tempfile.TemporaryDirectory(prefix="carried-health-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "CarriedEntityHealthTest.java").write_text(fixture)
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none",
                              "-cp", cp, "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + cp, "CarriedEntityHealthTest"])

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
  name.endsWith('SoftFluidStack')?{fromItem:stack=>stack.id==='farmersrespite:broken_drink'||stack.id==='mynethersdelight:strider_egg'?null:
   {getFirst:()=>({isEmpty:()=>false,getFoodProvider:()=>({isEmpty:()=>false})})}}:{DRINK:'DRINK'}},
 Item: {getTypeList:()=>Object.keys(drinks),of:id=>({id,getUseAnimation:()=>drinks[id][0], item:{
  hasCraftingRemainingItem:()=>drinks[id][1]!==null,
  getCraftingRemainingItem:()=>({isEmpty:()=>false,getItem:()=>drinks[id][1]})
 }})},
 console:{warn:message=>warnings.push(message),info:()=>{}}
};
drinks['mynethersdelight:strider_egg']=['DRINK',null];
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
            self.assertIn("serverfixes/overhaul/VillagerRestock.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/DogInventoryLink.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/LocatorBarSync.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/DogFood.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/EffectGrid.class", jar.namelist())
            self.assertIn("serverfixes/overhaul/EffectGridEmiPlugin.class", jar.namelist())
            for relative in ("META-INF/coremods.json", "coremods/backrooms_death.js", "coremods/phantom_rest.js",
                             "coremods/create_vault_controller.js", "coremods/villager_restock.js",
                             "coremods/raid_horn_volume.js", "coremods/carried_entity_health.js"):
                self.assertEqual(jar.read(relative), (SOURCE / relative).read_bytes())
            self.assertEqual(json.loads(jar.read("META-INF/coremods.json"))["create_vault_controller"],
                             "coremods/create_vault_controller.js")
            self.assertEqual(json.loads(jar.read("META-INF/coremods.json"))["villager_restock_limit"],
                             "coremods/villager_restock.js")
            self.assertEqual(json.loads(jar.read("META-INF/coremods.json"))["raid_horn_volume"],
                             "coremods/raid_horn_volume.js")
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

    def test_dog_inventory_button_targets_real_better_inventory_screen(self):
        source = (SOURCE / "src/serverfixes/overhaul/DogInventoryLink.java").read_text()
        screen = re.search(r'BETTER_INVENTORY_SCREEN = "([^"]+)"', source).group(1)
        button = re.search(r'DOG_INVENTORY_BUTTON = "([^"]+)"', source).group(1)
        x = int(re.search(r"int X = (\d+);", source).group(1))
        y = int(re.search(r"int Y = (\d+);", source).group(1))
        jars = {prefix: next((ROOT / "mods").glob(prefix + "*.jar")) for prefix in ("betterinventory-", "DoggyTalentsNext-")}
        javap = ["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-constants", "-cp"]
        self.assertIn("class " + screen + " extends net.minecraft.client.gui.screens.inventory.AbstractContainerScreen",
                      self.run_checked(javap + [str(jars["betterinventory-"]), screen]))
        self.assertIn("public " + button + "(int, int, net.minecraft.client.gui.screens.Screen);",
                      self.run_checked(javap + [str(jars["DoggyTalentsNext-"]), button]))
        layout = self.run_checked(javap + [str(jars["betterinventory-"]), "dev.fallingcloud.betterinventory.BetterInventoryLayout"])
        value = lambda name: int(re.search(rf"int {name} = (\d+);", layout).group(1))
        # DTN's button is 13x10; keep it inside the screen, right of settings and above the side tabs.
        self.assertGreaterEqual(x, value("SETTINGS_X") + value("SETTINGS_SIZE"))
        self.assertLessEqual(x + 13, value("IMAGE_W"))
        self.assertLessEqual(y + 10, value("SIDE_TAB_Y"))
        compat = (SOURCE / "src/serverfixes/overhaul/Compat.java").read_text()
        self.assertIn("FMLEnvironment.dist == Dist.CLIENT", compat)
        self.assertIn("DogInventoryLink::onScreenInit", compat)

    def test_dog_food_does_not_block_normal_dog_interactions(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        dtn = next((ROOT / "mods").glob("DoggyTalentsNext-*.jar"))
        cp = os.pathsep.join([str(ROOT / "mods" / JAR_NAME), str(dtn), cp])
        stubs = {
            "net.minecraft.resources.ResourceLocation":
                'public record ResourceLocation(String namespace, String path) {}',
            "net.minecraft.tags.TagKey": 'public class TagKey<T> {}',
            "net.minecraft.tags.ItemTags":
                'public class ItemTags { public static TagKey<net.minecraft.world.item.Item> '
                'create(net.minecraft.resources.ResourceLocation id) {return new TagKey<>();} }',
            "net.minecraft.world.InteractionHand": 'public enum InteractionHand { MAIN_HAND, OFF_HAND }',
            "net.minecraft.world.InteractionResult":
                'public enum InteractionResult { SUCCESS, PASS, FAIL; public boolean m_19080_() {return this==SUCCESS;} }',
            "net.minecraft.world.level.Level":
                'public class Level { public boolean f_46443_; public Level(boolean client) {f_46443_=client;} }',
            "net.minecraft.world.entity.Entity":
                'public class Entity { public net.minecraft.world.level.Level level; public int f_19797_; '
                'public net.minecraft.world.level.Level m_9236_() {return level;} }',
            "net.minecraft.world.entity.LivingEntity": 'public class LivingEntity extends Entity {}',
            "net.minecraft.world.entity.player.Player":
                'public class Player extends net.minecraft.world.entity.LivingEntity { '
                'public net.minecraft.world.item.ItemStack stack; public boolean sneaking; '
                'public Player(net.minecraft.world.item.ItemStack s, boolean n) {stack=s;sneaking=n;} '
                'public net.minecraft.world.item.ItemStack m_21120_(net.minecraft.world.InteractionHand hand) {return stack;} '
                'public boolean m_6144_() {return sneaking;} }',
            "net.minecraft.world.entity.ai.navigation.PathNavigation":
                'public class PathNavigation { public void m_26573_() {} }',
            "net.minecraft.world.food.FoodProperties": 'public class FoodProperties {}',
            "net.minecraft.world.item.Item":
                'public class Item { private final net.minecraft.world.food.FoodProperties food; '
                'public Item(net.minecraft.world.food.FoodProperties value) {food=value;} '
                'public net.minecraft.world.food.FoodProperties m_41473_() {return food;} }',
            "net.minecraft.world.item.Items": 'public class Items { public static final Item f_42398_=new Item(null); }',
            "net.minecraft.world.item.ItemStack":
                'public class ItemStack { private final Item item; private final boolean tagged; '
                'public ItemStack(Item i, boolean t) {item=i;tagged=t;} public Item m_41720_() {return item;} '
                'public boolean m_204117_(net.minecraft.tags.TagKey<Item> tag) {return tagged;} }',
            "doggytalents.api.inferface.AbstractDog":
                'public class AbstractDog extends net.minecraft.world.entity.LivingEntity { public boolean defeated; '
                'public boolean isDefeated() {return defeated;} '
                'public java.util.List<IDogFoodHandler> getFoodHandlers() {return java.util.List.of();} }',
            "doggytalents.common.entity.DogHungerManager":
                'public class DogHungerManager { private float hungerTick; private int saturation; }',
            "doggytalents.common.entity.DogIncapacitatedMananger":
                'public class DogIncapacitatedMananger { public net.minecraft.world.InteractionResult interact('
                'net.minecraft.world.item.ItemStack s, net.minecraft.world.entity.player.Player p, '
                'net.minecraft.world.InteractionHand h) {return net.minecraft.world.InteractionResult.FAIL;} }',
            "doggytalents.client.screen.DogNewInfoScreen.DogNewInfoScreen":
                'public class DogNewInfoScreen { public static int opens; '
                'public static void open(doggytalents.common.entity.Dog dog) {opens++;} }',
            "doggytalents.client.screen.DogNewInfoScreen.screen.DogCannotInteractWithScreen":
                'public class DogCannotInteractWithScreen { public static void open(doggytalents.common.entity.Dog dog) {} }',
            "doggytalents.common.entity.Dog": """
import doggytalents.api.inferface.AbstractDog;
import doggytalents.api.inferface.IDogAlteration;
import java.util.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
public class Dog extends AbstractDog {
  private final DogHungerManager hungerManager = new DogHungerManager();
  private final List<IDogAlteration> alterations = new ArrayList<>();
  public final DogIncapacitatedMananger incapacitatedMananger = new DogIncapacitatedMananger();
  public final PathNavigation f_21344_ = new PathNavigation();
  public boolean allowed=true, sitting, f_20899_;
  public int lastOrderedToSitTick;
  public Dog(boolean client) {level=new Level(client);}
  public boolean canInteract(LivingEntity player) {return allowed && !defeated;}
  public boolean isProtesting() {return false;}
  public boolean m_21824_() {return true;}
  public boolean m_21827_() {return sitting;}
  public void m_21839_(boolean value) {sitting=value;}
  public void m_6710_(LivingEntity target) {}
  private void checkAndDoBackFlip() {}
  private void displayToastIfNoPermission(Player p) {}
  public InteractionResult m_6071_(Player p, InteractionHand h) {throw new AssertionError();}
  private Optional<InteractionResult> handleAlterationsAndOtherHandlers(Player p, ItemStack s, InteractionHand h) {
    throw new AssertionError();
  }
  private InteractionResult handleOpenDogScreen(Player p) {throw new AssertionError();}
  private InteractionResult handleOpenDogScreenDedicated(Player p, ItemStack s) {throw new AssertionError();}
  private InteractionResult handleDogSitStand(Player p) {throw new AssertionError();}
  private InteractionResult handleTameDogIfNotTamed(Player p, ItemStack s, InteractionHand h) {return InteractionResult.PASS;}
  private InteractionResult dogCheckAndRidePlayer(Player p, ItemStack s) {return InteractionResult.PASS;}
  private InteractionResult handleSetWolfArmor(Player p, ItemStack s) {return InteractionResult.PASS;}
  private InteractionResult handleRepairWolfArmor(Player p, ItemStack s) {return InteractionResult.PASS;}
  private InteractionResult handleUnsetWolfArmor(Player p, ItemStack s, InteractionHand h) {return InteractionResult.PASS;}
  private InteractionResult handleBreeding(Player p, InteractionHand h, ItemStack s) {return InteractionResult.PASS;}
}
""",
        }
        with tempfile.TemporaryDirectory(prefix="dog-interaction-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                              "-proc:none", "-cp", cp, "-d", str(folder), *map(str, folder.rglob("*.java")),
                              str(ROOT / "tests/DogFoodInteractionTest.java")])
            runtime = str(folder) + os.pathsep + cp
            self.run_checked(["java", "-cp", runtime, "DogFoodInteractionTest", str(dtn), str(folder)])
            output = self.run_checked(["java", "-cp", runtime, "DogFoodInteractionTest"])
            self.assertIn("Dog menu, sit/stand, item and food interactions passed", output)

    def test_dogs_eat_only_dog_safe_delight_foods(self):
        tag = ROOT / "server-config/new-world/datapacks/modpack-fixes/data/serverfixes/tags/items/dog_food.json"
        foods = {value["id"] for value in json.loads(tag.read_text())["values"]}
        for food in ("butchersdelightfoods:cooked_ham", "butchersdelightfoods:cookedbeefribs",
                     "farmersdelight:beef_stew", "farmersdelight:dog_food", "miners_delight:bone_broth_cup"):
            self.assertIn(food, foods)
        # Alliums, chocolate, sweets, spice and monster parts are unsafe even with meat.
        for food in ("farmersdelight:hamburger", "farmersdelight:fish_stew", "abnormals_delight:chocolate_cake_slice",
                     "farmersdelight:honey_glazed_ham", "mynethersdelight:spicy_curry",
                     "dungeonsdelight:spider_meat", "delightful:salmonberries", "delightful:cactus_steak"):
            self.assertNotIn(food, foods)
        spec = importlib.util.spec_from_file_location("dog_food_build", ROOT / "tools/dog-food/build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        self.assertEqual(sorted(foods), module.dog_foods(), "rerun tools/dog-food/build.py")

        dtn = str(next((ROOT / "mods").glob("DoggyTalentsNext-*.jar")))
        javap = ["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-p", "-cp", dtn]
        self.assertIn("private static final java.util.List<doggytalents.api.inferface.IDogFoodHandler> commonHandlers;",
                      self.run_checked(javap + ["doggytalents.api.feature.FoodHandler"]))
        self.assertIn("private final doggytalents.common.entity.DogHungerManager hungerManager;",
                      self.run_checked(javap + ["doggytalents.common.entity.Dog"]))
        manager = self.run_checked(javap + ["doggytalents.common.entity.DogHungerManager"])
        self.assertIn("private float hungerTick;", manager)
        self.assertIn("private int saturation;", manager)
        compat = (SOURCE / "src/serverfixes/overhaul/Compat.java").read_text()
        self.assertIn('ModList.get().isLoaded("doggytalents")', compat)
        self.assertIn("DogFood::onLivingTick", compat)

    def test_inventory_effects_stack_beside_the_panel_and_clear_emi(self):
        emi = str(next((ROOT / "mods").glob("emi-*forge.jar")))
        javap = ["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-cp", emi]
        self.assertIn("public static dev.emi.emi.config.EffectLocation effectLocation;",
                      self.run_checked(javap + ["dev.emi.emi.config.EmiConfig"]))
        self.assertIn("HIDDEN;", self.run_checked(javap + ["dev.emi.emi.config.EffectLocation"]))
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = os.pathsep.join([str(ROOT / "mods" / JAR_NAME), module.classpath()])
        plugin = self.run_checked(["java", "-m", "jdk.jdeps/com.sun.tools.javap.Main", "-v", "-cp", cp,
                                   "serverfixes.overhaul.EffectGridEmiPlugin"])
        self.assertIn("Ldev/emi/emi/api/EmiEntrypoint;", plugin)
        self.assertIn("addExclusionArea", plugin)
        fixture = """
import serverfixes.overhaul.EffectGrid;
class EffectGridTest {
  static void check(boolean value, String message) {if (!value) throw new AssertionError(message);}
  public static void main(String[] args) throws Exception {
    var slots = EffectGrid.class.getDeclaredMethod("slots", int.class, int.class, int.class, int.class, int.class);
    slots.setAccessible(true);
    // {screen width, panel left}: roomy, one column of room on the right, none on the right.
    for (int[] screen : new int[][] {{640, 232}, {380, 176}, {360, 180}}) {
      int width = screen[0], left = screen[1], top = 40;
      int[][] cells = (int[][]) slots.invoke(null, left, top, 176, 166, width);
      check(cells.length >= 6, "room for a full column " + width);
      boolean right = cells[0][0] >= left + 176;
      check(right == (width >= left + 176 + 2 + 24), "right side when it fits " + width);
      for (int i = 0; i < cells.length; i++) {
        int x = cells[i][0], y = cells[i][1];
        check(x + 24 <= left || x >= left + 176, "beside the panel, not on it " + width);
        check(y >= top && y + 24 <= top + 166, "level with the panel, never above it " + width);
        check(x >= 0 && x + 24 <= width, "on screen " + width);
        if (i > 0 && y > cells[i - 1][1]) check(x == cells[i - 1][0], "stacked in a column " + width);
        for (int j = 0; j < i; j++)
          check(Math.abs(x - cells[j][0]) >= 25 || Math.abs(y - cells[j][1]) >= 25, "overlap " + width);
      }
      check(cells[1][0] == cells[0][0] && cells[1][1] == cells[0][1] + 25, "fills top-down " + width);
    }
  }
}
"""
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "EffectGridTest.java"
            path.write_text(fixture)
            self.run_checked(["java", "-cp", cp, str(path)])
        compat = (SOURCE / "src/serverfixes/overhaul/Compat.java").read_text()
        for listener in ("EffectGrid::onScreenInit", "EffectGrid::onScreenClosing", "EffectGrid::onRenderPre",
                         "EffectGrid::onVanillaEffects", "EffectGrid::onRenderPost"):
            self.assertIn(listener, compat)

    def test_locator_bar_pushes_moving_player_waypoints(self):
        waypoints = "com.blackgear.vanillabackport.common.api.modules.waypoints."
        stubs = {
            "net.minecraft.world.phys.Vec3": "public record Vec3(double x, double y, double z) {}",
            "net.minecraft.world.level.Level": "public class Level {}",
            "net.minecraft.server.level.ServerLevel": "public class ServerLevel extends net.minecraft.world.level.Level {}",
            "net.minecraft.world.entity.player.Player": "public class Player {}",
            "net.minecraft.server.level.ServerPlayer":
                "public class ServerPlayer extends net.minecraft.world.entity.player.Player implements "
                + waypoints + "WaypointTransmitter { public net.minecraft.world.phys.Vec3 pos; "
                "public ServerLevel level; public net.minecraft.world.level.Level m_9236_() {return level;} "
                "public net.minecraft.world.phys.Vec3 m_20182_() {return pos;} }",
            "net.minecraftforge.event.TickEvent":
                "public class TickEvent { public enum Phase {START, END} public Phase phase; "
                "public static class PlayerTickEvent extends TickEvent { "
                "public net.minecraft.world.entity.player.Player player; } }",
            waypoints + "WaypointTransmitter": "public interface WaypointTransmitter {}",
            waypoints + "ServerWaypointManager":
                "public class ServerWaypointManager { public static int updates; "
                "static final ServerWaypointManager INSTANCE=new ServerWaypointManager(); "
                "public static ServerWaypointManager get(net.minecraft.server.level.ServerLevel l) {return INSTANCE;} "
                "public void updateWaypoint(WaypointTransmitter w) {updates++;} }",
        }
        fixture = """
import net.minecraft.server.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import com.blackgear.vanillabackport.common.api.modules.waypoints.ServerWaypointManager;
import serverfixes.overhaul.LocatorBarSync;
class LocatorBarBehaviorTest {
  static void check(boolean value) {if(!value) throw new AssertionError(ServerWaypointManager.updates);}
  static void tick(ServerPlayer player, TickEvent.Phase phase) {
    var event=new TickEvent.PlayerTickEvent();event.player=player;event.phase=phase;LocatorBarSync.onPlayerTick(event);
  }
  public static void main(String[] args) {
    var player=new ServerPlayer();player.level=new ServerLevel();player.pos=new Vec3(0,64,0);
    tick(player,TickEvent.Phase.END);check(ServerWaypointManager.updates==1);
    tick(player,TickEvent.Phase.END);check(ServerWaypointManager.updates==1);
    player.pos=new Vec3(500,64,0);tick(player,TickEvent.Phase.START);check(ServerWaypointManager.updates==1);
    tick(player,TickEvent.Phase.END);check(ServerWaypointManager.updates==2);
    System.out.println("Locator Bar movement sync passed");
  }
}
"""
        with tempfile.TemporaryDirectory(prefix="locator-bar-test-") as temporary:
            folder = Path(temporary)
            for name, body in stubs.items():
                path = folder / (name.replace(".", "/") + ".java")
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text("package " + name.rsplit(".", 1)[0] + "; " + body)
            (folder / "LocatorBarBehaviorTest.java").write_text(fixture)
            jar = ROOT / "mods" / JAR_NAME
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17", "-target", "17",
                              "-proc:none", "-cp", str(jar), "-d", str(folder), *map(str, folder.rglob("*.java"))])
            self.run_checked(["java", "-cp", str(folder) + os.pathsep + str(jar), "LocatorBarBehaviorTest"])
        with ZipFile(ROOT / "mods/VanillaBackport-forge-1.20.1-1.2.2.jar") as jar:
            self.assertIn(waypoints.replace(".", "/") + "ServerWaypointManager.class", jar.namelist())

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

    def test_herobrine_letters_are_rare_and_fall_back_to_signs(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        output = self.run_checked(["java", "-cp", cp, str(ROOT / "tests/HerobrineLettersCoremodTest.java"), str(ROOT)])
        self.assertIn("Herobrine letter gate verified", output)
        with ZipFile(ROOT / "mods" / JAR_NAME) as jar:
            self.assertIn("serverfixes/overhaul/HerobrineLetters.class", jar.namelist())
            self.assertEqual(json.loads(jar.read("META-INF/coremods.json"))["herobrine_letters"],
                             "coremods/herobrine_letters.js")

    def test_ore_grinder_exposes_sided_hopper_handlers(self):
        spec = importlib.util.spec_from_file_location("overhaul_build", SOURCE / "build.py")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        cp = module.classpath()
        self.assertIsNotNone(cp, "Forge SRG libraries required")
        cp = os.pathsep.join([cp, str(ROOT / "mods" / JAR_NAME),
                              str(ROOT / "mods/villagersplus-forge-mc1.20.1-4.1.1.jar")])
        with tempfile.TemporaryDirectory(prefix="grinder-hoppers-test-") as classes:
            self.run_checked(["java", "-m", "jdk.compiler/com.sun.tools.javac.Main", "-proc:none", "-nowarn",
                              "-cp", cp, "-d", classes, str(ROOT / "tests/GrinderHoppersCoremodTest.java")])
            output = self.run_checked(["java", "-cp", os.pathsep.join([classes, cp]),
                                       "GrinderHoppersCoremodTest", str(ROOT)])
        self.assertIn("Ore grinder sided hopper handlers passed", output)
