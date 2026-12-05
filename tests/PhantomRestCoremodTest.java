import java.nio.file.Files;
import java.nio.file.Path;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;
import org.openjdk.nashorn.api.scripting.ScriptObjectMirror;

class PhantomRestCoremodTest {
    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(Path.of(args[0]).resolve("tools/pack-overhaul-compat/coremods/phantom_rest.js")));
        var transforms = (ScriptObjectMirror) engine.eval("var transforms = initializeCoreMod(); transforms");
        for (String key : transforms.keySet()) {
            var target = (ScriptObjectMirror) ((ScriptObjectMirror) transforms.get(key)).get("target");
            String owner = ((String) target.get("class")).replace('.', '/');
            var clazz = new ClassNode();
            try (var input = PhantomRestCoremodTest.class.getClassLoader().getResourceAsStream(owner + ".class")) {
                if (input == null) throw new AssertionError("Missing target: " + owner);
                new ClassReader(input).accept(clazz, 0);
            }
            MethodNode method = clazz.methods.stream().filter(m -> m.name.equals(target.get("methodName"))
                && m.desc.equals(target.get("methodDesc"))).findFirst().orElseThrow();
            int vanillaAwards = calls(method, "m_36220_");
            engine.put("key", key);
            engine.put("method", method);
            engine.eval("transforms[key].transformer(method)");
            new Analyzer<>(new BasicVerifier()).analyze(clazz.name, method);
            if (key.equals("awake_rest_timer")) {
                if (calls(method, "tickAwake") != 1 || calls(method, "m_36220_") != vanillaAwards - 1)
                    throw new AssertionError("Only the time-since-rest award may be replaced");
                boolean rejected = false;
                try {
                    engine.eval("transforms[key].transformer(method)");
                } catch (javax.script.ScriptException expected) {
                    rejected = true;
                }
                if (!rejected) throw new AssertionError("Changed or duplicate Player.tick targets must fail");
            } else {
                var first = method.instructions.getFirst();
                if (!(first instanceof VarInsnNode load) || load.var != 0
                        || !(first.getNext() instanceof MethodInsnNode call) || !call.name.equals("sleepFinished"))
                    throw new AssertionError("Sleep reset must run with the sleeping level before the event");
            }
        }
        System.out.println("Phantom rest coremod targets verified");
    }

    static int calls(MethodNode method, String name) {
        int count = 0;
        for (var node : method.instructions)
            if (node instanceof MethodInsnNode call && call.name.equals(name)) count++;
        return count;
    }
}
