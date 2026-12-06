import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class HerobrineLettersCoremodTest {
    static final String BUILDER = "com/lgow/endofherobrine/entity/herobrine/Builder";

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static AbstractInsnNode real(AbstractInsnNode node) {
        while (node != null && node.getOpcode() < 0) node = node.getNext();
        return node;
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/herobrine_letters.js")));
        var clazz = new ClassNode();
        try (var jar = new JarFile(root.resolve("mods/endofherobrine-1.20.1-1.0.8.2.jar").toFile())) {
            new ClassReader(jar.getInputStream(jar.getJarEntry(BUILDER + ".class"))).accept(clazz, 0);
        }
        MethodNode build = clazz.methods.stream().filter(m -> m.name.equals("build") && m.desc.equals("()V"))
            .findFirst().orElseThrow();
        engine.put("method", build);
        engine.eval("initializeCoreMod().herobrine_letters.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(clazz.name, build);

        int gates = 0;
        for (var node : build.instructions) {
            if (!(node instanceof MethodInsnNode call) || !call.name.equals("skipLetter")) continue;
            gates++;
            var before = node.getPrevious().getPrevious();
            check(before instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFEQ,
                "The gate must sit at the start of the letter branch");
            var skip = (JumpInsnNode) real(node.getNext());
            var sign = real(real(skip.getNext()).getNext());
            check(sign instanceof MethodInsnNode m && m.name.equals("buildSign"), "Skipped letters must build a sign");
            check(real(sign.getNext()).getOpcode() == Opcodes.RETURN, "Skipped letters must not build or advance");
            boolean letterAfterKeep = false;
            for (var scan = skip.label.getNext(); scan != null && !letterAfterKeep; scan = scan.getNext())
                letterAfterKeep = scan instanceof MethodInsnNode m && m.name.equals("getLetterToBuild");
            check(letterAfterKeep, "Kept rolls must still build the next letter");
        }
        check(gates == 1, "Expected exactly one letter gate, got " + gates);
        System.out.println("Herobrine letter gate verified");
    }
}
