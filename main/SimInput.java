package main;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Scripted input for the game simulated behind the title screen. It plays a fixed list of
 * movement commands in order, one per player move, then starts over from the top.
 *
 * <p>Before each command the player stands still for a random time between minWait and
 * maxWait seconds, counted only while the player is at rest (not during a move). The
 * command is then held for a single frame, and Game starts that move straight away. A
 * move that can't be made (into a wall, say) is skipped rather than retried.
 *
 * <p>When the level restarts (the player died), the script starts over from its first
 * command.
 */
public class SimInput extends Input {
    // Movement commands for the list passed to the constructor.
    public static final int UP = 0;    // -y
    public static final int DOWN = 1;  // +y
    public static final int LEFT = 2;  // -x
    public static final int RIGHT = 3; // +x
    // Stand still for WAIT_TIME seconds (on top of the usual random wait).
    public static final int WAIT = 4;
    // How long a WAIT command stands still: one step's worth (a move takes 1 / 5 s).
    public static final double WAIT_TIME = 0.2;

    private final List<Integer> commands;
    private final double minWait, maxWait;
    private final Random random = new Random();

    private int next;        // index of the next command to play
    private double waitLeft; // seconds of standing still left before it plays

    /**
     * @param commands the moves to play, in order: UP, DOWN, LEFT, RIGHT or WAIT
     * @param minWait  the shortest random pause before each command, in seconds
     * @param maxWait  the longest random pause before each command, in seconds
     */
    public SimInput(List<Integer> commands, double minWait, double maxWait) {
        for (int c : commands) {
            if (c < UP || c > WAIT) {
                throw new IllegalArgumentException("Unknown SimInput command: " + c);
            }
        }
        if (minWait < 0 || maxWait < minWait) {
            throw new IllegalArgumentException("Need 0 <= minWait <= maxWait, got "
                    + minWait + " and " + maxWait);
        }
        this.commands = new ArrayList<>(commands);
        this.minWait = minWait;
        this.maxWait = maxWait;
        reset();
    }

    @Override
    public void update(double dt, boolean playerBusy) {
        // A command is held for just the frame it plays on.
        dx = 0;
        dy = 0;
        if (commands.isEmpty() || playerBusy) {
            return;
        }
        waitLeft -= dt;
        if (waitLeft > 0) {
            return;
        }
        int command = commands.get(next);
        next = (next + 1) % commands.size();
        waitLeft = randomWait();
        switch (command) {
            case UP:
                dy = -1;
                break;
            case DOWN:
                dy = 1;
                break;
            case LEFT:
                dx = -1;
                break;
            case RIGHT:
                dx = 1;
                break;
            case WAIT:
                waitLeft += WAIT_TIME;
                break;
        }
    }

    @Override
    public void reset() {
        dx = 0;
        dy = 0;
        next = 0;
        waitLeft = randomWait();
    }

    private double randomWait() {
        return minWait + random.nextDouble() * (maxWait - minWait);
    }
}
