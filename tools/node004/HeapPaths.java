import java.io.RandomAccessFile;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Finds what keeps instances of a class alive in an HPROF heap dump: a breadth-first walk from the
// roots that ignores weak and soft references, then the most common field chains to the targets.
// Usage: java -Xmx14g HeapPaths.java dump.hprof fully.qualified.ClassName [all-references]
public class HeapPaths {
    static MappedByteBuffer[] maps;
    static long length;
    static int u1(long p) { return maps[(int) (p >>> 30)].get((int) (p & 0x3fffffff)) & 0xff; }
    static int u2(long p) { return u1(p) << 8 | u1(p + 1); }
    static int u4(long p) { return u2(p) << 16 | u2(p + 2); }
    static long u8(long p) { return (long) u4(p) << 32 | u4(p + 4) & 0xffffffffL; }
    static int size(int type) { return switch (type) { case 2, 7, 11 -> 8; case 4, 8 -> 1; case 5, 9 -> 2; default -> 4; }; }

    record Type(long superId, long[] fieldNames, int[] fieldTypes) {}
    static final Map<Long, String> strings = new HashMap<>();
    static final Map<Long, Long> classNames = new HashMap<>();
    static final Map<Long, Type> types = new HashMap<>();
    static final Map<Long, String> roots = new HashMap<>();

    interface Visitor { void object(int tag, long id, long position); }

    static String name(long classId) {
        var id = classNames.get(classId);
        return id == null ? "?" : strings.getOrDefault(id, "?").replace('/', '.');
    }

    static void scan(boolean collect, Visitor visitor) {
        long p = 0;
        while (u1(p) != 0) p++;
        p += 13;
        while (p + 9 <= length) {
            int tag = u1(p);
            long bytes = u4(p + 5) & 0xffffffffL, body = p + 9, end = body + bytes;
            if (collect && tag == 0x01) {
                var text = new byte[(int) bytes - 8];
                for (int i = 0; i < text.length; i++) text[i] = (byte) u1(body + 8 + i);
                strings.put(u8(body), new String(text, java.nio.charset.StandardCharsets.UTF_8));
            } else if (collect && tag == 0x02) {
                classNames.put(u8(body + 4), u8(body + 16));
            } else if (tag == 0x0c || tag == 0x1c) {
                long q = body;
                while (q < end) q = sub(q, collect, visitor);
            }
            p = end;
        }
    }

    static long sub(long q, boolean collect, Visitor visitor) {
        int tag = u1(q++);
        switch (tag) {
            case 0xff, 0x05, 0x07 -> { if (collect) roots.put(u8(q), "root"); return q + 8; }
            case 0x01 -> { if (collect) roots.put(u8(q), "jni-global"); return q + 16; }
            case 0x02, 0x03 -> { if (collect) roots.put(u8(q), "stack-local"); return q + 16; }
            case 0x04, 0x06 -> { if (collect) roots.put(u8(q), "thread"); return q + 12; }
            case 0x08 -> { if (collect) roots.put(u8(q), "thread-object"); return q + 16; }
            case 0x20 -> {
                long id = u8(q), superId = u8(q + 12);
                q += 8 + 4 + 8 * 6 + 4;
                int n = u2(q);
                q += 2;
                for (int i = 0; i < n; i++) q += 3 + size(u1(q + 2));
                n = u2(q);
                q += 2;
                for (int i = 0; i < n; i++) {
                    long field = u8(q);
                    int type = u1(q + 8);
                    q += 9;
                    if (collect && type == 2 && u8(q) != 0)
                        roots.putIfAbsent(u8(q), "static " + name(id) + "." + strings.get(field));
                    q += size(type);
                }
                n = u2(q);
                q += 2;
                var names = new long[n];
                var kinds = new int[n];
                for (int i = 0; i < n; i++, q += 9) {
                    names[i] = u8(q);
                    kinds[i] = u1(q + 8);
                }
                if (collect) types.put(id, new Type(superId, names, kinds));
                return q;
            }
            case 0x21 -> {
                long id = u8(q);
                int bytes = u4(q + 20);
                if (visitor != null) visitor.object(tag, id, q);
                return q + 24 + bytes;
            }
            case 0x22 -> {
                long id = u8(q);
                long n = u4(q + 12);
                if (visitor != null) visitor.object(tag, id, q);
                return q + 24 + n * 8;
            }
            case 0x23 -> {
                long n = u4(q + 12);
                return q + 17 + n * size(u1(q + 16));
            }
            default -> throw new IllegalStateException("Unknown heap record " + tag + " at " + q);
        }
    }

    public static void main(String[] args) throws Exception {
        var file = new RandomAccessFile(args[0], "r");
        length = file.length();
        maps = new MappedByteBuffer[(int) (length >>> 30) + 1];
        for (int i = 0; i < maps.length; i++) {
            long from = (long) i << 30;
            maps[i] = file.getChannel().map(FileChannel.MapMode.READ_ONLY, from, Math.min(1L << 30, length - from));
        }
        var count = new int[1];
        scan(true, (tag, id, position) -> count[0]++);
        var ids = new long[count[0]];
        var fill = new int[1];
        scan(false, (tag, id, position) -> ids[fill[0]++] = id);
        Arrays.parallelSort(ids);
        var positions = new long[ids.length];
        var arrays = new java.util.BitSet(ids.length);
        scan(false, (tag, id, position) -> {
            int i = Arrays.binarySearch(ids, id);
            positions[i] = position;
            if (tag == 0x22) arrays.set(i);
        });
        System.out.println("objects=" + ids.length + " roots=" + roots.size());

        boolean follow = args.length > 2 && args[2].equals("all-references");
        // "skip=field" walks as if that field were null, to show how much it alone keeps alive.
        String skip = args.length > 2 && args[2].startsWith("skip=") ? args[2].substring(5) : null;
        int instances = 0;
        for (int i = 0; i < ids.length; i++)
            if (!arrays.get(i) && name(u8(positions[i] + 12)).equals(args[1])) instances++;
        System.out.println("instances in dump=" + instances);
        if (instances == 0) {
            var seen = new HashMap<String, Integer>();
            for (int i = 0; i < ids.length; i++)
                if (!arrays.get(i) && name(u8(positions[i] + 12)).contains("Chunk"))
                    seen.merge(name(u8(positions[i] + 12)), 1, Integer::sum);
            System.out.println("classes=" + classNames.size() + " strings=" + strings.size() + " chunkish=" + seen);
            return;
        }
        var parent = new int[ids.length];
        var via = new int[ids.length];
        Arrays.fill(parent, -2);
        var queue = new int[ids.length];
        int head = 0, tail = 0;
        for (var root : roots.keySet()) {
            int i = Arrays.binarySearch(ids, root);
            if (i >= 0 && parent[i] == -2) {
                parent[i] = -1;
                queue[tail++] = i;
            }
        }
        var targets = new ArrayList<Integer>();
        var labels = new ArrayList<String>();
        var labelIds = new HashMap<String, Integer>();
        while (head < tail) {
            int i = queue[head++];
            long q = positions[i];
            if (arrays.get(i)) {
                int n = u4(q + 12);
                for (int k = 0; k < n; k++) {
                    int j = Arrays.binarySearch(ids, u8(q + 24 + 8L * k));
                    if (j >= 0 && parent[j] == -2) {
                        parent[j] = i;
                        via[j] = -1;
                        queue[tail++] = j;
                    }
                }
                continue;
            }
            long classId = u8(q + 12);
            if (name(classId).equals(args[1])) targets.add(i);
            long value = q + 24;
            for (var type = types.get(classId); type != null; type = types.get(type.superId)) {
                for (int f = 0; f < type.fieldNames.length; f++) {
                    int kind = type.fieldTypes[f];
                    if (kind == 2) {
                        String field = strings.get(type.fieldNames[f]);
                        boolean weak = !follow && "referent".equals(field) && type.superId != 0;
                        int j = weak || field.equals(skip) ? -1 : Arrays.binarySearch(ids, u8(value));
                        if (j >= 0 && parent[j] == -2) {
                            parent[j] = i;
                            via[j] = labelIds.computeIfAbsent(field, x -> { labels.add(x); return labels.size() - 1; });
                            queue[tail++] = j;
                        }
                    }
                    value += size(kind);
                }
            }
        }
        long reachedBytes = 0;
        for (int i = 0; i < tail; i++) {
            long q = positions[queue[i]];
            reachedBytes += arrays.get(queue[i]) ? 16 + 4L * (u4(q + 12) & 0xffffffffL) : 16 + (u4(q + 20) & 0xffffffffL);
        }
        System.out.println("reached=" + tail + " approxMB=" + reachedBytes / 1_000_000 + " targets=" + targets.size());
        var paths = new HashMap<String, Integer>();
        for (int target : targets) {
            List<String> steps = new ArrayList<>();
            int i = target;
            for (; parent[i] >= 0; i = parent[i]) {
                int up = parent[i];
                String owner = name(u8(positions[up] + (arrays.get(up) ? 16 : 12)));
                steps.add(owner.replaceAll(".*\\.", "") + (via[i] < 0 ? "[]" : "." + labels.get(via[i])));
            }
            steps.add(roots.getOrDefault(ids[i], "root") + " " + name(u8(positions[i] + (arrays.get(i) ? 16 : 12))));
            java.util.Collections.reverse(steps);
            // Collapse linked structures so chains of nodes count as one path.
            var out = new StringBuilder();
            String last = "";
            for (var step : steps) {
                if (!step.equals(last)) out.append(step).append("  >  ");
                last = step;
            }
            paths.merge(out.toString(), 1, Integer::sum);
        }
        paths.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(8)
            .forEach(e -> System.out.println(e.getValue() + "x " + e.getKey()));
    }
}
