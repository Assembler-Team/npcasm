package com.macuguita.npcasm;

import org.jspecify.annotations.Nullable;

/**
 * The instruction set. {@link #code} is what is saved in a module: never change or reuse one.
 */
public enum Op {
    NOP(0, Format.NONE),
    MOVE(1, Format.AB),
    LOADK(2, Format.ABX),
    LOADI(3, Format.ASBX),
    LOADB(4, Format.AB),
    LOADNIL(5, Format.AB),
    ADD(6, Format.ABC),
    SUB(7, Format.ABC),
    MUL(8, Format.ABC),
    DIV(9, Format.ABC),
    IDIV(10, Format.ABC),
    MOD(11, Format.ABC),
    NEG(12, Format.AB),
    NOT(13, Format.AB),
    EQ(14, Format.ABC),
    LT(15, Format.ABC),
    LE(16, Format.ABC),
    CONCAT(17, Format.ABC),
    PACK(18, Format.ABC),
    INDEX(19, Format.ABC),
    LEN(20, Format.AB),
    JMP(21, Format.SJ),
    JMPIF(22, Format.ASBX),
    JMPNIF(23, Format.ASBX),
    SWITCH(24, Format.ABX),
    CALL(25, Format.ABX),
    RET(26, Format.AB),
    HALT(27, Format.NONE),
    HOST(28, Format.ABX),
    GETG(29, Format.ABX),
    GETV(30, Format.ABX),
    SETV(31, Format.ABX),
    TYPEOF(32, Format.AB),
    POW(33, Format.ABC),
    MAP(34, Format.ABC),
    SETIDX(35, Format.ABC),
    APPEND(36, Format.AB),
    REMOVE(37, Format.AB),
    KEYS(38, Format.AB),
    SLICE(39, Format.ABC),
    LOADF(40, Format.ABX),
    CALLR(41, Format.ABC),
    BAND(42, Format.ABC),
    BOR(43, Format.ABC),
    BXOR(44, Format.ABC),
    BNOT(45, Format.AB),
    SHL(46, Format.ABC),
    SHR(47, Format.ABC),
    USHR(48, Format.ABC);

    /**
     * How the 24 bits above the opcode are split.
     */
    public enum Format {NONE, AB, ABC, ABX, ASBX, SJ}

    private static final Op[] BY_CODE = new Op[256];

    static {
        for (Op op : values()) {
            BY_CODE[op.code] = op;
        }
    }

    public final int code;
    public final Format format;

    Op(int code, Format format) {
        this.code = code;
        this.format = format;
    }

    /**
     * The opcode of an instruction word, or null when this version does not know it.
     */
    public static @Nullable Op of(int word) {
        return BY_CODE[word & 0xFF];
    }

    /**
     * The opcode of a verified instruction word.
     */
    public static Op require(int word) {
        Op op = BY_CODE[word & 0xFF];
        if (op == null) {
            throw new IllegalStateException("unknown opcode " + (word & 0xFF));
        }
        return op;
    }
}
