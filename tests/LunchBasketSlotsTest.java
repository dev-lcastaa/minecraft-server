import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.jar.JarFile;
import javax.tools.ToolProvider;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class LunchBasketSlotsTest {
    public static void main(String[] args) throws Exception {
        Path script = Path.of(args[0]);
        Path supplementaries = Path.of(args[1]);
        Path work = Files.createTempDirectory("lunch-basket-slots-test-");
        try {
            Path stub = work.resolve("net/minecraftforge/coremod/api/ASMAPI.java");
            Files.createDirectories(stub.getParent());
            Files.writeString(stub, "package net.minecraftforge.coremod.api; public class ASMAPI {"
                + " public static String mapMethod(String n) { return n; }"
                + " public static String mapField(String n) { return n; } }");
            if (ToolProvider.getSystemJavaCompiler().run(null, null, null, stub.toString()) != 0)
                throw new AssertionError("Stub compilation failed");
            try (var loader = new URLClassLoader(new java.net.URL[]{work.toUri().toURL()},
                    LunchBasketSlotsTest.class.getClassLoader())) {
                var engine = new NashornScriptEngineFactory().getScriptEngine(new String[]{"--language=es6"}, loader);
                engine.eval(Files.readString(script));
                engine.put("transforms", engine.eval("initializeCoreMod()"));
                List<String> keys = List.of(engine.eval("Object.keys(transforms).join(',')").toString().split(","));
                for (String key : keys) {
                    String cls = engine.eval("transforms." + key + ".target.class").toString();
                    String name = engine.eval("transforms." + key + ".target.methodName").toString();
                    String desc = engine.eval("transforms." + key + ".target.methodDesc").toString();
                    ClassNode node = new ClassNode();
                    try (var jar = new JarFile(supplementaries.toFile())) {
                        var entry = jar.getJarEntry(cls.replace('.', '/') + ".class");
                        if (entry == null) throw new AssertionError(key + ": class missing " + cls);
                        new ClassReader(jar.getInputStream(entry)).accept(node, 0);
                    }
                    var methods = node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)).toList();
                    if (methods.size() != 1) throw new AssertionError(key + ": hook missing " + name + desc);
                    MethodNode method = methods.get(0);
                    engine.put("method", method);
                    engine.eval("transforms." + key + ".transformer(method)");
                    method.maxStack += 8;
                    new Analyzer<BasicValue>(new BasicVerifier()).analyze(node.name, method);
                    check(key, method);
                    System.out.println(key + ": installed bytecode verified");
                }
            }
        } finally {
            try (var paths = Files.walk(work)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void check(String key, MethodNode method) {
        AbstractInsnNode[] insns = Arrays.stream(method.instructions.toArray())
            .filter(n -> n.getOpcode() >= 0).toArray(AbstractInsnNode[]::new);
        switch (key) {
            case "lunch_basket_tile_slots", "lunch_basket_item_slots" -> {
                if (!(insns[0] instanceof IntInsnNode push && push.operand == 18 && insns[1].getOpcode() == Opcodes.IRETURN))
                    throw new AssertionError(key + ": must return 18 slots");
            }
            case "lunch_basket_item_resize" -> {
                if (Arrays.stream(insns).noneMatch(n -> n instanceof MethodInsnNode m && m.name.equals("m_128405_")))
                    throw new AssertionError(key + ": Size tag is not grown");
            }
            case "lunch_basket_menu_layout" -> {
                // Supplementaries keeps the first row y in local 6 and the row x in local 9.
                requireStore(key, insns, 16, 6);
                requireStore(key, insns, 32, 9);
            }
            case "lunch_basket_menu_shift_click" -> {
                if (Arrays.stream(insns).anyMatch(n -> n instanceof FieldInsnNode f && f.name.equals("SACK_SLOTS")))
                    throw new AssertionError(key + ": still reads the sack slot setting");
                if (Arrays.stream(insns).noneMatch(n -> n instanceof FieldInsnNode f && f.name.equals("unlockedSlots")))
                    throw new AssertionError(key + ": does not read the menu slot count");
            }
            case "lunch_basket_hud" -> {
                // The helper's returned grid top must land in local 14 (py), which drawHighlight reads afterwards.
                boolean stored = false;
                for (int i = 0; i + 1 < insns.length; i++) {
                    if (insns[i] instanceof MethodInsnNode m && m.owner.equals("serverfixes/lunchbasket/BasketHud")
                            && insns[i + 1] instanceof VarInsnNode v && v.getOpcode() == Opcodes.ISTORE && v.var == 14)
                        stored = true;
                }
                if (!stored) throw new AssertionError(key + ": BasketHud result is not stored as py");
            }
            case "lunch_basket_screen_texture" -> {
                if (Arrays.stream(insns).noneMatch(n -> n instanceof LdcInsnNode l
                        && "lunch_basket_compat:textures/gui/lunch_basket.png".equals(l.cst)))
                    throw new AssertionError(key + ": basket texture missing");
            }
            default -> {
                if (!(insns[1] instanceof FieldInsnNode || insns[1] instanceof TypeInsnNode || key.startsWith("lunch_basket_tooltip")))
                    throw new AssertionError(key + ": unexpected patch shape");
            }
        }
    }

    private static void requireStore(String key, AbstractInsnNode[] insns, int value, int local) {
        for (int i = 0; i + 1 < insns.length; i++) {
            if (insns[i] instanceof IntInsnNode push && push.operand == value
                    && insns[i + 1] instanceof VarInsnNode store && store.getOpcode() == Opcodes.ISTORE && store.var == local)
                return;
        }
        throw new AssertionError(key + ": missing override " + value + " -> local " + local);
    }
}
