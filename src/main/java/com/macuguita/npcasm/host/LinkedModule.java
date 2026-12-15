package com.macuguita.npcasm.host;

import com.macuguita.npcasm.BytecodeModule;
import com.macuguita.npcasm.HostConstant;
import com.macuguita.npcasm.HostObject;
import com.macuguita.npcasm.Limits;
import com.macuguita.npcasm.ModuleException;
import com.macuguita.npcasm.Verifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * A verified module with its imports resolved against a host: the only thing a
 * {@link com.macuguita.npcasm.Vm} runs. Immutable, and shared by all sessions of a program.
 */
public final class LinkedModule<C> {
    public record Global<C, T>(Type<T> type, Function<C, ? extends @Nullable T> value) {
    }

    private final Limits limits;
    private final Object[] constants;
    private final List<BytecodeModule.Function> functions;
    private final Map<String, Integer> entries;
    private final List<HostFunction<C>> hostFunctions;
    private final int[] argc;
    private final List<Global<C, ?>> globals;
    private final int variables;
    private final Effect effect;

    private LinkedModule(BytecodeModule module, HostRegistry<C> host, Effect allowed, Limits limits) {
        this.limits = limits;
        this.functions = module.functions();
        this.entries = module.entries();
        this.variables = module.variables();

        Effect highest = Effect.PURE;
        hostFunctions = new ArrayList<>();
        argc = new int[module.imports().size()];
        for (int i = 0; i < argc.length; i++) {
            BytecodeModule.Import wanted = module.imports().get(i);
            argc[i] = wanted.argc();
            Optional<HostFunction<C>> resolved = host.function(wanted.name(), wanted.version());
            if (resolved.isEmpty()) {
                if (!wanted.optional()) {
                    throw new ModuleException("missing host function " + wanted.name() + " version " + wanted.version());
                }
                hostFunctions.add(null);
            } else {
                HostFunction<C> function = resolved.get();
                if (wanted.argc() < function.required() || wanted.argc() > function.params().size()) {
                    throw new ModuleException(wanted.name() + " does not take " + wanted.argc() + " arguments");
                }
                if (function.effect().compareTo(allowed) > 0) {
                    throw new ModuleException("not allowed to use " + wanted.name());
                }
                if (function.effect().compareTo(highest) > 0) {
                    highest = function.effect();
                }
                hostFunctions.add(function);
            }
        }
        this.effect = highest;

        globals = new ArrayList<>();
        for (BytecodeModule.Global wanted : module.globals()) {
            Optional<Global<C, ?>> global = host.global(wanted.name());
            if (global.isEmpty() && !wanted.optional()) {
                throw new ModuleException("missing host global " + wanted.name());
            }
            globals.add(global.orElse(null));
        }

        constants = module.constants().toArray();
        for (int i = 0; i < constants.length; i++) {
            if (constants[i] instanceof HostConstant constant) {
                constants[i] = decode(host, constant);
            }
        }
    }

    private static <C> HostObject decode(HostRegistry<C> host, HostConstant constant) {
        Function<String, ? extends HostObject> decoder = host.constantType(constant.type())
                .orElseThrow(() -> new ModuleException("unknown constant type " + constant.type()));
        try {
            HostObject decoded = decoder.apply(constant.payload());
            if (decoded == null) {
                throw new ModuleException("bad " + constant.type() + " constant: decoder returned null");
            }
            return decoded;
        } catch (ModuleException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ModuleException("bad " + constant.type() + " constant: " + e.getMessage());
        }
    }

    /**
     * Verifies {@code module} and resolves what it needs.
     *
     * @param allowed the most dangerous thing its author may do
     * @throws ModuleException when it cannot run
     */
    public static <C> LinkedModule<C> link(BytecodeModule module, HostRegistry<C> host, Effect allowed, Limits limits) {
        // work on a copy, so that nothing can change the code after it was verified
        BytecodeModule copy = copy(module);
        Verifier.verify(copy, limits);
        return new LinkedModule<>(copy, host, allowed, limits);
    }

    private static BytecodeModule copy(BytecodeModule module) {
        List<BytecodeModule.Function> functions = new ArrayList<>();
        for (BytecodeModule.Function function : module.functions()) {
            int[][] tables = Arrays.stream(function.jumpTables()).map(int[]::clone).toArray(int[][]::new);
            functions.add(new BytecodeModule.Function(function.name(), function.registers(), function.params(),
                    function.code().clone(), tables));
        }
        return new BytecodeModule(new ArrayList<>(module.imports()), new ArrayList<>(module.globals()),
                new ArrayList<>(module.constants()), functions, new LinkedHashMap<>(module.entries()),
                module.variables(), module.customSections());
    }

    /**
     * The most dangerous thing this module can do.
     */
    public Effect effect() {
        return effect;
    }

    public Limits limits() {
        return limits;
    }

    public int variables() {
        return variables;
    }

    /**
     * The function of an entry point, or empty when the module does not have it.
     */
    public Optional<BytecodeModule.Function> entry(String name) {
        Integer index = entries.get(name);
        return index == null ? Optional.empty() : Optional.of(functions.get(index));
    }

    public int functionCount() {
        return functions.size();
    }

    public BytecodeModule.Function function(int index) {
        return functions.get(index);
    }

    public @Nullable Object constant(int index) {
        return constants[index];
    }

    /**
     * Null when the import is optional and the host does not have it.
     */
    public @Nullable HostFunction<C> hostFunction(int index) {
        return hostFunctions.get(index);
    }

    public int argc(int index) {
        return argc[index];
    }

    /**
     * Null when the global is optional and the host does not have it.
     */
    public @Nullable Global<C, ?> global(int index) {
        return globals.get(index);
    }
}
