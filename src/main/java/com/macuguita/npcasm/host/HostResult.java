package com.macuguita.npcasm.host;

import org.jspecify.annotations.Nullable;

/**
 * What a host call gives: a value right away, or a suspension until the host resumes the program.
 */
public final class HostResult {
    private static final HostResult NOTHING = new HostResult(false, null, null);
    private static final HostResult TRUE = new HostResult(false, Boolean.TRUE, null);
    private static final HostResult FALSE = new HostResult(false, Boolean.FALSE, null);

    private final boolean suspends;
    private final @Nullable Object value;
    private final @Nullable Object token;

    private HostResult(boolean suspends, @Nullable Object value, @Nullable Object token) {
        this.suspends = suspends;
        this.value = value;
        this.token = token;
    }

    public static HostResult nil() {
        return NOTHING;
    }

    public static HostResult value(@Nullable Object value) {
        if (value == null) {
            return NOTHING;
        }
        if (value instanceof Boolean flag) {
            return flag ? TRUE : FALSE;
        }
        return new HostResult(false, value, null);
    }

    /**
     * Parks the program. {@code token} tells whoever drives it what it waits for.
     */
    public static HostResult suspend(Object token) {
        return new HostResult(true, null, token);
    }

    public boolean suspends() {
        return suspends;
    }

    public @Nullable Object value() {
        return value;
    }

    public @Nullable Object token() {
        return token;
    }
}
