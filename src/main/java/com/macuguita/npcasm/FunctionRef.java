package com.macuguita.npcasm;

import com.macuguita.npcasm.host.LinkedModule;

/**
 * A first-class reference to a function in a {@link LinkedModule}, loaded by {@link Op#LOADF}
 * and invoked indirectly via {@link Op#CALLR}.
 */
public final class FunctionRef {
    private final LinkedModule<?> owner;
    private final int index;
    private final String name;

    FunctionRef(LinkedModule<?> owner, int index, String name) {
        this.owner = owner;
        this.index = index;
        this.name = name;
    }

    public String name() {
        return name;
    }

    int index() {
        return index;
    }

    boolean belongsTo(LinkedModule<?> module) {
        return owner == module;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FunctionRef ref && owner == ref.owner && index == ref.index;
    }

    @Override
    public int hashCode() {
        return 31 * System.identityHashCode(owner) + index;
    }

    @Override
    public String toString() {
        return "func(" + name + ")";
    }
}
