package com.macuguita.npcasm;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Checks everything about a module that does not depend on the host, so the interpreter never has to check
 * that an index or a jump is in range.
 */
public final class Verifier {
    /**
     * What function, entry point, host function, global and constant type names may look like.
     */
    public static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_.:\\-]{0,127}");

    private final BytecodeModule module;
    private final Limits limits;

    private Verifier(BytecodeModule module, Limits limits) {
        this.module = module;
        this.limits = limits;
    }

    /**
     * @throws ModuleException on the first problem
     */
    public static void verify(BytecodeModule module, Limits limits) {
        new Verifier(module, limits).verify();
    }

    private void verify() {
        require(module.functions().size() <= limits.maxFunctions(), "too many functions");
        require(module.constants().size() <= Math.min(limits.maxConstants(), 0x10000), "too many constants");
        require(module.imports().size() <= 0x10000 && module.globals().size() <= 0x10000, "too many imports");
        require(module.variables() >= 0 && module.variables() <= limits.maxVariables(), "too many variables");
        for (BytecodeModule.Import entry : module.imports()) {
            name(entry.name());
            require(entry.version() > 0 && entry.argc() >= 0 && entry.argc() < limits.maxRegisters(), "bad import " + entry.name());
        }
        module.globals().forEach(global -> name(global.name()));
        for (Object constant : module.constants()) {
            constant(constant);
        }
        Set<String> names = new HashSet<>();
        for (BytecodeModule.Function function : module.functions()) {
            name(function.name());
            require(names.add(function.name()), "two functions are named " + function.name());
            function(function);
        }
        for (Map.Entry<String, Integer> entry : module.entries().entrySet()) {
            name(entry.getKey());
            int index = entry.getValue();
            require(index >= 0 && index < module.functions().size(), "entry " + entry.getKey() + " has no function");
            require(module.functions().get(index).params() == 0, "entry " + entry.getKey() + " takes arguments");
        }
    }

    private void constant(Object constant) {
        if (constant instanceof String text) {
            require(text.length() <= limits.maxStringLength(), "a text constant is too long");
        } else if (constant instanceof HostConstant host) {
            name(host.type());
            // decoded when linked, so never a text of the program: an item with its data can be long
            require(host.payload().length() <= limits.maxModuleBytes(), "a host constant is too long");
        } else {
            require(constant == null || constant instanceof Boolean || constant instanceof Long
                    || constant instanceof Double, "not a constant");
        }
    }

    private void function(BytecodeModule.Function function) {
        int[] code = function.code();
        require(code.length > 0 && code.length <= limits.maxCodeSize(), function.name() + ": bad code size");
        require(function.registers() >= 0 && function.registers() <= limits.maxRegisters()
                && function.params() >= 0 && function.params() <= function.registers(), function.name() + ": bad frame size");
        // nothing may run off the end
        Op last = Op.of(code[code.length - 1]);
        require(last == Op.RET || last == Op.HALT || last == Op.JMP, function.name() + ": does not end in RET, HALT or JMP");
        for (int pc = 0; pc < code.length; pc++) {
            Optional<String> problem = instruction(function, pc);
            if (problem.isPresent()) {
                throw new ModuleException(function.name() + " at " + pc + ": " + problem.get());
            }
        }
    }

    private Optional<String> instruction(BytecodeModule.Function function, int pc) {
        int word = function.code()[pc];
        Op op = Op.of(word);
        if (op == null) {
            return Optional.of("unknown opcode " + (word & 0xFF));
        }
        // unused bits must be zero so that they can get a meaning later
        if (op.format == Op.Format.NONE && word >>> 8 != 0 || op.format == Op.Format.AB && Insn.c(word) != 0) {
            return Optional.of("unused operand bits are set");
        }
        int a = Insn.a(word);
        int b = Insn.b(word);
        int c = Insn.c(word);
        int bx = Insn.bx(word);
        int registers = function.registers();
        boolean ok = switch (op) {
            case NOP, HALT -> true;
            case MOVE, NEG, NOT, BNOT, LEN, TYPEOF, APPEND, REMOVE, KEYS -> a < registers && b < registers;
            case LOADK -> a < registers && bx < module.constants().size();
            case LOADI -> a < registers;
            case LOADB -> a < registers && b <= 1;
            case LOADNIL -> a + b < registers;
            case LOADF -> a < registers && bx < module.functions().size();
            case ADD, SUB, MUL, DIV, IDIV, MOD, POW, BAND, BOR, BXOR, SHL, SHR, USHR, EQ, LT, LE, INDEX, SETIDX, SLICE ->
                    a < registers && b < registers && c < registers;
            case CONCAT -> a < registers && c >= 1 && b + c <= registers;
            case PACK -> a < registers && b + c <= registers;
            case MAP -> a < registers && (c == 0 ? b < registers : b + 2 * c <= registers);
            case JMP -> target(function, pc, Insn.sj(word));
            case JMPIF, JMPNIF -> a < registers && target(function, pc, Insn.sbx(word));
            case SWITCH -> a < registers && table(function, pc, bx);
            case CALL -> bx < module.functions().size() && a + module.functions().get(bx).params() < registers;
            case CALLR -> a < registers && b < registers && a + c < registers;
            case RET -> b == 0 ? a == 0 : b == 1 && a < registers;
            case HOST -> bx < module.imports().size() && a + module.imports().get(bx).argc() < registers;
            case GETG -> a < registers && bx < module.globals().size();
            case GETV, SETV -> a < registers && bx < module.variables();
        };
        return ok ? Optional.empty() : Optional.of("bad operands for " + op);
    }

    private static boolean target(BytecodeModule.Function function, int pc, int offset) {
        long target = pc + 1L + offset;
        return target >= 0 && target < function.code().length;
    }

    private static boolean table(BytecodeModule.Function function, int pc, int index) {
        if (index >= function.jumpTables().length) {
            return false;
        }
        for (int offset : function.jumpTables()[index]) {
            if (!target(function, pc, offset)) {
                return false;
            }
        }
        return true;
    }

    private static void name(String name) {
        require(NAME.matcher(name).matches(), "bad name: " + name);
    }

    private static void require(boolean condition, String problem) {
        if (!condition) {
            throw new ModuleException(problem);
        }
    }
}
