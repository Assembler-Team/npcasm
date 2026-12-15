package com.macuguita.npcasm;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * The rules of the value types: {@code null} (nil), {@link Boolean}, {@link Long} (int), {@link Double} (num),
 * {@link String}, {@link ValueList} and {@link HostObject}.
 */
public final class Values {
    private Values() {}

    public static String typeName(@Nullable Object value) {
        if (value == null) {
            return "nil";
        }
        if (value instanceof Boolean) {
            return "bool";
        }
        if (value instanceof Long) {
            return "int";
        }
        if (value instanceof Double) {
            return "num";
        }
        if (value instanceof String) {
            return "str";
        }
        if (value instanceof ValueList) {
            return "list";
        }
        if (value instanceof ValueMap) {
            return "map";
        }
        if (value instanceof FunctionRef) {
            return "func";
        }
        if (value instanceof HostObject object) {
            return object.kind();
        }
        return "an unsupported Java object";
    }

    /**
     * Rejects what the host must not hand to a program: other Java types, and too long strings or lists.
     */
    public static @Nullable Object validate(@Nullable Object value, Limits limits) {
        if (value == null || value instanceof Boolean || value instanceof Long || value instanceof Double
                || value instanceof FunctionRef || value instanceof HostObject) {
            return value;
        }
        if (value instanceof String text) {
            checkString(text.length(), limits);
            return value;
        }
        if (value instanceof ValueList list) {
            checkList(list, limits);
            for (int i = 0; i < list.size(); i++) {
                validate(list.get(i), limits);
            }
            return value;
        }
        if (value instanceof ValueMap map) {
            checkMap(map, limits);
            for (Object entryValue : map.entries().values()) {
                validate(entryValue, limits);
            }
            return value;
        }
        throw new VmFault("got " + typeName(value));
    }

    static int nestedWeight(@Nullable Object value) {
        if (value instanceof ValueList list) {
            return list.weight();
        }
        if (value instanceof ValueMap map) {
            return map.weight();
        }
        return 0;
    }

    static void checkString(long length, Limits limits) {
        if (length > limits.maxStringLength()) {
            throw new VmFault("text is longer than " + limits.maxStringLength());
        }
    }

    static void checkList(ValueList list, Limits limits) {
        if (list.weight() > limits.maxListSize()) {
            throw new VmFault("list is bigger than " + limits.maxListSize());
        }
    }

    static void checkMap(ValueMap map, Limits limits) {
        if (map.weight() > limits.maxListSize()) {
            throw new VmFault("map is bigger than " + limits.maxListSize());
        }
    }

    /**
     * Only nil and false are falsy.
     */
    public static boolean truthy(@Nullable Object value) {
        return value != null && !Boolean.FALSE.equals(value);
    }

    public static boolean equal(@Nullable Object left, @Nullable Object right) {
        if (left instanceof Long first && right instanceof Long second) {
            return first.longValue() == second.longValue();
        }
        if (left instanceof Number first && right instanceof Number second) {
            return first.doubleValue() == second.doubleValue();
        }
        return Objects.equals(left, right);
    }

    static boolean lessThan(@Nullable Object left, @Nullable Object right) {
        if (left instanceof Long first && right instanceof Long second) {
            return first < second;
        }
        if (left instanceof Number first && right instanceof Number second) {
            return first.doubleValue() < second.doubleValue();
        }
        if (left instanceof String first && right instanceof String second) {
            return first.compareTo(second) < 0;
        }
        throw new VmFault("cannot order " + typeName(left) + " and " + typeName(right));
    }

    static boolean lessOrEqual(@Nullable Object left, @Nullable Object right) {
        if (left instanceof Long first && right instanceof Long second) {
            return first <= second;
        }
        if (left instanceof Number first && right instanceof Number second) {
            return first.doubleValue() <= second.doubleValue();
        }
        if (left instanceof String first && right instanceof String second) {
            return first.compareTo(second) <= 0;
        }
        throw new VmFault("cannot order " + typeName(left) + " and " + typeName(right));
    }

    static Object arithmetic(Op op, @Nullable Object first, @Nullable Object second) {
        if (first instanceof Long left && second instanceof Long right && op != Op.DIV && op != Op.POW) {
            if ((op == Op.IDIV || op == Op.MOD) && right == 0) {
                throw new VmFault("integer division by zero");
            }
            return switch (op) {
                case ADD -> left + right;
                case SUB -> left - right;
                case MUL -> left * right;
                case IDIV -> Math.floorDiv(left, right);
                case MOD -> Math.floorMod(left, right);
                default -> throw new IllegalStateException(op.name());
            };
        }
        if (first instanceof Number leftNumber && second instanceof Number rightNumber) {
            double left = leftNumber.doubleValue();
            double right = rightNumber.doubleValue();
            return switch (op) {
                case ADD -> left + right;
                case SUB -> left - right;
                case MUL -> left * right;
                case DIV -> left / right;
                case IDIV -> Math.floor(left / right);
                case MOD -> floorMod(left, right);
                case POW -> Math.pow(left, right);
                default -> throw new IllegalStateException(op.name());
            };
        }
        throw new VmFault("cannot " + op + " " + typeName(first) + " and " + typeName(second));
    }

    // the sign of the divisor, like the integer version
    private static double floorMod(double left, double right) {
        double rest = left % right;
        return rest != 0 && (rest < 0) != (right < 0) ? rest + right : rest;
    }

    static Object negate(@Nullable Object value) {
        if (value instanceof Long x) {
            return -x;
        }
        if (value instanceof Double x) {
            return -x;
        }
        throw new VmFault("cannot negate " + typeName(value));
    }

    static long bitwise(Op op, @Nullable Object first, @Nullable Object second) {
        long left = integer(first);
        long right = integer(second);
        return switch (op) {
            case BAND -> left & right;
            case BOR -> left | right;
            case BXOR -> left ^ right;
            case SHL -> shiftLeft(left, right);
            case SHR -> shiftRight(left, right);
            case USHR -> unsignedShiftRight(left, right);
            default -> throw new IllegalStateException(op.name());
        };
    }

    static long bitwiseNot(@Nullable Object value) {
        return ~integer(value);
    }

    private static long shiftLeft(long value, long shift) {
        checkShift(shift);
        return shift >= 64 ? 0L : value << shift;
    }

    private static long shiftRight(long value, long shift) {
        checkShift(shift);
        return shift >= 64 ? (value < 0 ? -1L : 0L) : value >> shift;
    }

    private static long unsignedShiftRight(long value, long shift) {
        checkShift(shift);
        return shift >= 64 ? 0L : value >>> shift;
    }

    private static void checkShift(long shift) {
        if (shift < 0) {
            throw new VmFault("negative shift amount: " + shift);
        }
    }

    /**
     * The text {@code CONCAT} makes of a value. A whole num has no {@code .0}.
     */
    public static String text(@Nullable Object value) {
        if (value instanceof String text) {
            return text;
        }
        if (value instanceof Double number) {
            double x = number;
            return x == Math.rint(x) && Math.abs(x) < 1e15 ? Long.toString((long) x) : Double.toString(x);
        }
        if (value instanceof Long || value instanceof Boolean) {
            return value.toString();
        }
        throw new VmFault("cannot turn " + typeName(value) + " into text");
    }

    /**
     * An int, or a num that is whole.
     */
    public static long integer(@Nullable Object value) {
        if (value instanceof Long x) {
            return x;
        }
        if (value instanceof Double x && x == Math.rint(x) && Math.abs(x) < 0x1p63) {
            return x.longValue();
        }
        throw new VmFault("expected a whole number, got " + (value instanceof Double ? value.toString() : typeName(value)));
    }
}
