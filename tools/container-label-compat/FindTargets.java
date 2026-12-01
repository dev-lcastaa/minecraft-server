import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

class FindTargets {
    private static final String BASE = "net/minecraft/client/gui/screens/inventory/AbstractContainerScreen";
    private static final Set<String> RENDER_METHODS = Set.of(
        "m_280003_", "m_7286_", "m_88315_", "drawForegroundText",
        "renderTitleText", "renderPlayerInventory");

    static boolean labelField(AbstractInsnNode instruction) {
        return instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
            && (field.name.equals("f_96539_") || field.name.equals("f_169604_"));
    }

    static boolean labelTranslation(AbstractInsnNode instruction) {
        return instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKESTATIC
            && call.owner.equals("net/minecraft/network/chat/Component")
            && call.name.equals("m_237115_")
            && call.desc.equals("(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;")
            && call.getPrevious() instanceof LdcInsnNode constant
            && Set.of("container.inventory", "container.crafting").contains(constant.cst);
    }

    static boolean labelGetter(AbstractInsnNode instruction) {
        return instruction instanceof MethodInsnNode call
            && ((call.name.equals("m_96636_")
                    && call.desc.equals("()Lnet/minecraft/network/chat/Component;"))
                || (call.owner.equals("net/minecraft/world/item/CreativeModeTab")
                    && call.name.equals("m_40786_")));
    }

    static boolean renderMethod(String owner, String name) {
        return RENDER_METHODS.contains(name)
            // These screens create their visible title widget during initialization.
            || (name.equals("m_7856_") && owner.equals("io/ejekta/bountiful/client/BoardScreen"));
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> parents = new HashMap<>();
        Map<String, byte[]> candidates = new TreeMap<>();
        for (String arg : args) {
            Path path = Path.of(arg);
            List<Path> jars;
            if (Files.isDirectory(path)) {
                try (var files = Files.list(path)) {
                    jars = files.filter(p -> p.toString().endsWith(".jar")).sorted().toList();
                }
            } else {
                jars = List.of(path);
            }
            for (Path jarPath : jars) {
                try (ZipFile jar = new ZipFile(jarPath.toFile())) {
                    for (var entry : Collections.list(jar.entries())) {
                        if (!entry.getName().endsWith(".class") || entry.getName().startsWith("META-INF/")) continue;
                        byte[] bytes = jar.getInputStream(entry).readAllBytes();
                        ClassReader reader = new ClassReader(bytes);
                        parents.put(reader.getClassName(), reader.getSuperName());
                        String pool = new String(bytes, StandardCharsets.ISO_8859_1);
                        if (pool.contains("f_96539_") || pool.contains("f_169604_") || pool.contains("m_280003_")
                                || pool.contains("container.inventory") || pool.contains("container.crafting")) {
                            candidates.put(reader.getClassName(), bytes);
                        }
                    }
                }
            }
        }
        Map<String, Set<String>> targets = new TreeMap<>();
        for (var entry : candidates.entrySet()) {
            String name = entry.getKey();
            Set<String> seen = new HashSet<>();
            while (name != null && !name.equals(BASE) && seen.add(name)) name = parents.get(name);
            if (!BASE.equals(name)) continue;
            ClassNode node = new ClassNode();
            new ClassReader(entry.getValue()).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            for (MethodNode method : node.methods) {
                if (!renderMethod(node.name, method.name)) continue;
                for (var instruction : method.instructions) {
                    if (labelField(instruction) || labelTranslation(instruction) || labelGetter(instruction)) {
                        targets.computeIfAbsent(node.name, key -> new TreeSet<>()).add(method.name);
                    }
                }
            }
        }
        if (!targets.containsKey(BASE)) throw new IllegalStateException("Vanilla label renderer not found");
        System.out.println("{");
        String separator = "";
        for (var target : targets.entrySet()) {
            System.out.print(separator + "\"" + target.getKey() + "\":[");
            System.out.print(String.join(",", target.getValue().stream().map(s -> "\"" + s + "\"").toList()));
            System.out.print("]");
            separator = ",\n";
        }
        System.out.println("\n}");
    }
}
