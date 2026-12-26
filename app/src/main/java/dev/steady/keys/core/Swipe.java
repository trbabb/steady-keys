package dev.steady.keys.core;

import dev.steady.keys.core.Board.Point;
import dev.steady.keys.core.Crossing.Sample;
import java.util.*;

/** Two views of one stroke. Time spent nearly still is evidence, not extra path length. */
public record Swipe(List<Point> points, List<Sample> samples) {
    public Swipe {
        points = List.copyOf(points);
        samples = List.copyOf(samples);
    }

    /** How far a finger travels, in keys, before a touch is a swipe. */
    public static final float MIN=.68f, MIN_WHILE_TAPPING=1.6f;
    private static final long TAPPING=350;

    /**
     * A quick touch right after a tapped letter is usually the next letter, even if the finger skids off its key.
     * Between the two distances it is up to the words around it.
     */
    public static float reach(long sinceLetter) { return sinceLetter<TAPPING ? MIN_WHILE_TAPPING : MIN; }

    public static final class Builder {
        private final List<Point> path = new ArrayList<>();
        private final List<Sample> samples = new ArrayList<>();
        private boolean gliding, doubtful;
        private float reach = MIN;

        public void reach(float keys) { reach = keys; }

        /** Returns whether the drawn path changed. Times are relative to touch-down. */
        public boolean add(Sample sample) {
            samples.add(sample);
            Point p = new Point(sample.x(), sample.y());
            if (!path.isEmpty() && path.get(path.size()-1).distance2(p) < .0004f) return false;
            path.add(p);
            float far = p.distance2(path.get(0));
            gliding |= far >= reach * reach;
            doubtful |= far >= MIN * MIN;
            return true;
        }

        public boolean gliding() { return gliding; }
        /** Either a skidding tap or a very short swipe. */
        public boolean doubtful() { return doubtful && !gliding; }
        public boolean empty() { return path.isEmpty(); }
        public Swipe finish() { return new Swipe(path, samples); }
        public void clear() {
            samples.clear();
            path.clear();
            gliding = doubtful = false;
            reach = MIN;
        }
    }
}
