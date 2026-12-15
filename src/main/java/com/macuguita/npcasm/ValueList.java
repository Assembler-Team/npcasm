package com.macuguita.npcasm;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * The list value: immutable (copy-on-write).
 */
public final class ValueList {
    private final Object[] items;
    private final int weight;

    private ValueList(Object[] items) {
        this.items = items;
        long total = items.length;
        for (Object item : items) {
            total += Values.nestedWeight(item);
        }
        this.weight = (int) Math.min(total, Integer.MAX_VALUE);
    }

    private ValueList(Object[] items, int weight) {
        this.items = items;
        this.weight = weight;
    }

    static ValueList wrap(Object[] items) {
        return new ValueList(items);
    }

    public static ValueList of(Object... items) {
        return new ValueList(items.clone());
    }

    public static ValueList copyOf(List<?> items) {
        return new ValueList(items.toArray());
    }

    public int size() {
        return items.length;
    }

    public @Nullable Object get(int index) {
        return items[index];
    }

    /**
     * Returns a copy with element {@code index} replaced by {@code value}.
     */
    public ValueList with(long index, @Nullable Object value) {
        int slot = checkIndex(index);
        Object[] copy = items.clone();
        Object previous = copy[slot];
        copy[slot] = value;
        long updatedWeight = (long) weight - Values.nestedWeight(previous) + Values.nestedWeight(value);
        return new ValueList(copy, (int) Math.min(updatedWeight, Integer.MAX_VALUE));
    }

    /**
     * Returns a copy with {@code value} appended at the end.
     */
    public ValueList appended(@Nullable Object value) {
        Object[] copy = Arrays.copyOf(items, items.length + 1);
        copy[items.length] = value;
        long updatedWeight = (long) weight + 1 + Values.nestedWeight(value);
        return new ValueList(copy, (int) Math.min(updatedWeight, Integer.MAX_VALUE));
    }

    /**
     * Returns a copy with element {@code index} removed.
     */
    public ValueList removed(long index) {
        int slot = checkIndex(index);
        Object[] copy = new Object[items.length - 1];
        System.arraycopy(items, 0, copy, 0, slot);
        System.arraycopy(items, slot + 1, copy, slot, items.length - slot - 1);
        int updatedWeight = weight - 1 - Values.nestedWeight(items[slot]);
        return new ValueList(copy, updatedWeight);
    }

    /**
     * Returns a copy containing elements in {@code [start, end)} (both already clamped to {@code [0, size()]}).
     */
    public ValueList slice(int start, int end) {
        if (start >= end) {
            return EMPTY;
        }
        if (start == 0 && end == items.length) {
            return this;
        }
        return new ValueList(Arrays.copyOfRange(items, start, end));
    }

    private static final ValueList EMPTY = new ValueList(new Object[0], 0);

    private int checkIndex(long index) {
        if (index < 0 || index >= items.length) {
            throw new VmFault("list index out of range: " + index);
        }
        return (int) index;
    }

    /**
     * The number of elements, counting those of nested lists every time they appear. This is what
     * {@link Limits#maxListSize()} limits, so that walking a list is always cheap.
     */
    public int weight() {
        return weight;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof ValueList list) || list.items.length != items.length || list.weight != weight) {
            return false;
        }
        for (int i = 0; i < items.length; i++) {
            if (!Values.equal(items[i], list.items[i])) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 1;
        for (Object item : items) {
            hash = 31 * hash + (item instanceof Number number ? Double.hashCode(number.doubleValue() + 0.0) : item == null ? 0 : item.hashCode());
        }
        return hash;
    }

    @Override
    public String toString() {
        return Arrays.toString(items);
    }
}
