package com.wallaceespindola.heroes;

/** A message on the wire. The id is stable across redeliveries; the version orders messages of one order. */
public record Message(String id, String type, String orderId, long version, String payload) {
}
