package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The Message Devourer and The Spaghetti King vs. The Navigator and The Multiplier. */
class MessageDevourerTest {

    private final ArrayList<Message> billing = new ArrayList<>();
    private final ArrayList<Message> loyalty = new ArrayList<>();
    private final ArrayList<Message> deadLetters = new ArrayList<>();
    private final Message placed = Lab.message("m-1", "OrderPlaced", 1);

    @Test
    void attackUnknownTypeVanishesWithoutATrace() {
        Map<String, Broker> routes = Map.of("OrderPlaced", billing::add);
        var refund = Lab.message("m-2", "RefundRequested", 2);

        var route = routes.get(refund.type());
        if (route != null) {
            route.publish(refund);
        }

        assertEquals(0, billing.size() + deadLetters.size());
    }

    @Test
    void defenseNavigatorRoutesByTypeAndKeepsTheUnknown() {
        var navigator = new Navigator(Map.of("OrderPlaced", billing::add), deadLetters::add);

        navigator.publish(placed);
        navigator.publish(Lab.message("m-2", "RefundRequested", 2));

        assertEquals(1, billing.size());
        assertEquals("RefundRequested", deadLetters.getFirst().type());
    }

    @Test
    void defenseNewSubscriberNeedsNoProducerChange() {
        var multiplier = new Multiplier(deadLetters::add);
        multiplier.subscribe(billing::add);
        multiplier.subscribe(_ -> {
            throw new IllegalStateException("email service down");
        });
        multiplier.subscribe(loyalty::add);

        multiplier.publish(placed);

        assertEquals(1, billing.size());
        assertEquals(1, loyalty.size());
        assertEquals(1, deadLetters.size());
    }
}
