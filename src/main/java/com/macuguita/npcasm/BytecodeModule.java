package com.macuguita.npcasm;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A module as it is saved. It is not trusted: it can only run after
 * the mod verified it.
 *
 * @param constants nil (null), {@link Boolean}, {@link Long}, {@link Double}, {@link String} or {@link HostConstant}
 * @param entries   entry point name to function index
 * @param variables the number of session variables
 */
public record BytecodeModule(List<Import> imports, List<Global> globals, List<Object> constants,
                             List<Function> functions, Map<String, Integer> entries, int variables,
                             List<Custom> customSections) {
    public BytecodeModule {
        Objects.requireNonNull(imports, "imports");
        Objects.requireNonNull(globals, "globals");
        Objects.requireNonNull(constants, "constants");
        Objects.requireNonNull(functions, "functions");
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(customSections, "customSections");
    }

    /**
     * The entry point that runs when a player talks to the NPC. {@code tick}, {@code spawn}, {@code hurt},
     * {@code death} and {@code end} are reserved.
     */
    public static final String INTERACT = "interact";

    /**
     * A host function the code calls.
     *
     * @param argc     how many arguments the code passes
     * @param optional when the host does not have it, calls give nil instead of the module failing to load
     */
    public record Import(String name, int version, int argc, boolean optional) {
        public Import {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * A host global the code reads.
     */
    public record Global(String name, boolean optional) {
        public Global {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * @param registers  the size of its frame
     * @param params     arguments, passed in the first registers
     * @param jumpTables for {@code SWITCH}, offsets from the instruction after it
     */
    public record Function(String name, int registers, int params, int[] code, int[][] jumpTables) {
        public Function {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(jumpTables, "jumpTables");
        }
    }

    /**
     * Data the VM keeps but does not read (editor source, debug information, ...).
     */
    public record Custom(String name, byte[] data) {
        public Custom {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(data, "data");
        }
    }
}
