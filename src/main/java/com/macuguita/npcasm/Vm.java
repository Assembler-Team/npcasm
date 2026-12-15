package com.macuguita.npcasm;

import com.macuguita.npcasm.host.HostFunction;
import com.macuguita.npcasm.host.HostResult;
import com.macuguita.npcasm.host.LinkedModule;
import com.macuguita.npcasm.host.Type;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * One running program. It is a coroutine: {@link #start} runs it until it ends or a host function suspends it,
 * {@link #resume} continues it. It pauses when its {@link TickBudget} is used up, and {@link #proceed} goes on.
 * Not thread safe.
 *
 * @param <C> what host functions get about this session
 */
public final class Vm<C> {
    public enum Status {
        READY, RUNNING, SUSPENDED, PAUSED, DONE, FAILED
    }

    private static final class Frame {
        final BytecodeModule.Function function;
        final Object[] registers;
        int pc;
        // where the pending CALL or HOST puts its result
        int result;

        Frame(BytecodeModule.Function function) {
            this.function = function;
            this.registers = new Object[function.registers()];
        }
    }

    private final LinkedModule<C> module;
    private final C context;
    private final TickBudget budget;
    private final Object[] variables;
    private final List<Frame> frames = new ArrayList<>();
    private @Nullable FunctionRef @Nullable [] functionRefs;

    private Status status = Status.READY;
    private @Nullable Object suspension;
    private @Nullable Type<?> resumeType;
    private @Nullable VmError error;
    // what is left of this run; pausing does not give it back
    private int fuel;

    public Vm(LinkedModule<C> module, C context) {
        this(module, context, new TickBudget(Integer.MAX_VALUE));
    }

    public Vm(LinkedModule<C> module, C context, TickBudget budget) {
        this.module = module;
        this.context = context;
        this.budget = budget;
        this.variables = new Object[module.variables()];
    }

    public Status status() {
        return status;
    }

    /**
     * What the suspending host function handed out, while {@link Status#SUSPENDED}. The VM does not look into it.
     */
    public Optional<Object> suspension() {
        return Optional.ofNullable(suspension);
    }

    /**
     * Why the program {@link Status#FAILED}.
     */
    public Optional<VmError> error() {
        return Optional.ofNullable(error);
    }

    public Status start(String entry) {
        expect(Status.READY);
        BytecodeModule.Function function = module.entry(entry)
                .orElseThrow(() -> new IllegalArgumentException("No entry point " + entry));
        frames.add(new Frame(function));
        fuel = module.limits().fuel();
        return run();
    }

    /**
     * Continues after a suspension: {@code value} is the result of the host call. A value of the wrong type fails
     * the program.
     */
    public Status resume(@Nullable Object value) {
        expect(Status.SUSPENDED);
        suspension = null;
        Frame frame = frames.get(frames.size() - 1);
        Type<?> expected = resumeType;
        resumeType = null;
        try {
            frame.registers[frame.result] = expected == null ? null : expected.coerce(Values.validate(value, module.limits()));
        } catch (VmFault fault) {
            return fail("resume value: " + fault.getMessage(), frame, frame.pc - 1);
        }
        fuel = module.limits().fuel();
        return run();
    }

    /**
     * Goes on after a {@link Status#PAUSED pause}. It pauses again while the budget is still used up.
     */
    public Status proceed() {
        expect(Status.PAUSED);
        return run();
    }

    /**
     * Ends the program, for example when the player leaves. Also safe from inside a host function.
     */
    public void kill() {
        if (status != Status.FAILED) {
            status = Status.DONE;
            suspension = null;
        }
    }

    private void expect(Status expected) {
        if (status != expected) {
            throw new IllegalStateException("The program is " + status + ", not " + expected);
        }
    }

    private Status fail(String message, Frame frame, int pc) {
        status = Status.FAILED;
        suspension = null;
        error = new VmError(message, frame.function.name(), pc);
        return status;
    }

    private Status run() {
        status = Status.RUNNING;
        while (status == Status.RUNNING) {
            if (!budget.take()) {
                status = Status.PAUSED;
                break;
            }
            Frame frame = frames.get(frames.size() - 1);
            int pc = frame.pc++;
            try {
                if (fuel-- <= 0) {
                    throw new VmFault("ran too long without waiting");
                }
                step(frame, frame.function.code()[pc]);
            } catch (VmFault fault) {
                return fail(fault.getMessage(), frame, pc);
            } catch (RuntimeException e) {
                return fail("host function crashed: " + e, frame, pc);
            }
        }
        return status;
    }

    // the module is verified: every index and jump is in range
    private void step(Frame frame, int word) {
        Object[] registers = frame.registers;
        int a = Insn.a(word);
        int b = Insn.b(word);
        int c = Insn.c(word);
        int bx = Insn.bx(word);
        Op op = Op.require(word);
        switch (op) {
            case NOP -> {
            }
            case MOVE -> registers[a] = registers[b];
            case LOADK -> registers[a] = module.constant(bx);
            case LOADI -> registers[a] = (long) Insn.sbx(word);
            case LOADB -> registers[a] = b != 0;
            case LOADNIL -> Arrays.fill(registers, a, a + b + 1, null);
            case ADD, SUB, MUL, DIV, IDIV, MOD, POW -> registers[a] = Values.arithmetic(op, registers[b], registers[c]);
            case NEG -> registers[a] = Values.negate(registers[b]);
            case NOT -> registers[a] = !Values.truthy(registers[b]);
            case EQ -> registers[a] = Values.equal(registers[b], registers[c]);
            case LT -> registers[a] = Values.lessThan(registers[b], registers[c]);
            case LE -> registers[a] = Values.lessOrEqual(registers[b], registers[c]);
            case CONCAT -> registers[a] = concat(registers, b, c);
            case PACK -> {
                Object[] items = new Object[c];
                System.arraycopy(registers, b, items, 0, c);
                ValueList list = ValueList.wrap(items);
                Values.checkList(list, module.limits());
                registers[a] = list;
            }
            case INDEX -> registers[a] = index(registers[b], registers[c]);
            case LEN -> registers[a] = length(registers[b]);
            case JMP -> frame.pc += Insn.sj(word);
            case JMPIF -> {
                if (Values.truthy(registers[a])) {
                    frame.pc += Insn.sbx(word);
                }
            }
            case JMPNIF -> {
                if (!Values.truthy(registers[a])) {
                    frame.pc += Insn.sbx(word);
                }
            }
            case SWITCH -> {
                int[] table = frame.function.jumpTables()[bx];
                long index = Values.integer(registers[a]);
                if (index >= 0 && index < table.length) {
                    frame.pc += table[(int) index];
                }
            }
            case CALL -> call(frame, a, module.function(bx));
            case RET -> ret(b == 1 ? registers[a] : null);
            case HALT -> status = Status.DONE;
            case HOST -> host(frame, a, bx);
            case GETG -> registers[a] = global(bx);
            case GETV -> registers[a] = variables[bx];
            case SETV -> variables[bx] = registers[a];
            case TYPEOF -> registers[a] = Values.typeName(registers[b]);
            case MAP -> {
                ValueMap map = ValueMap.ofPairs(registers, b, c);
                Values.checkMap(map, module.limits());
                registers[a] = map;
            }
            case SETIDX -> registers[a] = setIndex(registers[a], registers[b], registers[c]);
            case APPEND -> {
                ValueList updated = list(registers[a]).appended(registers[b]);
                Values.checkList(updated, module.limits());
                registers[a] = updated;
            }
            case REMOVE -> registers[a] = remove(registers[a], registers[b]);
            case KEYS -> {
                ValueList keys = map(registers[b]).keys();
                Values.checkList(keys, module.limits());
                registers[a] = keys;
            }
            case SLICE -> registers[a] = slice(registers[a], registers[b], registers[c]);
            case LOADF -> registers[a] = functionRef(bx);
            case CALLR -> callIndirect(frame, a, registers[b], c);
            case BAND, BOR, BXOR, SHL, SHR, USHR -> registers[a] = Values.bitwise(op, registers[b], registers[c]);
            case BNOT -> registers[a] = Values.bitwiseNot(registers[b]);
        }
    }

    private static ValueList list(@Nullable Object value) {
        if (value instanceof ValueList list) {
            return list;
        }
        throw new VmFault("expected a list, got " + Values.typeName(value));
    }

    private static ValueMap map(@Nullable Object value) {
        if (value instanceof ValueMap map) {
            return map;
        }
        throw new VmFault("expected a map, got " + Values.typeName(value));
    }

    private static @Nullable Object index(@Nullable Object container, @Nullable Object key) {
        if (container instanceof String text) {
            return codePointAt(text, Values.integer(key));
        }
        if (container instanceof ValueList list) {
            long slot = Values.integer(key);
            return slot >= 0 && slot < list.size() ? list.get((int) slot) : null;
        }
        if (container instanceof ValueMap map) {
            return map.get(key);
        }
        throw new VmFault("expected a text, list or map, got " + Values.typeName(container));
    }

    private static @Nullable String codePointAt(String text, long slot) {
        if (slot < 0 || slot >= text.length()) {
            return null;
        }
        int codePoints = text.codePointCount(0, text.length());
        if (slot >= codePoints) {
            return null;
        }
        if (codePoints == text.length()) {
            return String.valueOf(text.charAt((int) slot));
        }
        int charIndex = text.offsetByCodePoints(0, (int) slot);
        return Character.toString(text.codePointAt(charIndex));
    }

    private static Object slice(@Nullable Object container, @Nullable Object startVal, @Nullable Object endVal) {
        if (container instanceof String text) {
            int length = text.codePointCount(0, text.length());
            int start = sliceBound(startVal, 0, length);
            int end = sliceBound(endVal, length, length);
            if (start >= end) {
                return "";
            }
            if (start == 0 && end == length) {
                return text;
            }
            if (length == text.length()) {
                return text.substring(start, end);
            }
            int from = text.offsetByCodePoints(0, start);
            int to = text.offsetByCodePoints(from, end - start);
            return text.substring(from, to);
        }
        if (container instanceof ValueList list) {
            int length = list.size();
            int start = sliceBound(startVal, 0, length);
            int end = sliceBound(endVal, length, length);
            return list.slice(start, end);
        }
        throw new VmFault("expected a text or list, got " + Values.typeName(container));
    }

    private static int sliceBound(@Nullable Object raw, int defaultValue, int length) {
        if (raw == null) {
            return defaultValue;
        }
        long bound = Values.integer(raw);
        if (bound < 0) {
            bound += length;
        }
        if (bound <= 0) {
            return 0;
        }
        return bound >= length ? length : (int) bound;
    }

    private FunctionRef functionRef(int index) {
        if (functionRefs == null) {
            functionRefs = new FunctionRef[module.functionCount()];
        }
        FunctionRef ref = functionRefs[index];
        if (ref == null) {
            ref = new FunctionRef(module, index, module.function(index).name());
            functionRefs[index] = ref;
        }
        return ref;
    }

    private void callIndirect(Frame caller, int a, @Nullable Object callee, int argc) {
        if (!(callee instanceof FunctionRef ref)) {
            throw new VmFault("expected a function, got " + Values.typeName(callee));
        }
        if (!ref.belongsTo(module)) {
            throw new VmFault("function " + ref.name() + " does not belong to this module");
        }
        BytecodeModule.Function target = module.function(ref.index());
        if (argc != target.params()) {
            throw new VmFault(target.name() + " expects " + target.params() + " arguments, got " + argc);
        }
        call(caller, a, target);
    }

    private static long length(@Nullable Object value) {
        if (value instanceof String text) {
            return text.codePointCount(0, text.length());
        }
        if (value instanceof ValueList list) {
            return list.size();
        }
        if (value instanceof ValueMap map) {
            return map.size();
        }
        throw new VmFault("expected a text, list or map, got " + Values.typeName(value));
    }

    private Object setIndex(@Nullable Object container, @Nullable Object key, @Nullable Object value) {
        if (container instanceof ValueList list) {
            ValueList updated = list.with(Values.integer(key), value);
            Values.checkList(updated, module.limits());
            return updated;
        }
        if (container instanceof ValueMap map) {
            ValueMap updated = map.with(key, value);
            Values.checkMap(updated, module.limits());
            return updated;
        }
        throw new VmFault("expected a list or map, got " + Values.typeName(container));
    }

    private static Object remove(@Nullable Object container, @Nullable Object key) {
        if (container instanceof ValueList list) {
            return list.removed(Values.integer(key));
        }
        if (container instanceof ValueMap map) {
            return map.without(key);
        }
        throw new VmFault("expected a list or map, got " + Values.typeName(container));
    }

    private String concat(Object[] registers, int from, int count) {
        StringBuilder text = new StringBuilder();
        for (int i = from; i < from + count; i++) {
            text.append(Values.text(registers[i]));
            Values.checkString(text.length(), module.limits());
        }
        return text.toString();
    }

    private void call(Frame caller, int a, BytecodeModule.Function function) {
        if (frames.size() >= module.limits().maxDepth()) {
            throw new VmFault("too many nested calls");
        }
        Frame frame = new Frame(function);
        System.arraycopy(caller.registers, a + 1, frame.registers, 0, function.params());
        caller.result = a;
        frames.add(frame);
    }

    private void ret(Object value) {
        frames.remove(frames.size() - 1);
        if (frames.isEmpty()) {
            status = Status.DONE;
            return;
        }
        Frame caller = frames.get(frames.size() - 1);
        caller.registers[caller.result] = value;
    }

    private @Nullable Object global(int index) {
        LinkedModule.Global<C, ?> global = module.global(index);
        if (global == null) {
            return null;
        }
        return global.type().coerce(Values.validate(global.value().apply(context), module.limits()));
    }

    private void host(Frame frame, int a, int index) {
        HostFunction<C> function = module.hostFunction(index);
        if (function == null) { // optional and missing
            frame.registers[a] = null;
            return;
        }
        HostResult result = function.call(context, frame.registers, a + 1, module.argc(index));
        if (status != Status.RUNNING) {
            return; // the call ended the program
        }
        if (result instanceof HostResult.Suspend suspended) {
            status = Status.SUSPENDED;
            suspension = suspended.token();
            resumeType = function.returns();
            frame.result = a;
            return;
        }
        HostResult.Value returned = (HostResult.Value) result;
        try {
            frame.registers[a] = function.returns().coerce(Values.validate(returned.value(), module.limits()));
        } catch (VmFault fault) {
            throw new VmFault(function.name() + " returned a bad value: " + fault.getMessage());
        }
    }
}
