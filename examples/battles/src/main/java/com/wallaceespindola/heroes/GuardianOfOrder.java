package com.wallaceespindola.heroes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Resequencer: holds early messages of an order and releases them by version. Stale versions are dropped. */
public final class GuardianOfOrder {

    private final Map<String, Long> nextVersion = new HashMap<>();
    private final Map<String, TreeMap<Long, Message>> early = new HashMap<>();

    // Simplified: in memory and unbounded; persist it and add a timeout before a lost message can block an order
    public List<Message> accept(Message message) {
        String order = message.orderId();
        long next = nextVersion.getOrDefault(order, 1L);
        if (message.version() < next) {
            return List.of();
        }
        var waiting = early.computeIfAbsent(order, _ -> new TreeMap<>());
        waiting.put(message.version(), message);

        var released = new ArrayList<Message>();
        while (waiting.containsKey(next)) {
            released.add(waiting.remove(next));
            next++;
        }
        nextVersion.put(order, next);
        return released;
    }
}
