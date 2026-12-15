package com.macuguita.npcasm;

import com.macuguita.npcasm.FakeHost.Session;
import com.macuguita.npcasm.asm.Assembler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VmTest {
    /**
     * Runs {@code body} as the only function, logging what it passes to {@code test:log}.
     */
    private static Session run(String body) {
        Session session = FakeHost.session(".entry interact main\n.func main\n" + body + "\nHALT");
        session.vm.start("interact");
        return session;
    }

    // the text of "<left> <op> <right>"
    private static String calculate(String op, String left, String right) {
        Session session = run("LOADK r1, " + left + "\nLOADK r2, " + right + "\n" + op + " r1, r1, r2\nHOST r0, test:log/1");
        assertEquals(Vm.Status.DONE, session.vm.status(), () -> String.valueOf(session.vm.error().orElse(null)));
        return session.log.get(0);
    }

    private static String failure(String body) {
        Session session = run(body);
        assertEquals(Vm.Status.FAILED, session.vm.status());
        return session.vm.error().orElseThrow().message();
    }

    @Test
    void giftIsGivenOnce() {
        Session first = FakeHost.session(FakeHost.resource("gift.npcasm"));
        assertEquals(Vm.Status.SUSPENDED, first.vm.start("interact"));
        assertEquals("page", first.vm.suspension().orElseThrow());
        assertEquals(Vm.Status.SUSPENDED, first.vm.resume(null));
        assertEquals("answer", first.vm.suspension().orElseThrow());
        assertEquals(Vm.Status.DONE, first.vm.resume(0L));
        assertEquals(List.of("say Hey, Alex", "ask [Gift, Bye]", "give minecraft:diamond"), first.log);

        Session again = FakeHost.session(FakeHost.resource("gift.npcasm"));
        again.uses.putAll(first.uses);
        again.vm.start("interact");
        again.vm.resume(null);
        assertEquals(Vm.Status.DONE, again.vm.resume(0L));
        assertEquals(List.of("say Hey, Alex", "ask [Gift, Bye]"), again.log);
    }

    @Test
    void otherAnswersAndTheDefault() {
        Session bye = FakeHost.session(FakeHost.resource("gift.npcasm"));
        bye.vm.start("interact");
        bye.vm.resume(null);
        assertEquals(Vm.Status.SUSPENDED, bye.vm.resume(1L));
        assertEquals("say See you", bye.log.get(2));
        assertEquals(Vm.Status.DONE, bye.vm.resume(null));

        Session unknown = FakeHost.session(FakeHost.resource("gift.npcasm"));
        unknown.vm.start("interact");
        unknown.vm.resume(null);
        assertEquals(Vm.Status.DONE, unknown.vm.resume(99L));
        assertEquals(2, unknown.log.size());
    }

    @Test
    void resumeValueOfTheWrongTypeFails() {
        Session session = FakeHost.session(FakeHost.resource("gift.npcasm"));
        session.vm.start("interact");
        session.vm.resume(null);
        assertEquals(Vm.Status.FAILED, session.vm.resume("first"));
        assertTrue(session.vm.error().orElseThrow().message().contains("expected int"));
        assertThrows(IllegalStateException.class, () -> session.vm.resume(0L));
    }

    @Test
    void scoreIsReadChangedAndWrittenBack() {
        Session session = FakeHost.session(FakeHost.resource("coins.npcasm"));
        session.scores.put("coins", 7L);
        assertEquals(Vm.Status.DONE, session.vm.start("interact"));
        assertEquals(10L, session.scores.get("coins"));
    }

    @Test
    void integersAndNumbers() {
        assertEquals("3", calculate("ADD", "1", "2"));
        assertEquals("3.5", calculate("ADD", "1", "2.5"));
        assertEquals("3.5", calculate("DIV", "7", "2"));
        assertEquals("3", calculate("IDIV", "7", "2"));
        assertEquals("-4", calculate("IDIV", "-7", "2"));
        assertEquals("1", calculate("MOD", "-7", "2"));
        assertEquals("-1", calculate("MOD", "7", "-2"));
        assertEquals("0.5", calculate("MOD", "-7.5", "2"));
        assertEquals("3.0", calculate("IDIV", "7.0", "2"));
        assertEquals("Infinity", calculate("DIV", "1", "0"));
        assertEquals(String.valueOf(Long.MIN_VALUE), calculate("ADD", String.valueOf(Long.MAX_VALUE), "1"));
        assertEquals("8.0", calculate("POW", "2", "3"));
        assertEquals("9.0", calculate("POW", "-3", "2"));
        assertEquals("true", calculate("EQ", "1", "1.0"));
        assertEquals("true", calculate("LT", "\"a\"", "\"b\""));
        assertEquals("false", calculate("LE", "2", "1"));
        assertTrue(failure("LOADI r0, 1\nLOADI r1, 0\nIDIV r0, r0, r1").contains("division by zero"));
        assertTrue(failure("LOADK r0, \"a\"\nADD r0, r0, r0").contains("cannot ADD"));
    }

    @Test
    void textAndLists() {
        Session session = run("""
                LOADK r1, "x="
                LOADK r2, 5.0
                LOADB r3, true
                CONCAT r1, r1, 3
                HOST r0, test:log/1
                LOADI r2, 10
                LOADI r3, 20
                PACK r4, r2, 2
                LEN r1, r4
                HOST r0, test:log/1
                LOADI r5, 1
                INDEX r1, r4, r5
                HOST r0, test:log/1
                LOADI r5, 2
                INDEX r1, r4, r5
                HOST r0, test:log/1""");
        assertEquals(List.of("x=5true", "2", "20", "null"), session.log);
    }

    @Test
    void functionsAndSessionVariables() {
        Session session = FakeHost.session("""
                .entry interact main
                .func main
                    LOADI r0, 40
                    SETV r0, $total
                    LOADI r1, 2
                    CALL r0, add
                    MOVE r2, r0
                    HOST r1, test:log/1
                    GETV r3, $total
                    HOST r2, test:log/1
                    HALT
                .func add params=1
                    GETV r1, $total
                    ADD r0, r0, r1
                    SETV r0, $total
                    RET r0
                """);
        assertEquals(Vm.Status.DONE, session.vm.start("interact"));
        assertEquals(List.of("42", "42"), session.log);
    }

    @Test
    void copyOnWriteListsAndMaps() {
        Session session = run("""
                LOADI r2, 10
                LOADI r3, 20
                PACK r4, r2, 2
                MOVE r5, r4
                LOADI r6, 30
                APPEND r5, r6
                LOADI r6, 0
                LOADI r7, 99
                SETIDX r5, r6, r7
                LOADI r6, 1
                REMOVE r5, r6
                ; original r4 is unchanged, r5 is [99, 30]
                LEN r1, r4
                HOST r0, test:log/1
                LEN r1, r5
                HOST r0, test:log/1
                LOADI r6, 0
                INDEX r1, r4, r6
                HOST r0, test:log/1
                INDEX r1, r5, r6
                HOST r0, test:log/1
                LOADI r6, 1
                INDEX r1, r5, r6
                HOST r0, test:log/1
                ; maps: construction, numeric key normalization (1 == 1.0), update, delete, keys, copy-on-write
                LOADK r2, "a"
                LOADI r3, 1
                LOADK r4, 1.0
                LOADK r5, "one"
                MAP r6, r2, 2
                MOVE r7, r6
                LOADI r8, 1
                INDEX r1, r7, r8
                HOST r0, test:log/1
                LOADK r8, "b"
                LOADB r9, true
                SETIDX r7, r8, r9
                ; r6 still has 2 entries, r7 has 3
                LEN r1, r6
                HOST r0, test:log/1
                LEN r1, r7
                HOST r0, test:log/1
                ; setting nil removes a key
                LOADNIL r9, 0
                LOADK r8, "a"
                SETIDX r7, r8, r9
                LEN r1, r7
                HOST r0, test:log/1
                KEYS r1, r7
                HOST r0, test:log/1
                TYPEOF r1, r7
                HOST r0, test:log/1""");
        assertEquals(Vm.Status.DONE, session.vm.status(), () -> String.valueOf(session.vm.error().orElse(null)));
        assertEquals(List.of("2", "2", "10", "99", "30", "one", "2", "3", "2", "[1, b]", "map"), session.log);

        assertTrue(failure("PACK r0, r0, 0\nLOADI r1, 0\nSETIDX r0, r1, r1").contains("out of range"));
        assertTrue(failure("MAP r0, r0, 0\nLOADK r1, NaN\nSETIDX r0, r1, r1").contains("NaN"));
        assertTrue(failure("MAP r0, r0, 0\nLOADNIL r1, 0\nSETIDX r0, r1, r1").contains("map key"));
        assertTrue(failure("MAP r0, r0, 0\nLOADK r1, \"a\"\nLOADK r2, \"b\"\nagain:\nSETIDX r0, r1, r0\nSETIDX r0, r2, r0\nJMP again").contains("bigger than"));
    }

    @Test
    void typeofReportsValueTypes() {
        Session session = run("""
                LOADI r2, 42
                TYPEOF r1, r2
                HOST r0, test:log/1
                LOADK r2, 1.5
                TYPEOF r1, r2
                HOST r0, test:log/1
                LOADB r2, true
                TYPEOF r1, r2
                HOST r0, test:log/1
                LOADK r2, "hi"
                TYPEOF r1, r2
                HOST r0, test:log/1
                LOADNIL r2, 0
                TYPEOF r1, r2
                HOST r0, test:log/1
                GETG r2, npc:player
                TYPEOF r1, r2
                HOST r0, test:log/1""");
        assertEquals(Vm.Status.DONE, session.vm.status(), () -> String.valueOf(session.vm.error().orElse(null)));
        assertEquals(List.of("int", "num", "bool", "str", "nil", "test:entity"), session.log);
    }

    @Test
    void runawayProgramsAreStopped() {
        assertTrue(failure("again:\nJMP again").contains("ran too long"));
        Session recursion = FakeHost.session(".entry interact main\n.func main\nCALL r0, main\nHALT");
        assertEquals(Vm.Status.FAILED, recursion.vm.start("interact"));
        assertTrue(recursion.vm.error().orElseThrow().message().contains("nested calls"));
        assertTrue(failure("LOADK r0, \"abcdefgh\"\nagain:\nMOVE r1, r0\nCONCAT r0, r0, 2\nJMP again").contains("longer than"));
        // a list holding itself twice doubles in size while staying small in memory
        assertTrue(failure("LOADI r0, 1\nagain:\nMOVE r1, r0\nPACK r0, r0, 2\nJMP again").contains("bigger than"));
    }

    @Test
    void optionalImportsAndGlobalsAreNilWhenMissing() {
        Session session = run("""
                HOST r1, gone:function/0?
                HOST r0, test:log/1
                GETG r1, gone:global?
                HOST r0, test:log/1
                GETG r1, npc:self
                HOST r0, test:log/1""");
        assertEquals(List.of("null", "null", "null"), session.log);
    }

    @Test
    void optionalParameterHasADefault() {
        assertEquals(List.of("hi", "> hi"),
                run("LOADK r1, \"hi\"\nHOST r0, test:log/1\nLOADK r2, \"> \"\nHOST r0, test:log/2").log);
    }

    @Test
    void hostProblemsEndTheProgram() {
        assertTrue(failure("LOADI r1, 1\nHOST r0, test:say/1").contains("test:say, text: expected str"));
        assertTrue(failure("HOST r0, test:crash/0").contains("boom"));
        assertTrue(failure("HOST r0, test:bad_return/0").contains("returned a bad value"));
    }

    @Test
    void hostFunctionCanEndTheProgram() {
        Session session = run("HOST r0, test:stop/0\nLOADI r1, 1\nHOST r0, test:log/1");
        assertEquals(Vm.Status.DONE, session.vm.status());
        assertTrue(session.log.isEmpty());
    }

    @Test
    void errorsSayWhere() {
        Session session = run("NOP\nLOADI r0, 1\nLEN r0, r0");
        assertEquals("main", session.vm.error().orElseThrow().function());
        assertEquals(2, session.vm.error().orElseThrow().pc());
    }

    @Test
    void unknownEntryIsRejected() {
        Session session = FakeHost.session(".func main\nHALT");
        assertThrows(IllegalArgumentException.class, () -> session.vm.start("interact"));
    }

    @Test
    void assemblerSaysWhichLineIsWrong() {
        ModuleException e = assertThrows(ModuleException.class,
                () -> Assembler.assemble(".func main\n  HALT\n  JMP nowhere"));
        assertEquals("line 3: unknown label nowhere", e.getMessage());
        assertThrows(ModuleException.class, () -> Assembler.assemble(".func main\n LOADK r0, \"open"));
        assertThrows(ModuleException.class, () -> Assembler.assemble(".func main\n MOVE r0, r300"));
    }

    @Test
    void stringIndexingUsesCodePoints() {
        Session session = run("""
                LOADK r0, "a😀z"
                LOADI r2, 0
                INDEX r1, r0, r2
                HOST r0, test:log/1
                LOADK r0, "a😀z"
                LOADI r2, 1
                INDEX r1, r0, r2
                HOST r0, test:log/1
                LOADK r0, "a😀z"
                LOADI r2, 2
                INDEX r1, r0, r2
                HOST r0, test:log/1
                LOADK r0, "a😀z"
                LOADI r2, 3
                INDEX r1, r0, r2
                HOST r0, test:log/1
                LOADK r0, "a😀z"
                LOADI r2, -1
                INDEX r1, r0, r2
                HOST r0, test:log/1""");
        assertEquals(List.of("a", "😀", "z", "null", "null"), session.log);
        assertTrue(failure("LOADK r0, \"abc\"\nLOADK r1, 1.5\nINDEX r2, r0, r1").contains("whole number"));
    }

    @Test
    void sliceWorksOnStringsAndLists() {
        Session session = run("""
                LOADK r1, "hello😀world"
                LOADI r2, 1
                LOADI r3, 6
                SLICE r1, r2, r3
                HOST r0, test:log/1
                LOADK r1, "hello😀world"
                LOADI r2, -5
                LOADK r3, nil
                SLICE r1, r2, r3
                HOST r0, test:log/1
                LOADK r1, "hello"
                LOADK r2, nil
                LOADI r3, -1
                SLICE r1, r2, r3
                HOST r0, test:log/1
                LOADK r1, "hello"
                LOADI r2, 4
                LOADI r3, 2
                SLICE r1, r2, r3
                HOST r0, test:log/1
                LOADI r4, 10
                LOADI r5, 20
                LOADI r6, 30
                LOADI r7, 40
                PACK r1, r4, 4
                LOADI r2, 1
                LOADI r3, -1
                SLICE r1, r2, r3
                HOST r0, test:log/1
                LOADI r2, 0
                LOADI r3, 0
                SLICE r1, r2, r3
                HOST r0, test:log/1""");
        assertEquals(List.of("ello😀", "world", "hell", "", "[20, 30]", "[]"), session.log);
        assertTrue(failure("LOADI r0, 5\nLOADI r1, 0\nLOADI r2, 1\nSLICE r0, r1, r2").contains("text or list"));
    }

    @Test
    void indirectCallsWithLoadfAndCallr() {
        Session session = FakeHost.session("""
                .entry interact main
                .func main
                    LOADF r2, add
                    TYPEOF r1, r2
                    HOST r0, test:log/1
                    LOADF r3, add
                    EQ r1, r2, r3
                    HOST r0, test:log/1
                    LOADI r2, 10
                    LOADI r3, 32
                    LOADF r4, add
                    CALLR r1, r4, 2
                    HOST r0, test:log/1
                    LOADF r1, double
                    LOADI r2, 21
                    CALLR r1, r1, 1
                    HOST r0, test:log/1
                    LOADF r3, make_tag
                    LOADK r4, "hi"
                    PACK r5, r3, 2
                    LOADI r7, 0
                    INDEX r6, r5, r7
                    LOADI r7, 1
                    INDEX r2, r5, r7
                    LOADK r3, "!"
                    CALLR r1, r6, 2
                    HOST r0, test:log/1
                    HALT
                .func add params=2
                    ADD r0, r0, r1
                    RET r0
                .func double params=1
                    ADD r0, r0, r0
                    RET r0
                .func make_tag params=2
                    CONCAT r0, r0, 2
                    RET r0
                """);
        assertEquals(Vm.Status.DONE, session.vm.start("interact"));
        assertEquals(List.of("func", "true", "42", "42", "hi!"), session.log);
    }

    @Test
    void callrRejectsBadCalleeArityAndForeignModule() {
        assertTrue(failure("LOADI r0, 5\nCALLR r1, r0, 0").contains("expected a function"));

        Session badArity = FakeHost.session("""
                .entry interact main
                .func main
                    LOADF r0, pair
                    LOADI r2, 1
                    CALLR r1, r0, 1
                    HALT
                .func pair params=2
                    RET r0
                """);
        assertEquals(Vm.Status.FAILED, badArity.vm.start("interact"));
        assertTrue(badArity.vm.error().orElseThrow().message().contains("expects 2 arguments, got 1"));

        // verifier rejects CALLR whose argument window overflows registers
        BytecodeModule overflow = new BytecodeModule(List.of(), List.of(), List.of(),
                List.of(new BytecodeModule.Function("main", 2, 0,
                        new int[]{Insn.abc(Op.CALLR, 1, 0, 1), Insn.abc(Op.HALT, 0, 0, 0)}, new int[0][])),
                Map.of("interact", 0), 0, List.of());
        assertThrows(ModuleException.class, () -> Verifier.verify(overflow, Limits.DEFAULT));
    }

    @Test
    void bitwiseOperations() {
        Session session = run("""
                LOADI r2, 12
                LOADI r3, 10
                BAND r1, r2, r3
                HOST r0, test:log/1
                BOR r1, r2, r3
                HOST r0, test:log/1
                BXOR r1, r2, r3
                HOST r0, test:log/1
                LOADI r2, 0
                BNOT r1, r2
                HOST r0, test:log/1
                LOADI r2, 1
                LOADI r3, 40
                SHL r1, r2, r3
                HOST r0, test:log/1
                LOADI r2, -8
                LOADI r3, 2
                SHR r1, r2, r3
                HOST r0, test:log/1
                LOADI r2, -1
                LOADI r3, 60
                USHR r1, r2, r3
                HOST r0, test:log/1
                LOADI r2, -1
                LOADI r3, 64
                SHR r1, r2, r3
                HOST r0, test:log/1
                USHR r1, r2, r3
                HOST r0, test:log/1
                SHL r1, r2, r3
                HOST r0, test:log/1""");
        assertEquals(List.of("8", "14", "6", "-1", "1099511627776", "-2", "15", "-1", "0", "0"), session.log);
        assertTrue(failure("LOADI r0, 1\nLOADI r1, -1\nSHL r2, r0, r1").contains("negative shift"));
        assertTrue(failure("LOADK r0, 1.5\nLOADI r1, 1\nBAND r2, r0, r1").contains("whole number"));
    }
}
