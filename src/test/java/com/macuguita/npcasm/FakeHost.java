package com.macuguita.npcasm;

import com.macuguita.npcasm.asm.Assembler;
import com.macuguita.npcasm.host.Effect;
import com.macuguita.npcasm.host.HostFunction;
import com.macuguita.npcasm.host.HostRegistry;
import com.macuguita.npcasm.host.HostResult;
import com.macuguita.npcasm.host.LinkedModule;
import com.macuguita.npcasm.host.Type;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A host without a game: it writes down what programs did.
 */
final class FakeHost {
    private FakeHost() {}

    record Item(String id) implements HostObject {
        @Override
        public String kind() {
            return "test:item";
        }
    }

    record Player(String name) implements HostObject {
        @Override
        public String kind() {
            return "test:entity";
        }
    }

    static final class Session {
        final List<String> log = new ArrayList<>();
        final Map<String, Long> scores = new HashMap<>();
        final Map<String, Long> uses = new HashMap<>();
        final Player player = new Player("Alex");
        Vm<Session> vm;
    }

    static final HostRegistry<Session> REGISTRY = registry();

    private static HostRegistry<Session> registry() {
        HostRegistry<Session> host = new HostRegistry<>();
        host.global("npc:player", Type.obj("test:entity"), session -> session.player);
        host.global("npc:self", Type.obj("test:entity").orNil(), session -> null);
        host.constantType("test:item", Item::new);
        host.register(function("test:name").param("who", Type.obj("test:entity")).returns(Type.STR).effect(Effect.READ)
                .impl((session, args) -> HostResult.value(((Player) args.hostObject(0)).name())));
        host.register(function("test:say").param("text", Type.STR).impl((session, args) -> {
            session.log.add("say " + args.string(0));
            return HostResult.suspend("page");
        }));
        host.register(function("test:ask").param("answers", Type.listOf(Type.STR)).returns(Type.INT).impl((session, args) -> {
            session.log.add("ask " + args.list(0));
            return HostResult.suspend("answer");
        }));
        host.register(function("test:log").param("value", Type.ANY).optionalParam("prefix", Type.STR, "")
                .impl((session, args) -> {
                    session.log.add(args.string(1) + args.raw(0));
                    return HostResult.nil();
                }));
        host.register(function("test:give").param("item", Type.obj("test:item")).returns(Type.BOOL).impl((session, args) -> {
            session.log.add("give " + ((Item) args.hostObject(0)).id());
            return HostResult.value(true);
        }));
        host.register(function("test:uses").param("key", Type.STR).returns(Type.INT).effect(Effect.READ)
                .impl((session, args) -> HostResult.value(session.uses.getOrDefault(args.string(0), 0L))));
        host.register(function("test:add_use").param("key", Type.STR).impl((session, args) -> {
            session.uses.merge(args.string(0), 1L, Long::sum);
            return HostResult.nil();
        }));
        host.register(function("test:score_get").param("objective", Type.STR).param("who", Type.ANY).returns(Type.INT)
                .impl((session, args) -> HostResult.value(session.scores.getOrDefault(args.string(0), 0L))));
        host.register(function("test:score_set").param("objective", Type.STR).param("who", Type.ANY).param("value", Type.INT)
                .impl((session, args) -> {
                    session.scores.put(args.string(0), args.integer(2));
                    return HostResult.nil();
                }));
        host.register(function("test:command").param("line", Type.STR).effect(Effect.PRIVILEGED).impl((session, args) -> {
            session.log.add("run " + args.string(0));
            return HostResult.nil();
        }));
        host.register(function("test:stop").impl((session, args) -> {
            session.vm.kill();
            return HostResult.nil();
        }));
        host.register(function("test:crash").impl((session, args) -> {
            throw new IllegalStateException("boom");
        }));
        host.register(function("test:bad_return").returns(Type.INT).impl((session, args) -> HostResult.value("no")));
        return host;
    }

    private static HostFunction.Builder<Session> function(String name) {
        return HostFunction.builder(name, 1);
    }

    static LinkedModule<Session> link(BytecodeModule module) {
        return LinkedModule.link(module, REGISTRY, Effect.WRITE, Limits.DEFAULT);
    }

    static Session session(String source) {
        Session session = new Session();
        session.vm = new Vm<>(link(Assembler.assemble(source)), session);
        return session;
    }

    static String resource(String name) {
        try (InputStream in = Objects.requireNonNull(FakeHost.class.getResourceAsStream("/vm/" + name), name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
