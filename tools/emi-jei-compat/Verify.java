import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import javax.script.ScriptEngine;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

/** Applies the coremod to the installed EMI classes and checks the result against the installed JEI API. */
class Verify {
    public static void main(String[] args) throws Exception {
        ScriptEngine engine = new NashornScriptEngineFactory().getScriptEngine("--language=es6");
        engine.eval(Files.readString(Path.of(args[0])));
        engine.put("t", engine.eval("initializeCoreMod()"));
        String emi = args[1], jei = args[2];

        ClassNode util = read(emi, "dev/emi/emi/jemi/JemiUtil");
        MethodNode getStack = util.methods.stream().filter(m -> m.name.equals("getStack")
            && m.desc.equals("(Lmezz/jei/api/ingredients/ITypedIngredient;)Ldev/emi/emi/api/stack/EmiStack;")).findFirst().orElseThrow();
        engine.put("method", getStack);
        engine.eval("t.emi_jei_null_ingredient.transformer(method)");
        if (getStack.instructions.getFirst().getOpcode() != Opcodes.ALOAD) throw new AssertionError("Null guard not first");
        new Analyzer<>(new BasicVerifier()).analyze(util.name, getStack);
        System.out.println("JemiUtil.getStack null guard verified");

        ClassNode slot = read(emi, "dev/emi/emi/jemi/impl/JemiRecipeSlot");
        if (slot.methods.stream().anyMatch(m -> m.name.equals("getAllIngredientsList")))
            throw new AssertionError("Installed EMI already implements getAllIngredientsList; remove this patch");
        engine.put("node", slot);
        engine.eval("t.emi_jei_slot_list.transformer(node)");
        MethodNode added = slot.methods.stream().filter(m -> m.name.equals("getAllIngredientsList")).findFirst().orElseThrow();
        new Analyzer<>(new BasicVerifier()).analyze(slot.name, added);
        if (slot.methods.stream().noneMatch(m -> m.name.equals("getAllIngredients") && m.desc.equals("()Ljava/util/stream/Stream;")))
            throw new AssertionError("EMI getAllIngredients changed");
        ClassNode view = read(jei, "mezz/jei/api/gui/ingredient/IRecipeSlotView");
        MethodNode required = view.methods.stream().filter(m -> m.name.equals("getAllIngredientsList")).findFirst().orElseThrow();
        if (!required.desc.equals(added.desc) || (required.access & Opcodes.ACC_ABSTRACT) == 0)
            throw new AssertionError("JEI getAllIngredientsList signature changed");
        if (!slot.interfaces.contains(view.name)) throw new AssertionError("JemiRecipeSlot no longer implements IRecipeSlotView");
        new ClassWriter(ClassWriter.COMPUTE_MAXS).visitEnd();
        System.out.println("JemiRecipeSlot.getAllIngredientsList verified against installed JEI");

        var allowed = Set.of("org.objectweb.asm.Opcodes", "org.objectweb.asm.tree.InsnNode",
            "org.objectweb.asm.tree.MethodInsnNode");
        var delightEngine = new NashornScriptEngineFactory().getScriptEngine(allowed::contains);
        delightEngine.eval(Files.readString(Path.of(args[3])));
        delightEngine.eval("var patch = initializeCoreMod().emidelight_duplicate_tabs");
        ClassNode delight = args.length > 4
            ? read(args[4], "dev/mayo/emidelight/client/emi/EmiDelightPlugin")
            : new ClassNode();
        if (args.length <= 4) {
            delight.name = "dev/mayo/emidelight/client/emi/EmiDelightPlugin";
            MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "register",
                "(Ldev/emi/emi/api/EmiRegistry;)V", null, null);
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
                "dev/mayo/emidelight/client/emi/EmiDelightCategories", "all", "()Ljava/util/List;", false));
            method.instructions.add(new InsnNode(Opcodes.POP));
            method.instructions.add(new InsnNode(Opcodes.RETURN));
            method.maxStack = 1;
            method.maxLocals = 2;
            delight.methods.add(method);
        }
        delightEngine.put("pluginClass", delight.name.replace('/', '.'));
        if (!Boolean.TRUE.equals(delightEngine.eval("patch.target.class === pluginClass")))
            throw new AssertionError("Wrong EMI Delight target");
        var name = delightEngine.eval("patch.target.methodName");
        var desc = delightEngine.eval("patch.target.methodDesc");
        MethodNode register = delight.methods.stream().filter(m -> m.name.equals(name)
            && m.desc.equals(desc)).findFirst().orElseThrow();
        delightEngine.put("method", register);
        delightEngine.eval("patch.transformer(method)");
        if (register.instructions.size() != 1 || register.instructions.getFirst().getOpcode() != Opcodes.RETURN)
            throw new AssertionError("EMI Delight duplicate categories were not suppressed");
        new Analyzer<>(new BasicVerifier()).analyze(delight.name, register);
        var changed = new MethodNode();
        changed.instructions.add(new InsnNode(Opcodes.RETURN));
        delightEngine.put("method", changed);
        boolean rejected = false;
        try { delightEngine.eval("patch.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Unknown EMI Delight registration was accepted");
        System.out.println("EMI Delight duplicate categories suppressed");
    }

    static ClassNode read(String jar, String type) throws Exception {
        try (JarFile file = new JarFile(jar); var stream = file.getInputStream(file.getJarEntry(type + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }
}
