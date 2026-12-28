package com.wallaceespindola.heroes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.wallaceespindola.heroes.Translator.Order;
import com.wallaceespindola.heroes.Translator.OrderPlacedV1;
import com.wallaceespindola.heroes.Translator.OrderPlacedV2;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The Schema Shifter (breaking contract changes) vs. The Translator (Message Translator). */
class SchemaShifterTest {

    @Test
    void attackSameNumberNewMeaningIsWrongByAFactorOfOneHundred() {
        var event = new OrderPlacedV2("order-1", 4990, "EUR");

        var readWithTheOldContract = BigDecimal.valueOf(event.amountMinor());

        assertEquals(new BigDecimal("4990"), readWithTheOldContract);
    }

    @Test
    void defenseBothVersionsBecomeTheSameOrder() {
        var translator = new Translator();
        var expected = new Order("order-1", new BigDecimal("49.90"), "EUR");

        assertEquals(expected, translator.translate(new OrderPlacedV1("order-1", new BigDecimal("49.90"))));
        assertEquals(expected, translator.translate(new OrderPlacedV2("order-1", 4990, "EUR")));
    }
}
