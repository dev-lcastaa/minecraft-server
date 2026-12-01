import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

class ContainerLabelsCoremodTest {
    static byte[] methodBytes(MethodNode method) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "Snapshot", null, "java/lang/Object", null);
        method.accept(writer);
        writer.visitEnd();
        return writer.toByteArray();
    }

    static List<String> calls(MethodNode method) {
        List<String> calls = new ArrayList<>();
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && !call.name.equals("m_237119_"))
                calls.add(call.owner + "." + call.name + call.desc);
        }
        return calls;
    }

    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine("--language=es6");
        try (ZipFile jar = new ZipFile(args[0])) {
            engine.eval(new String(jar.getInputStream(jar.getEntry("coremods/container_labels.js")).readAllBytes(),
                                   java.nio.charset.StandardCharsets.UTF_8));
        }
        ScriptObjectMirror patches = (ScriptObjectMirror) engine.eval("initializeCoreMod()");
        Map<String, ClassNode> classes = new HashMap<>();
        for (int i = 1; i < args.length; i++) {
            Path path = Path.of(args[i]);
            List<Path> jars;
            if (Files.isDirectory(path)) {
                try (var files = Files.list(path)) {
                    jars = files.filter(p -> p.toString().endsWith(".jar")).sorted().toList();
                }
            } else jars = List.of(path);
            for (Path jarPath : jars) {
                try (ZipFile jar = new ZipFile(jarPath.toFile())) {
                    for (String key : patches.keySet()) {
                        var patch = (ScriptObjectMirror) patches.get(key);
                        var target = (ScriptObjectMirror) patch.get("target");
                        String name = ((String) target.get("name")).replace('.', '/');
                        var entry = jar.getEntry(name + ".class");
                        if (entry == null) continue;
                        ClassNode node = new ClassNode();
                        new ClassReader(jar.getInputStream(entry)).accept(node, 0);
                        classes.put(name, node);
                    }
                }
            }
        }
        int changedMethods = 0, untouchedMethods = 0, hiddenLabels = 0;
        for (String key : patches.keySet()) {
            var patch = (ScriptObjectMirror) patches.get(key);
            var target = (ScriptObjectMirror) patch.get("target");
            String name = ((String) target.get("name")).replace('.', '/');
            ClassNode node = Objects.requireNonNull(classes.get(name), name);
            Map<String, byte[]> before = new HashMap<>();
            Map<String, List<String>> beforeCalls = new HashMap<>();
            Map<String, Integer> labels = new HashMap<>();
            for (MethodNode m : node.methods) {
                String id = m.name + m.desc;
                before.put(id, methodBytes(m));
                beforeCalls.put(id, calls(m));
                int count = 0;
                for (var ins : m.instructions)
                    if (FindTargets.labelField(ins) || FindTargets.labelTranslation(ins) || FindTargets.labelGetter(ins)) count++;
                labels.put(id, count);
            }
            patch.callMember("transformer", node);
            for (MethodNode m : node.methods) {
                String id = m.name + m.desc;
                if (!FindTargets.renderMethod(name, m.name)) {
                    if (!Arrays.equals(before.get(id), methodBytes(m)))
                        throw new AssertionError("Changed non-label logic: " + name + "." + id);
                    untouchedMethods++;
                    continue;
                }
                if (!beforeCalls.get(id).equals(calls(m)))
                    throw new AssertionError("Removed tooltip, button or status draw calls: " + name + "." + id);
                int empty = 0;
                for (var ins : m.instructions) {
                    if (FindTargets.labelField(ins))
                        throw new AssertionError("Title field still drawn: " + name);
                    if (ins instanceof MethodInsnNode call && call.name.equals("m_237119_")
                            && call.getPrevious().getOpcode() == Opcodes.POP) empty++;
                }
                if (empty != labels.get(id)) throw new AssertionError("Incorrect empty labels: " + name + "." + id);
                if (empty > 0) {
                    new Analyzer<>(new BasicVerifier()).analyze(name, m);
                    hiddenLabels += empty;
                    changedMethods++;
                }
            }
        }
        if (hiddenLabels < 20 || changedMethods < 10 || untouchedMethods < 10)
            throw new AssertionError("Unexpectedly small GUI coverage");
        System.out.println("Verified " + patches.size() + " screen classes, " + hiddenLabels
            + " hidden labels, " + changedMethods + " verified renderers, " + untouchedMethods + " unchanged methods");
    }
}
