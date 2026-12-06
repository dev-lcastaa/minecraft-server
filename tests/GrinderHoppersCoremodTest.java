import java.io.File;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.jar.JarFile;
import net.minecraft.core.Direction;
import net.minecraft.world.WorldlyContainer;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class GrinderHoppersCoremodTest {
    static final String TOKEN = "net/minecraftforge/common/capabilities/CapabilityToken";
    static final String GRINDER = "com/lion/villagersplus/blockentities/OreGrinderBlockEntity";

    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/grinder_hoppers.js")));
        var clazz = new ClassNode();
        try (var jar = new JarFile(root.resolve("mods/villagersplus-forge-mc1.20.1-4.1.1.jar").toFile())) {
            new ClassReader(jar.getInputStream(jar.getJarEntry(GRINDER + ".class"))).accept(clazz, 0);
        }
        engine.put("clazz", clazz);
        engine.eval("initializeCoreMod().grinder_hoppers.transformer(clazz)");
        for (var method : clazz.methods) new Analyzer<>(new BasicVerifier()).analyze(clazz.name, method);
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().grinder_hoppers.transformer(clazz)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        check(rejected, "Re-patching the grinder must fail");
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        clazz.accept(writer);
        byte[] grinder = writer.toByteArray();

        var urls = new ArrayList<URL>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator))
            urls.add(Path.of(entry).toUri().toURL());
        // Child-first loader standing in for FML: applies the coremod and Forge's CapabilityToken transformer.
        var loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                if (name.equals(GRINDER.replace('/', '.'))) return defineClass(name, grinder, 0, grinder.length);
                if (!name.equals(TOKEN.replace('/', '.'))) return super.findClass(name);
                try (var input = getResourceAsStream(TOKEN + ".class")) {
                    var token = new ClassNode();
                    new ClassReader(input).accept(token, 0);
                    var getType = token.methods.stream().filter(m -> m.name.equals("getType")).findFirst().orElseThrow();
                    getType.instructions.clear();
                    getType.tryCatchBlocks.clear();
                    getType.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
                    getType.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Object", "getClass",
                        "()Ljava/lang/Class;", false));
                    getType.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class",
                        "getGenericSuperclass", "()Ljava/lang/reflect/Type;", false));
                    getType.instructions.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/reflect/ParameterizedType"));
                    getType.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,
                        "java/lang/reflect/ParameterizedType", "getActualTypeArguments", "()[Ljava/lang/reflect/Type;", true));
                    getType.instructions.add(new InsnNode(Opcodes.ICONST_0));
                    getType.instructions.add(new InsnNode(Opcodes.AALOAD));
                    getType.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/lang/reflect/Type",
                        "getTypeName", "()Ljava/lang/String;", true));
                    getType.instructions.add(new InsnNode(Opcodes.ARETURN));
                    var tokenWriter = new ClassWriter(ClassWriter.COMPUTE_MAXS);
                    token.accept(tokenWriter);
                    byte[] bytes = tokenWriter.toByteArray();
                    return defineClass(name, bytes, 0, bytes.length);
                } catch (java.io.IOException error) {
                    throw new ClassNotFoundException(name, error);
                }
            }

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (getClassLoadingLock(name)) {
                    var loaded = findLoadedClass(name);
                    if (loaded == null) {
                        try { loaded = findClass(name); }
                        catch (ClassNotFoundException missing) { loaded = super.loadClass(name, false); }
                    }
                    return loaded;
                }
            }
        };
        Thread.currentThread().setContextClassLoader(loader);
        loader.loadClass("GrinderHoppersCoremodTest$Scenario").getMethod("run").invoke(null);
        System.out.println("Ore grinder sided hopper handlers passed");
    }

    public static final class Scenario {
        public static void run() throws Exception {
            var type = Class.forName(GRINDER.replace('/', '.'));
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            var grinder = ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(type);
            Field itemHandler = type.getSuperclass().getDeclaredField("itemHandler");
            itemHandler.setAccessible(true);
            LazyOptional<?> unsided = LazyOptional.of(() -> "unsided");
            itemHandler.set(grinder, unsided);
            var sided = (WorldlyContainer) grinder;
            check(Arrays.equals(sided.m_7071_(Direction.UP), new int[] {0}), "Top must feed the ore slot");
            check(Arrays.equals(sided.m_7071_(Direction.DOWN), new int[] {2, 1}), "Bottom must drain output and buckets");
            check(Arrays.equals(sided.m_7071_(Direction.EAST), new int[] {1, 3}), "Sides must feed fuel and pickaxes");

            var get = type.getMethod("getCapability", net.minecraftforge.common.capabilities.Capability.class, Direction.class);
            var top = (LazyOptional<?>) get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.UP);
            var bottom = (LazyOptional<?>) get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.DOWN);
            var west = (LazyOptional<?>) get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.WEST);
            check(((IItemHandler) top.resolve().orElseThrow()).getSlots() == 1, "Top handler must expose one slot");
            check(((IItemHandler) bottom.resolve().orElseThrow()).getSlots() == 2, "Bottom handler must expose two slots");
            check(((IItemHandler) west.resolve().orElseThrow()).getSlots() == 2, "Side handler must expose two slots");
            check(get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.UP) == top, "Handlers must be cached");
            check(get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.SOUTH) == west, "Sides share a handler");
            check(get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, null) == unsided, "Unsided access is unchanged");

            type.getMethod("invalidateCaps").invoke(grinder);
            check(!top.isPresent() && !bottom.isPresent() && !west.isPresent() && !unsided.isPresent(),
                "Invalidation must drop every handler");
            var revived = (LazyOptional<?>) get.invoke(grinder, ForgeCapabilities.ITEM_HANDLER, Direction.UP);
            check(revived != top && revived.isPresent(), "Handlers must be rebuilt after invalidation");
        }
    }
}
