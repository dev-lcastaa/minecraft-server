package serverfixes.forgescale;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.ToFloatFunction;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunction.Visitor;

public final class NoiseGraph implements Visitor {
    private static volatile boolean enabled;
    private static volatile boolean biomeEnabled;
    private static final LongAdder biomeSamplers = new LongAdder();
    private static final LongAdder traversals = new LongAdder();
    private static final LongAdder mapped = new LongAdder();
    private static final LongAdder reused = new LongAdder();
    private static final LongAdder splineLists = new LongAdder();
    private final Visitor original;
    private final IdentityHashMap<DensityFunction, DensityFunction> nodes = new IdentityHashMap<>();

    private NoiseGraph(Visitor original) {
        this.original = original;
    }

    static void start() {
        enabled = Boolean.getBoolean("forgescale.noiseGraph");
        biomeEnabled = enabled && Boolean.getBoolean("forgescale.biomeGraph");
        LogUtils.getLogger().info("ForgeScale noise graph={}", enabled);
        LogUtils.getLogger().info("ForgeScale biome graph={}", biomeEnabled);
    }

    static void stop() {
        biomeEnabled = false;
        enabled = false;
    }

    static void report() {
        if (enabled) LogUtils.getLogger().info("ForgeScale noise graph: traversals={} mapped={} reused={} splineLists={} biomeSamplers={}",
            traversals.sumThenReset(), mapped.sumThenReset(), reused.sumThenReset(), splineLists.sumThenReset(),
            biomeSamplers.sumThenReset());
    }

    public static Visitor biome(Visitor original) {
        if (!biomeEnabled) return original;
        biomeSamplers.increment();
        return wrap(original);
    }

    // The delegate binds interpolators and caches to one NoiseChunk. Never share a traversal.
    public static Visitor wrap(Visitor original) {
        if (!enabled) return original;
        traversals.increment();
        return new NoiseGraph(original);
    }

    @Override public DensityFunction m_214017_(DensityFunction function) {
        return original.m_214017_(function);
    }

    @Override public DensityFunction.NoiseHolder m_213918_(DensityFunction.NoiseHolder noise) {
        return original.m_213918_(noise);
    }

    private record Coordinates<I>(CubicSpline.CoordinateVisitor<I> delegate) implements CubicSpline.CoordinateVisitor<I> {
        @Override public I m_216122_(I coordinate) {
            return delegate.m_216122_(coordinate);
        }
    }

    public static <I> CubicSpline.CoordinateVisitor<I> coordinates(CubicSpline.CoordinateVisitor<I> original, Visitor visitor) {
        return visitor instanceof NoiseGraph ? new Coordinates<>(original) : original;
    }

    public static <C, I extends ToFloatFunction<C>> List<CubicSpline<C, I>> children(
            List<CubicSpline<C, I>> input, CubicSpline.CoordinateVisitor<I> visitor) {
        if (!(visitor instanceof Coordinates<?>)) return null;
        splineLists.increment();
        var output = new ArrayList<CubicSpline<C, I>>(input.size());
        for (var child : input) output.add(child.m_211396_(visitor));
        return Collections.unmodifiableList(output);
    }

    public static DensityFunction map(DensityFunction input, Visitor visitor) {
        if (!(visitor instanceof NoiseGraph graph)) return input.m_207456_(visitor);
        // Vanilla's own visitor runs after recursion. Check shared subtrees before descending.
        var previous = graph.nodes.get(input);
        if (previous != null) {
            reused.increment();
            return previous;
        }
        var result = input.m_207456_(visitor);
        graph.nodes.put(input, result);
        mapped.increment();
        return result;
    }
}
