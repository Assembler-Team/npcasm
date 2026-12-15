package com.macuguita.npcasm.host;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable, typed description of everything a host exposes to bytecode modules:
 * functions, globals and custom constant types.
 */
public record HostDescription(
        List<FunctionSignature> functions,
        Map<String, Type<?>> globals,
        List<String> constantTypes
) {
    public record Param(String name, Type<?> type, boolean optional) {
        public Param {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(type, "type");
        }
    }

    public record FunctionSignature(
            String name,
            int version,
            String description,
            List<Param> params,
            Type<?> returns,
            Effect effect
    ) {
        public FunctionSignature {
            Objects.requireNonNull(name, "name");
            if (version < 1) {
                throw new IllegalArgumentException("version must be positive, got " + version);
            }
            Objects.requireNonNull(description, "description");
            params = List.copyOf(Objects.requireNonNull(params, "params"));
            Objects.requireNonNull(returns, "returns");
            Objects.requireNonNull(effect, "effect");
        }

        public int requiredParams() {
            int count = 0;
            for (Param param : params) {
                if (!param.optional()) {
                    count++;
                }
            }
            return count;
        }
    }

    public HostDescription {
        functions = List.copyOf(Objects.requireNonNull(functions, "functions"));
        Map<String, Type<?>> copy = new LinkedHashMap<>();
        Objects.requireNonNull(globals, "globals").forEach((name, type) ->
                copy.put(Objects.requireNonNull(name, "global name"), Objects.requireNonNull(type, "global type")));
        globals = Collections.unmodifiableMap(copy);
        constantTypes = List.copyOf(Objects.requireNonNull(constantTypes, "constantTypes"));
    }

    public Optional<FunctionSignature> function(String name, int version) {
        Objects.requireNonNull(name, "name");
        for (FunctionSignature signature : functions) {
            if (signature.version() == version && signature.name().equals(name)) {
                return Optional.of(signature);
            }
        }
        return Optional.empty();
    }

    public Optional<Type<?>> global(String name) {
        Objects.requireNonNull(name, "name");
        return Optional.ofNullable(globals.get(name));
    }
}
