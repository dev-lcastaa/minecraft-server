import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

class BackroomsDeathCoremodTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]), fixtures = Path.of(args[1]);
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/backrooms_death.js")));
        var transforms = (ScriptObjectMirror) engine.eval("var transforms = initializeCoreMod(); transforms");
        Map<String, ClassNode> classes = new HashMap<>();
        int keepChecks = 0, spawnChecks = 0;
        for (String key : transforms.keySet()) {
            var transform = (ScriptObjectMirror) transforms.get(key);
            var target = (ScriptObjectMirror) transform.get("target");
            boolean classTarget = target.get("type").equals("CLASS");
            String name = (String) target.get(classTarget ? "name" : "class");
            ClassNode clazz = classes.get(name);
            if (clazz == null) {
                clazz = readInstalled(root, name);
                classes.put(name, clazz);
            }
            engine.put("key", key);
            if (classTarget) {
                int teleports = calls(clazz, "m_8999_");
                engine.put("clazz", clazz);
                engine.eval("transforms[key].transformer(clazz)");
                if (calls(clazz, "m_9158_") != 0 || calls(clazz, "m_8999_") != teleports)
                    throw new AssertionError("Spawn reset removed incorrectly: " + name);
                spawnChecks++;
            } else {
                MethodNode method = clazz.methods.stream().filter(m ->
                    m.name.equals(target.get("methodName")) && m.desc.equals(target.get("methodDesc")))
                    .findFirst().orElseThrow();
                engine.put("method", method);
                engine.eval("transforms[key].transformer(method)");
                for (var node : method.instructions) {
                    if (node instanceof MethodInsnNode call && call.name.equals("keepInventory")
                            && call.owner.equals("serverfixes/overhaul/BackroomsDeath")) {
                        int expectedLocal = key.equals("respawn_inventory_xp") ? 1 : 0;
                        if (!(node.getPrevious() instanceof VarInsnNode load) || load.var != expectedLocal)
                            throw new AssertionError("Death exemption must use the original player: " + key);
                        keepChecks++;
                    }
                }
                if (key.equals("respawn_destination")) {
                    var first = method.instructions.getFirst();
                    if (!(first instanceof VarInsnNode load) || load.var != 1
                            || !(first.getNext().getNext() instanceof MethodInsnNode call)
                            || !call.name.equals("prepareRespawn"))
                        throw new AssertionError("Fallback must run before vanilla reads the saved spawn");
                }
                if (key.equals("death_totem")) {
                    boolean guarded = false;
                    for (var node : method.instructions) {
                        if (node instanceof MethodInsnNode call && call.name.equals("protectedPlayer")
                                && node.getNext().getOpcode() == Opcodes.IFEQ
                                && node.getNext().getNext().getOpcode() == Opcodes.RETURN) guarded = true;
                    }
                    if (!guarded) throw new AssertionError("Backrooms death must not alter a previous Quark totem");
                }
                new Analyzer<>(new BasicVerifier()).analyze(clazz.name, method);
            }
            if (classTarget) {
                for (var method : clazz.methods) {
                    if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0)
                        new Analyzer<>(new BasicVerifier()).analyze(clazz.name, method);
                }
            }
            if (classTarget || key.contains("inventory") || key.equals("xp_drops")) {
                boolean rejected = false;
                try {
                    engine.eval(classTarget ? "transforms[key].transformer(clazz)" : "transforms[key].transformer(method)");
                } catch (javax.script.ScriptException expected) {
                    rejected = true;
                }
                if (!rejected) throw new AssertionError("Changed or duplicate targets must fail: " + key);
            }
        }
        if (keepChecks != 5 || spawnChecks != 4) throw new AssertionError("Missing death/teleport paths");

        var player = classes.get("net.minecraft.world.entity.player.Player");
        var playerFixture = readFile(fixtures, player.name);
        replace(playerFixture, method(player, "m_5907_"));
        replace(playerFixture, method(player, "m_213860_"));
        write(fixtures, playerFixture);

        var server = classes.get("net.minecraft.server.level.ServerPlayer");
        var restore = method(server, "m_9015_");
        // Execute the actual death-copy branch, omitting unrelated network/recipe tracker setup.
        LabelNode start = null, end = null;
        for (var node : restore.instructions) {
            if (node instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFEQ && start == null)
                start = jump.label;
            if (node instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.GOTO && end == null)
                end = jump.label;
        }
        if (start == null || end == null) throw new AssertionError("Death-copy branch shape changed");
        var branch = new MethodNode(Opcodes.ACC_PUBLIC, restore.name, restore.desc, null, null);
        var labels = new HashMap<LabelNode, LabelNode>();
        for (var node : restore.instructions)
            if (node instanceof LabelNode label) labels.put(label, new LabelNode());
        for (AbstractInsnNode node = start; node != end; node = node.getNext()) {
            if (node == null) throw new AssertionError("Death-copy branch end not found");
            if (!(node instanceof FrameNode)) branch.instructions.add(node.clone(labels));
        }
        branch.instructions.add(labels.get(end));
        branch.instructions.add(new InsnNode(Opcodes.RETURN));
        branch.maxLocals = 3;
        branch.maxStack = restore.maxStack;
        var serverFixture = readFile(fixtures, server.name);
        replace(serverFixture, branch);
        write(fixtures, serverFixture);

        var hooks = classes.get("dev.fallingcloud.betterinventory.logic.PlayerHooks");
        var hooksFixture = readFile(fixtures, hooks.name);
        replace(hooksFixture, method(hooks, "onClone"));
        write(fixtures, hooksFixture);
        System.out.println("Backrooms installed death, XP, extra inventory, spawn and totem paths verified");
    }

    static MethodNode method(ClassNode clazz, String name) {
        return clazz.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    static void replace(ClassNode clazz, MethodNode method) {
        clazz.methods.removeIf(m -> m.name.equals(method.name) && m.desc.equals(method.desc));
        method.access = Opcodes.ACC_PUBLIC | (method.access & Opcodes.ACC_STATIC);
        method.localVariables = null;
        clazz.methods.add(method);
    }

    static int calls(ClassNode clazz, String name) {
        int count = 0;
        for (var method : clazz.methods)
            for (var node : method.instructions)
                if (node instanceof MethodInsnNode call && call.name.equals(name)) count++;
        return count;
    }

    static ClassNode readFile(Path folder, String name) throws Exception {
        var clazz = new ClassNode();
        new ClassReader(Files.readAllBytes(folder.resolve(name + ".class"))).accept(clazz, 0);
        return clazz;
    }

    static ClassNode readInstalled(Path root, String name) throws Exception {
        String entry = name.replace('.', '/') + ".class";
        if (name.startsWith("net.minecraft.")) {
            try (var input = BackroomsDeathCoremodTest.class.getClassLoader().getResourceAsStream(entry)) {
                if (input == null) throw new AssertionError("Missing Minecraft target: " + name);
                var clazz = new ClassNode();
                new ClassReader(input).accept(clazz, 0);
                return clazz;
            }
        }
        String jarName = name.startsWith("fr.meulti.") ? "mbackrooms-1.4.0.jar" :
            name.startsWith("dev.fallingcloud.") ? "betterinventory-forge-1.20.1-2.1.0.jar" : "Quark-4.0-462.jar";
        try (var jar = new JarFile(root.resolve("mods/" + jarName).toFile())) {
            var clazz = new ClassNode();
            new ClassReader(jar.getInputStream(jar.getJarEntry(entry))).accept(clazz, 0);
            return clazz;
        }
    }

    static void write(Path folder, ClassNode clazz) throws Exception {
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        clazz.accept(writer);
        Files.write(folder.resolve(clazz.name + ".class"), writer.toByteArray());
    }
}
