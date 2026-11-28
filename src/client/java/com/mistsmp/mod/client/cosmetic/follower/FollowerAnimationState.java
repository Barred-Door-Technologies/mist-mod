package com.mistsmp.mod.client.cosmetic.follower;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

/**
 * One follower's place in its layered animation: each layer's frame, the random timers, and the action
 * playing (if any). Ticked once per client tick by FollowerTracker, read by FollowerRenderer.
 *
 * Actions wait until they are due, then until the follower is standing still (when they require idle)
 * and every layer is on a start frame: loop layers at the start of their loop, walking layers on a rest
 * frame, random layers not playing. They then play in place of the layers. Loop clocks keep running
 * underneath, so an action exactly one loop long (and started at the loop's start) hands back to the
 * loop on frame 0 with no jump.
 *
 * Timers are per client, so two players may see the same follower act at different moments.
 */
final class FollowerAnimationState {

    /** Particles to spawn this tick: the playing action and its emitter for this tick. */
    record Burst(FollowerAnimation.Action action, FollowerAnimation.Emitter emitter) {
    }

    private final FollowerAnimation animation;
    private final RandomSource random = RandomSource.create();

    private final int[] frame;
    private final int[] sub;
    private final boolean[] playing;
    private final int[] wait;
    private final int[] actionWait;
    private final List<Identifier> current = new ArrayList<>();

    private long clock;
    private int action = -1;
    private int actionTick;

    FollowerAnimationState(FollowerAnimation animation) {
        this.animation = animation;
        int layers = animation.layers().size();
        frame = new int[layers];
        sub = new int[layers];
        playing = new boolean[layers];
        wait = new int[layers];
        for (int i = 0; i < layers; i++) {
            FollowerAnimation.Layer layer = animation.layers().get(i);
            wait[i] = draw(layer.minInterval(), layer.maxInterval());
        }
        actionWait = new int[animation.actions().size()];
        for (int i = 0; i < actionWait.length; i++) {
            FollowerAnimation.Action a = animation.actions().get(i);
            actionWait[i] = draw(a.minInterval(), a.maxInterval());
        }
    }

    FollowerAnimation animation() {
        return animation;
    }

    boolean actionPlaying() {
        return action >= 0;
    }

    /** Stops the action (the follower jumped to its owner); its timer starts over. */
    void cancelAction() {
        if (action < 0) return;
        FollowerAnimation.Action a = animation.actions().get(action);
        actionWait[action] = draw(a.minInterval(), a.maxInterval());
        action = -1;
    }

    /**
     * Advances one tick.
     * @param moving whether the follower itself moved this tick
     * @return particles to spawn this tick, or null
     */
    Burst tick(boolean moving) {
        clock++;
        List<FollowerAnimation.Layer> layers = animation.layers();

        if (action >= 0) {
            for (int i = 0; i < layers.size(); i++) {
                if (layers.get(i).play() == FollowerAnimation.Play.LOOP) frame[i] = loopFrame(layers.get(i));
            }
            FollowerAnimation.Action a = animation.actions().get(action);
            actionTick++;
            if (actionTick >= a.length()) {
                actionWait[action] = draw(a.minInterval(), a.maxInterval());
                action = -1;
                return null;
            }
            return burst(a, actionTick);
        }

        for (int i = 0; i < layers.size(); i++) {
            FollowerAnimation.Layer layer = layers.get(i);
            switch (layer.play()) {
                case LOOP -> frame[i] = loopFrame(layer);
                case WALKING -> {
                    // Keep stepping after it stops until a rest frame, so it doesn't freeze mid-stride.
                    if (moving || !atRest(i, layer)) step(i, layer);
                }
                case RANDOM -> {
                    if (playing[i]) {
                        step(i, layer);
                        if (frame[i] == 0 && sub[i] == 0) {
                            playing[i] = false;
                            wait[i] = draw(layer.minInterval(), layer.maxInterval());
                        }
                    } else if (--wait[i] <= 0) {
                        playing[i] = true;
                        frame[i] = 0;
                        sub[i] = 0;
                    }
                }
            }
        }

        for (int i = 0; i < actionWait.length; i++) {
            if (actionWait[i] > 0) actionWait[i]--;
        }
        for (int i = 0; i < actionWait.length; i++) {
            FollowerAnimation.Action a = animation.actions().get(i);
            if (actionWait[i] > 0 || (a.requiresIdle() && moving) || !allAtStart()) continue;
            action = i;
            actionTick = 0;
            return burst(a, 0);
        }
        return null;
    }

    /** The models to draw right now: the action's frame, or one frame per layer. */
    List<Identifier> frames() {
        current.clear();
        if (action >= 0) {
            FollowerAnimation.Action a = animation.actions().get(action);
            current.add(a.frames().get(Math.min(actionTick / a.frameTicks(), a.frames().size() - 1)));
            return current;
        }
        List<FollowerAnimation.Layer> layers = animation.layers();
        for (int i = 0; i < layers.size(); i++) {
            current.add(layers.get(i).frames().get(frame[i]));
        }
        return current;
    }

    private Burst burst(FollowerAnimation.Action a, int tick) {
        FollowerAnimation.Emitter emitter = a.emitters().get(tick);
        return emitter == null || a.jets().isEmpty() ? null : new Burst(a, emitter);
    }

    private boolean allAtStart() {
        List<FollowerAnimation.Layer> layers = animation.layers();
        for (int i = 0; i < layers.size(); i++) {
            FollowerAnimation.Layer layer = layers.get(i);
            boolean atStart = switch (layer.play()) {
                case LOOP -> clock % layer.length() == 0;
                case WALKING -> atRest(i, layer);
                case RANDOM -> !playing[i];
            };
            if (!atStart) return false;
        }
        return true;
    }

    private int loopFrame(FollowerAnimation.Layer layer) {
        return (int) ((clock / layer.frameTicks()) % layer.frames().size());
    }

    private boolean atRest(int i, FollowerAnimation.Layer layer) {
        return sub[i] == 0 && layer.restFrames().contains(frame[i]);
    }

    private void step(int i, FollowerAnimation.Layer layer) {
        if (++sub[i] >= layer.frameTicks()) {
            sub[i] = 0;
            frame[i] = (frame[i] + 1) % layer.frames().size();
        }
    }

    private int draw(int min, int max) {
        return min >= max ? min : min + random.nextInt(max - min + 1);
    }
}
