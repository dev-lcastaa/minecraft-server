import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

/** Runs drawer_slots.js over the real Cozy Home classes. Args: coremod, mod jar. */
class DrawerCoremodTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static List<Integer> pushes(MethodNode method) {
        List<Integer> values = new ArrayList<>();
        for (AbstractInsnNode insn : method.instructions) {
            if (insn.getOpcode() == Opcodes.BIPUSH) values.add(((IntInsnNode) insn).operand);
        }
        return values;
    }

    static long count(List<Integer> values, int value) {
        return values.stream().filter(v -> v == value).count();
    }

    static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(Path.of(args[0])));
        var transformers = (ScriptObjectMirror) engine.eval("initializeCoreMod()");
        check(transformers.size() == 13, "menu, screen and eleven drawers");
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
                for (MethodNode m : node.methods) {
                    m.maxStack += 8;
                    new Analyzer<>(new BasicVerifier()).analyze(node.name, m);
                }
                if (name.endsWith("DrawerGUIMenu")) {
                    List<Integer> init = pushes(method(node, "<init>"));
                    check(count(init, 26) == 5 && count(init, 44) == 7, "two rows of slots " + init);
                    List<Integer> move = pushes(method(node, "m_7648_"));
                    check(count(move, 10) == 4 && count(move, 37) == 3, "shift-click ranges " + move);
                } else if (name.endsWith("BlockEntity")) {
                    check(pushes(method(node, "<init>")).contains(10), name + " holds ten");
                }
            }
        }
        System.out.println("Drawer transforms verified");
    }
}
