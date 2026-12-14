package com.macuguita.npcasm.host;

/**
 * What a host function can do, from harmless to dangerous.
 */
public enum Effect {
    /**
     * Depends only on its arguments.
     */
    PURE,
    /**
     * Looks at the game.
     */
    READ,
    /**
     * Changes the game within what the mod's blocks do.
     */
    WRITE,
    /**
     * Can do anything (commands). Only trusted authors may use it.
     */
    PRIVILEGED
}
