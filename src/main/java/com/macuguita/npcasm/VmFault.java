package com.macuguita.npcasm;

/**
 * A mistake of the running program (wrong type, a limit exceeded, ...). It ends the session with a {@link VmError}.
 */
public final class VmFault extends RuntimeException {
    public VmFault(String message) {
        super(message, null, false, false);
    }
}
