package serverfixes.forgescale;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

public class ForgeScaleTest {
    public static void main(String[] args) throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/save.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hook = initializeCoreMod().forgescale_save");
        var owner = new ClassNode();
        new ClassReader((String) engine.eval("hook.target.class")).accept(owner, 0);
        String name = (String) engine.eval("hook.target.methodName");
        String desc = (String) engine.eval("hook.target.methodDesc");
        var method = owner.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("hook.transformer(method)");
        if (Arrays.stream(method.instructions.toArray()).noneMatch(i -> i instanceof MethodInsnNode call
                && call.owner.equals("serverfixes/forgescale/LevelSave") && call.name.equals("write")))
            throw new AssertionError("Save hook missing");

        try (var script = ForgeScaleTest.class.getResourceAsStream("/coremods/chunk_wait.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var waitHook = initializeCoreMod().forgescale_chunk_wait");
        var cache = new ClassNode();
        new ClassReader((String) engine.eval("waitHook.target.class")).accept(cache, 0);
        String waitName = (String) engine.eval("waitHook.target.methodName");
        String waitDesc = (String) engine.eval("waitHook.target.methodDesc");
        var lookup = cache.methods.stream().filter(m -> m.name.equals(waitName) && m.desc.equals(waitDesc))
            .findFirst().orElseThrow();
        engine.put("lookup", lookup);
        engine.eval("waitHook.transformer(lookup)");
        new Analyzer<>(new BasicVerifier()).analyze(cache.name, lookup);
        var calls = Arrays.stream(lookup.instructions.toArray())
            .filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
            .map(call -> call.name).toList();
        int wait = calls.indexOf("m_18701_");
        if (wait <= 0 || !calls.get(wait - 1).equals("nanoTime") || !calls.get(wait + 1).equals("record")
                || !calls.get(wait + 2).equals("join")) throw new AssertionError(calls);

        File file = Path.of(args[0], "level.dat").toFile();
        var tag = new CompoundTag();
        System.setProperty("forgescale.parallelSave", "true");
        for (int size : new int[]{0, 65535, 65536, 65537, 2_000_000}) {
            byte[] payload = new byte[size];
            new Random(42).nextBytes(payload);
            tag.m_128382_("payload", payload);
            LevelSave.write(tag, file);
            if (!tag.equals(NbtIo.m_128937_(file))) throw new AssertionError("Corrupt save: " + size);
        }
        Thread caller = Thread.currentThread();
        try {
            LevelSave.encode(tag, new OutputStream() {
                @Override public void write(int b) throws IOException {
                    if (Thread.currentThread() != caller) throw new IOException("worker disk failure");
                }
            });
            throw new AssertionError("Worker failure lost");
        } catch (IOException expected) {
            if (!"worker disk failure".equals(expected.getMessage())) throw expected;
        }

        if (args.length > 1) {
            var world = new CompoundTag();
            for (int i = 0; i < 40000; i++)
                world.m_128359_("key_" + i, "minecraft:worldgen/structure/fixture_" + (i % 317));
            long[][] samples = new long[2][15];
            for (int i = -5; i < 15; i++) {
                for (int mode = 0; mode < 2; mode++) {
                    System.setProperty("forgescale.parallelSave", Boolean.toString(mode == 1));
                    long start = System.nanoTime();
                    LevelSave.write(world, file);
                    if (i >= 0) samples[mode][i] = System.nanoTime() - start;
                    if (!world.equals(NbtIo.m_128937_(file))) throw new AssertionError("Benchmark save");
                }
            }
            for (long[] times : samples) Arrays.sort(times);
            System.out.printf("Synthetic save median: vanilla %.2f ms, pipeline %.2f ms%n",
                samples[0][7] / 1e6, samples[1][7] / 1e6);
        }
    }
}
