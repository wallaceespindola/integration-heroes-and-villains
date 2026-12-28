package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wallaceespindola.heroes.Orchestrator.Step;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Partial failure vs. The Orchestrator (orchestrated Saga). */
class PartialFailureTest {

    private final ArrayList<String> log = new ArrayList<>();

    private Step step(String name) {
        return new Step(name, () -> log.add("do " + name), () -> log.add("undo " + name));
    }

    @Test
    void defenseDeclinedPaymentCompensatesInReverseOrder() {
        var payment = new Step("payment", () -> {
            throw new IllegalStateException("card declined");
        }, () -> log.add("undo payment"));

        assertFalse(new Orchestrator().run(List.of(step("flight"), step("hotel"), payment)));

        assertEquals(List.of("do flight", "do hotel", "undo hotel", "undo flight"), log);
    }

    @Test
    void happyPathCompensatesNothing() {
        assertTrue(new Orchestrator().run(List.of(step("flight"), step("hotel"))));

        assertEquals(List.of("do flight", "do hotel"), log);
    }
}
