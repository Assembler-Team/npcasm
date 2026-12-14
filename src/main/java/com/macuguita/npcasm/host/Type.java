package com.macuguita.npcasm.host;

import com.macuguita.npcasm.HostObject;
import com.macuguita.npcasm.ValueList;
import com.macuguita.npcasm.ValueMap;
import com.macuguita.npcasm.Values;
import com.macuguita.npcasm.VmFault;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * The type of a host function's parameter or result.
 */
public final class Type {
    public static final Type ANY = new Type("any", value -> value);
    public static final Type NIL = new Type("nil", value -> value == null ? null : mismatch("nil", value));
    public static final Type BOOL = new Type("bool", value -> value instanceof Boolean ? value : mismatch("bool", value));
    public static final Type INT = new Type("int", value -> value instanceof Number ? Values.integer(value) : mismatch("int", value));
    public static final Type NUM = new Type("num", value -> value instanceof Number number
            ? (Object) number.doubleValue() : mismatch("num", value));
    public static final Type STR = new Type("str", value -> value instanceof String ? value : mismatch("str", value));

    private final String name;
    private final UnaryOperator<Object> coercion;

    private Type(String name, UnaryOperator<Object> coercion) {
        this.name = name;
        this.coercion = coercion;
    }

    public static Type obj(String kind) {
        return new Type(kind, value -> value instanceof HostObject object && object.kind().equals(kind)
                ? value : mismatch(kind, value));
    }

    public static Type listOf(Type element) {
        String name = "list<" + element.name + ">";
        return new Type(name, value -> {
            if (!(value instanceof ValueList list)) {
                return mismatch(name, value);
            }
            List<Object> items = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                items.add(element.coerce(list.get(i)));
            }
            return ValueList.copyOf(items);
        });
    }

    public static Type mapOf(Type valueType) {
        String name = "map<" + valueType.name + ">";
        return new Type(name, value -> {
            if (!(value instanceof ValueMap map)) {
                return mismatch(name, value);
            }
            Map<Object, Object> entries = new LinkedHashMap<>(map.size() * 2);
            for (Map.Entry<Object, Object> entry : map.entries().entrySet()) {
                entries.put(entry.getKey(), valueType.coerce(entry.getValue()));
            }
            return ValueMap.copyOf(entries);
        });
    }

    /**
     * This type, or nil.
     */
    public Type orNil() {
        return new Type(name + "?", value -> value == null ? null : coercion.apply(value));
    }

    /**
     * The value as this type (an int widens to num, a whole num narrows to int).
     *
     * @throws VmFault when it does not fit
     */
    public @Nullable Object coerce(Object value) {
        return coercion.apply(value);
    }

    private static Object mismatch(String expected, Object value) {
        throw new VmFault("expected " + expected + ", got " + Values.typeName(value));
    }

    public String name() {
        return name;
    }

    @Override
    public String toString() {
        return name;
    }
}
