import java.nio.file.*;
import java.net.URLClassLoader;
import java.util.*;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class Verify {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        Path work = root.resolve("tools/hydration-compat/.test-work-" + UUID.randomUUID());
        Path stub = work.resolve("net/minecraftforge/coremod/api/ASMAPI.java");
        Files.createDirectories(stub.getParent());
        try {
            Files.writeString(stub, "package net.minecraftforge.coremod.api; public class ASMAPI { public static String mapMethod(String n) { return n; } public static String mapField(String n) { return n; } }");
            if (ToolProvider.getSystemJavaCompiler().run(null, null, null, "-source", "17", "-target", "17", stub.toString()) != 0)
                throw new AssertionError("Stub compilation failed");
            try (var loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()}, Verify.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(new String[]{"--language=es6"}, loader);
                engine.eval(Files.readString(root.resolve("tools/hydration-compat/coremods/hydration_outputs.js")));
                Object transforms = engine.eval("initializeCoreMod()");
                engine.put("transforms", transforms);
                for (String key : List.of("hydration_pot", "hydration_kettle", "hydration_monster_pot", "hydration_create",
                        "hydration_kettle_pour_use", "hydration_kettle_pour_recipe", "hydration_kettle_boil",
                        "hydration_skillet_block", "hydration_skillet_item", "hydration_purity_tags",
                        "hydration_kettle_brew_guard")) {
                    String jarName = switch (key) {
                        case "hydration_pot" -> "FarmersDelight-1.20.1-1.3.4.jar";
                        case "hydration_monster_pot" -> "forge-dungeonsdelight-1.20.1-1.3.1.jar";
                        case "hydration_create" -> "create-1.20.1-6.0.8.jar";
                        case "hydration_skillet_block", "hydration_skillet_item" -> "FarmersDelight-1.20.1-1.3.4.jar";
                        case "hydration_purity_tags" -> "ThirstWasTaken-1.20.1-1.4.0.jar";
                        default -> "farmersrespite-1.20.1-2.1.2.jar";
                    };
                    String cls = engine.eval("transforms." + key + ".target.class").toString();
                    String methodName = engine.eval("transforms." + key + ".target.methodName").toString();
                    String desc = engine.eval("transforms." + key + ".target.methodDesc").toString();
                    ClassNode node = new ClassNode();
                    try (var jar = new JarFile(root.resolve("mods/" + jarName).toFile())) {
                        new ClassReader(jar.getInputStream(jar.getJarEntry(cls.replace('.', '/') + ".class"))).accept(node, 0);
                    }
                    var methods = node.methods.stream().filter(m -> m.name.equals(methodName) && m.desc.equals(desc)).toList();
                    if (methods.size() != 1) throw new AssertionError("Verified hook missing: " + key);
                    MethodNode method = methods.get(0);
                    engine.put("method", method);
                    engine.eval("transforms." + key + ".transformer(method)");
                    method.maxStack += 8;
                    new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
                    if (key.equals("hydration_kettle_boil") && Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                            n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/KettleBoil") && m.name.equals("tick")))
                        throw new AssertionError("Kettle boil hook missing");
                    if (key.startsWith("hydration_kettle_pour") || key.equals("hydration_kettle_boil") || key.startsWith("hydration_skillet")) {
                        String marker = key.startsWith("hydration_skillet") ? "thirst" : null;
                        boolean found = Arrays.stream(method.instructions.toArray()).anyMatch(n -> marker != null
                            ? n instanceof LdcInsnNode ldc && marker.equals(ldc.cst)
                            : key.equals("hydration_kettle_pour_recipe")
                            ? n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/KettlePouring")
                                && m.name.equals("preferBottleServing")
                            : n instanceof FieldInsnNode f && f.name.equals("f_42589_"));
                        if (!found) throw new AssertionError("Guard missing: " + key);
                        System.out.println(key + ": installed bytecode verified");
                        continue;
                    }
                    if (key.equals("hydration_kettle_brew_guard")) {
                        var insns = method.instructions.toArray();
                        int guard = -1, remainder = -1;
                        for (int i = 0; i < insns.length; i++) {
                            if (guard < 0 && insns[i] instanceof MethodInsnNode m
                                    && m.owner.equals("serverfixes/hydration/KettleBrewing") && m.name.equals("canBrew")) guard = i;
                            if (insns[i].getOpcode() == Opcodes.IREM) remainder = i;
                        }
                        if (guard < 0 || remainder < guard) throw new AssertionError("Kettle base guard must run before the division");
                        System.out.println(key + ": installed bytecode verified");
                        continue;
                    }
                    if (key.equals("hydration_purity_tags")) {
                        var insns = method.instructions.toArray();
                        long cleans = Arrays.stream(insns).filter(n -> n instanceof MethodInsnNode m
                            && m.owner.equals("serverfixes/hydration/DrinkTags") && m.name.equals("clean")).count();
                        long returns = Arrays.stream(insns).filter(n -> n.getOpcode() == Opcodes.ARETURN).count();
                        if (cleans != 1 || returns != 1) throw new AssertionError("Purity tag cleanup missing");
                        System.out.println(key + ": installed bytecode verified");
                        continue;
                    }
                    long tags = Arrays.stream(method.instructions.toArray())
                        .filter(n -> key.equals("hydration_kettle") ? n instanceof LdcInsnNode ldc && "Purity".equals(ldc.cst)
                            : n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/DrinkTags")
                                && m.name.equals("purify")).count();
                    if (tags != (key.equals("hydration_kettle") ? 3 : key.equals("hydration_create") ? 2 : 1))
                        throw new AssertionError("Missing purity writes");
                    long returns = Arrays.stream(method.instructions.toArray())
                        .filter(n -> n.getOpcode() == (key.equals("hydration_kettle") ? Opcodes.IRETURN : Opcodes.ARETURN)).count();
                    if (returns != tags) throw new AssertionError("Changed original return behavior");
                    System.out.println(key + ": installed bytecode verified");
                }
                MethodNode changed = new MethodNode();
                engine.put("method", changed);
                boolean failed = false;
                try { engine.eval("transforms.hydration_kettle.transformer(method)"); }
                catch (javax.script.ScriptException expected) { failed = true; }
                if (!failed) throw new AssertionError("Changed mod methods must fail loudly");
                boolean pouringFailed = false;
                try { engine.eval("transforms.hydration_kettle_pour_recipe.transformer(method)"); }
                catch (javax.script.ScriptException expected) { pouringFailed = true; }
                if (!pouringFailed) throw new AssertionError("Changed pouring lookup must fail loudly");
                boolean purityFailed = false;
                try { engine.eval("transforms.hydration_purity_tags.transformer(method)"); }
                catch (javax.script.ScriptException expected) { purityFailed = true; }
                if (!purityFailed) throw new AssertionError("Changed Thirst addPurity must fail loudly");
                boolean brewGuardFailed = false;
                try { engine.eval("transforms.hydration_kettle_brew_guard.transformer(method)"); }
                catch (javax.script.ScriptException expected) { brewGuardFailed = true; }
                if (!brewGuardFailed) throw new AssertionError("Changed kettle canBrew must fail loudly");
                engine.eval(Files.readString(root.resolve("tools/hydration-compat/coremods/cooking_runtime.js")));
                engine.put("cooking", engine.eval("initializeCoreMod()"));
                String[] keys = engine.eval("Object.keys(cooking).join(',')").toString().split(",");
                Path libraries = Path.of(System.getenv().getOrDefault("MC_LIBRARIES",
                    System.getProperty("user.home") + "/.local/share/ModrinthApp/meta/libraries"));
                for (String key : keys) {
                    String cls = engine.eval("cooking." + key + ".target.class").toString();
                    String methodName = engine.eval("cooking." + key + ".target.methodName").toString();
                    String desc = engine.eval("cooking." + key + ".target.methodDesc").toString();
                    Path path = cls.startsWith("net.minecraft.")
                        ? libraries.resolve("net/minecraftforge/forge/1.20.1-47.4.28/forge-1.20.1-47.4.28-client.jar")
                        : root.resolve("mods/" + (cls.startsWith("dev.ghen.thirst.")
                            ? "ThirstWasTaken-1.20.1-1.4.0.jar" : cls.startsWith("umpaz.") ? "farmersrespite-1.20.1-2.1.2.jar"
                            : cls.startsWith("net.yirmiri.") ? "forge-dungeonsdelight-1.20.1-1.3.1.jar" : "FarmersDelight-1.20.1-1.3.4.jar"));
                    if (cls.equals("net.minecraft.world.level.block.CakeBlock")
                            || cls.equals("net.minecraft.world.level.block.AbstractFurnaceBlock"))
                        path = libraries.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");
                    ClassNode node = new ClassNode();
                    try (var jar = new JarFile(path.toFile())) {
                        new ClassReader(jar.getInputStream(jar.getJarEntry(cls.replace('.', '/') + ".class"))).accept(node, 0);
                    }
                    var methods = node.methods.stream().filter(m -> m.name.equals(methodName) && m.desc.equals(desc)).toList();
                    if (methods.size() != 1) throw new AssertionError("Cooking hook missing: " + key + "/" + methodName);
                    MethodNode method = methods.get(0);
                    engine.put("method", method);
                    engine.eval("cooking." + key + ".transformer(method)");
                    method.maxStack += 12;
                    new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
                    long calls = Arrays.stream(method.instructions.toArray()).filter(n -> n instanceof MethodInsnNode m
                        && (m.owner.equals("serverfixes/hydration/Cooking")
                            || m.owner.equals("serverfixes/hydration/FoodStacks"))).count();
                    if (calls < 1) throw new AssertionError("Cooking helper not injected: " + key);
                    if (key.endsWith("_points") && Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                            n instanceof MethodInsnNode m && m.name.equals("splitAndSpawnExperience")))
                        throw new AssertionError("Small-recipe native XP spawning must remain: " + key);
                    if (key.equals("cooking_cake_bite") && Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                            n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/Cooking")
                                && m.name.equals("cakeBite")))
                        throw new AssertionError("Cake bite food values were not replaced");
                    if (key.equals("cooking_thirst_tick") && Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                            n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/Cooking")
                                && m.name.equals("thirstHungerEffectExhaustion")))
                        throw new AssertionError("Thirst Nourishment must suppress Hunger-driven thirst exhaustion");
                    if (key.equals("cooking_thirst_tick") && Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                            n instanceof MethodInsnNode m && m.owner.equals("serverfixes/hydration/Cooking")
                                && m.name.equals("thirstEffectExhaustion")))
                        throw new AssertionError("Thirst effect exhaustion hook missing");
                    if (key.equals("cooking_kettle_hand") || key.equals("cooking_kettle_brew")) {
                        engine.eval("transforms." + (key.equals("cooking_kettle_hand") ? "hydration_kettle_pour_use" : "hydration_kettle") + ".transformer(method)");
                        method.maxStack += 8;
                        new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
                    }
                    System.out.println(key + ": installed bytecode verified");
                }
                engine.eval(Files.readString(root.resolve("tools/hydration-compat/coremods/thirst_hud.js")));
                Object thirstHud = engine.eval("initializeCoreMod()");
                engine.put("thirstHud", thirstHud);
                String cls = engine.eval("thirstHud.hydration_thirst_hud.target.class").toString();
                String methodName = engine.eval("thirstHud.hydration_thirst_hud.target.methodName").toString();
                String desc = engine.eval("thirstHud.hydration_thirst_hud.target.methodDesc").toString();
                ClassNode node = new ClassNode();
                try (var jar = new JarFile(root.resolve("mods/ThirstWasTaken-1.20.1-1.4.0.jar").toFile())) {
                    new ClassReader(jar.getInputStream(jar.getJarEntry(cls.replace('.', '/') + ".class"))).accept(node, 0);
                }
                var methods = node.methods.stream().filter(m -> m.name.equals(methodName) && m.desc.equals(desc)).toList();
                if (methods.size() != 1) throw new AssertionError("Thirst HUD render method missing");
                MethodNode method = methods.get(0);
                engine.put("method", method);
                engine.eval("thirstHud.hydration_thirst_hud.transformer(method)");
                method.maxStack += 2;
                new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
                if (Arrays.stream(method.instructions.toArray()).noneMatch(n ->
                        n instanceof FieldInsnNode f && f.getOpcode() == Opcodes.PUTSTATIC
                            && f.owner.equals("dev/ghen/thirst/foundation/gui/ThirstBarRenderer")
                            && f.name.equals("THIRST_ICONS")))
                    throw new AssertionError("Thirst HUD texture selection hook missing");
                System.out.println("hydration_thirst_hud: installed bytecode verified");
                engine.eval(Files.readString(root.resolve("tools/hydration-compat/coremods/kettle_slots.js")));
                engine.put("kettleSlots", engine.eval("initializeCoreMod()"));
                for (String key : engine.eval("Object.keys(kettleSlots).join(',')").toString().split(",")) {
                    String slotCls = engine.eval("kettleSlots." + key + ".target.class").toString();
                    String slotName = engine.eval("kettleSlots." + key + ".target.methodName").toString();
                    String slotDesc = engine.eval("kettleSlots." + key + ".target.methodDesc").toString();
                    ClassNode slotNode = new ClassNode();
                    try (var jar = new JarFile(root.resolve("mods/farmersrespite-1.20.1-2.1.2.jar").toFile())) {
                        new ClassReader(jar.getInputStream(jar.getJarEntry(slotCls.replace('.', '/') + ".class"))).accept(slotNode, 0);
                    }
                    var slotMethods = slotNode.methods.stream()
                        .filter(m -> m.name.equals(slotName) && m.desc.equals(slotDesc)).toList();
                    if (slotMethods.size() != 1) throw new AssertionError("Kettle slot hook missing: " + key);
                    MethodNode slotMethod = slotMethods.get(0);
                    engine.put("method", slotMethod);
                    if (key.equals("kettle_slots_brew")) {
                        engine.eval("transforms.hydration_kettle.transformer(method)");
                        engine.eval("cooking.cooking_kettle_brew.transformer(method)");
                    }
                    engine.eval("kettleSlots." + key + ".transformer(method)");
                    for (var insn : slotMethod.instructions) {
                        if (insn.getOpcode() == org.objectweb.asm.Opcodes.BIPUSH
                                && ((org.objectweb.asm.tree.IntInsnNode) insn).operand != (byte) ((org.objectweb.asm.tree.IntInsnNode) insn).operand)
                            throw new AssertionError(key + ": BIPUSH constant out of byte range");
                    }
                    if (key.equals("kettle_slots_jei_background") && slotMethod.instructions.toArray().length > 0
                            && java.util.Arrays.stream(slotMethod.instructions.toArray())
                                .noneMatch(i -> i instanceof org.objectweb.asm.tree.IntInsnNode n && n.operand == 135))
                        throw new AssertionError("JEI kettle background must be 135 wide");
                    slotMethod.maxStack += 12;
                    new Analyzer<BasicValue>(new BasicVerifier()).analyze(slotNode.name, slotMethod);
                    System.out.println(key + ": installed bytecode verified");
                }
                MethodNode emptyKettle = new MethodNode();
                engine.put("method", emptyKettle);
                boolean slotsFailed = false;
                try { engine.eval("kettleSlots.kettle_slots_menu.transformer(method)"); }
                catch (javax.script.ScriptException expected) { slotsFailed = true; }
                if (!slotsFailed) throw new AssertionError("Changed kettle methods must fail loudly");
                engine.eval(Files.readString(root.resolve("tools/hydration-compat/coremods/sugar_water.js")));
                engine.put("sugarWater", engine.eval("initializeCoreMod()"));
                for (String key : engine.eval("Object.keys(sugarWater).join(',')").toString().split(",")) {
                    String sugarCls = engine.eval("sugarWater." + key + ".target.class").toString();
                    String sugarName = engine.eval("sugarWater." + key + ".target.methodName").toString();
                    String sugarDesc = engine.eval("sugarWater." + key + ".target.methodDesc").toString();
                    ClassNode sugarNode = new ClassNode();
                    String sugarJar = sugarCls.startsWith("dev.ghen.thirst.") ? "ThirstWasTaken-1.20.1-1.4.0.jar"
                        : "the_bumblezone-7.15.2+1.20.1-forge.jar";
                    try (var jar = new JarFile(root.resolve("mods/" + sugarJar).toFile())) {
                        new ClassReader(jar.getInputStream(jar.getJarEntry(sugarCls.replace('.', '/') + ".class"))).accept(sugarNode, 0);
                    }
                    var sugarMethods = sugarNode.methods.stream()
                        .filter(m -> m.name.equals(sugarName) && m.desc.equals(sugarDesc)).toList();
                    if (sugarMethods.size() != 1) throw new AssertionError("Sugar water hook missing: " + key);
                    MethodNode sugarMethod = sugarMethods.get(0);
                    engine.put("method", sugarMethod);
                    engine.eval("sugarWater." + key + ".transformer(method)");
                    if (key.equals("sugar_water_haste") && Arrays.stream(sugarMethod.instructions.toArray()).noneMatch(n ->
                            n instanceof org.objectweb.asm.tree.IntInsnNode i && i.operand == 300))
                        throw new AssertionError("Sugar water Haste must last 300 ticks");
                    sugarMethod.maxStack += 2;
                    new Analyzer<BasicValue>(new BasicVerifier()).analyze(sugarNode.name, sugarMethod);
                    System.out.println(key + ": installed bytecode verified");
                }
            }
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
