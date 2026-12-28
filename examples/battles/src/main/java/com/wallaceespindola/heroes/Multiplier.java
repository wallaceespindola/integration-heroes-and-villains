package com.wallaceespindola.heroes;

import java.util.ArrayList;
import java.util.List;

/** Publish/Subscribe: every subscriber gets its own copy, and one failing subscriber doesn't stop the rest. */
public final class Multiplier implements Broker {

    private final List<Broker> subscribers = new ArrayList<>();
    private final Broker deadLetters;

    public Multiplier(Broker deadLetters) {
        this.deadLetters = deadLetters;
    }

    public void subscribe(Broker subscriber) {
        subscribers.add(subscriber);
    }

    @Override
    public void publish(Message message) {
        for (Broker subscriber : subscribers) {
            try {
                subscriber.publish(message);
            } catch (RuntimeException failure) {
                deadLetters.publish(message);
            }
        }
    }
}
