package com.wallaceespindola.heroes;

import java.util.Map;

/** Content-Based Router. An unknown message type goes to the dead-letter channel instead of disappearing. */
public final class Navigator implements Broker {

    private final Map<String, Broker> routes;
    private final Broker deadLetters;

    public Navigator(Map<String, Broker> routes, Broker deadLetters) {
        this.routes = Map.copyOf(routes);
        this.deadLetters = deadLetters;
    }

    @Override
    public void publish(Message message) {
        routes.getOrDefault(message.type(), deadLetters).publish(message);
    }
}
