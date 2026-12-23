package serverfixes.forgescale;

import static com.mojang.brigadier.arguments.IntegerArgumentType.getInteger;
import static com.mojang.brigadier.arguments.IntegerArgumentType.integer;
import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static com.mojang.brigadier.builder.RequiredArgumentBuilder.argument;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

// Compares FunctionRunner with Brigadier's own execute, and links the patched function line.
public final class ForgeScaleFunctionRunnerTest {
    private static final String ENTRY = "net.minecraft.commands.CommandFunction$CommandEntry";
    private static final List<String> events = new ArrayList<>();

    static final class Line implements FunctionRunner.Line {
        Object chain;
        public Object forgescale$chain() { return chain; }
        public void forgescale$chain(Object value) { chain = value; }
    }

    public static void main(String[] args) throws Exception {
        var dispatcher = dispatcher();
        String[] commands = {
            "say 3", "add 2 5", "fail", "run say 4", "run run add 1 1", "as 3 say 1", "as 0 say 1",
            "as 3 as 2 add 1 2", "as 3 fail", "as 3 broken say 1", "broken say 1", "if 1 say 2", "if 2 say 2",
            "as 4 if 1 add 3 4", "as 3 run say 9", "if 1", "as 2"};
        for (var command : commands) {
            var parse = dispatcher.parse(command, "parse");
            var line = new Line();
            // Run each line twice so the second run uses the kept chain.
            for (var source : new String[] {"first", "second"}) {
                var vanilla = record(() -> dispatcher.execute(new ParseResults<>(
                    parse.getContext().withSource(source), parse.getReader(), parse.getExceptions())));
                var ours = record(() -> FunctionRunner.run(line, dispatcher, parse, source));
                if (!vanilla.equals(ours))
                    throw new AssertionError(command + "\nvanilla " + vanilla + "\nours    " + ours);
            }
        }
        if (FunctionRunner.handles(dispatcher, dispatcher.parse("say 1", "x")) != FunctionRunner.ENABLED
                || FunctionRunner.handles(dispatcher, dispatcher.parse("nonsense", "x"))
                || FunctionRunner.handles(new CommandDispatcher<String>() {}, dispatcher.parse("say 1", "x")))
            throw new AssertionError("Wrong lines handled");
        link();
    }

    private interface Execution {
        int run() throws CommandSyntaxException;
    }

    private static List<String> record(Execution execution) {
        events.clear();
        try {
            events.add("returned " + execution.run());
        } catch (CommandSyntaxException error) {
            events.add("threw " + error.getMessage());
        }
        return List.copyOf(events);
    }

    private static CommandDispatcher<String> dispatcher() {
        var dispatcher = new CommandDispatcher<String>();
        var error = new SimpleCommandExceptionType(() -> "failed");
        LiteralCommandNode<String> root = null;
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("say").then(
            ForgeScaleFunctionRunnerTest.number("n").executes(context -> {
                events.add("say " + context.getSource() + " " + getInteger(context, "n"));
                return getInteger(context, "n");
            })));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("add").then(
            ForgeScaleFunctionRunnerTest.number("a").then(ForgeScaleFunctionRunnerTest.number("b")
                .executes(context -> {
                    events.add("add " + context.getSource());
                    return getInteger(context, "a") + getInteger(context, "b");
                }))));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("fail").executes(context -> {
            events.add("fail " + context.getSource());
            throw error.create();
        }));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("run").redirect(dispatcher.getRoot()));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("broken").fork(dispatcher.getRoot(), context -> {
            events.add("broken " + context.getSource());
            throw error.create();
        }));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("as").then(
            ForgeScaleFunctionRunnerTest.number("n").fork(dispatcher.getRoot(), context -> {
                var sources = new ArrayList<String>();
                for (int i = 0; i < getInteger(context, "n"); i++) sources.add(context.getSource() + "/" + i);
                return sources;
            })));
        dispatcher.register(ForgeScaleFunctionRunnerTest.<String>lit("if").then(
            ForgeScaleFunctionRunnerTest.number("n").fork(dispatcher.getRoot(), context ->
                getInteger(context, "n") == 1 ? List.of(context.getSource()) : List.of())));
        dispatcher.setConsumer((context, success, result) ->
            events.add("done " + context.getSource() + " " + success + " " + result));
        return dispatcher;
    }

    private static <S> com.mojang.brigadier.builder.LiteralArgumentBuilder<S> lit(String name) {
        return literal(name);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<String, Integer> number(String name) {
        return argument(name, integer());
    }

    private static void link() throws Exception {
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        try (var script = ForgeScaleFunctionRunnerTest.class.getResourceAsStream("/coremods/functions.js")) {
            engine.eval(new String(script.readAllBytes(), StandardCharsets.UTF_8));
        }
        engine.eval("var hook = initializeCoreMod().forgescale_compiled_functions");
        var owner = new ClassNode();
        new ClassReader(ENTRY).accept(owner, 0);
        engine.put("owner", owner);
        engine.eval("hook.transformer(owner)");
        for (var method : owner.methods) new Analyzer<>(new BasicVerifier()).analyze(owner.name, method);
        var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        owner.accept(writer);
        byte[] patched = writer.toByteArray();
        var loader = new ClassLoader(ForgeScaleFunctionRunnerTest.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String wanted, boolean resolve) throws ClassNotFoundException {
                if (!wanted.equals(ENTRY)) return super.loadClass(wanted, resolve);
                var loaded = findLoadedClass(wanted);
                return loaded != null ? loaded : defineClass(wanted, patched, 0, patched.length);
            }
        };
        var type = Class.forName(ENTRY, true, loader);
        var constructor = type.getConstructor(ParseResults.class);
        var line = (FunctionRunner.Line) constructor.newInstance(dispatcher().parse("say 1", "x"));
        line.forgescale$chain("kept");
        if (!"kept".equals(line.forgescale$chain())) throw new AssertionError("Chain field");
    }
}
