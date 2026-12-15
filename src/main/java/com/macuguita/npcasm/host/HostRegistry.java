package com.macuguita.npcasm.host;

import com.macuguita.npcasm.HostObject;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Everything a host offers to programs: functions, globals and constant types.
 */
public final class HostRegistry<C> {
    private record Key(String name, int version) {}

    private final Map<Key, HostFunction<C>> functions = new ConcurrentHashMap<>();
    private final Map<String, LinkedModule.Global<C, ?>> globals = new ConcurrentHashMap<>();
    private final Map<String, Function<String, ? extends HostObject>> constantTypes = new ConcurrentHashMap<>();

    public HostRegistry<C> register(HostFunction<C> function) {
        Objects.requireNonNull(function, "function");
        put(functions, new Key(function.name(), function.version()), function);
        return this;
    }

    /**
     * A read-only value of the session, such as the player.
     */
    public <T> HostRegistry<C> global(String name, Type<T> type, Function<C, ? extends @Nullable T> value) {
        Objects.requireNonNull(name, "name");
        if (name.isEmpty()) {
            throw new IllegalArgumentException("global name must not be empty");
        }
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(value, "value");
        put(globals, name, new LinkedModule.Global<>(type, value));
        return this;
    }

    /**
     * @param decoder turns a payload into the object; it may throw a {@link RuntimeException} for a bad one
     */
    public HostRegistry<C> constantType(String type, Function<String, ? extends HostObject> decoder) {
        Objects.requireNonNull(type, "type");
        if (type.isEmpty()) {
            throw new IllegalArgumentException("constant type must not be empty");
        }
        Objects.requireNonNull(decoder, "decoder");
        put(constantTypes, type, decoder);
        return this;
    }

    private static <K, V> void put(Map<K, V> map, K key, V value) {
        if (map.putIfAbsent(key, value) != null) {
            throw new IllegalArgumentException("Registered twice: " + key);
        }
    }

    public List<HostFunction<C>> functions() {
        return List.copyOf(functions.values());
    }

    /**
     * The type of every global, by its name, in name order.
     */
    public Map<String, Type<?>> globalTypes() {
        Map<String, Type<?>> types = new TreeMap<>();
        globals.forEach((name, global) -> types.put(name, global.type()));
        return Collections.unmodifiableMap(types);
    }

    public List<String> constantTypes() {
        return constantTypes.keySet().stream().sorted().toList();
    }

    /**
     * Immutable, typed snapshot of every function, global and constant type registered here.
     */
    public HostDescription describe() {
        List<HostDescription.FunctionSignature> signatures = functions.values().stream()
                .map(HostFunction::signature)
                .sorted(Comparator.comparing(HostDescription.FunctionSignature::name)
                        .thenComparingInt(HostDescription.FunctionSignature::version))
                .toList();
        return new HostDescription(signatures, globalTypes(), constantTypes());
    }

    Optional<HostFunction<C>> function(String name, int version) {
        return Optional.ofNullable(functions.get(new Key(name, version)));
    }

    Optional<LinkedModule.Global<C, ?>> global(String name) {
        return Optional.ofNullable(globals.get(name));
    }

    Optional<Function<String, ? extends HostObject>> constantType(String type) {
        return Optional.ofNullable(constantTypes.get(type));
    }
}
