package com.macuguita.npcasm;

import com.macuguita.npcasm.asm.Assembler;
import com.macuguita.npcasm.host.Effect;
import com.macuguita.npcasm.host.HostDescription;
import com.macuguita.npcasm.host.HostFunction;
import com.macuguita.npcasm.host.HostRegistry;
import com.macuguita.npcasm.host.HostResult;
import com.macuguita.npcasm.host.LinkedModule;
import com.macuguita.npcasm.host.Type;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostTypeSafetyTest {
    @Test
    void typesHaveStructuralEqualityAndInspectableStructure() {
        assertEquals(Type.obj("mc:entity"), Type.obj("mc:entity"));
        assertEquals(Type.listOf(Type.STR), Type.listOf(Type.STR));
        assertEquals(Type.mapOf(Type.INT), Type.mapOf(Type.INT));
        assertEquals(Type.INT.orNil(), Type.INT.orNil());

        Type<?> nullableList = Type.listOf(Type.STR).orNil();
        assertSame(nullableList, nullableList.orNil());
        assertSame(Type.NIL, Type.NIL.orNil());
        assertSame(Type.ANY, Type.ANY.orNil());

        Type.OrNil<?> nullable = assertInstanceOf(Type.OrNil.class, nullableList);
        Type.ListOf list = assertInstanceOf(Type.ListOf.class, nullable.inner());
        assertEquals(Type.STR, list.element());
        assertEquals("list<str>?", nullableList.name());
    }

    @Test
    void registryDescribesTypedImmutableHostMetadata() {
        HostDescription description = FakeHost.REGISTRY.describe();

        HostDescription.FunctionSignature say = description.function("test:say", 1).orElseThrow();
        assertEquals(Effect.WRITE, say.effect());
        assertEquals(Type.NIL, say.returns());
        assertEquals(1, say.requiredParams());
        assertEquals(List.of(new HostDescription.Param("text", Type.STR, false)), say.params());

        HostDescription.FunctionSignature log = description.function("test:log", 1).orElseThrow();
        assertEquals(1, log.requiredParams());
        assertEquals(2, log.params().size());
        assertTrue(log.params().get(1).optional());
        assertEquals(Type.STR, log.params().get(1).type());

        assertEquals(Type.obj("test:entity"), description.global("npc:player").orElseThrow());
        assertEquals(Type.obj("test:entity").orNil(), description.global("npc:self").orElseThrow());
        assertEquals(List.of("test:item"), description.constantTypes());

        assertThrows(UnsupportedOperationException.class, () -> description.functions().clear());
        assertThrows(UnsupportedOperationException.class, () -> description.globals().clear());
        assertThrows(UnsupportedOperationException.class, () -> description.constantTypes().clear());
    }

    @Test
    void rejectsInvalidOptionalFallbackAtRegistration() {
        assertThrows(IllegalArgumentException.class, () -> HostFunction.<Void>builder("test:bad", 1)
                .optionalParam("flag", Type.BOOL, null));
    }

    @Test
    void rejectsNullSuspensionToken() {
        assertThrows(NullPointerException.class, () -> HostResult.suspend(null));
    }

    @Test
    void hostArgsProvideTypedAccessAndClearErrors() {
        HostFunction<Void> fn = HostFunction.<Void>builder("test:typed", 1)
                .param("text", Type.STR)
                .param("count", Type.INT)
                .optionalParam("note", Type.STR.orNil(), null)
                .optionalParam("ratio", Type.NUM, 2.5)
                .optionalParam("flag", Type.BOOL.orNil(), null)
                .optionalParam("entries", Type.mapOf(Type.INT).orNil(), null)
                .optionalParam("item", Type.obj("test:item").orNil(), null)
                .returns(Type.STR)
                .impl((ctx, args) -> {
                    assertEquals("hi", args.string(0));
                    assertEquals(7L, args.integer(1));
                    assertFalse(args.optionalString(2).isPresent());
                    assertEquals(2.5, args.number(3));
                    assertFalse(args.optionalBool(4).isPresent());
                    assertFalse(args.optionalMap(5).isPresent());
                    assertFalse(args.optionalHostObject(6).isPresent());
                    assertThrows(IllegalStateException.class, () -> args.integer(0));
                    assertThrows(IllegalStateException.class, () -> args.string(2));
                    return HostResult.value(args.string(0) + ":" + args.integer(1));
                });

        HostResult result = fn.call(null, new Object[]{"hi", 7.0});
        HostResult.Value value = assertInstanceOf(HostResult.Value.class, result);
        assertEquals("hi:7", value.value());
    }

    @Test
    void typedGlobalAndMapCoercionWorkWithoutStringParsing() {
        HostRegistry<Map<String, Long>> registry = new HostRegistry<>();
        registry.global("test:count", Type.INT, map -> map.get("count"));
        registry.register(HostFunction.<Map<String, Long>>builder("test:map", 1)
                .param("values", Type.mapOf(Type.INT))
                .returns(Type.INT)
                .impl((ctx, args) -> HostResult.value(args.map(0).get("a"))));

        HostDescription description = registry.describe();
        Type.MapOf mapType = assertInstanceOf(Type.MapOf.class,
                description.function("test:map", 1).orElseThrow().params().get(0).type());
        assertEquals(Type.INT, mapType.value());
        assertEquals(Type.INT, description.global("test:count").orElseThrow());
    }

    @Test
    void crossModuleFunctionRefIsRejected() {
        FunctionRef[] captured = new FunctionRef[1];
        HostRegistry<Void> host = new HostRegistry<>();
        host.register(HostFunction.<Void>builder("test:capture", 1)
                .param("fn", Type.FUNC)
                .impl((ctx, args) -> {
                    captured[0] = args.function(0);
                    return HostResult.nil();
                }));
        host.register(HostFunction.<Void>builder("test:provide", 1)
                .optionalParam("fallback", Type.FUNC.orNil(), null)
                .returns(Type.FUNC)
                .impl((ctx, args) -> {
                    assertFalse(args.optionalFunction(0).isPresent());
                    return HostResult.value(captured[0]);
                }));

        BytecodeModule first = Assembler.assemble("""
                .entry interact main
                .func main
                    LOADF r1, helper
                    HOST r0, test:capture/1
                    HALT
                .func helper
                    RET
                """);
        Vm<Void> firstVm = new Vm<>(LinkedModule.link(first, host, Effect.WRITE, Limits.DEFAULT), null);
        assertEquals(Vm.Status.DONE, firstVm.start("interact"));

        BytecodeModule second = Assembler.assemble("""
                .entry interact main
                .func main
                    HOST r0, test:provide/0
                    CALLR r1, r0, 0
                    HALT
                """);
        Vm<Void> secondVm = new Vm<>(LinkedModule.link(second, host, Effect.WRITE, Limits.DEFAULT), null);
        assertEquals(Vm.Status.FAILED, secondVm.start("interact"));
        assertTrue(secondVm.error().orElseThrow().message().contains("does not belong to this module"));
    }
}
