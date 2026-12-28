package com.wallaceespindola.heroes;

import java.util.ArrayDeque;
import java.util.List;

/** Orchestrated Saga: runs local steps in order and compensates the finished ones, last first, on failure. */
public final class Orchestrator {

    public record Step(String name, Runnable action, Runnable compensation) {
    }

    // Simplified: state lives in memory; a real saga persists it (Temporal, Camunda) to survive a crash
    public boolean run(List<Step> steps) {
        var completed = new ArrayDeque<Step>();
        for (Step step : steps) {
            try {
                step.action().run();
                completed.push(step);
            } catch (RuntimeException failure) {
                completed.forEach(done -> done.compensation().run());
                return false;
            }
        }
        return true;
    }
}
