package com.macuguita.npcasm;

/**
 * Packing and unpacking of 32-bit instruction words.
 */
public final class Insn {
    private Insn() {}

    public static int abc(Op op, int a, int b, int c) {
        return op.code | check(a, 0xFF) << 8 | check(b, 0xFF) << 16 | check(c, 0xFF) << 24;
    }

    public static int abx(Op op, int a, int bx) {
        return op.code | check(a, 0xFF) << 8 | check(bx, 0xFFFF) << 16;
    }

    public static int asbx(Op op, int a, int sbx) {
        if (sbx < Short.MIN_VALUE || sbx > Short.MAX_VALUE) {
            throw new IllegalArgumentException("operand out of range: " + sbx);
        }
        return abx(op, a, sbx & 0xFFFF);
    }

    public static int sj(Op op, int offset) {
        if (offset < -(1 << 23) || offset >= 1 << 23) {
            throw new IllegalArgumentException("jump out of range: " + offset);
        }
        return op.code | offset << 8;
    }

    private static int check(int value, int max) {
        if (value < 0 || value > max) {
            throw new IllegalArgumentException("operand out of range: " + value);
        }
        return value;
    }

    public static int a(int word) {
        return word >>> 8 & 0xFF;
    }

    public static int b(int word) {
        return word >>> 16 & 0xFF;
    }

    public static int c(int word) {
        return word >>> 24;
    }

    public static int bx(int word) {
        return word >>> 16;
    }

    public static int sbx(int word) {
        return word >> 16;
    }

    public static int sj(int word) {
        return word >> 8;
    }
}
