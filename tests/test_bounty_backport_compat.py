import importlib.util
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import struct
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "tools/bounty-backport-compat"
PACK = ROOT / "server-config/new-world/datapacks/bounty-backport-compat"
spec = importlib.util.spec_from_file_location("bounty_build", SOURCE / "build.py")
build = importlib.util.module_from_spec(spec)
spec.loader.exec_module(build)


class BountyBackportCompatTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.data, cls.models, cls.classes, cls.mods, cls.blocks = build.resources()
        cls.coverage = json.loads((SOURCE / "coverage.json").read_text())

    def test_built_and_client_resources_match_sources_and_datapack(self):
        server = ROOT / "mods" / build.JAR_NAME
        self.assertEqual(server.read_bytes(), (ROOT / "client-config/mods" / build.JAR_NAME).read_bytes())
        with ZipFile(server) as jar:
            expected = {"pack.mcmeta": (SOURCE / "pack.mcmeta").read_bytes()}
            expected.update({p.relative_to(SOURCE).as_posix(): p.read_bytes()
                             for folder in ("META-INF", "coremods")
                             for p in (SOURCE / folder).rglob("*") if p.is_file()})
            expected.update({p.relative_to(SOURCE).as_posix(): p.read_bytes()
                             for p in (SOURCE / "data").rglob("*.json")})
            bridge = "serverfixes/bounties/BountyTradeBridge.class"
            self.assertIn(bridge, jar.namelist())
            expected[bridge] = jar.read(bridge)
            self.assertEqual(struct.unpack(">IHH", jar.read(bridge)[:8])[2], 61)
            self.assertEqual(set(jar.namelist()), set(expected))
            for name, content in expected.items():
                self.assertEqual(jar.read(name), content, name)
                if name.startswith("data/") or name == "pack.mcmeta":
                    self.assertEqual((PACK / name).read_bytes(), content, name)
        for folder in ("startup_scripts", "server_scripts"):
            script = Path(f"kubejs/{folder}/bounty_backport_compat.js")
            self.assertEqual((ROOT / "server-config" / script).read_bytes(),
                             (ROOT / "client-config" / script).read_bytes())
        config = Path("config/bountiful/bountiful.json")
        self.assertEqual((ROOT / "server-config" / config).read_bytes(),
                         (ROOT / "client-config" / config).read_bytes())

    def test_villager_trades_use_typed_java_map_bridge(self):
        script = (ROOT / "server-config/kubejs/startup_scripts/bounty_backport_compat.js").read_text()
        self.assertIn("BountyTradeBridge.append(event", script)
        self.assertNotIn("getTrades().get(2)", script)
        result = subprocess.run(
            ["java", "-cp", str(ROOT / "mods" / build.JAR_NAME),
             str(ROOT / "tests/BountyTradeBridgeTest.java")],
            cwd=ROOT, capture_output=True, text=True,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertIn("Bounty villager trade bridge passed", result.stdout)

    def test_every_native_decree_has_additive_obtainable_balanced_pools(self):
        proofs = build.acquisition(self.data, self.models, self.mods, self.classes)
        self.assertEqual(set(self.coverage["decrees"]), set(build.DECREES))
        for decree in build.DECREES:
            native = self.data[f"data/bountiful/bounty_decrees/bountiful/{decree}.json"][1]
            addon = json.loads((SOURCE / f"data/bounty_backport_compat/bounty_decrees/compat/{decree}.json").read_text())
            self.assertFalse(addon["replace"])
            self.assertTrue(native["objectives"])
            self.assertTrue(native["rewards"])
            self.assertIn("compat_supplies_objs", addon["objectives"])
            self.assertIn("compat_supplies_rews", addon["rewards"])
            for suffix in ("objs", "rews"):
                pool = json.loads((SOURCE / f"data/bounty_backport_compat/bounty_pools/compat/compat_{decree}_{suffix}.json").read_text())
                self.assertFalse(pool["replace"])
                self.assertGreater(len(pool["content"]), 0, decree)
                for value in pool["content"].values():
                    identity = value["content"]
                    self.assertTrue(identity in self.models or identity.startswith("minecraft:"), identity)
                    self.assertIn(identity, proofs, identity)
                    self.assertFalse(build.FORBIDDEN.search(identity.split(":")[1]), identity)
                    self.assertLessEqual(value["amount"]["max"], 32 if identity in build.EGGS else 8)
                    self.assertGreater(value["unitWorth"], 0)
                    self.assertLess(value["weightMult"], 1)
        self.assertEqual(set(self.coverage["selected_items"]), set().union(*[
            {v["content"] for v in json.loads(p.read_text())["content"].values()}
            for p in (SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*_rews.json")
        ]))

    def objective_pools(self):
        paths = [*(SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*_objs.json"),
                 *(SOURCE / "data/bountiful/bounty_pools").rglob("*_objs.json")]
        return {p.relative_to(SOURCE).as_posix(): json.loads(p.read_text()) for p in paths}

    def test_food_is_never_a_bounty_objective_but_remains_a_reward(self):
        food = self.coverage["food_objective_exclusions"]
        for identity in ("minecraft:cooked_beef", "minecraft:bread", "farmersdelight:beef_stew",
                         "farmersdelight:roast_chicken_block", "farmersdelight:apple_cider",
                         "minecraft:wheat", "farmersdelight:cabbage", "alexsmobs:cosmic_cod"):
            self.assertIn(identity, food)
        for identity in (*build.EGGS, "minecraft:sugar", "minecraft:bone_meal", "minecraft:spider_eye",
                         "minecraft:rotten_flesh", "minecraft:nether_wart", "minecraft:sniffer_egg",
                         "minecraft:glistering_melon_slice", "valhelsia_structures:big_orange_glazed_jar"):
            self.assertNotIn(identity, food)
        self.assertIn("farmerscontracts:farmers_market_common contract demand", food["minecraft:wheat"])
        self.assertNotIn("minecraft:emerald", food)
        native = {name: value for name, (_, value) in self.data.items()
                  if name.startswith("data/bountiful/bounty_pools/") and name.endswith("_objs.json")}
        native_food = {row["content"] for name, value in native.items()
                       if all(mod in self.mods for mod in value.get("requires", []))
                       for row in value["content"].values() if row["content"] in food or
                       row["content"] in self.coverage["native_food_objectives_removed"].get(name, {})}
        self.assertTrue({"minecraft:beef", "minecraft:wheat", "minecraft:cod",
                         "minecraft:mushroom_stew"} <= native_food)
        contract_items = set()
        companion = ROOT / "server-config/new-world/datapacks/contracts-compat/data"
        for path in [*companion.glob("*/contract_pool/*.json"), *companion.glob("*/tags/items/*.json")]:
            value = json.loads(path.read_text())
            for row in [*value.get("values", []), *(e.get("item") for e in value.get("entries", []))]:
                row = row.get("item") or row.get("id") if isinstance(row, dict) else row
                if row and not row.startswith("#") and row != "minecraft:emerald":
                    contract_items.add(row)
        for name, pool in self.objective_pools().items():
            self.assertFalse(pool.get("replace", False), name)
            self.assertTrue(pool["content"], name)
            items = {row["content"] for row in pool["content"].values()}
            self.assertFalse(items & (set(food) | native_food | contract_items), name)
        for name, removed in self.coverage["native_food_objectives_removed"].items():
            override = json.loads((SOURCE / name).read_text())
            self.assertEqual((PACK / name).read_text(), (SOURCE / name).read_text())
            self.assertEqual(set(override["content"]) | {k for k, row in native[name]["content"].items()
                                                         if row["content"] in removed},
                             set(native[name]["content"]))
            for key, row in override["content"].items():
                self.assertEqual(row, native[name]["content"][key])
        butcher = {row["content"] for row in self.objective_pools()[
            "data/bountiful/bounty_pools/bountiful/butcher_objs.json"]["content"].values()}
        self.assertTrue({"minecraft:egg", "minecraft:coal", "minecraft:smoker"} <= butcher)
        self.assertNotIn("data/bountiful/bounty_pools/croptopia/farmer_objs.json", self.objective_pools())
        rewards = set().union(*[{v["content"] for v in json.loads(p.read_text())["content"].values()}
                                for p in (SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*_rews.json")])
        self.assertTrue({"minecraft:cooked_beef", "farmersdelight:beef_stew"} <= rewards)

    def test_every_decree_keeps_enough_nonfood_objectives(self):
        pools = self.objective_pools()
        for decree in build.DECREES:
            compat = pools[f"data/bounty_backport_compat/bounty_pools/compat/compat_{decree}_objs.json"]
            path = f"data/bountiful/bounty_pools/bountiful/{decree}_objs.json"
            native = pools.get(path) or self.data[path][1]
            count = len(compat["content"]) + len(native["content"])
            self.assertEqual(count, self.coverage["decree_specific_nonfood_objectives"][decree], decree)
            self.assertGreaterEqual(count, build.MIN_DECREE_OBJECTIVES, decree)
        self.assertGreater(len(pools["data/bounty_backport_compat/bounty_pools/compat/compat_supplies_objs.json"]["content"]), 1000)

    def test_acquisition_rejects_disabled_features_and_dormant_dependencies(self):
        self.assertNotIn("incubation", self.mods)
        self.assertFalse(build.conditions_met({"conditions": [
            {"type": "quark:flag", "flag": "leaf_carpet"}
        ]}, self.mods))
        self.assertFalse(build.conditions_met({"conditions": [
            {"type": "forge:mod_loaded", "modid": "this_mod_is_not_installed"}
        ]}, self.mods))
        self.assertFalse(build.conditions_met({"conditions": [
            {"type": "forge:item_exists", "tag": "forge:batter"}
        ]}, self.mods))
        selected = self.coverage["selected_items"]
        self.assertFalse("quark:acacia_leaf_carpet" in selected)
        self.assertFalse("quark:crab_leg" in selected)
        self.assertIn("quark:acacia_leaf_carpet", self.coverage["excluded_recipe_items"])
        self.assertEqual(self.coverage["excluded_recipe_items"]["quark:acacia_leaf_carpet"]["code"], "CONFIG_DISABLED")
        self.assertNotIn("supplementaries:pancake", selected)
        self.assertEqual(self.coverage["excluded_recipe_items"]["supplementaries:pancake"]["code"], "CONFIG_DISABLED")
        premium = build.entry("ad_astra:netherite_space_boots", "armorer", True)
        self.assertEqual(premium["amount"]["max"], 1)
        self.assertGreaterEqual(premium["unitWorth"], 80000)
        self.assertGreaterEqual(premium["repRequired"], 20)
        self.assertGreaterEqual(build.base_worth("minecraft:netherite_block"), 9 * 64000)

    def test_runtime_confirmed_unregistered_items_are_excluded(self):
        exclusions = build.confirmed_unregistered_items()
        self.assertEqual(set(exclusions), {
            "cozy_home:andesite_brick", "mekanismdelight:osmium_knife",
            "mekanismdelight:steel_knife",
        })
        for identity in exclusions:
            self.assertNotIn(identity, self.coverage["selected_items"])
            self.assertEqual(self.coverage["excluded_recipe_items"][identity]["code"],
                             "RUNTIME_UNREGISTERED")
        for path in (SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*.json"):
            contents = json.loads(path.read_text())["content"].values()
            self.assertFalse(set(exclusions) & {entry["content"] for entry in contents}, path)

    def test_shared_supply_pools_filter_runtime_vetoes_and_preserve_weight(self):
        self.assertEqual(
            build.round_robin_supply_items(
                ["alpha:first", "alpha:second", "beta:first", "gamma:first"], 3
            ),
            ["alpha:first", "beta:first", "gamma:first"],
        )
        vetoed = build.confirmed_runtime_vetoed_items()
        self.assertEqual(len(vetoed), 312)
        for identity in vetoed:
            self.assertEqual(self.coverage["excluded_recipe_items"][identity]["code"],
                             "RUNTIME_BLOCK_ENTITY")
        for suffix in ("objs", "rews"):
            pool = json.loads((SOURCE / f"data/bounty_backport_compat/bounty_pools/compat/compat_supplies_{suffix}.json").read_text())
            self.assertEqual(len(pool["content"]), build.SUPPLY_POOL_LIMIT if suffix == "rews" else
                             self.coverage["objective_items"]["supplies"])
            self.assertAlmostEqual(
                pool["weightMult"] * sum(entry["weightMult"] for entry in pool["content"].values()),
                2.5,
            )
            self.assertFalse(vetoed & {entry["content"] for entry in pool["content"].values()})
        cap_exclusions = {
            identity for identity, reason in self.coverage["excluded_recipe_items"].items()
            if reason["code"] == "SUPPLY_DIVERSITY_CAP"
        }
        self.assertEqual(len(cap_exclusions), 2349)
        pool_paths = (SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*.json")
        self.assertFalse(any(
            cap_exclusions & {entry["content"] for entry in json.loads(path.read_text())["content"].values()}
            for path in pool_paths
        ))

    def test_selected_bounties_exist_in_live_item_registry(self):
        dump = os.environ.get("BOUNTY_ITEM_REGISTRY_DUMP")
        if not dump:
            self.skipTest("Set BOUNTY_ITEM_REGISTRY_DUMP to a KubeJS minecraft:item registry dump")
        text = re.sub(r"\x1b\[[0-9;]*m", "", Path(dump).read_text())
        items = [line[2:].strip() for line in text.splitlines() if line.startswith("- ")]
        total = re.search(r"Total: (\d+) entries", text)
        self.assertIsNotNone(total, "Registry dump is incomplete")
        self.assertEqual(len(items), int(total.group(1)), "Registry dump is truncated")
        self.assertTrue(all(re.fullmatch(r"[a-z0-9_.-]+:[a-z0-9_./-]+", item) for item in items))
        missing = sorted(set(self.coverage["selected_items"]) - set(items))
        self.assertEqual(missing, [], f"Unregistered bounty items: {missing}")

    def test_every_proven_candidate_is_covered_or_defensibly_excluded(self):
        proofs = build.acquisition(self.data, self.models, self.mods, self.classes)
        covered = set(self.coverage["selected_items"])
        excluded = {i for i, reason in self.coverage["excluded_recipe_items"].items() if reason["proven"]}
        self.assertFalse(covered & excluded)
        self.assertEqual(set(proofs), covered | excluded)
        self.assertEqual(self.coverage["audit"]["unaccounted_proven_candidates"], [])
        self.assertGreater(len(covered), 1000)
        self.assertNotIn("DIVERSITY_CAP", self.coverage["audit"]["exclusion_categories"])
        self.assertEqual(self.coverage["audit"]["proven_exclusion_categories"]["SUPPLY_DIVERSITY_CAP"], 2349)
        self.assertNotIn("UNCLASSIFIED", self.coverage["audit"]["exclusion_categories"])
        self.assertNotIn("UNVERIFIED_FUNCTIONAL_BLOCK", self.coverage["audit"]["exclusion_categories"])
        self.assertEqual(set(self.coverage["candidate_sources"]),
                         covered | set(self.coverage["excluded_recipe_items"]))
        self.assertTrue(set(self.models) <= set(self.coverage["candidate_sources"]))
        pools = {p.stem: {v["content"] for v in json.loads(p.read_text())["content"].values()}
                 for p in (SOURCE / "data/bounty_backport_compat/bounty_pools/compat").glob("*_objs.json")}
        for identity, decrees in self.coverage["applicable_decrees"].items():
            self.assertTrue(decrees, identity)
            for decree in decrees:
                self.assertTrue(identity in pools[f"compat_{decree}_objs"] or
                                identity in pools["compat_supplies_objs"] or
                                identity in self.coverage["food_objective_exclusions"], identity)
        for identity in ("butchersdelightfoods:beeftenderloin", "butchersdelightfoods:porkribs"):
            self.assertIn(identity, covered)
        self.assertTrue(any(i in self.blocks and i not in {"carpet", "candle"} for i in covered))
        for identity in ("minecraft:spider_eye", "minecraft:ender_eye", "minecraft:brain_coral",
                         "alexsmobs:cockroach_wing_fragment"):
            self.assertIn(identity, covered)
        for identity in build.EGGS:
            self.assertIn("farmer", self.coverage["applicable_decrees"][identity])
            self.assertIn("butcher", self.coverage["applicable_decrees"][identity])

    def test_unknown_conditions_and_nested_quark_flags_are_not_false_proofs(self):
        unknown = {"type": "unsupported:condition"}
        self.assertIsNone(build.conditions_met(unknown, set(), True))
        self.assertIsNone(build.conditions_met({"type": "forge:not", "value": unknown}, set(), True))
        self.assertIsNone(build.conditions_met({"type": "quark:flag", "flag": "unresolved"}, self.mods, True))
        self.assertTrue(build.conditions_met({"type": "quark:flag", "flag": "apple_crate"}, self.mods, True))
        self.assertFalse(build.conditions_met({"type": "quark:flag", "flag": "leaf_carpet"}, self.mods, True))
        self.assertNotIn("minecraft:apple", self.data["__disabled_bounty_items__"][1])
        self.assertNotIn("minecraft:acacia_planks", self.data["__disabled_bounty_items__"][1])
        self.assertEqual(build.input_references({"tag": {"Purity": 100}}), [])

    def test_long_acquisition_chains_require_real_loot_roots_and_positive_outputs(self):
        data = {}
        models = {}
        for i in range(12):
            identity = f"fixture:step_{i}"
            models[identity] = {}
            data[f"data/fixture/recipes/{i:02}.json"] = ("fixture.jar", {
                "type": "minecraft:crafting_shapeless",
                "ingredients": [{"item": "minecraft:cobblestone" if i == 0 else f"fixture:step_{i-1}"}],
                "result": {"item": identity},
            })
        models["fixture:unplaced"] = {}
        table = {"pools": [{"entries": [{"type": "minecraft:item", "name": "fixture:unplaced"}]}]}
        data["data/fixture/loot_tables/blocks/unplaced.json"] = ("fixture.jar", table)
        models["fixture:non_survival_root"] = {}
        data["data/fixture/recipes/unobtainable_input.json"] = ("fixture.jar", {
            "type": "minecraft:crafting_shapeless", "ingredients": [{"item": "minecraft:budding_amethyst"}],
            "result": {"item": "fixture:non_survival_root"},
        })
        proofs = build.acquisition(data, models, set(), {})
        self.assertEqual(proofs["fixture:step_11"]["depth"], 12)
        self.assertNotIn("fixture:unplaced", proofs)
        self.assertNotIn("fixture:non_survival_root", proofs)
        data["__acquisition_world_refs__"] = ("fixture", {"fixture:unplaced": "placed structure fixture"})
        self.assertIn("fixture:unplaced", build.acquisition(data, models, set(), {}))
        table["pools"][0]["functions"] = [{"function": "minecraft:set_count", "count": 0}]
        self.assertNotIn("fixture:unplaced", build.acquisition(data, models, set(), {}))
        self.assertEqual(build.recipe_outputs({"result": {"item": "fixture:empty", "count": 0}}), [])

    def test_supply_values_follow_recipe_multiplicity_without_decorative_name_inflation(self):
        data = {
            "data/fixture/recipes/iron_block.json": ("fixture.jar", {
                "type": "minecraft:crafting_shaped", "pattern": ["###", "###", "###"],
                "key": {"#": {"item": "minecraft:iron_ingot"}}, "result": {"item": "fixture:iron_block"},
            }),
            "data/fixture/recipes/gold_carpet.json": ("fixture.jar", {
                "type": "minecraft:crafting_shapeless", "ingredients": [{"item": "minecraft:wheat"}],
                "result": {"item": "fixture:gold_carpet", "count": 3},
            }),
        }
        proofs = build.acquisition(data, {"fixture:iron_block": {}, "fixture:gold_carpet": {}}, set(), {})
        build.value_proofs(proofs, data)
        self.assertEqual(proofs["fixture:iron_block"]["unitWorth"], 9000)
        self.assertEqual(proofs["fixture:gold_carpet"]["unitWorth"], 20)
        proofs["fixture:gold_carpet"]["block_item"] = True
        value = build.entry("fixture:gold_carpet", "supplies", False, proofs["fixture:gold_carpet"])
        self.assertEqual(value["unitWorth"], 20)
        self.assertEqual(value["amount"]["max"], 32)
        self.assertEqual(build.base_worth(build.EGGS[1]), build.base_worth(build.EGGS[0]))
        self.assertEqual(build.base_worth("forge:gems/diamond"), 10000)
        self.assertEqual(build.base_worth("forge:ingots/iron"), 1000)
        self.assertEqual(build.base_worth("minecraft:planks"), 30)

    def test_actual_bountiful_bytecode_vetoes_stateful_supplies_without_changing_native(self):
        classpath = next((os.environ.get(name) for name in
                          ("BOUNTY_TEST_CLASSPATH", "MOB_LOOT_TEST_CLASSPATH", "CRAVINGS_TEST_CLASSPATH",
                           "LUNCH_BASKET_TEST_CLASSPATH") if os.environ.get(name)), None)
        if not classpath:
            self.skipTest("Set BOUNTY_TEST_CLASSPATH to existing Nashorn/ASM dependencies")
        classpath = os.pathsep.join(str(path) for part in classpath.split(os.pathsep)
                                   for path in (sorted(Path(part[:-1]).glob("*.jar"))
                                                if part.endswith("*") else [part]))
        java = shutil.which("java")
        scratch = SOURCE / f".safety-test-{os.getpid()}"
        scratch.mkdir()
        stubs = {
            "net/minecraftforge/coremod/api/ASMAPI.java": "package net.minecraftforge.coremod.api; public class ASMAPI {public static String mapMethod(String v){return v;}}",
            "net/minecraft/resources/ResourceLocation.java": "package net.minecraft.resources; public class ResourceLocation {String v;public ResourceLocation(String s){v=s;}public String toString(){return v;}}",
            "net/minecraft/server/MinecraftServer.java": "package net.minecraft.server; public class MinecraftServer {}",
            "net/minecraft/world/level/block/Block.java": "package net.minecraft.world.level.block; public class Block {}",
            "net/minecraft/world/level/block/EntityBlock.java": "package net.minecraft.world.level.block; public interface EntityBlock {}",
            "net/minecraft/world/item/Item.java": "package net.minecraft.world.item; public class Item {}",
            "net/minecraft/world/item/BlockItem.java": "package net.minecraft.world.item; public class BlockItem extends Item {net.minecraft.world.level.block.Block b;public BlockItem(net.minecraft.world.level.block.Block v){b=v;}public net.minecraft.world.level.block.Block m_40614_(){return b;}}",
            "net/minecraftforge/registries/IForgeRegistry.java": "package net.minecraftforge.registries; public interface IForgeRegistry<T> {T getValue(net.minecraft.resources.ResourceLocation id);}",
            "net/minecraftforge/registries/ForgeRegistries.java": """package net.minecraftforge.registries;
public class ForgeRegistries {
public static java.util.Map<String,net.minecraft.world.item.Item> VALUES=new java.util.HashMap<>();
public static IForgeRegistry<net.minecraft.world.item.Item> ITEMS=id->VALUES.get(id.toString());
}""",
        }
        fixture = r"""
import java.nio.file.*;
import java.util.zip.*;
import java.util.*;
import javax.script.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraftforge.registries.ForgeRegistries;
public class SafetyTest implements Opcodes {
  static final String OWNER="io/ejekta/bountiful/data/PoolEntry";
  static MethodNode transform(ScriptEngine engine, MethodNode method) throws Exception {
    engine.put("method",method);
    return (MethodNode)engine.eval("initializeCoreMod().supply_state_safety.transformer(method)");
  }
  static class Loader extends ClassLoader {
    Class<?> define(byte[] b){return defineClass(OWNER.replace('/','.'),b,0,b.length);}
  }
  public static class Stateful extends Block implements EntityBlock {}
  public static void main(String[] args) throws Exception {
    ScriptEngine engine=new NashornScriptEngineFactory().getScriptEngine(
      name -> !name.equals("java.lang.Object"));
    engine.eval(Files.readString(Path.of(args[0])));
    ClassNode actual=new ClassNode();
    try(var jar=new ZipFile(args[1])){new ClassReader(jar.getInputStream(jar.getEntry(OWNER+".class"))).accept(actual,0);}
    MethodNode nativeMethod=actual.methods.stream().filter(m->m.name.equals("isValid")).findFirst().orElseThrow();
    AbstractInsnNode[] old=nativeMethod.instructions.toArray();
    MethodNode transformed=transform(engine,nativeMethod);
    new Analyzer<BasicValue>(new BasicVerifier()).analyze(OWNER,transformed);
    AbstractInsnNode[] after=transformed.instructions.toArray();
    if(after.length<=old.length) throw new AssertionError("No safety guard");
    for(int i=0;i<old.length;i++) if(old[i]!=after[after.length-old.length+i]) throw new AssertionError("Native body changed");
    ClassNode fake=new ClassNode(); fake.version=V17;fake.access=ACC_PUBLIC;fake.name=OWNER;fake.superName="java/lang/Object";
    for(String name:List.of("id","content"))fake.fields.add(new FieldNode(ACC_PUBLIC,name,"Ljava/lang/String;",null,null));
    fake.fields.add(new FieldNode(ACC_PUBLIC,"type","Lnet/minecraft/resources/ResourceLocation;",null,null));
    MethodNode ctor=new MethodNode(ACC_PUBLIC,"<init>","()V",null,null);
    ctor.instructions.add(new VarInsnNode(ALOAD,0));ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL,"java/lang/Object","<init>","()V",false));
    ctor.instructions.add(new InsnNode(RETURN));ctor.maxLocals=1;ctor.maxStack=1;fake.methods.add(ctor);
    MethodNode valid=new MethodNode(ACC_PUBLIC,"isValid","(Lnet/minecraft/server/MinecraftServer;)Z",null,null);
    valid.instructions.add(new InsnNode(ICONST_1));valid.instructions.add(new InsnNode(IRETURN));valid.maxLocals=2;valid.maxStack=1;
    fake.methods.add(transform(engine,valid));
    ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);fake.accept(writer);
    Class<?> c=new Loader().define(writer.toByteArray());Object entry=c.getConstructor().newInstance();
    c.getField("id").set(entry,"compat_supplies_objs.bounty_backport_compat_test");c.getField("type").set(entry,new ResourceLocation("bountiful:item"));
    var method=c.getMethod("isValid",MinecraftServer.class);var server=new MinecraftServer();
    ForgeRegistries.VALUES.put("test:station",new BlockItem(new Stateful()));
    ForgeRegistries.VALUES.put("test:brick",new BlockItem(new Block()));
    ForgeRegistries.VALUES.put("test:food",new Item());
    c.getField("content").set(entry,"test:station");
    if((boolean)method.invoke(entry,server))throw new AssertionError("Stateful station admitted");
    c.getField("id").set(entry,"compat_other_addon_station");
    if(!(boolean)method.invoke(entry,server))throw new AssertionError("Native bounty changed");
    c.getField("id").set(entry,"compat_supplies_objs.bounty_backport_compat_test");
    for(String id:List.of("test:brick","test:food")){
      c.getField("content").set(entry,id);if(!(boolean)method.invoke(entry,server))throw new AssertionError(id);
    }
    c.getField("content").set(entry,"test:station");c.getField("type").set(entry,new ResourceLocation("bountiful:entity"));
    if(!(boolean)method.invoke(entry,server))throw new AssertionError("Entity objective changed");
    System.out.println("Actual method verified; station veto, ordinary supplies and native preservation executed");
  }
}
"""
        try:
            paths = []
            for name, text in {**stubs, "SafetyTest.java": fixture}.items():
                path = scratch / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text)
                paths.append(str(path))
            compiled = subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main",
                                       "-source", "17", "-target", "17", "-cp", classpath,
                                       "-d", str(scratch), *paths], cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([java, "-cp", str(scratch) + os.pathsep + classpath,
                                     "SafetyTest", str(SOURCE / "coremods/supply_safety.js"),
                                     str(next((ROOT / "mods").glob("Bountiful-*.jar")))],
                                    cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("station veto", result.stdout)
        finally:
            shutil.rmtree(scratch)

    def test_registry_tag_lookup_matches_native_without_scanning_every_tag(self):
        libraries = Path(os.environ.get("MC_LIBRARIES", Path.home() / ".local/share/ModrinthApp/meta/libraries"))
        forge = libraries / "net/minecraftforge/forge/1.20.1-47.4.28"
        minecraft = libraries / "net/minecraft/client/1.20.1-20230612.114412"
        first = [forge / "forge-1.20.1-47.4.28-client.jar", minecraft / "client-1.20.1-20230612.114412-srg.jar",
                 forge / "forge-1.20.1-47.4.28-universal.jar"]
        if not all(path.is_file() for path in first):
            self.skipTest("Set MC_LIBRARIES to Forge 1.20.1-47.4.28 libraries")
        rest = sorted(path for path in libraries.rglob("*.jar") if path not in first
                      and not any(part in path.as_posix() for part in
                                  ("net/minecraftforge/forge/", "net/minecraft/client/", "net/minecraftforge/coremods/")))
        mods = [next((ROOT / "mods").glob("Bountiful-*.jar")), next((ROOT / "mods").glob("kotlinforforge-*-all.jar"))]
        java = shutil.which("java")
        scratch = SOURCE / f".tag-lookup-test-{os.getpid()}"
        scratch.mkdir()
        classpath = os.pathsep.join(map(str, [scratch, *first, *rest, *mods]))
        stub = """package net.minecraftforge.coremod.api;
public class ASMAPI {
public static String mapMethod(String v){return v;}
public static String mapField(String v){return v;}
public static void log(String level,String message,Object... args){System.out.println(level+" "+message);}
}"""
        fixture = r"""
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import javax.script.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.*;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
public class TagLookupTest {
  static final String OWNER="io.ejekta.bountiful.util.ExtMiscKt";
  static class Loader extends ClassLoader {
    final byte[] bytes;
    Loader(byte[] b){super(TagLookupTest.class.getClassLoader());bytes=b;}
    protected Class<?> loadClass(String n,boolean r) throws ClassNotFoundException {
      if(!n.equals(OWNER))return super.loadClass(n,r);
      synchronized(getClassLoadingLock(n)){Class<?> c=findLoadedClass(n);return c!=null?c:defineClass(n,bytes,0,bytes.length);}
    }
  }
  static ClassNode read(byte[] b){ClassNode n=new ClassNode();new ClassReader(b).accept(n,0);return n;}
  static MethodNode target(ClassNode n){return n.methods.stream().filter(m->m.name.equals("getRegistryTags")).findFirst().orElseThrow();}
  static ClassNode transform(ScriptEngine engine,ClassNode node) throws Exception {
    engine.put("node",node);return (ClassNode)engine.eval("initializeCoreMod().registry_tag_lookup.transformer(node)");
  }
  static Object call(byte[] cls,RegistryAccess access,TagKey<?> key) throws Exception {
    Method m=new Loader(cls).loadClass(OWNER).getMethod("getRegistryTags",RegistryAccess.class,TagKey.class);
    try{return m.invoke(null,access,key);}catch(InvocationTargetException e){throw (Exception)e.getCause();}
  }
  public static void main(String[] args) throws Exception {
    ScriptEngine engine=new NashornScriptEngineFactory().getScriptEngine();
    engine.eval(Files.readString(Path.of(args[0])));
    byte[] original;
    try(var jar=new ZipFile(args[1])){original=jar.getInputStream(jar.getEntry(OWNER.replace('.','/')+".class")).readAllBytes();}
    ClassNode node=transform(engine,read(original));
    new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name,target(node));
    ClassWriter writer=new ClassWriter(ClassWriter.COMPUTE_MAXS);node.accept(writer);
    byte[] patched=writer.toByteArray();

    // Creating a real registry key bootstraps Minecraft; both paths only pass the key through.
    ResourceKey<Registry<String>> registryKey=null;
    TagKey<String> wanted=new TagKey<>(registryKey,new ResourceLocation("test","wanted"));
    TagKey<String> other=new TagKey<>(registryKey,new ResourceLocation("test","other"));
    TagKey<String> missing=new TagKey<>(registryKey,new ResourceLocation("test","missing"));
    Map<TagKey<String>,List<Holder<String>>> tags=new LinkedHashMap<>();
    tags.put(other,List.of(new Holder.Direct<>("x")));
    tags.put(wanted,List.of(new Holder.Direct<>("a"),new Holder.Direct<>("b")));
    boolean[] scanned={false};
    Object registry=Proxy.newProxyInstance(TagLookupTest.class.getClassLoader(),new Class<?>[]{Registry.class},(p,m,a)->switch(m.getName()){
      case "m_203612_"->{scanned[0]=true;yield tags.entrySet().stream().map(e->Pair.of(e.getKey(),e.getValue()));}
      case "m_203431_"->Optional.ofNullable(tags.get(a[0]));
      default->throw new UnsupportedOperationException(m.getName());
    });
    RegistryAccess access=(RegistryAccess)Proxy.newProxyInstance(TagLookupTest.class.getClassLoader(),new Class<?>[]{RegistryAccess.class},(p,m,a)->{
      if(m.getName().equals("m_175515_")&&a[0]==null)return registry;
      throw new UnsupportedOperationException(m.getName());
    });
    for(TagKey<String> key:List.of(wanted,missing)){
      scanned[0]=false;Object expected=call(original,access,key);
      if(!scanned[0])throw new AssertionError("Native fixture did not scan tags");
      scanned[0]=false;Object actual=call(patched,access,key);
      if(scanned[0])throw new AssertionError("Patched lookup scanned every tag");
      if(!expected.equals(actual)||!(actual instanceof ArrayList))throw new AssertionError(key+": "+expected+" != "+actual);
    }
    if(!call(patched,access,wanted).equals(List.of("a","b")))throw new AssertionError("Wrong tag values");

    ClassNode changed=read(original);
    changed.methods.removeIf(m->m.name.equals("getRegistryTags$lambda$10"));
    int before=target(changed).instructions.size();
    if(target(transform(engine,changed)).instructions.size()!=before)throw new AssertionError("Patched without converter");
    System.out.println("Registry tag lookup matches native results without scanning every tag");
  }
}
"""
        try:
            paths = []
            for name, text in {"net/minecraftforge/coremod/api/ASMAPI.java": stub, "TagLookupTest.java": fixture}.items():
                path = scratch / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text)
                paths.append(str(path))
            compiled = subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main", "-source", "17",
                                       "-target", "17", "-nowarn", "-cp", classpath, "-d", str(scratch), *paths],
                                      cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([java, "-cp", classpath, "TagLookupTest",
                                     str(SOURCE / "coremods/tag_lookup.js"), str(mods[0])],
                                    cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
            self.assertIn("without scanning every tag", result.stdout)
        finally:
            shutil.rmtree(scratch)

    def test_all_actual_raw_egg_recipes_preserve_outputs_and_use_verified_tag(self):
        count = 0
        for name, jar, original in build.recipes(self.data, self.mods):
            replacement = build.replace_egg(original)
            if replacement == original:
                continue
            generated = json.loads((SOURCE / name).read_text())
            self.assertEqual(generated, replacement, name)
            for key in build.OUTPUT_KEYS:
                if key in original:
                    self.assertEqual(generated[key], original[key], name)
            count += 1
        self.assertEqual(count, len(self.coverage["egg_recipes"]))
        self.assertGreaterEqual(count, 12)
        raw_tag = json.loads((SOURCE / "data/forge/tags/items/eggs.json").read_text())
        self.assertFalse(raw_tag["replace"])
        self.assertEqual(set(raw_tag["values"]), set(build.EGGS))
        for suffix, kind in (("cooking_pot", "farmersdelight:cooking"),
                             ("monster_pot", "dungeonsdelight:monster_cooking")):
            recipe = json.loads((SOURCE / f"data/bounty_backport_compat/recipes/egg_in_{suffix}.json").read_text())
            self.assertEqual(recipe["type"], kind)
            self.assertEqual(recipe["ingredients"], [{"tag": "forge:eggs"}])
            self.assertEqual(recipe["result"]["item"], "farmersdelight:fried_egg")
        for suffix in ("fried_egg", "fried_egg_from_campfire_cooking", "fried_egg_from_smoking"):
            recipe = json.loads((SOURCE / f"data/farmersdelight/recipes/{suffix}.json").read_text())
            self.assertEqual(recipe["ingredient"], {"tag": "forge:eggs"})
        # Copper pots actually read the FD COOKING registry, not an invented recipe type.
        copper = self.classes["com/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity.class"][1]
        self.assertIn(b"vectorwing/farmersdelight/common/registry/ModRecipeTypes", copper)
        self.assertIn(b"COOKING", copper)
        self.assertIn(b"CookingPotRecipe", copper)

    def test_real_animal_classes_and_consumed_tags_preserve_vanilla_interactions(self):
        for animal, base in (("chicken", "Chicken"), ("cow", "Cow"), ("pig", "Pig")):
            for temperature in ("Cold", "Warm"):
                name = f"net/akaciobahno/backported_animal_variants/entity/custom/{temperature}{base}.class"
                bytecode = self.classes[name][1]
                self.assertIn(f"net/minecraft/world/entity/animal/{base}".encode(), bytecode)
                self.assertIn(b"m_142606_", bytecode)  # Native variant offspring.
                spawn = self.data[f"data/backported_animal_variants/forge/biome_modifier/spawn_{temperature.lower()}_{animal}.json"][1]
                self.assertEqual(spawn["spawners"][0]["type"],
                                 f"backported_animal_variants:{temperature.lower()}_{animal}")
        butchering = self.classes["net/mcreator/butchersdelight/procedures/CustomDropsProcedure.class"][1]
        for animal in ("Cow", "Pig", "Chicken"):
            self.assertIn(f"net/minecraft/world/entity/animal/{animal}".encode(), butchering)
        for name, (_, tag) in self.data.items():
            if "/tags/items/" not in name:
                continue
            if "minecraft:egg" not in [v if isinstance(v, str) else v.get("id") for v in tag.get("values", [])]:
                continue
            addon = json.loads((SOURCE / name).read_text())
            self.assertTrue(set(build.EGGS[1:]).issubset(addon["values"]), name)
            self.assertFalse(addon["replace"])
        egg_registry = self.classes["net/akaciobahno/backported_animal_variants/item/ModItems.class"][1]
        self.assertIn(b"blue_egg", egg_registry)
        self.assertIn(b"brown_egg", egg_registry)

    def test_kills_have_actual_hostile_registry_classes_and_forge_spawns(self):
        self.assertEqual(set(self.coverage["kill_entities"]),
                         {"fangs_n_claws:goblin", "fangs_n_claws:dart_goblin"})
        for entity in ("goblin", "dart_goblin"):
            spawn = json.loads((SOURCE / f"data/bounty_backport_compat/forge/biome_modifier/{entity}_spawns.json").read_text())
            self.assertEqual(spawn["type"], "forge:add_spawns")
            self.assertEqual(spawn["spawners"]["type"], f"fangs_n_claws:{entity}")
            self.assertLessEqual(spawn["spawners"]["maxCount"], 2)
        placement = self.classes["net/raptorzizi/fangs_n_claws/setup/SpawnSetup.class"][1]
        self.assertIn(b"onSpawnPlacements", placement)
        self.assertIn(b"GOBLIN", placement)
        self.assertIn(b"DART_GOBLIN", placement)

    def test_runtime_scripts_append_trades_and_preserve_recipe_outputs(self):
        node = shutil.which("node")
        if not node:
            self.skipTest("Node.js required for KubeJS event fixture")
        fixture = r"""
const fs = require('fs'), vm = require('vm'), assert = require('assert/strict');
let tradeHandler, recipes, loaded;
const vanilla = {unchanged: true}, offers = [vanilla];
const listings = [];
function Listing(...args) { listings.push(args); }
class EntityBlock {}
class BlockItem {constructor(block){this.block=block}getBlock(){return this.block}}
const raw = new Set(['minecraft:egg','backported_animal_variants:blue_egg','backported_animal_variants:brown_egg']);
let missingItem = false;
let stationItem = false;
const warnings = [];
const pools = Array.from({length:27},(_,i)=>({
  getId:()=>`compat_${i}`, getItems:()=>({isEmpty:()=>false,forEach:f=>f({
    id:'compat_fixture.bounty_backport_compat_'+i,
    getContent:()=>i===26?'fangs_n_claws:goblin':'farmersdelight:fried_egg',
    getType:()=>i===26?'bountiful:entity':'bountiful:item'
  })})
}));
pools.push({getId:()=> 'compat_other_addon_pool',getItems:()=>({
  forEach:f=>f({id:'compat_other_addon_station',getContent:()=>{throw Error('foreign entry inspected')}})
})});
const context = {
  ForgeEvents: {onEvent: (kind, f) => {assert.equal(kind, 'net.minecraftforge.event.village.VillagerTradesEvent'); tradeHandler=f;}},
  Java: {loadClass: n => {
    if(n.endsWith('ForgeRegistries')) return {VILLAGER_PROFESSIONS:{getKey:value=>value},ENTITY_TYPES:{containsKey:()=>true}};
    if(n.endsWith('BountifulContent')) return {INSTANCE:{getPools:()=>pools}};
    if(n.endsWith('BountyTradeBridge')) return {append:(event,listing,level)=>event.getTrades().get(level).add(listing)};
    if(n.endsWith('ResourceLocation')) return function(value){this.value=value};
    if(n.endsWith('BlockItem')) return BlockItem;
    if(n.endsWith('EntityBlock')) return EntityBlock;
    assert(n.endsWith('BasicItemListing')); return Listing;
  }},
  Item: {of: value => value.includes('16x ')||value==='minecraft:emerald'?value:{
    isEmpty:()=>missingItem,item:stationItem?new BlockItem(new EntityBlock()):{}
  }},
  ServerEvents: {recipes: f => recipes=f, loaded: f => loaded=f},
  Ingredient: {of: value => {assert.equal(value, '#forge:eggs'); return {itemIds:{contains: value => raw.has(value)}};}},
  console: {info: () => {}, warn:v=>warnings.push(v)}
};
vm.runInNewContext(fs.readFileSync(process.argv[1], 'utf8'), context);
vm.runInNewContext(fs.readFileSync(process.argv[2], 'utf8'), context);
const event = type => ({getType:()=>type,getTrades:()=>({get:level=>{assert.equal(level,2);return {add:v=>offers.push(v)}}})});
tradeHandler(event('minecraft:butcher')); assert.equal(offers.length,1);
tradeHandler(event('minecraft:farmer')); assert.equal(offers[0],vanilla); assert.equal(offers.length,4);
assert.equal(listings.length,3);
assert.equal(new Set(listings.map(v=>v[0])).size,3);
listings.forEach(args=>{assert(args[0].startsWith('16x '));assert.equal(args[1],'minecraft:emerald');assert.equal(args[2],12)});
recipes({replaceInput:(filter,old,replacement)=>{assert.equal(filter.input,'minecraft:egg');assert.equal(old,'minecraft:egg');assert.equal(replacement,'#forge:eggs')}});
loaded({});
stationItem=true; loaded({}); assert.equal(warnings.length,1); stationItem=false;
missingItem=true; assert.throws(()=>loaded({}),/Unregistered bounty item/); missingItem=false;
raw.delete('backported_animal_variants:blue_egg'); assert.throws(()=>loaded({}),/Missing raw egg/);
"""
        subprocess.run([node, "-e", fixture,
                        str(ROOT / "server-config/kubejs/startup_scripts/bounty_backport_compat.js"),
                        str(ROOT / "server-config/kubejs/server_scripts/bounty_backport_compat.js")],
                       check=True, cwd=ROOT, capture_output=True, text=True)

    def test_actual_bountiful_serializers_accept_pools_decrees_and_merge(self):
        java = shutil.which("java")
        if not java:
            self.skipTest("Java is required for actual Bountiful serializer validation")
        jars = [next((ROOT / "mods").glob(pattern)) for pattern in
                ("Bountiful-*.jar", "kotlinforforge-*.jar")]
        classpath = os.pathsep.join(map(str, jars))
        fixture = r"""
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import io.ejekta.bountiful.data.*;
import kotlinx.serialization.*;
import kotlinx.serialization.json.*;
import kotlinx.serialization.modules.*;
import kotlinx.serialization.encoding.*;
import kotlinx.serialization.descriptors.*;
import net.minecraft.resources.ResourceLocation;
public class BountySchemaTest {
  public static void main(String[] args) throws Exception {
    var module = new SerializersModuleBuilder();
    module.contextual(kotlin.jvm.internal.Reflection.getOrCreateKotlinClass(ResourceLocation.class), new KSerializer<ResourceLocation>() {
      public SerialDescriptor getDescriptor() {return kotlinx.serialization.internal.StringSerializer.INSTANCE.getDescriptor();}
      public ResourceLocation deserialize(Decoder d) {return new ResourceLocation(d.decodeString());}
      public void serialize(Encoder e, ResourceLocation r) {e.encodeString(r.toString());}
    });
    Json json = JsonKt.Json(Json.Default, builder -> {
      builder.setSerializersModule(module.build()); return kotlin.Unit.INSTANCE;
    });
    int pools=0, entries=0, decrees=0;
    try (var paths = Files.walk(Path.of(args[0])); var builtin = new ZipFile(args[1])) {
      for (Path p : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
        String text=Files.readString(p);
        if(p.toString().contains("bounty_pools")) {
          Pool pool=json.decodeFromString(Pool.Companion.serializer(),text);
          if(pool.getReplace() || pool.getContent().isEmpty()) throw new AssertionError(p);
          for(var obj:pool.getContent().values()) {
            PoolEntry entry=json.decodeFromString(PoolEntry.Companion.serializer(),obj.toString());
            if(entry.getContent().isBlank() || entry.getAmount().getMin()<1 ||
               entry.getAmount().getMax()<entry.getAmount().getMin() ||
               entry.getUnitWorth()<=0 || entry.getWeightMult()<=0) throw new AssertionError(p);
            entries++;
          }
          pools++;
        } else if(p.toString().contains("bounty_decrees")) {
          Decree addon=json.decodeFromString(Decree.Companion.serializer(),text);
          String name=p.getFileName().toString();
          String original=new String(builtin.getInputStream(builtin.getEntry("data/bountiful/bounty_decrees/bountiful/"+name)).readAllBytes());
          Decree nativeDecree=json.decodeFromString(Decree.Companion.serializer(),original);
          Decree merged=nativeDecree.merged(addon);
          if(!merged.getObjectives().containsAll(nativeDecree.getObjectives()) ||
             !merged.getObjectives().containsAll(addon.getObjectives()) ||
             !merged.getRewards().containsAll(nativeDecree.getRewards()) ||
             !merged.getRewards().containsAll(addon.getRewards())) throw new AssertionError(name);
          decrees++;
        }
      }
    }
    if(decrees!=12 || pools!=30 || entries<1000) throw new AssertionError(decrees+" "+pools+" "+entries);
    System.out.println("Actual Bountiful serializers and additive merge verified: "+decrees+" decrees, "+pools+" pools, "+entries+" entries");
  }
}
"""
        scratch = SOURCE / f".schema-test-{os.getpid()}"
        scratch.mkdir()
        try:
            stubs = {
                "net/minecraft/resources/ResourceLocation.java": """
package net.minecraft.resources;
public class ResourceLocation {
  private String namespace, path;
  public ResourceLocation(String n,String p){namespace=n;path=p;}
  public ResourceLocation(String v){this(v.contains(":")?v.split(":")[0]:"bountiful",v.contains(":")?v.split(":")[1]:v);}
  public String toString(){return namespace+":"+path;}
}
""",
                "net/minecraft/nbt/CompoundTag.java": "package net.minecraft.nbt; public class CompoundTag {}",
                "net/minecraft/ChatFormatting.java": "package net.minecraft; public enum ChatFormatting {WHITE,AQUA,YELLOW,LIGHT_PURPLE,GOLD}",
            }
            stub_paths = []
            for name, content in stubs.items():
                path = scratch / name
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
                stub_paths.append(str(path))
            compiled = subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main",
                                       "-source", "17", "-target", "17", "-d", str(scratch), *stub_paths],
                                      cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            classpath += os.pathsep + str(scratch)
            source = scratch / "BountySchemaTest.java"
            source.write_text(fixture)
            compiled = subprocess.run([java, "-m", "jdk.compiler/com.sun.tools.javac.Main",
                                       "-source", "17", "-target", "17", "-cp", classpath,
                                       "-d", str(scratch), str(source)],
                                      cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(compiled.returncode, 0, compiled.stderr)
            result = subprocess.run([java, "--class-path", classpath, "BountySchemaTest",
                                     str(SOURCE / "data"), str(jars[0])],
                                    cwd=ROOT, capture_output=True, text=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn("Actual Bountiful serializers", result.stdout)
        finally:
            shutil.rmtree(scratch)


if __name__ == "__main__":
    unittest.main()
