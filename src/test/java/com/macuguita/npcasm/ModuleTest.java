package com.macuguita.npcasm;

import com.macuguita.npcasm.FakeHost.Session;
import com.macuguita.npcasm.asm.Assembler;
import com.macuguita.npcasm.asm.Disassembler;
import com.macuguita.npcasm.host.Effect;
import com.macuguita.npcasm.host.LinkedModule;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleTest {
    // one of everything
    private static final String EVERYTHING = """
            .entry interact main
            .custom "source.blocks" "AQID"
            .func main
                LOADK r0, nil
                LOADK r0, false
                LOADK r0, -123456789012
                LOADK r0, -0.5
                LOADK r0, NaN
                LOADK r0, "a \\"quoted\\"\\n ; text, with [things] \\u0001 ü"
                LOADK r0, host(test:item, "minecraft:stone")
                LOADI r0, -5
                LOADB r0, false
                LOADNIL r0, 2
                NEG r1, r0
                NOT r1, r0
                GETG r0, npc:player
                GETG r0, gone:global?
                SETV r0, $a
                GETV r0, $b
                TYPEOF r1, r0
                POW r0, r1, r2
                MAP r0, r0, 0
                MAP r0, r1, 1
                SETIDX r0, r1, r2
                APPEND r0, r1
                REMOVE r0, r1
                KEYS r1, r0
                SLICE r0, r1, r2
                BAND r0, r1, r2
                BOR r0, r1, r2
                BXOR r0, r1, r2
                BNOT r0, r1
                SHL r0, r1, r2
                SHR r0, r1, r2
                USHR r0, r1, r2
                LOADF r3, helper
                CALLR r0, r3, 2
                HOST r0, gone:function@3/2?
                CALL r0, helper
                SWITCH r0, [one, two, one]
                SWITCH r0, []
            one:
                JMPIF r0, two
                JMPNIF r0, one
            two:
                RET
            .func helper params=2 regs=4
                RET r1
            """;

    @Test
    void survivesBytesAndText() {
        byte[] bytes = ModuleCodec.write(Assembler.assemble(EVERYTHING));
        BytecodeModule read = ModuleCodec.read(bytes, Limits.DEFAULT);
        assertArrayEquals(bytes, ModuleCodec.write(read));
        String text = Disassembler.disassemble(read);
        assertArrayEquals(bytes, ModuleCodec.write(Assembler.assemble(text)), text);
        assertArrayEquals(new byte[]{1, 2, 3}, read.customSections().get(0).data());
    }

    @Test
    void examplesRunAfterBeingSaved() {
        BytecodeModule module = Assembler.assemble(FakeHost.resource("coins.npcasm"));
        Session session = new Session();
        session.scores.put("coins", 4L);
        session.vm = new Vm<>(FakeHost.link(ModuleCodec.read(ModuleCodec.write(module), Limits.DEFAULT)), session);
        assertEquals(Vm.Status.DONE, session.vm.start("interact"));
        assertEquals(6L, session.scores.get("coins"));
    }

    @Test
    void damagedModulesAreRefusedCleanly() {
        byte[] bytes = ModuleCodec.write(Assembler.assemble(EVERYTHING));
        for (int length = 0; length < bytes.length; length++) {
            byte[] cut = Arrays.copyOf(bytes, length);
            tryToRun(cut);
        }
        Random random = new Random(1);
        for (String example : List.of(EVERYTHING, FakeHost.resource("gift.npcasm"))) {
            byte[] original = ModuleCodec.write(Assembler.assemble(example));
            for (int i = 0; i < 20_000; i++) {
                byte[] damaged = original.clone();
                for (int changes = 1 + random.nextInt(4); changes > 0; changes--) {
                    damaged[random.nextInt(damaged.length)] = (byte) random.nextInt(256);
                }
                tryToRun(damaged);
            }
        }
    }

    // whatever the bytes: a ModuleException, or a program that ends, waits or fails. Nothing else.
    private static void tryToRun(byte[] bytes) {
        Session session = new Session();
        try {
            session.vm = new Vm<>(FakeHost.link(ModuleCodec.read(bytes, Limits.DEFAULT)), session);
        } catch (ModuleException expected) {
            return;
        }
        if (session.vm.status() == Vm.Status.READY) {
            try {
                session.vm.start("interact");
            } catch (IllegalArgumentException noSuchEntry) {
                return;
            }
        }
        for (int i = 0; i < 10 && session.vm.status() == Vm.Status.SUSPENDED; i++) {
            session.vm.resume(session.vm.suspension().filter("answer"::equals).isPresent() ? 0L : null);
        }
        if (session.vm.status() == Vm.Status.FAILED) {
            VmError error = session.vm.error().orElseThrow();
            assertFalse(error.message().contains("Exception"), error.toString());
        }
    }

    private static String refusal(String source) {
        return assertThrows(ModuleException.class, () -> FakeHost.link(Assembler.assemble(source))).getMessage();
    }

    @Test
    void verifierRefusesUnsafeCode() {
        assertTrue(refusal(".func f regs=1\n MOVE r0, r1\n HALT").contains("bad operands"));
        assertTrue(refusal(".func f regs=1\n HOST r0, test:log/1\n HALT").contains("bad operands"));
        assertTrue(refusal(".func f\n NOP").contains("does not end"));
        assertTrue(refusal(".entry interact f\n.func f params=1\n HALT").contains("takes arguments"));
        assertTrue(refusal(".func f regs=251\n HALT").contains("frame size"));

        BytecodeModule.Function jumpOut = new BytecodeModule.Function("f", 0, 0,
                new int[]{Insn.sj(Op.JMP, 5)}, new int[0][]);
        BytecodeModule.Function unknown = new BytecodeModule.Function("f", 0, 0,
                new int[]{0xFF, Insn.abc(Op.HALT, 0, 0, 0)}, new int[0][]);
        BytecodeModule.Function spareBits = new BytecodeModule.Function("f", 0, 0,
                new int[]{Insn.abc(Op.HALT, 1, 0, 0)}, new int[0][]);
        for (BytecodeModule.Function function : List.of(jumpOut, unknown, spareBits)) {
            BytecodeModule module = new BytecodeModule(List.of(), List.of(), List.of(), List.of(function), Map.of(), 0, List.of());
            assertThrows(ModuleException.class, () -> FakeHost.link(module));
        }
    }

    @Test
    void linkerRefusesWhatTheHostCannotOffer() {
        assertTrue(refusal(".func f\n HOST r0, gone:function/0\n HALT").contains("missing host function"));
        assertTrue(refusal(".func f\n HOST r0, test:say@2/1\n HALT").contains("missing host function"));
        assertTrue(refusal(".func f\n HOST r0, test:say/2\n HALT").contains("does not take 2"));
        assertTrue(refusal(".func f\n GETG r0, gone:global\n HALT").contains("missing host global"));
        assertTrue(refusal(".func f\n LOADK r0, host(gone:type, \"\")\n HALT").contains("unknown constant type"));
    }

    @Test
    void commandsNeedTrust() {
        BytecodeModule module = Assembler.assemble(".func f\n HOST r0, test:command/1\n HALT");
        assertTrue(assertThrows(ModuleException.class, () -> FakeHost.link(module)).getMessage().contains("not allowed"));
        assertEquals(Effect.PRIVILEGED,
                LinkedModule.link(module, FakeHost.REGISTRY, Effect.PRIVILEGED, Limits.DEFAULT).effect());
    }

    @Test
    void changingAModuleAfterLinkingDoesNothing() {
        BytecodeModule module = Assembler.assemble(".entry interact f\n.func f\n NOP\n HALT");
        Session session = new Session();
        session.vm = new Vm<>(FakeHost.link(module), session);
        module.functions().get(0).code()[0] = -1;
        assertEquals(Vm.Status.DONE, session.vm.start("interact"));
    }
}
