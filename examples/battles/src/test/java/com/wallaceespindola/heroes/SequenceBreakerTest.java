package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Sequence Breaker (out-of-order events) vs. The Guardian of Order (Resequencer). */
class SequenceBreakerTest {

    private static final Message PLACED = Lab.message("m-1", "OrderPlaced", 1);
    private static final Message PAID = Lab.message("m-2", "OrderPaid", 2);
    private static final Message CANCELLED = Lab.message("m-3", "OrderCancelled", 3);

    private static String lastStatus(List<Message> applied) {
        return applied.getLast().type();
    }

    @Test
    void attackLateEventBringsACancelledOrderBackToLife() {
        var applied = List.of(CANCELLED, PLACED, PAID);

        assertEquals("OrderPaid", lastStatus(applied));
    }

    @Test
    void defenseEventsAreReleasedInOrder() {
        var guardian = new GuardianOfOrder();
        var applied = new ArrayList<Message>();
        for (Message message : List.of(CANCELLED, PLACED, PAID, PLACED)) {
            applied.addAll(guardian.accept(message));
        }

        assertEquals(List.of(PLACED, PAID, CANCELLED), applied);
        assertEquals("OrderCancelled", lastStatus(applied));
    }

    @Test
    void limitOneMissingMessageBlocksTheRest() {
        var guardian = new GuardianOfOrder();
        guardian.accept(PLACED);

        assertEquals(List.of(), guardian.accept(CANCELLED));
    }
}
