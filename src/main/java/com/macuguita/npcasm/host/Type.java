package com.macuguita.npcasm.host;

import com.macuguita.npcasm.FunctionRef;
import com.macuguita.npcasm.HostObject;
import com.macuguita.npcasm.ValueList;
import com.macuguita.npcasm.ValueMap;
import com.macuguita.npcasm.Values;
import com.macuguita.npcasm.VmFault;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The structural type of a host function parameter, result, or global.
 *
 * @param <T> the Java representation a coerced value has
 */
public sealed interface Type<T> permits Type.Primitive, Type.HostObj, Type.ListOf, Type.MapOf, Type.OrNil {
    enum Kind {
        ANY("any"),
        NIL("nil"),
        BOOL("bool"),
        INT("int"),
        NUM("num"),
        STR("str"),
        FUNC("func");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }
    }

    Type<@Nullable Object> ANY = new Primitive<>(Kind.ANY);
    Type<@Nullable Void> NIL = new Primitive<>(Kind.NIL);
    Type<Boolean> BOOL = new Primitive<>(Kind.BOOL);
    Type<Long> INT = new Primitive<>(Kind.INT);
    Type<Double> NUM = new Primitive<>(Kind.NUM);
    Type<String> STR = new Primitive<>(Kind.STR);
    Type<FunctionRef> FUNC = new Primitive<>(Kind.FUNC);

    static Type<HostObject> obj(String kind) {
        return new HostObj(kind);
    }

    static Type<ValueList> listOf(Type<?> element) {
        return new ListOf(element);
    }

    static Type<ValueMap> mapOf(Type<?> value) {
        return new MapOf(value);
    }

    /**
     * This type, or nil. Already-nullable types, {@link #NIL} and {@link #ANY} are returned unchanged.
     */
    default Type<@Nullable T> orNil() {
        if (this instanceof OrNil<?> || this == NIL || this == ANY) {
            return this;
        }
        return new OrNil<>(this);
    }

    /**
     * Canonical name of this type (e.g. {@code int}, {@code list<str>}, {@code mc:entity?}).
     */
    String name();

    /**
     * Coerces a VM value to this type (an int widens to num, a whole num narrows to int).
     *
     * @throws VmFault when the value does not fit
     */
    @Nullable T coerce(@Nullable Object value);

    record Primitive<T>(Kind kind) implements Type<T> {
        public Primitive {
            Objects.requireNonNull(kind, "kind");
        }

        @Override
        public String name() {
            return kind.wireName();
        }

        @Override
        @SuppressWarnings("unchecked")
        public @Nullable T coerce(@Nullable Object value) {
            return (T) switch (kind) {
                case ANY -> value;
                case NIL -> {
                    if (value != null) {
                        throw mismatch("nil", value);
                    }
                    yield null;
                }
                case BOOL -> {
                    if (value instanceof Boolean flag) {
                        yield flag;
                    }
                    throw mismatch("bool", value);
                }
                case INT -> {
                    if (value instanceof Number) {
                        yield Values.integer(value);
                    }
                    throw mismatch("int", value);
                }
                case NUM -> {
                    if (value instanceof Number number) {
                        yield number.doubleValue();
                    }
                    throw mismatch("num", value);
                }
                case STR -> {
                    if (value instanceof String text) {
                        yield text;
                    }
                    throw mismatch("str", value);
                }
                case FUNC -> {
                    if (value instanceof FunctionRef ref) {
                        yield ref;
                    }
                    throw mismatch("func", value);
                }
            };
        }

        @Override
        public String toString() {
            return name();
        }
    }

    record HostObj(String kind) implements Type<HostObject> {
        public HostObj {
            Objects.requireNonNull(kind, "kind");
            if (kind.isEmpty()) {
                throw new IllegalArgumentException("host object kind must not be empty");
            }
        }

        @Override
        public String name() {
            return kind;
        }

        @Override
        public HostObject coerce(@Nullable Object value) {
            if (value instanceof HostObject object && object.kind().equals(kind)) {
                return object;
            }
            throw mismatch(kind, value);
        }

        @Override
        public String toString() {
            return name();
        }
    }

    record ListOf(Type<?> element) implements Type<ValueList> {
        public ListOf {
            Objects.requireNonNull(element, "element");
        }

        @Override
        public String name() {
            return "list<" + element.name() + ">";
        }

        @Override
        public ValueList coerce(@Nullable Object value) {
            if (!(value instanceof ValueList list)) {
                throw mismatch(name(), value);
            }
            List<Object> items = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                items.add(element.coerce(list.get(i)));
            }
            return ValueList.copyOf(items);
        }

        @Override
        public String toString() {
            return name();
        }
    }

    record MapOf(Type<?> value) implements Type<ValueMap> {
        public MapOf {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public String name() {
            return "map<" + value.name() + ">";
        }

        @Override
        public ValueMap coerce(@Nullable Object candidate) {
            if (!(candidate instanceof ValueMap map)) {
                throw mismatch(name(), candidate);
            }
            Map<Object, Object> entries = new LinkedHashMap<>(map.size() * 2);
            for (Map.Entry<Object, Object> entry : map.entries().entrySet()) {
                entries.put(entry.getKey(), value.coerce(entry.getValue()));
            }
            return ValueMap.copyOf(entries);
        }

        @Override
        public String toString() {
            return name();
        }
    }

    record OrNil<T>(Type<T> inner) implements Type<@Nullable T> {
        public OrNil {
            Objects.requireNonNull(inner, "inner");
            if (inner instanceof OrNil<?>) {
                throw new IllegalArgumentException("type is already nullable: " + inner.name());
            }
        }

        @Override
        public String name() {
            return inner.name() + "?";
        }

        @Override
        public @Nullable T coerce(@Nullable Object value) {
            return value == null ? null : inner.coerce(value);
        }

        @Override
        public String toString() {
            return name();
        }
    }

    private static VmFault mismatch(String expected, @Nullable Object value) {
        return new VmFault("expected " + expected + ", got " + Values.typeName(value));
    }
}
