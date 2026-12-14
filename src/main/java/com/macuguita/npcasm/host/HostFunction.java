package com.macuguita.npcasm.host;

import com.macuguita.npcasm.VmFault;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Something the host does for programs.
 *
 * @param <C> what it gets about the running session
 */
public final class HostFunction<C> {
    /**
     * @param fallback the value when the module passes fewer arguments, only for optional parameters
     */
    public record Param(String name, Type type, boolean optional, Object fallback) {}

    public interface Body<C> {
        /**
         * @param args one per parameter, already of its type
         */
        HostResult call(C context, Object[] args);
    }

    private static final Object[] EMPTY_ARGS = new Object[0];

    private final String name;
    private final int version;
    private final List<Param> params;
    private final Type returns;
    private final Effect effect;
    private final String description;
    private final Body<C> body;
    private final int required;

    private HostFunction(Builder<C> builder, Body<C> body) {
        this.name = builder.name;
        this.version = builder.version;
        this.params = List.copyOf(builder.params);
        this.returns = builder.returns;
        this.effect = builder.effect;
        this.description = builder.description;
        this.body = Objects.requireNonNull(body);
        this.required = (int) params.stream().filter(param -> !param.optional()).count();
    }

    /**
     * @param version bumped only when old modules would no longer work
     */
    public static <C> Builder<C> builder(String name, int version) {
        return new Builder<>(name, version);
    }

    public String name() {
        return name;
    }

    public int version() {
        return version;
    }

    public List<Param> params() {
        return params;
    }

    /**
     * The parameters a module has to pass.
     */
    public int required() {
        return required;
    }

    public Type returns() {
        return returns;
    }

    public Effect effect() {
        return effect;
    }

    /**
     * What it does, for people writing programs. Empty when not given.
     */
    public String description() {
        return description;
    }

    /**
     * Checks the arguments, fills the defaults and calls the function.
     */
    public HostResult call(C context, Object[] args) {
        return call(context, args, 0, args.length);
    }

    /**
     * Reads {@code argumentCount} arguments starting at {@code firstArgument} in {@code source}, checks their types,
     * fills defaults and calls the function without an extra copy.
     */
    public HostResult call(C context, Object[] source, int firstArgument, int argumentCount) {
        int count = params.size();
        if (count == 0) {
            return body.call(context, EMPTY_ARGS);
        }
        Object[] full = new Object[count];
        for (int i = 0; i < count; i++) {
            Param param = params.get(i);
            if (i >= argumentCount) {
                full[i] = param.fallback();
                continue;
            }
            try {
                full[i] = param.type().coerce(source[firstArgument + i]);
            } catch (VmFault fault) {
                throw new VmFault(name + ", " + param.name() + ": " + fault.getMessage());
            }
        }
        return body.call(context, full);
    }

    public static final class Builder<C> {
        private static final Object[] EMPTY_ARGS = new Object[0];

    private final String name;
        private final int version;
        private final List<Param> params = new ArrayList<>();
        private Type returns = Type.NIL;
        private Effect effect = Effect.WRITE;
        private String description = "";

        private Builder(String name, int version) {
            this.name = name;
            this.version = version;
        }

        public Builder<C> param(String name, Type type) {
            if (params.stream().anyMatch(Param::optional)) {
                throw new IllegalStateException("A required parameter cannot follow an optional one");
            }
            params.add(new Param(name, type, false, null));
            return this;
        }

        /**
         * Added at the end of a function later on, this does not break older modules.
         */
        public Builder<C> optionalParam(String name, Type type, Object fallback) {
            params.add(new Param(name, type, true, fallback));
            return this;
        }

        public Builder<C> returns(Type type) {
            this.returns = type;
            return this;
        }

        /**
         * {@link Effect#WRITE} when not set.
         */
        public Builder<C> effect(Effect effect) {
            this.effect = effect;
            return this;
        }

        public Builder<C> description(String text) {
            this.description = text;
            return this;
        }

        public HostFunction<C> impl(Body<C> body) {
            return new HostFunction<>(this, body);
        }
    }
}
