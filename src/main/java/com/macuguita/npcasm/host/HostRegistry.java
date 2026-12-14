package com.macuguita.npcasm.host;

import com.macuguita.npcasm.HostObject;

import java.util.List;
import java.util.Map;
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
    private final Map<String, LinkedModule.Global<C>> globals = new ConcurrentHashMap<>();
    private final Map<String, Function<String, HostObject>> constantTypes = new ConcurrentHashMap<>();

    public HostRegistry<C> register(HostFunction<C> function) {
        put(functions, new Key(function.name(), function.version()), function);
        return this;
    }

    /**
     * A read-only value of the session, such as the player.
     */
    public HostRegistry<C> global(String name, Type type, Function<C, Object> value) {
        put(globals, name, new LinkedModule.Global<>(type, value));
        return this;
    }

    /**
     * @param decoder turns a payload into the object; it may throw a {@link RuntimeException} for a bad one
     */
    public HostRegistry<C> constantType(String type, Function<String, HostObject> decoder) {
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
     * The type of every global, by its name, in the order of the names.
     */
    public Map<String, String> globalTypes() {
        Map<String, String> types = new TreeMap<>();
        globals.forEach((name, global) -> types.put(name, global.type().name()));
        return types;
    }

    public List<String> constantTypes() {
        return constantTypes.keySet().stream().sorted().toList();
    }

    Optional<HostFunction<C>> function(String name, int version) {
        return Optional.ofNullable(functions.get(new Key(name, version)));
    }

    Optional<LinkedModule.Global<C>> global(String name) {
        return Optional.ofNullable(globals.get(name));
    }

    Optional<Function<String, HostObject>> constantType(String type) {
        return Optional.ofNullable(constantTypes.get(type));
    }
}
