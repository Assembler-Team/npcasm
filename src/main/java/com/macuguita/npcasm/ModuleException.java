package com.macuguita.npcasm;

/**
 * A module that cannot be used: it is malformed, unsafe, or needs something the host does not have.
 */
public final class ModuleException extends RuntimeException {
    public ModuleException(String message) {
        super(message);
    }
}
