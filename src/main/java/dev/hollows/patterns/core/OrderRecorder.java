package dev.hollows.patterns.core;

import dev.hollows.patterns.core.Succession.Spot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The blocks clicked while recording an order. Every change can be undone, one click at a time. */
public final class OrderRecorder {
    public static final int MAX_STEPS = PatternDef.MAX_SEQUENCE;
    /** Blocks further apart than this never count as touching, whatever the pattern's gap. */
    public static final int MAX_DISTANCE = PatternDef.MAX_GAP + 1;

    /** One place in the order. @param blocks ids that may stand there; the first is the one that was clicked */
    public record Step(Spot spot, List<String> blocks) {
        public Step {
            blocks = List.copyOf(blocks);
        }

        /** False if a pattern cannot bridge the way to the next step. */
        public boolean reaches(Step next) {
            return spot.steps(next.spot) <= MAX_DISTANCE;
        }
    }

    public enum Outcome {
        ADDED,
        /** Added, but too far from the step before it for the pattern ever to match. */
        ADDED_TOO_FAR,
        ALTERNATIVE_ADDED,
        /** From here on nothing changed. */
        ALREADY_PICKED, ALREADY_ALTERNATIVE, NO_STEP_YET, FULL
    }

    private final Deque<List<Step>> earlier = new ArrayDeque<>();
    private List<Step> steps = List.of();

    public List<Step> steps() {
        return steps;
    }

    public Outcome add(Spot spot, String block) {
        if (steps.stream().anyMatch(step -> step.spot().equals(spot))) {
            return Outcome.ALREADY_PICKED;
        }
        if (steps.size() == MAX_STEPS) {
            return Outcome.FULL;
        }
        Step step = new Step(spot, List.of(block));
        boolean reached = steps.isEmpty() || steps.getLast().reaches(step);
        List<Step> longer = new ArrayList<>(steps);
        longer.add(step);
        change(longer);
        return reached ? Outcome.ADDED : Outcome.ADDED_TOO_FAR;
    }

    /** Lets the last step also be this block. */
    public Outcome addAlternative(String block) {
        if (steps.isEmpty()) {
            return Outcome.NO_STEP_YET;
        }
        Step last = steps.getLast();
        if (last.blocks().contains(block)) {
            return Outcome.ALREADY_ALTERNATIVE;
        }
        List<String> blocks = new ArrayList<>(last.blocks());
        blocks.add(block);
        List<Step> changed = new ArrayList<>(steps);
        changed.set(changed.size() - 1, new Step(last.spot(), blocks));
        change(changed);
        return Outcome.ALTERNATIVE_ADDED;
    }

    private void change(List<Step> next) {
        earlier.push(steps);
        steps = List.copyOf(next);
    }

    /** Takes back the last click that changed something. @return false if there is none */
    public boolean undo() {
        if (earlier.isEmpty()) {
            return false;
        }
        steps = earlier.pop();
        return true;
    }
}
