package serverfixes.forgescale;

import java.nio.charset.StandardCharsets;
import java.util.List;
import net.minecraft.world.phys.AABB;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Checks which real entity classes count as solid, the overlap test and the patched query.
public final class ForgeScaleSolidEntitiesTest {
    private static final String GETTER = "net.minecraft.world.level.EntityGetter";

    public static void main(String[] args) throws Exception {
        if (!SolidEntities.ENABLED) throw new AssertionError("Runtime method names not found");
        // Vanilla's solid entities are found, ordinary mobs are not.
        for (var name : new String[] {"vehicle.Boat", "vehicle.ChestBoat", "monster.Shulker"})
            if (!SolidEntities.solid(type(name))) throw new AssertionError("Not solid: " + name);
        for (var name : new String[] {"monster.Zombie", "monster.ZombieVillager", "monster.Pillager",
                "monster.Creeper", "npc.Villager", "animal.Cow", "item.ItemEntity", "vehicle.Minecart"})
            if (SolidEntities.solid(type(name))) throw new AssertionError("Solid: " + name);
        // Vehicles decide for themselves what they hit, so their movement keeps the full search.
        for (var name : new String[] {"vehicle.Boat", "vehicle.Minecart", "vehicle.ChestBoat"})
            if (!SolidEntities.ownRules(type(name))) throw new AssertionError("Default rules: " + name);
        for (var name : new String[] {"monster.Zombie", "monster.Pillager", "npc.Villager", "item.ItemEntity"})
            if (SolidEntities.ownRules(type(name))) throw new AssertionError("Own rules: " + name);

        var query = new AABB(0, 0, 0, 1, 1, 1);
        var away = new AABB(3, 0, 0, 4, 1, 1);
        var overlapping = new AABB(0.5, 0, 0, 1.5, 1, 1);
        var grazing = new AABB(1.00000005, 0, 0, 2, 1, 1);
        if (!SolidEntities.clear(List.of(away), box -> true, box -> box, query)) throw new AssertionError("Far box");
        for (var near : new AABB[] {overlapping, grazing})
            if (SolidEntities.clear(List.of(away, near), box -> true, box -> box, query))
                throw new AssertionError("Missed " + near);
        if (!SolidEntities.clear(List.of(overlapping), box -> false, box -> box, query))
            throw new AssertionError("Another level counted");
        // Anything that is not the server's own level runs vanilla.
        if (SolidEntities.none(new Object(), null, query)) throw new AssertionError("Skipped unknown getter");
        link();
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName("net.minecraft.world.entity." + name, false,
            ForgeScaleSolidEntitiesTest.class.getClassLoader());
    }

    private static void link() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleSolidEntitiesTest.class.getResourceAsStream("/coremods/solid_entities.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hook = initializeCoreMod().forgescale_solid_entities");
        var owner = new ClassNode();
        new ClassReader(GETTER).accept(owner, 0);
        String name = (String) engine.eval("hook.target.methodName");
        String desc = (String) engine.eval("hook.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("hook.transformer(method)");
        new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        var loader = new ClassLoader(ForgeScaleSolidEntitiesTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(GETTER)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        Class.forName(GETTER, true, loader).getDeclaredMethods();
    }
}
