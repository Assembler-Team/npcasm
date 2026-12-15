package com.macuguita.npcasm.host;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * What a host call yields: an immediate {@link Value} or a {@link Suspend} until the host resumes the VM.
 */
public sealed interface HostResult permits HostResult.Value, HostResult.Suspend {
    record Value(@Nullable Object value) implements HostResult {
        private static final Value NOTHING = new Value(null);
        private static final Value TRUE = new Value(Boolean.TRUE);
        private static final Value FALSE = new Value(Boolean.FALSE);
    }

    record Suspend(Object token) implements HostResult {
        public Suspend {
            Objects.requireNonNull(token, "suspension token");
        }
    }

    static HostResult nil() {
        return Value.NOTHING;
    }

    static HostResult value(@Nullable Object value) {
        if (value == null) {
            return Value.NOTHING;
        }
        if (value instanceof Boolean flag) {
            return flag ? Value.TRUE : Value.FALSE;
        }
        return new Value(value);
    }

    /**
     * Parks the program. {@code token} tells whoever drives it what it waits for.
     */
    static HostResult suspend(Object token) {
        return new Suspend(token);
    }
}
