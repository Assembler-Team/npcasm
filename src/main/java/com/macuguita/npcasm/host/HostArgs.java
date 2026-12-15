package com.macuguita.npcasm.host;

import com.macuguita.npcasm.FunctionRef;
import com.macuguita.npcasm.HostObject;
import com.macuguita.npcasm.ValueList;
import com.macuguita.npcasm.ValueMap;
import com.macuguita.npcasm.Values;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;

/**
 * Typed read-only view of the arguments passed to a {@link HostFunction.Body}, already coerced to each
 * parameter's declared {@link Type} with optional defaults filled in.
 */
public final class HostArgs {
    static final HostArgs EMPTY = new HostArgs(new Object[0]);

    private final @Nullable Object[] values;

    HostArgs(@Nullable Object[] values) {
        this.values = values;
    }

    public int size() {
        return values.length;
    }

    public @Nullable Object raw(int index) {
        checkIndex(index);
        return values[index];
    }

    public String string(int index) {
        Object value = required(index, "str");
        if (value instanceof String text) {
            return text;
        }
        throw wrongType(index, "str", value);
    }

    public Optional<String> optionalString(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof String text) {
            return Optional.of(text);
        }
        throw wrongType(index, "str?", value);
    }

    public long integer(int index) {
        Object value = required(index, "int");
        if (value instanceof Long number) {
            return number;
        }
        throw wrongType(index, "int", value);
    }

    public OptionalLong optionalInteger(int index) {
        Object value = raw(index);
        if (value == null) {
            return OptionalLong.empty();
        }
        if (value instanceof Long number) {
            return OptionalLong.of(number);
        }
        throw wrongType(index, "int?", value);
    }

    public double number(int index) {
        Object value = required(index, "num");
        if (value instanceof Double number) {
            return number;
        }
        throw wrongType(index, "num", value);
    }

    public OptionalDouble optionalNumber(int index) {
        Object value = raw(index);
        if (value == null) {
            return OptionalDouble.empty();
        }
        if (value instanceof Double number) {
            return OptionalDouble.of(number);
        }
        throw wrongType(index, "num?", value);
    }

    public boolean bool(int index) {
        Object value = required(index, "bool");
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw wrongType(index, "bool", value);
    }

    public Optional<Boolean> optionalBool(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof Boolean flag) {
            return Optional.of(flag);
        }
        throw wrongType(index, "bool?", value);
    }

    public ValueList list(int index) {
        Object value = required(index, "list");
        if (value instanceof ValueList list) {
            return list;
        }
        throw wrongType(index, "list", value);
    }

    public Optional<ValueList> optionalList(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof ValueList list) {
            return Optional.of(list);
        }
        throw wrongType(index, "list?", value);
    }

    public ValueMap map(int index) {
        Object value = required(index, "map");
        if (value instanceof ValueMap map) {
            return map;
        }
        throw wrongType(index, "map", value);
    }

    public Optional<ValueMap> optionalMap(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof ValueMap map) {
            return Optional.of(map);
        }
        throw wrongType(index, "map?", value);
    }

    public HostObject hostObject(int index) {
        Object value = required(index, "host object");
        if (value instanceof HostObject object) {
            return object;
        }
        throw wrongType(index, "host object", value);
    }

    public Optional<HostObject> optionalHostObject(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof HostObject object) {
            return Optional.of(object);
        }
        throw wrongType(index, "host object?", value);
    }

    public FunctionRef function(int index) {
        Object value = required(index, "func");
        if (value instanceof FunctionRef ref) {
            return ref;
        }
        throw wrongType(index, "func", value);
    }

    public Optional<FunctionRef> optionalFunction(int index) {
        Object value = raw(index);
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof FunctionRef ref) {
            return Optional.of(ref);
        }
        throw wrongType(index, "func?", value);
    }

    private Object required(int index, String expected) {
        Object value = raw(index);
        if (value == null) {
            throw new IllegalStateException("argument " + index + " is nil, expected " + expected);
        }
        return value;
    }

    private void checkIndex(int index) {
        Objects.checkIndex(index, values.length);
    }

    private static IllegalStateException wrongType(int index, String expected, Object value) {
        return new IllegalStateException("argument " + index + " is " + Values.typeName(value) + ", expected " + expected);
    }
}
