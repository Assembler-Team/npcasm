package com.macuguita.npcasm.asm;

import com.macuguita.npcasm.BytecodeModule;
import com.macuguita.npcasm.HostConstant;
import com.macuguita.npcasm.Insn;
import com.macuguita.npcasm.Limits;
import com.macuguita.npcasm.Op;
import com.macuguita.npcasm.Verifier;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

/**
 * The text form of a module, which {@link Assembler} reads back.
 */
public final class Disassembler {
    private Disassembler() {}

    /**
     * @throws com.macuguita.npcasm.ModuleException when the module does not verify
     */
    public static String disassemble(BytecodeModule module) {
        return disassemble(module, Limits.DEFAULT);
    }

    /**
     * @param limits what the module is verified against
     */
    public static String disassemble(BytecodeModule module, Limits limits) {
        Verifier.verify(module, limits);
        StringBuilder out = new StringBuilder();
        // the tables are declared first, so that they come back in the same order
        module.imports().forEach(entry -> out.append(".import ").append(importRef(entry)).append('\n'));
        module.globals().forEach(global -> out.append(".global ").append(globalRef(global)).append('\n'));
        module.constants().forEach(constant -> out.append(".const ").append(literal(constant)).append('\n'));
        if (module.variables() > 0) {
            out.append(".vars ").append(module.variables()).append('\n');
        }
        module.entries().forEach((entry, index) -> out.append(".entry ").append(entry).append(' ')
                .append(module.functions().get(index).name()).append('\n'));
        module.customSections().forEach(custom -> out.append(".custom ").append(quote(custom.name())).append(' ')
                .append(quote(Base64.getEncoder().encodeToString(custom.data()))).append('\n'));
        module.functions().forEach(function -> function(out, module, function));
        return out.toString();
    }

    private static void function(StringBuilder out, BytecodeModule module, BytecodeModule.Function function) {
        out.append("\n.func ").append(function.name())
                .append(" params=").append(function.params())
                .append(" regs=").append(function.registers()).append('\n');
        Set<Integer> targets = new HashSet<>();
        for (int pc = 0; pc < function.code().length; pc++) {
            int word = function.code()[pc];
            switch (Op.require(word)) {
                case JMP -> targets.add(pc + 1 + Insn.sj(word));
                case JMPIF, JMPNIF -> targets.add(pc + 1 + Insn.sbx(word));
                case SWITCH -> {
                    for (int offset : function.jumpTables()[Insn.bx(word)]) {
                        targets.add(pc + 1 + offset);
                    }
                }
                default -> {
                }
            }
        }
        for (int pc = 0; pc < function.code().length; pc++) {
            if (targets.contains(pc)) {
                out.append('L').append(pc).append(":\n");
            }
            out.append("    ").append(instruction(module, function, pc)).append('\n');
        }
    }

    private static String instruction(BytecodeModule module, BytecodeModule.Function function, int pc) {
        int word = function.code()[pc];
        Op op = Op.require(word);
        String name = op.name();
        String a = " r" + Insn.a(word);
        int b = Insn.b(word);
        int c = Insn.c(word);
        int bx = Insn.bx(word);
        return switch (op) {
            case NOP, HALT -> name;
            case MOVE, NEG, NOT, BNOT, LEN, TYPEOF, APPEND, REMOVE, KEYS -> name + a + ", r" + b;
            case ADD, SUB, MUL, DIV, IDIV, MOD, POW, BAND, BOR, BXOR, SHL, SHR, USHR, EQ, LT, LE, INDEX, SETIDX, SLICE ->
                    name + a + ", r" + b + ", r" + c;
            case CONCAT, PACK, MAP, CALLR -> name + a + ", r" + b + ", " + c;
            case LOADK -> name + a + ", " + literal(module.constants().get(bx));
            case LOADI -> name + a + ", " + Insn.sbx(word);
            case LOADB -> name + a + ", " + (b != 0);
            case LOADNIL -> name + a + ", " + b;
            case JMP -> name + " L" + (pc + 1 + Insn.sj(word));
            case JMPIF, JMPNIF -> name + a + ", L" + (pc + 1 + Insn.sbx(word));
            case SWITCH -> {
                StringBuilder table = new StringBuilder(name + a + ", [");
                int[] offsets = function.jumpTables()[bx];
                for (int i = 0; i < offsets.length; i++) {
                    table.append(i > 0 ? ", L" : "L").append(pc + 1 + offsets[i]);
                }
                yield table.append(']').toString();
            }
            case CALL, LOADF -> name + a + ", " + module.functions().get(bx).name();
            case RET -> b == 1 ? name + a : name;
            case HOST -> name + a + ", " + importRef(module.imports().get(bx));
            case GETG -> name + a + ", " + globalRef(module.globals().get(bx));
            case GETV, SETV -> name + a + ", $" + bx;
        };
    }

    private static String importRef(BytecodeModule.Import entry) {
        return entry.name() + "@" + entry.version() + "/" + entry.argc() + (entry.optional() ? "?" : "");
    }

    private static String globalRef(BytecodeModule.Global global) {
        return global.name() + (global.optional() ? "?" : "");
    }

    private static String literal(Object constant) {
        if (constant == null) {
            return "nil";
        }
        if (constant instanceof String text) {
            return quote(text);
        }
        if (constant instanceof HostConstant host) {
            return "host(" + host.type() + ", " + quote(host.payload()) + ")";
        }
        return constant.toString();
    }

    private static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '\n' -> out.append("\\n");
                case '\t' -> out.append("\\t");
                case '\r' -> out.append("\\r");
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                default -> {
                    if (ch < 0x20) {
                        out.append(String.format("\\u%04x", (int) ch));
                    } else {
                        out.append(ch);
                    }
                }
            }
        }
        return out.append('"').toString();
    }
}
