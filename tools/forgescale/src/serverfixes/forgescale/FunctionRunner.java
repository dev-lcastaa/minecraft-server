package serverfixes.forgescale;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.ResultConsumer;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.logging.LogUtils;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Runs a parsed function line. Vanilla copies the line's whole context builder for the new source
// and builds it into a context chain on every run. The chain only depends on the parsed line, so it
// is built once here and re-pointed at the source. The loop below follows Brigadier 1.1.8 execute.
public final class FunctionRunner {
    private static final VarHandle CONSUMER = consumer();
    public static final boolean ENABLED = CONSUMER != null && Boolean.getBoolean("forgescale.compiledFunctions");

    // Implemented by CommandFunction.CommandEntry through the coremod.
    public interface Line {
        Object forgescale$chain();
        void forgescale$chain(Object chain);
    }

    private static VarHandle consumer() {
        try {
            return MethodHandles.privateLookupIn(CommandDispatcher.class, MethodHandles.lookup())
                .findVarHandle(CommandDispatcher.class, "consumer", ResultConsumer.class);
        } catch (ReflectiveOperationException | RuntimeException error) {
            // Stay on the vanilla path rather than fail every function.
            LogUtils.getLogger().warn("ForgeScale compiled functions disabled: Brigadier consumer unavailable", error);
            return null;
        }
    }

    // False leaves the vanilla path to run: switched off, another dispatcher, or an unparsed line.
    public static <S> boolean handles(CommandDispatcher<S> dispatcher, ParseResults<S> parse) {
        return ENABLED && dispatcher.getClass() == CommandDispatcher.class && !parse.getReader().canRead();
    }

    @SuppressWarnings("unchecked")
    public static <S> int run(Line line, CommandDispatcher<S> dispatcher, ParseResults<S> parse, S source)
            throws CommandSyntaxException {
        var chain = (CommandContext<S>) line.forgescale$chain();
        if (chain == null) {
            chain = parse.getContext().build(parse.getReader().getString());
            line.forgescale$chain(chain);
        }
        var consumer = (ResultConsumer<S>) CONSUMER.get(dispatcher);
        int result = 0;
        int successfulForks = 0;
        boolean forked = false;
        boolean foundCommand = false;
        List<CommandContext<S>> contexts = Collections.singletonList(chain.copyFor(source));
        ArrayList<CommandContext<S>> next = null;
        while (contexts != null) {
            for (int i = 0, size = contexts.size(); i < size; i++) {
                var context = contexts.get(i);
                var child = context.getChild();
                if (child != null) {
                    forked |= context.isForked();
                    if (!child.hasNodes()) continue;
                    var modifier = context.getRedirectModifier();
                    if (modifier == null) {
                        if (next == null) next = new ArrayList<>(1);
                        next.add(child.copyFor(context.getSource()));
                        continue;
                    }
                    try {
                        var sources = modifier.apply(context);
                        // Brigadier counts an empty result (a failed condition) as a command that ran.
                        if (sources.isEmpty()) {
                            foundCommand = true;
                        } else {
                            if (next == null) next = new ArrayList<>(sources.size());
                            for (S each : sources) next.add(child.copyFor(each));
                        }
                    } catch (CommandSyntaxException error) {
                        consumer.onCommandComplete(context, false, 0);
                        if (!forked) throw error;
                    }
                } else if (context.getCommand() != null) {
                    foundCommand = true;
                    try {
                        int value = context.getCommand().run(context);
                        result += value;
                        consumer.onCommandComplete(context, true, value);
                        successfulForks++;
                    } catch (CommandSyntaxException error) {
                        consumer.onCommandComplete(context, false, 0);
                        if (!forked) throw error;
                    }
                }
            }
            contexts = next;
            next = null;
        }
        if (!foundCommand) {
            consumer.onCommandComplete(chain.copyFor(source), false, 0);
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.dispatcherUnknownCommand()
                .createWithContext(parse.getReader());
        }
        return forked ? successfulForks : result;
    }
}
