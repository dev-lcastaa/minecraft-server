package serverfixes.forgescale;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Runs the patched SynchedEntityData itself, with the switch on or off.
public final class ForgeScaleEntityDataTest {
    private static final String TARGET = "net.minecraft.network.syncher.SynchedEntityData";

    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String SERIALIZERS = "net.minecraft.network.syncher.EntityDataSerializers";

    public static void main(String[] args) throws Exception {
        var type = patched();
        // Stand-ins avoid Minecraft's registries, which only start inside a running Forge.
        var entityType = type.getClassLoader().loadClass(ENTITY);
        var entity = entityType.getConstructor().newInstance();
        var data = type.getConstructor(entityType).newInstance(entity);
        var mapField = type.getDeclaredField("f_135345_");
        mapField.setAccessible(true);
        boolean ours = mapField.get(data) instanceof EntityDataMap;
        if (ours != EntityDataMap.ENABLED) throw new AssertionError("Wrong map: " + mapField.get(data).getClass());

        Method define = type.getMethod("m_135372_", EntityDataAccessor.class, Object.class);
        Method get = type.getMethod("m_135370_", EntityDataAccessor.class);
        Method set = type.getMethod("m_135381_", EntityDataAccessor.class, Object.class);
        @SuppressWarnings("unchecked")
        var serializer = (EntityDataSerializer<Integer>) Proxy.newProxyInstance(
            EntityDataSerializer.class.getClassLoader(), new Class<?>[] {EntityDataSerializer.class},
            (proxy, method, values) -> method.getName().equals("m_7020_") ? values[0] : null);
        var keys = new ArrayList<EntityDataAccessor<Integer>>();
        for (int id = 0; id <= 254; id++) keys.add(new EntityDataAccessor<>(id, serializer));

        // Readers only ask for published ids while the writer keeps adding items.
        var published = new AtomicInteger();
        var failure = new AtomicReference<Throwable>();
        define.invoke(data, keys.get(0), 1000);
        var readers = new ArrayList<Thread>();
        for (int n = 0; n < 4; n++) {
            var reader = new Thread(() -> {
                try {
                    for (int i = 0; published.get() < 253; i++) {
                        int id = i % (published.get() + 1);
                        if ((int) get.invoke(data, keys.get(id)) != 1000 + id) throw new AssertionError("Bad value " + id);
                    }
                } catch (Throwable error) {
                    failure.set(error);
                }
            });
            reader.start();
            readers.add(reader);
        }
        for (int id = 1; id <= 253; id++) {
            define.invoke(data, keys.get(id), 1000 + id);
            published.set(id);
            if (id % 16 == 0) Thread.sleep(1);
        }
        for (var reader : readers) reader.join(10_000);
        if (failure.get() != null) throw new AssertionError("Concurrent read failed", failure.get());
        // Every item added by define must be on the unlocked path, not the synchronized fallback.
        if (ours) {
            var itemsField = EntityDataMap.class.getDeclaredField("items");
            itemsField.setAccessible(true);
            var items = (Object[]) itemsField.get(mapField.get(data));
            for (int id = 0; id <= 253; id++)
                if (id >= items.length || items[id] == null) throw new AssertionError("Unpublished item " + id);
        }

        if ((boolean) type.getMethod("m_135352_").invoke(data)) throw new AssertionError("New data is dirty");
        set.invoke(data, keys.get(7), 5);
        if ((int) get.invoke(data, keys.get(7)) != 5) throw new AssertionError("Set value not read back");
        if (!(boolean) type.getMethod("m_135352_").invoke(data)) throw new AssertionError("Set did not mark dirty");
        var dirty = (List<?>) type.getMethod("m_135378_").invoke(data);
        var changed = (List<?>) type.getMethod("m_252804_").invoke(data);
        if (dirty.size() != 1 || changed.size() != 1) throw new AssertionError("Sync lists: " + dirty + " " + changed);
        // Client sync path writes into existing items through the same getter map.
        type.getMethod("m_135356_", List.class).invoke(data, dirty);
        if ((int) get.invoke(data, keys.get(7)) != 5) throw new AssertionError("Applied value lost");
        try {
            get.invoke(data, keys.get(254));
            throw new AssertionError("Undefined id returned a value");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            if (!(expected.getCause() instanceof NullPointerException)) throw expected;
        }
    }

    private static Class<?> patched() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleEntityDataTest.class.getResourceAsStream("/coremods/entity_data.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hooks = initializeCoreMod()");
        var owner = new ClassNode();
        new ClassReader(TARGET).accept(owner, 0);
        for (var hook : new String[] {"forgescale_entity_data_create", "forgescale_entity_data_read"}) {
            String name = (String) engine.eval("hooks." + hook + ".target.methodName");
            String desc = (String) engine.eval("hooks." + hook + ".target.methodDesc");
            MethodNode method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
            engine.put("method", method);
            engine.eval("hooks." + hook + ".transformer(method)");
            new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] bytes = writer.toByteArray();
        // The class and its nest members must share one loader.
        var loader = new ClassLoader(ForgeScaleEntityDataTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                boolean stub = wanted.equals(ENTITY) || wanted.equals(SERIALIZERS);
                if (!stub && !wanted.equals(TARGET) && !wanted.startsWith(TARGET + "$"))
                    return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                if (loaded != null) return loaded;
                if (stub) {
                    byte[] fake = wanted.equals(ENTITY) ? entityStub() : serializersStub();
                    return defineClass(wanted, fake, 0, fake.length);
                }
                if (wanted.equals(TARGET)) return defineClass(wanted, bytes, 0, bytes.length);
                try (var stream = getParent().getResourceAsStream(wanted.replace('.', '/') + ".class")) {
                    byte[] nested = stream.readAllBytes();
                    return defineClass(wanted, nested, 0, nested.length);
                } catch (java.io.IOException error) {
                    throw new ClassNotFoundException(wanted, error);
                }
            }
        };
        return Class.forName(TARGET, true, loader);
    }

    private static byte[] entityStub() {
        var writer = stub(ENTITY);
        var init = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        for (var hook : new String[][] {{"m_7350_", "(Lnet/minecraft/network/syncher/EntityDataAccessor;)V"},
                                        {"m_269505_", "(Ljava/util/List;)V"}}) {
            var method = writer.visitMethod(Opcodes.ACC_PUBLIC, hook[0], hook[1], null, null);
            method.visitInsn(Opcodes.RETURN);
            method.visitMaxs(0, 2);
        }
        return writer.toByteArray();
    }

    private static byte[] serializersStub() {
        var writer = stub(SERIALIZERS);
        var id = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "m_135052_",
            "(Lnet/minecraft/network/syncher/EntityDataSerializer;)I", null, null);
        id.visitInsn(Opcodes.ICONST_0);
        id.visitInsn(Opcodes.IRETURN);
        id.visitMaxs(1, 1);
        return writer.toByteArray();
    }

    private static ClassWriter stub(String name) {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name.replace('.', '/'), null, "java/lang/Object", null);
        return writer;
    }
}
