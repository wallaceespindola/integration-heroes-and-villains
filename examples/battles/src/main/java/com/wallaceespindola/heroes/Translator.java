package com.wallaceespindola.heroes;

import java.math.BigDecimal;

/** Message Translator: old and new contracts become one internal model, so only this class knows both. */
public final class Translator {

    public sealed interface OrderPlaced {
    }

    /** First contract: a plain amount, always in euros by convention. */
    public record OrderPlacedV1(String orderId, BigDecimal amount) implements OrderPlaced {
    }

    /** Second contract: minor units and an explicit currency. */
    public record OrderPlacedV2(String orderId, long amountMinor, String currency) implements OrderPlaced {
    }

    public record Order(String id, BigDecimal amount, String currency) {
    }

    // Simplified: two decimal places for every currency; use Currency.getDefaultFractionDigits for JPY and friends
    public Order translate(OrderPlaced event) {
        return switch (event) {
            case OrderPlacedV1(var id, var amount) -> new Order(id, amount, "EUR");
            case OrderPlacedV2(var id, var minor, var currency) ->
                    new Order(id, BigDecimal.valueOf(minor, 2), currency);
        };
    }
}
