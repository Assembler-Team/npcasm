package com.macuguita.npcasm;

/**
 * An opaque value owned by the host (an entity, an item, ...). The VM only moves it around and compares it with
 * {@link Object#equals}. Implementations must be immutable as far as a program can tell.
 */
public interface HostObject {
    /**
     * The namespaced kind, like {@code npc:item}.
     */
    String kind();
}
