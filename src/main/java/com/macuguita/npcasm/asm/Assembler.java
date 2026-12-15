package com.macuguita.npcasm.asm;

import com.macuguita.npcasm.BytecodeModule;
import com.macuguita.npcasm.HostConstant;
import com.macuguita.npcasm.Insn;
import com.macuguita.npcasm.ModuleException;
import com.macuguita.npcasm.Op;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * Turns the text form of a module (see {@code docs/BYTECODE.md}) into a {@link BytecodeModule}. For tests,
 * debugging and as the reference for other compilers; the result is verified like any other module.
 */
public final class Assembler {
    private static final Pattern TOKEN = Pattern.compile("\\G[\\s,]*(?:(;.*)|(\"(?:[^\"\\\\]++|\\\\.)*+\")|([()\\[\\]])|([^\\s,;\"()\\[\\]]+))");
    private static final Pattern IMPORT = Pattern.compile("([^@/?]+)(?:@(\\d+))?/(\\d+)(\\?)?");
    private static final Pattern REGISTER = Pattern.compile("r(\\d+)");
    private static final Pattern INTEGER = Pattern.compile("-?\\d+");
    private static final Pattern NUMBER = Pattern.compile("-?(?:\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?|Infinity)|NaN");

    private record Line(int number, List<String> tokens) {}

    private static final class Source {
        final String name;
        final int line;
        int params;
        int registers = -1;
        final List<Line> body = new ArrayList<>();

        Source(String name, int line) {
            this.name = name;
            this.line = line;
        }
    }

    private final Table<BytecodeModule.Import> imports = new Table<>();
    private final Table<BytecodeModule.Global> globals = new Table<>();
    private final Table<Object> constants = new Table<>();
    private final Map<String, Source> sources = new LinkedHashMap<>();
    private final List<String> functionNames = new ArrayList<>();
    private final Map<String, String> entries = new LinkedHashMap<>();
    private final Map<String, Integer> variableNames = new HashMap<>();
    private final List<BytecodeModule.Custom> custom = new ArrayList<>();
    private int variables;
    private boolean numberedVariables;

    // the line being read
    private Line line;
    private int next;
    // the highest register the current function touches
    private int highest;

    private static final class Table<T> {
        final List<T> items = new ArrayList<>();
        private final Map<T, Integer> indices = new HashMap<>();

        int of(T item) {
            return indices.computeIfAbsent(item, added -> {
                items.add(added);
                return items.size() - 1;
            });
        }
    }

    public static BytecodeModule assemble(String text) {
        return new Assembler().run(text);
    }

    private BytecodeModule run(String text) {
        read(text);
        List<BytecodeModule.Function> functions = new ArrayList<>();
        for (Source source : sources.values()) {
            functions.add(function(source));
        }
        Map<String, Integer> resolved = new LinkedHashMap<>();
        entries.forEach((entry, function) -> resolved.put(entry, functionIndex(function)));
        return new BytecodeModule(imports.items, globals.items, constants.items, functions, resolved, variables, custom);
    }

    // directives are read right away, instructions are kept for the second pass (CALL may look ahead)
    private void read(String text) {
        String[] lines = text.split("\n", -1);
        Source current = null;
        for (int number = 1; number <= lines.length; number++) {
            line = new Line(number, tokens(number, lines[number - 1]));
            next = 0;
            if (line.tokens().isEmpty()) {
                continue;
            }
            String first = line.tokens().get(0);
            if (!first.startsWith(".")) {
                if (current == null) {
                    throw error("code outside a .func");
                }
                current.body.add(line);
                continue;
            }
            next = 1;
            switch (first) {
                case ".func" -> {
                    current = new Source(word(), number);
                    while (next < line.tokens().size()) {
                        String option = word();
                        if (option.startsWith("params=")) {
                            current.params = number(option.substring(7));
                        } else if (option.startsWith("regs=")) {
                            current.registers = number(option.substring(5));
                        } else {
                            throw error("unknown option " + option);
                        }
                    }
                    if (sources.put(current.name, current) != null) {
                        throw error("two functions are named " + current.name);
                    }
                    functionNames.add(current.name);
                }
                case ".entry" -> entries.put(word(), word());
                case ".import" -> imports.of(importRef(word()));
                case ".global" -> globals.of(globalRef(word()));
                case ".const" -> constants.of(literal());
                case ".vars" -> variables = Math.max(variables, number(word()));
                case ".custom" -> {
                    String name = string(word());
                    custom.add(new BytecodeModule.Custom(name, Base64.getDecoder().decode(string(word()))));
                }
                default -> throw error("unknown directive " + first);
            }
            end();
        }
    }

    private BytecodeModule.Function function(Source source) {
        // labels first, so that jumps can go forward
        Map<String, Integer> labels = new HashMap<>();
        List<Line> instructions = new ArrayList<>();
        for (Line candidate : source.body) {
            line = candidate;
            List<String> tokens = candidate.tokens();
            if (tokens.get(0).endsWith(":")) {
                String label = tokens.get(0).substring(0, tokens.get(0).length() - 1);
                if (labels.put(label, instructions.size()) != null) {
                    throw error("label " + label + " is there twice");
                }
                tokens = tokens.subList(1, tokens.size());
            }
            if (!tokens.isEmpty()) {
                instructions.add(new Line(candidate.number(), tokens));
            }
        }
        int[] code = new int[instructions.size()];
        List<int[]> tables = new ArrayList<>();
        highest = source.params - 1;
        for (int pc = 0; pc < code.length; pc++) {
            line = instructions.get(pc);
            next = 0;
            try {
                code[pc] = instruction(pc, labels, tables);
            } catch (IllegalArgumentException e) {
                throw error(e.getMessage());
            }
            end();
        }
        int registers = source.registers >= 0 ? source.registers : highest + 1;
        return new BytecodeModule.Function(source.name, registers, source.params, code, tables.toArray(int[][]::new));
    }

    private int instruction(int pc, Map<String, Integer> labels, List<int[]> tables) {
        String mnemonic = word();
        Op op;
        try {
            op = Op.valueOf(mnemonic);
        } catch (IllegalArgumentException e) {
            throw error("unknown instruction " + mnemonic);
        }
        return switch (op) {
            case NOP, HALT -> Insn.abc(op, 0, 0, 0);
            case MOVE, NEG, NOT, BNOT, LEN, TYPEOF, APPEND, REMOVE, KEYS -> Insn.abc(op, register(), register(), 0);
            case ADD, SUB, MUL, DIV, IDIV, MOD, POW, BAND, BOR, BXOR, SHL, SHR, USHR, EQ, LT, LE, INDEX, SETIDX, SLICE ->
                    Insn.abc(op, register(), register(), register());
            case CONCAT, PACK -> {
                int a = register();
                int from = register();
                int count = number(word());
                if (count > 0) {
                    touch(from + count - 1);
                }
                yield Insn.abc(op, a, from, count);
            }
            case MAP -> {
                int a = register();
                int from = register();
                int pairs = number(word());
                if (pairs > 0) {
                    touch(from + 2 * pairs - 1);
                }
                yield Insn.abc(op, a, from, pairs);
            }
            case LOADK -> Insn.abx(op, register(), constants.of(literal()));
            case LOADI -> Insn.asbx(op, register(), number(word()));
            case LOADB -> {
                int a = register();
                String value = word();
                if (!value.equals("true") && !value.equals("false")) {
                    throw error("expected true or false");
                }
                yield Insn.abc(op, a, value.equals("true") ? 1 : 0, 0);
            }
            case LOADNIL -> {
                int a = register();
                int extra = number(word());
                touch(a + extra);
                yield Insn.abc(op, a, extra, 0);
            }
            case JMP -> Insn.sj(op, offset(pc, labels, word()));
            case JMPIF, JMPNIF -> Insn.asbx(op, register(), offset(pc, labels, word()));
            case SWITCH -> {
                int a = register();
                expect("[");
                List<Integer> offsets = new ArrayList<>();
                for (String token = word(); !token.equals("]"); token = word()) {
                    offsets.add(offset(pc, labels, token));
                }
                tables.add(offsets.stream().mapToInt(Integer::intValue).toArray());
                yield Insn.abx(op, a, tables.size() - 1);
            }
            case LOADF -> Insn.abx(op, register(), functionIndex(word()));
            case CALL -> {
                int a = register();
                String name = word();
                int index = functionIndex(name);
                touch(a + sources.get(name).params);
                yield Insn.abx(op, a, index);
            }
            case CALLR -> {
                int a = register();
                int callee = register();
                int argc = number(word());
                touch(a + argc);
                yield Insn.abc(op, a, callee, argc);
            }
            case RET -> next < line.tokens().size() ? Insn.abc(op, register(), 1, 0) : Insn.abc(op, 0, 0, 0);
            case HOST -> {
                int a = register();
                BytecodeModule.Import wanted = importRef(word());
                touch(a + wanted.argc());
                yield Insn.abx(op, a, imports.of(wanted));
            }
            case GETG -> Insn.abx(op, register(), globals.of(globalRef(word())));
            case GETV, SETV -> Insn.abx(op, register(), variable(word()));
        };
    }

    private void touch(int register) {
        highest = Math.max(highest, register);
    }

    private int register() {
        Matcher matcher = REGISTER.matcher(word());
        if (!matcher.matches()) {
            throw error("expected a register");
        }
        int register = number(matcher.group(1));
        touch(register);
        return register;
    }

    private int offset(int pc, Map<String, Integer> labels, String label) {
        Integer target = labels.get(label);
        if (target == null) {
            throw error("unknown label " + label);
        }
        return target - pc - 1;
    }

    private int functionIndex(String name) {
        int index = functionNames.indexOf(name);
        if (index < 0) {
            throw error("unknown function " + name);
        }
        return index;
    }

    private BytecodeModule.Import importRef(String token) {
        Matcher matcher = IMPORT.matcher(token);
        if (!matcher.matches()) {
            throw error("expected name@version/argc, got " + token);
        }
        int version = matcher.group(2) == null ? 1 : number(matcher.group(2));
        return new BytecodeModule.Import(matcher.group(1), version, number(matcher.group(3)), matcher.group(4) != null);
    }

    private BytecodeModule.Global globalRef(String token) {
        boolean optional = token.endsWith("?");
        return new BytecodeModule.Global(optional ? token.substring(0, token.length() - 1) : token, optional);
    }

    // $name gets the next free slot, $3 means slot 3. One module uses one style.
    private int variable(String token) {
        if (!token.startsWith("$") || token.length() == 1) {
            throw error("expected a $variable");
        }
        String name = token.substring(1);
        boolean numbered = INTEGER.matcher(name).matches();
        if (numbered && !variableNames.isEmpty() || !numbered && numberedVariables) {
            throw error("cannot mix numbered and named variables");
        }
        numberedVariables |= numbered;
        int index = numbered ? number(name) : variableNames.computeIfAbsent(name, added -> variableNames.size());
        variables = Math.max(variables, index + 1);
        return index;
    }

    private @Nullable Object literal() {
        String token = word();
        if (token.startsWith("\"")) {
            return string(token);
        }
        switch (token) {
            case "nil":
                return null;
            case "true":
                return true;
            case "false":
                return false;
            case "host":
                expect("(");
                String type = word();
                String payload = string(word());
                expect(")");
                return new HostConstant(type, payload);
            default:
                try {
                    if (INTEGER.matcher(token).matches()) {
                        return Long.parseLong(token);
                    }
                    if (NUMBER.matcher(token).matches()) {
                        return Double.parseDouble(token);
                    }
                } catch (NumberFormatException e) {
                    throw error("number out of range: " + token);
                }
                throw error("expected a value, got " + token);
        }
    }

    private String string(String token) {
        if (!token.startsWith("\"")) {
            throw error("expected a \"text\"");
        }
        StringBuilder text = new StringBuilder();
        for (int i = 1; i < token.length() - 1; i++) {
            char ch = token.charAt(i);
            if (ch != '\\') {
                text.append(ch);
                continue;
            }
            char escape = token.charAt(++i);
            switch (escape) {
                case 'n' -> text.append('\n');
                case 't' -> text.append('\t');
                case 'r' -> text.append('\r');
                case '"', '\\' -> text.append(escape);
                case 'u' -> {
                    if (i + 4 >= token.length() - 1) {
                        throw error("bad \\u escape");
                    }
                    try {
                        text.append((char) Integer.parseInt(token.substring(i + 1, i + 5), 16));
                    } catch (NumberFormatException e) {
                        throw error("bad \\u escape");
                    }
                    i += 4;
                }
                default -> throw error("unknown escape \\" + escape);
            }
        }
        return text.toString();
    }

    private List<String> tokens(int number, String text) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        int done = 0;
        while (matcher.find()) {
            done = matcher.end();
            if (matcher.group(1) == null) {
                tokens.add(matcher.group(2) != null ? matcher.group(2) : matcher.group(3) != null ? matcher.group(3) : matcher.group(4));
            }
        }
        if (!text.substring(done).replace(',', ' ').isBlank()) {
            throw new ModuleException("line " + number + ": cannot read " + text.substring(done).strip());
        }
        return tokens;
    }

    private String word() {
        if (next >= line.tokens().size()) {
            throw error("something is missing at the end of the line");
        }
        return line.tokens().get(next++);
    }

    private void expect(String token) {
        if (!word().equals(token)) {
            throw error("expected " + token);
        }
    }

    private void end() {
        if (next < line.tokens().size()) {
            throw error("unexpected " + line.tokens().get(next));
        }
    }

    private int number(String token) {
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException e) {
            throw error("expected a whole number, got " + token);
        }
    }

    private ModuleException error(String problem) {
        return new ModuleException("line " + line.number() + ": " + problem);
    }
}
