package com.macuguita.npcasm;

/**
 * Why a program failed, and where: the function's name and the index of the instruction in it.
 */
public record VmError(String message, String function, int pc) {
    @Override
    public String toString() {
        return message + " (in " + function + " at " + pc + ")";
    }
}
