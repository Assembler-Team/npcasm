package com.macuguita.npcasm;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

/**
 * The binary form of a {@link BytecodeModule}: a header, then sections. Fixed size numbers are little-endian,
 * lengths and counts are LEB128.
 */
public final class ModuleCodec {
    public static final int MAJOR = 1;
    public static final int MINOR = 0;

    private static final byte[] MAGIC = {'N', 'P', 'C', 'B'};

    private static final int IMPORTS = 1;
    private static final int GLOBALS = 2;
    private static final int CONSTANTS = 3;
    private static final int FUNCTIONS = 4;
    private static final int ENTRIES = 5;
    private static final int VARIABLES = 6;
    private static final int CUSTOM = 128;

    private static final int NIL = 0;
    private static final int FALSE = 1;
    private static final int TRUE = 2;
    private static final int INT = 3;
    private static final int NUM = 4;
    private static final int STR = 5;
    private static final int HOST = 6;

    private ModuleCodec() {}

    public static byte[] write(BytecodeModule module) {
        Writer out = new Writer();
        out.bytes.writeBytes(MAGIC);
        out.fixed(MAJOR, 2);
        out.fixed(MINOR, 2);
        out.fixed(0, 4); // feature bits
        section(out, IMPORTS, module.imports(), (body, entry) -> {
            body.string(entry.name());
            body.unsigned(entry.version());
            body.u8(entry.argc());
            body.u8(entry.optional() ? 1 : 0);
        });
        section(out, GLOBALS, module.globals(), (body, global) -> {
            body.string(global.name());
            body.u8(global.optional() ? 1 : 0);
        });
        section(out, CONSTANTS, module.constants(), ModuleCodec::writeConstant);
        section(out, FUNCTIONS, module.functions(), ModuleCodec::writeFunction);
        section(out, ENTRIES, List.copyOf(module.entries().entrySet()), (body, entry) -> {
            body.string(entry.getKey());
            body.unsigned(entry.getValue());
        });
        if (module.variables() > 0) {
            Writer body = new Writer();
            body.unsigned(module.variables());
            out.section(VARIABLES, body);
        }
        for (BytecodeModule.Custom custom : module.customSections()) {
            Writer body = new Writer();
            body.string(custom.name());
            body.bytes.writeBytes(custom.data());
            out.section(CUSTOM, body);
        }
        return out.bytes.toByteArray();
    }

    private interface ItemWriter<T> {
        void write(Writer out, T item);
    }

    private static <T> void section(Writer out, int id, List<T> items, ItemWriter<T> writer) {
        if (items.isEmpty()) {
            return;
        }
        Writer body = new Writer();
        body.unsigned(items.size());
        items.forEach(item -> writer.write(body, item));
        out.section(id, body);
    }

    private static void writeConstant(Writer out, Object constant) {
        if (constant == null) {
            out.u8(NIL);
        } else if (constant instanceof Boolean bool) {
            out.u8(bool ? TRUE : FALSE);
        } else if (constant instanceof Long integer) {
            out.u8(INT);
            out.signed(integer);
        } else if (constant instanceof Double number) {
            out.u8(NUM);
            out.fixed(Double.doubleToRawLongBits(number), 8);
        } else if (constant instanceof String text) {
            out.u8(STR);
            out.string(text);
        } else if (constant instanceof HostConstant host) {
            out.u8(HOST);
            out.string(host.type());
            out.string(host.payload());
        } else {
            throw new IllegalArgumentException("Not a constant: " + constant);
        }
    }

    private static void writeFunction(Writer out, BytecodeModule.Function function) {
        out.string(function.name());
        out.u8(function.registers());
        out.u8(function.params());
        out.unsigned(function.code().length);
        for (int word : function.code()) {
            out.fixed(word, 4);
        }
        out.unsigned(function.jumpTables().length);
        for (int[] table : function.jumpTables()) {
            out.unsigned(table.length);
            for (int offset : table) {
                out.signed(offset);
            }
        }
    }

    /**
     * @throws ModuleException when the bytes are not a module this version can read
     */
    public static BytecodeModule read(byte[] data, Limits limits) {
        if (data.length > limits.maxModuleBytes()) {
            throw new ModuleException("module is bigger than " + limits.maxModuleBytes() + " bytes");
        }
        Reader in = new Reader(data, 0, data.length);
        for (byte expected : MAGIC) {
            if (in.u8() != expected) {
                throw new ModuleException("not an NPC module");
            }
        }
        int major = (int) in.fixed(2);
        in.fixed(2); // a newer minor version only adds things, which the feature bits and opcodes guard
        if (major != MAJOR || in.fixed(4) != 0) {
            throw new ModuleException("module needs a newer NPC Assembler");
        }
        List<BytecodeModule.Import> imports = new ArrayList<>();
        List<BytecodeModule.Global> globals = new ArrayList<>();
        List<Object> constants = new ArrayList<>();
        List<BytecodeModule.Function> functions = new ArrayList<>();
        Map<String, Integer> entries = new LinkedHashMap<>();
        List<BytecodeModule.Custom> custom = new ArrayList<>();
        int variables = 0;
        int previous = 0;
        while (in.remaining() > 0) {
            int id = in.u8() & 0xFF;
            Reader body = in.slice(in.count());
            if (id < previous || id == previous && id != CUSTOM) {
                throw new ModuleException("sections are out of order");
            }
            previous = id;
            switch (id) {
                case IMPORTS -> body.each(reader -> imports.add(new BytecodeModule.Import(
                        reader.string(), reader.integer(), reader.u8() & 0xFF, reader.flag())));
                case GLOBALS ->
                        body.each(reader -> globals.add(new BytecodeModule.Global(reader.string(), reader.flag())));
                case CONSTANTS -> body.each(reader -> constants.add(readConstant(reader)));
                case FUNCTIONS -> body.each(reader -> functions.add(readFunction(reader)));
                case ENTRIES -> body.each(reader -> {
                    if (entries.put(reader.string(), reader.integer()) != null) {
                        throw new ModuleException("an entry point is there twice");
                    }
                });
                case VARIABLES -> variables = body.integer();
                case CUSTOM -> custom.add(new BytecodeModule.Custom(body.string(), body.rest()));
                default -> throw new ModuleException("unknown section " + id + ": module needs a newer NPC Assembler");
            }
            if (body.remaining() > 0) {
                throw new ModuleException("section " + id + " has extra bytes");
            }
        }
        return new BytecodeModule(imports, globals, constants, functions, entries, variables, custom);
    }

    private static @Nullable Object readConstant(Reader in) {
        return switch (in.u8()) {
            case NIL -> null;
            case FALSE -> false;
            case TRUE -> true;
            case INT -> in.signed();
            case NUM -> Double.longBitsToDouble(in.fixed(8));
            case STR -> in.string();
            case HOST -> new HostConstant(in.string(), in.string());
            default -> throw new ModuleException("unknown constant type");
        };
    }

    private static BytecodeModule.Function readFunction(Reader in) {
        String name = in.string();
        int registers = in.u8() & 0xFF;
        int params = in.u8() & 0xFF;
        int[] code = new int[in.count()];
        for (int i = 0; i < code.length; i++) {
            code[i] = (int) in.fixed(4);
        }
        int[][] tables = new int[in.count()][];
        for (int i = 0; i < tables.length; i++) {
            int[] table = new int[in.count()];
            for (int j = 0; j < table.length; j++) {
                long offset = in.signed();
                if (offset != (int) offset) {
                    throw new ModuleException("jump table offset out of range");
                }
                table[j] = (int) offset;
            }
            tables[i] = table;
        }
        return new BytecodeModule.Function(name, registers, params, code, tables);
    }

    private static final class Writer {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        void u8(int value) {
            bytes.write(value);
        }

        void fixed(long value, int size) {
            for (int i = 0; i < size; i++) {
                u8((int) (value >>> 8 * i));
            }
        }

        void unsigned(long value) {
            while ((value & ~0x7FL) != 0) {
                u8((int) (value & 0x7F | 0x80));
                value >>>= 7;
            }
            u8((int) value);
        }

        // zigzag, so that small negative numbers stay short
        void signed(long value) {
            unsigned(value << 1 ^ value >> 63);
        }

        void string(String text) {
            byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
            unsigned(encoded.length);
            bytes.writeBytes(encoded);
        }

        void section(int id, Writer body) {
            u8(id);
            unsigned(body.bytes.size());
            bytes.writeBytes(body.bytes.toByteArray());
        }
    }

    private static final class Reader {
        private final byte[] data;
        private int position;
        private final int end;

        Reader(byte[] data, int position, int end) {
            this.data = data;
            this.position = position;
            this.end = end;
        }

        int remaining() {
            return end - position;
        }

        byte u8() {
            if (position >= end) {
                throw new ModuleException("module is cut off");
            }
            return data[position++];
        }

        boolean flag() {
            int value = u8();
            if (value != 0 && value != 1) {
                throw new ModuleException("unknown flag");
            }
            return value == 1;
        }

        long fixed(int size) {
            long value = 0;
            for (int i = 0; i < size; i++) {
                value |= (u8() & 0xFFL) << 8 * i;
            }
            return value;
        }

        long unsigned() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                int next = u8();
                value |= (next & 0x7FL) << shift;
                if ((next & 0x80) == 0) {
                    return value;
                }
            }
            throw new ModuleException("number is too long");
        }

        long signed() {
            long value = unsigned();
            return value >>> 1 ^ -(value & 1);
        }

        int integer() {
            long value = unsigned();
            if (value < 0 || value > Integer.MAX_VALUE) {
                throw new ModuleException("number out of range");
            }
            return (int) value;
        }

        // a length or count: every item takes at least a byte, so a bigger one is a lie (and must not be allocated)
        int count() {
            int count = integer();
            if (count > remaining()) {
                throw new ModuleException("module is cut off");
            }
            return count;
        }

        Reader slice(int length) {
            Reader slice = new Reader(data, position, position + length);
            position += length;
            return slice;
        }

        byte[] rest() {
            byte[] rest = Arrays.copyOfRange(data, position, end);
            position = end;
            return rest;
        }

        String string() {
            int length = count();
            try {
                String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data, position, length)).toString();
                position += length;
                return text;
            } catch (CharacterCodingException e) {
                throw new ModuleException("text is not UTF-8");
            }
        }

        void each(Consumer<Reader> item) {
            for (int i = count(); i > 0; i--) {
                item.accept(this);
            }
        }
    }
}
