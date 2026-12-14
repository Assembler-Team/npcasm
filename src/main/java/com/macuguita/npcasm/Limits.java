package com.macuguita.npcasm;

/**
 * What a program may use. Start from {@link #DEFAULT} or {@link #builder()}.
 *
 * @param fuel              instructions per run, refilled on every resume
 * @param maxDepth          nested calls
 * @param maxRegisters      frame size of a function, at most 250
 * @param maxStringLength   characters in a text, at most 32767
 * @param maxListSize       see {@link ValueList#weight()}, at most 4096
 * @param maxCodeSize       instructions per function
 * @param maxConstants      constants per module, at most 65536
 * @param maxFunctions      functions per module, at most 65536
 * @param maxVariables      session variables, at most 65536
 * @param maxModuleBytes    size of a saved module
 */
public record Limits(int fuel, int maxDepth, int maxRegisters, int maxStringLength, int maxListSize,
                     int maxCodeSize, int maxConstants, int maxFunctions, int maxVariables, int maxModuleBytes) {
    public static final Limits DEFAULT = builder().build();

    public Limits {
        check("fuel", fuel, Integer.MAX_VALUE);
        check("maxDepth", maxDepth, 1024);
        check("maxRegisters", maxRegisters, 250);
        check("maxStringLength", maxStringLength, 32_767);
        // lists are walked recursively, so this also bounds the Java stack
        check("maxListSize", maxListSize, 4096);
        check("maxCodeSize", maxCodeSize, 1 << 22);
        check("maxConstants", maxConstants, 0x10000);
        check("maxFunctions", maxFunctions, 0x10000);
        check("maxVariables", maxVariables, 0x10000);
        check("maxModuleBytes", maxModuleBytes, 1 << 26);
    }

    private static void check(String name, int value, int max) {
        if (value < 1 || value > max) {
            throw new IllegalArgumentException(name + " must be between 1 and " + max + ", not " + value);
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Every limit starts at its default.
     */
    public static final class Builder {
        private int fuel = 50_000;
        private int maxDepth = 64;
        private int maxRegisters = 250;
        private int maxStringLength = 4096;
        private int maxListSize = 1024;
        private int maxCodeSize = 1 << 18;
        private int maxConstants = 0x10000;
        private int maxFunctions = 256;
        private int maxVariables = 256;
        private int maxModuleBytes = 1 << 20;

        private Builder() {}

        public Builder fuel(int value) {
            this.fuel = value;
            return this;
        }

        public Builder maxDepth(int value) {
            this.maxDepth = value;
            return this;
        }

        public Builder maxRegisters(int value) {
            this.maxRegisters = value;
            return this;
        }

        public Builder maxStringLength(int value) {
            this.maxStringLength = value;
            return this;
        }

        public Builder maxListSize(int value) {
            this.maxListSize = value;
            return this;
        }

        public Builder maxCodeSize(int value) {
            this.maxCodeSize = value;
            return this;
        }

        public Builder maxConstants(int value) {
            this.maxConstants = value;
            return this;
        }

        public Builder maxFunctions(int value) {
            this.maxFunctions = value;
            return this;
        }

        public Builder maxVariables(int value) {
            this.maxVariables = value;
            return this;
        }

        public Builder maxModuleBytes(int value) {
            this.maxModuleBytes = value;
            return this;
        }

        public Limits build() {
            return new Limits(fuel, maxDepth, maxRegisters, maxStringLength, maxListSize, maxCodeSize,
                    maxConstants, maxFunctions, maxVariables, maxModuleBytes);
        }
    }
}
