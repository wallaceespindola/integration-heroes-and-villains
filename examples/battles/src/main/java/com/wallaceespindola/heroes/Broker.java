package com.wallaceespindola.heroes;

/** The only thing the heroes need from a broker. Kafka, RabbitMQ or a list in a test all fit behind it. */
@FunctionalInterface
public interface Broker {
    void publish(Message message);
}
