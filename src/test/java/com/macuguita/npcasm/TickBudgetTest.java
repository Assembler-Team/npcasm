package com.macuguita.npcasm;

import com.macuguita.npcasm.asm.Assembler;
import com.macuguita.npcasm.host.Effect;
import com.macuguita.npcasm.host.HostRegistry;
import com.macuguita.npcasm.host.LinkedModule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TickBudgetTest {
    private static Vm<Object> vm(String body, TickBudget budget) {
        BytecodeModule module = Assembler.assemble(".entry interact interact\n.func interact\n" + body);
        Limits limits = Limits.builder().fuel(100).build();
        return new Vm<>(LinkedModule.link(module, new HostRegistry<>(), Effect.PURE, limits), new Object(), budget);
    }

    @Test
    void aProgramPausesUntilTheBudgetIsRefilled() {
        TickBudget budget = new TickBudget(2);
        Vm<Object> vm = vm("    LOADI r0, 1\n    LOADI r0, 2\n    LOADI r0, 3\n    HALT\n", budget);

        assertEquals(Vm.Status.PAUSED, vm.start("interact"));
        assertEquals(Vm.Status.PAUSED, vm.proceed());
        budget.refill(2);
        assertEquals(Vm.Status.DONE, vm.proceed());
    }

    @Test
    void pausingDoesNotGiveARunawayLoopItsFuelBack() {
        TickBudget budget = new TickBudget(10);
        Vm<Object> vm = vm("loop:\n    JMP loop\n", budget);
        Vm.Status status = vm.start("interact");
        for (int tick = 0; tick < 20 && status == Vm.Status.PAUSED; tick++) {
            budget.refill(10);
            status = vm.proceed();
        }

        assertEquals(Vm.Status.FAILED, status);
    }
}
