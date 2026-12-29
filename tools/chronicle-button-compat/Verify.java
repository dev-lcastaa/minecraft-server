import java.nio.file.*;
import java.util.jar.JarFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

/** Applies the coremod to the installed Graveyard class. Run with a stand-in for ASMAPI.mapMethod. */
class Verify {
    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine("--language=es6");
        engine.eval(Files.readString(Path.of(args[0])));
        String type = "com/lion/graveyard/chronicle/client/ChronicleButton";
        ClassNode node = new ClassNode();
        try (JarFile jar = new JarFile(args[1]); var stream = jar.getInputStream(jar.getJarEntry(type + ".class"))) {
            new ClassReader(stream).accept(node, 0);
        }
        MethodNode method = node.methods.stream()
            .filter(m -> m.name.equals("followInventory") && m.desc.equals("()V")).findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("initializeCoreMod().chronicle_button_left.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
        System.out.println("ChronicleButton.followInventory patched and verified");
    }
}
