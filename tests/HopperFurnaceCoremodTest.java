import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

/** Runs hopper_queue.js over the real Better Inventory classes. Args: coremod, mod jar. */
class HopperFurnaceCoremodTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static boolean calls(MethodNode method, String name) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && call.name.equals(name)
                    && call.owner.startsWith("serverfixes/hopperfurnace/")) return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(Path.of(args[0])));
        var transformers = (ScriptObjectMirror) engine.eval("initializeCoreMod()");
        check(transformers.size() == 4, "state, service, menu and screen");
        int hooks = 0;
        try (JarFile jar = new JarFile(args[1])) {
            for (Object value : transformers.values()) {
                var entry = (ScriptObjectMirror) value;
                String name = (String) ((ScriptObjectMirror) entry.get("target")).get("name");
                ClassNode node = new ClassNode();
                try (var in = jar.getInputStream(jar.getJarEntry(name.replace('.', '/') + ".class"))) {
                    new ClassReader(in).accept(node, 0);
                }
                ((ScriptObjectMirror) entry.get("transformer")).call(null, node);
                node.accept(new ClassWriter(ClassWriter.COMPUTE_MAXS));
                for (MethodNode method : node.methods) {
                    method.maxStack += 8;
                    new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
                    for (String hook : new String[] {"grow", "tick", "quickMove", "extraSlots", "panel", "arrowTop"}) {
                        if (calls(method, hook)) hooks++;
                    }
                    if (node.name.endsWith("FurnaceState") && (method.name.equals("<init>")
                            || method.name.equals("isEmpty") || method.name.equals("load"))) {
                        for (AbstractInsnNode insn : method.instructions) {
                            check(insn.getOpcode() != Opcodes.ICONST_3, method.name + " still counts three");
                        }
                    }
                }
            }
        }
        check(hooks == 6, "every hook wired once, saw " + hooks);
        System.out.println("Hopper furnace transforms verified");
    }
}
