package com.macuguita.npcasm;

import java.util.List;
import java.util.Map;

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
    public record Import(String name, int version, int argc, boolean optional) {}

    /**
     * A host global the code reads.
     */
    public record Global(String name, boolean optional) {}

    /**
     * @param registers  the size of its frame
     * @param params     arguments, passed in the first registers
     * @param jumpTables for {@code SWITCH}, offsets from the instruction after it
     */
    public record Function(String name, int registers, int params, int[] code, int[][] jumpTables) {}

    /**
     * Data the VM keeps but does not read (editor source, debug information, ...).
     */
    public record Custom(String name, byte[] data) {}
}
