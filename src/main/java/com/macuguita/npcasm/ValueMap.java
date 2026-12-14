package com.macuguita.npcasm;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The map value: immutable (copy-on-write) and insertion-ordered. Keys are strings, booleans, ints or finite nums
 * (whole nums normalize to ints so {@code 1} and {@code 1.0} refer to the same entry).
 */
public final class ValueMap {
    public static final ValueMap EMPTY = new ValueMap(Map.of(), 0);

    private final Map<Object, Object> entries;
    private final int weight;

    private ValueMap(Map<Object, Object> entries, int weight) {
        this.entries = entries;
        this.weight = weight;
    }

    public static ValueMap empty() {
        return EMPTY;
    }

    /**
     * Builds a map from {@code pairCount} consecutive key/value pairs starting at {@code from} in {@code source}.
     * Pairs whose value is {@code nil} remove any earlier entry for that key.
     */
    static ValueMap ofPairs(Object[] source, int from, int pairCount) {
        if (pairCount == 0) {
            return EMPTY;
        }
        Map<Object, Object> entries = new LinkedHashMap<>(pairCount * 2);
        for (int i = 0; i < pairCount; i++) {
            Object key = canonicalKey(source[from + i * 2]);
            Object value = source[from + i * 2 + 1];
            if (value == null) {
                entries.remove(key);
            } else {
                entries.put(key, value);
            }
        }
        return entries.isEmpty() ? EMPTY : new ValueMap(entries, computeWeight(entries));
    }

    public static ValueMap copyOf(Map<?, ?> source) {
        if (source.isEmpty()) {
            return EMPTY;
        }
        Map<Object, Object> entries = new LinkedHashMap<>(source.size() * 2);
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            Object key = canonicalKey(entry.getKey());
            Object value = entry.getValue();
            if (value != null) {
                entries.put(key, value);
            }
        }
        return entries.isEmpty() ? EMPTY : new ValueMap(entries, computeWeight(entries));
    }

    /**
     * Normalizes a key so map lookup agrees with {@link Values#equal}: {@code 1} and {@code 1.0} share one key,
     * {@code -0.0} becomes {@code 0}, and {@code nil}, {@code NaN}, collections and host objects are rejected.
     */
    public static Object canonicalKey(@Nullable Object key) {
        if (key instanceof String || key instanceof Boolean || key instanceof Long) {
            return key;
        }
        if (key instanceof Double number) {
            if (Double.isNaN(number)) {
                throw new VmFault("map key cannot be NaN");
            }
            double clean = number + 0.0;
            if (clean == Math.rint(clean) && Math.abs(clean) < 0x1p63) {
                return (long) clean;
            }
            return clean;
        }
        throw new VmFault("cannot use " + Values.typeName(key) + " as a map key");
    }

    private static int computeWeight(Map<Object, Object> entries) {
        long total = entries.size();
        for (Object value : entries.values()) {
            total += Values.nestedWeight(value);
        }
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    public int size() {
        return entries.size();
    }

    /**
     * Number of entries plus nested collection weights, bounded by {@link Limits#maxListSize()}.
     */
    public int weight() {
        return weight;
    }

    public @Nullable Object get(@Nullable Object key) {
        if (key == null) {
            return null;
        }
        return entries.get(canonicalKey(key));
    }

    /**
     * Returns a copy with {@code key} mapped to {@code value}, or without {@code key} when {@code value} is nil.
     */
    public ValueMap with(@Nullable Object key, @Nullable Object value) {
        Object normalized = canonicalKey(key);
        if (value == null) {
            return withoutCanonical(normalized);
        }
        Map<Object, Object> copy = new LinkedHashMap<>(entries);
        Object previous = copy.put(normalized, value);
        long updatedWeight = previous == null
                ? (long) weight + 1 + Values.nestedWeight(value)
                : (long) weight - Values.nestedWeight(previous) + Values.nestedWeight(value);
        return new ValueMap(copy, (int) Math.min(updatedWeight, Integer.MAX_VALUE));
    }

    /**
     * Returns a copy without {@code key}, or this map unchanged when {@code key} is nil or absent.
     */
    public ValueMap without(@Nullable Object key) {
        if (key == null) {
            return this;
        }
        return withoutCanonical(canonicalKey(key));
    }

    private ValueMap withoutCanonical(Object normalized) {
        if (!entries.containsKey(normalized)) {
            return this;
        }
        if (entries.size() == 1) {
            return EMPTY;
        }
        Map<Object, Object> copy = new LinkedHashMap<>(entries);
        Object removed = copy.remove(normalized);
        int updatedWeight = weight - 1 - Values.nestedWeight(removed);
        return new ValueMap(copy, updatedWeight);
    }

    /**
     * The keys of this map in insertion order.
     */
    public ValueList keys() {
        return ValueList.wrap(entries.keySet().toArray());
    }

    public Map<Object, Object> entries() {
        return Collections.unmodifiableMap(entries);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ValueMap map) || map.entries.size() != entries.size() || map.weight != weight) {
            return false;
        }
        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            if (!map.entries.containsKey(entry.getKey())
                    || !Values.equal(entry.getValue(), map.entries.get(entry.getKey()))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 0;
        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            Object value = entry.getValue();
            int valueHash = value instanceof Number number
                    ? Double.hashCode(number.doubleValue() + 0.0)
                    : value == null ? 0 : value.hashCode();
            hash += entry.getKey().hashCode() ^ valueHash;
        }
        return hash;
    }

    @Override
    public String toString() {
        return entries.toString();
    }
}
