package entities;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.awt.Graphics;

import main.Game;
import main.GameContext;
import main.GamePanel;
import main.Level;
import main.Player;
import misc.Drawable;
import tiles.EmptyTile;
import tiles.GoalTile;

/**
 * A turn-based enemy. The wolf never moves on its own clock: every time the player starts
 * a move, Game calls {@link #takeTurn} and the wolf steps one cell, animating at the
 * player's speed so both finish together. It chases the player along a shortest path
 * (breadth-first search over the cells a wolf can stand on) when the player is on its
 * layer, within {@link #chaseRadius} cells of the wolf's spawn point, and reachable. When
 * it can't chase, it walks back to its spawn point along a shortest path, and once there
 * wanders at random without straying more than {@link #idleRadius} cells from the spawn
 * in x or y, until it can chase again.
 */
public class Wolf implements Drawable {
    // Once home, a wolf that can't chase wanders within this many cells of its spawn point
    // in x and in y (a square, 3x3 cells for a radius of 1).
    public static final int idleRadius = 1;
    // Radius, in cells, of the circle centered on the wolf's spawn point (sourceX, sourceY)
    // that it guards: it chases the player only while the player is inside this circle
    // (straight-line distance from the spawn, on the spawn's layer).
    public static final int chaseRadius = 8;

    // The four steps a wolf can take on a turn: +x, -x, +y, -y.
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    // Each animation in the four cardinal faces. Every name is <ACTION>_<FACE>, which
    // faced() relies on to swap the action while keeping the facing.
    //   IDLE: looping, standing still.        WALK: looping, while stepping a cell.
    //   HOWL: plays once after finishing a square on first spotting the player, or on
    //         losing sight of them, and after a bite that missed.
    //   BITE: plays once, starting with a step into the player's old or new cell.
    //   DEATH: plays once when a boar runs the wolf over; Game then removes the wolf.
    // HOWL returns to IDLE after its last frame, and so does a BITE that caught the
    // player; a BITE that missed plays HOWL next. Either is cut short if the player moves
    // first (the wolf's next turn interrupts it). DEATH holds its last frame instead.
    public enum State {
        IDLE_W,
        IDLE_N,
        IDLE_E,
        IDLE_S,
        WALK_W,
        WALK_N,
        WALK_E,
        WALK_S,
        HOWL_W,
        HOWL_N,
        HOWL_E,
        HOWL_S,
        BITE_W,
        BITE_N,
        BITE_E,
        BITE_S,
        DEATH_W,
        DEATH_N,
        DEATH_E,
        DEATH_S
    }
    private State state;
    private int frameNum;
    private HashMap<State, Integer> numAnimationFramesMap;

    private Game game;

    // Logical grid position: the cell the wolf occupies. These are integers, so the
    // wolf can only ever "live" on tile centers.
    private int gridX;
    private int gridY;
    private int gridZ;

    // The current one-cell move: render lerps (startX,startY) -> (endX,endY) as moveT goes
    // 0 -> 1. The logical grid stays on the start cell until the move ends; endX/endY is
    // the cell the wolf is headed to (equal to the grid cell when idle), which other wolves
    // treat as taken when picking their own move.
    private int startX, endX;
    private int startY, endY;
    private boolean moving;
    private double moveT;
    // Set when this turn's move swaps cells with the player's move (each walks into the
    // other's cell): they pass through each other, so it counts as a hit at the midpoint.
    private boolean swapHit;

    // Out of the game: it takes no turns, hits nothing and claims no cells, and Game
    // removes it once deathFinished(). Crushed by a falling box, the wolf plays the
    // player's death fall (Player.deathXOff / deathYOff, in screen space) from where it
    // was hit, and is removed once it has dropped out of the bottom of the panel.
    // Trampled by a boar, it plays its DEATH animation where it stands instead, and is
    // removed once that has played.
    private boolean dying;
    private double deathT;
    private boolean trampled;
    private boolean deathAnimDone;

    // Where the player will be once the current turn's moves finish (the playerTo of the
    // last takeTurn), checked for line of sight when the wolf finishes a square.
    private int[] lastPlayerTo;
    // Whether the wolf could see the player when it last finished a square. It howls when
    // it finishes a square and that has changed: it has spotted the player, or lost them.
    private boolean sawPlayer;

    // the spawn coordinate (so the wolf doesn't stray from this area)
    private int sourceX, sourceY, sourceZ;
    // True once the wolf is back home after a chase (and at the start): it then wanders
    // near its spawn instead of walking back to it. Cleared whenever it chases.
    private boolean home = true;

    // Continuous world position used for rendering/z-ordering. x/y sit at the center
    // of a tile (grid + 0.5) when snapped; z is the integer height. getX/getY/getZ
    // return these. For now they simply track the grid position (no movement).
    private double renderX;
    private double renderY;
    private double renderZ;

    private double timeSinceLastFrameUpdate;
    private HashMap<State, BufferedImage> animationMap;

    public Wolf(Game game, int gridX, int gridY, int gridZ) {
        this.game = game;
        state = State.IDLE_S;
        numAnimationFramesMap = new HashMap<>();
        // Frames per strip: idle 4, run 8, howl 9, bite 15 (all 64x64).
        numAnimationFramesMap.put(State.IDLE_W, 4);
        numAnimationFramesMap.put(State.IDLE_N, 4);
        numAnimationFramesMap.put(State.IDLE_E, 4);
        numAnimationFramesMap.put(State.IDLE_S, 4);
        numAnimationFramesMap.put(State.WALK_W, 8);
        numAnimationFramesMap.put(State.WALK_N, 8);
        numAnimationFramesMap.put(State.WALK_E, 8);
        numAnimationFramesMap.put(State.WALK_S, 8);
        numAnimationFramesMap.put(State.HOWL_W, 9);
        numAnimationFramesMap.put(State.HOWL_N, 9);
        numAnimationFramesMap.put(State.HOWL_E, 9);
        numAnimationFramesMap.put(State.HOWL_S, 9);
        numAnimationFramesMap.put(State.BITE_W, 6);
        numAnimationFramesMap.put(State.BITE_N, 6);
        numAnimationFramesMap.put(State.BITE_E, 6);
        numAnimationFramesMap.put(State.BITE_S, 6);
        numAnimationFramesMap.put(State.DEATH_W, 12);
        numAnimationFramesMap.put(State.DEATH_N, 12);
        numAnimationFramesMap.put(State.DEATH_E, 12);
        numAnimationFramesMap.put(State.DEATH_S, 12);
        
        
        sourceX = this.gridX = gridX;
        sourceY = this.gridY = gridY;
        sourceZ = this.gridZ = gridZ;
        // Snap the render position to the center of the starting cell.
        this.renderX = gridX;
        this.renderY = gridY;
        this.renderZ = gridZ;
        endX = gridX;
        endY = gridY;

        animationMap = new HashMap<State, BufferedImage>();
        try {
            String wolfPath = "assets/wolf/";
            // Each sheet stacks 4 direction strips top to bottom: S, E, W, N.
            BufferedImage idle = ImageIO.read(new File(wolfPath + "wolf-idle.png"));
            animationMap.put(State.IDLE_S, strip(idle, 0));
            animationMap.put(State.IDLE_E, strip(idle, 1));
            animationMap.put(State.IDLE_W, strip(idle, 2));
            animationMap.put(State.IDLE_N, strip(idle, 3));

            BufferedImage walk = ImageIO.read(new File(wolfPath + "wolf-run.png"));
            animationMap.put(State.WALK_S, strip(walk, 0));
            animationMap.put(State.WALK_E, strip(walk, 1));
            animationMap.put(State.WALK_W, strip(walk, 2));
            animationMap.put(State.WALK_N, strip(walk, 3));

            BufferedImage howl = ImageIO.read(new File(wolfPath + "wolf-howl.png"));
            animationMap.put(State.HOWL_S, strip(howl, 0));
            animationMap.put(State.HOWL_E, strip(howl, 1));
            animationMap.put(State.HOWL_W, strip(howl, 2));
            animationMap.put(State.HOWL_N, strip(howl, 3));

            BufferedImage bite = ImageIO.read(new File(wolfPath + "wolf-bite.png"));
            animationMap.put(State.BITE_S, strip(bite, 0, 9, 15));
            animationMap.put(State.BITE_E, strip(bite, 1, 9, 15));
            animationMap.put(State.BITE_W, strip(bite, 2, 9, 15));
            animationMap.put(State.BITE_N, strip(bite, 3, 9, 15));

            BufferedImage death = ImageIO.read(new File(wolfPath + "wolf-death.png"));
            animationMap.put(State.DEATH_S, strip(death, 0));
            animationMap.put(State.DEATH_E, strip(death, 1));
            animationMap.put(State.DEATH_W, strip(death, 2));
            animationMap.put(State.DEATH_N, strip(death, 3));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read wolf spritesheets: assets/wolf/", e);
        }
    }

    // Number of direction strips stacked vertically in each wolf sheet (S, E, W, N).
    private static final int NUM_STRIPS = 4;

    // Crops row `index` (0 = S, 1 = E, 2 = W, 3 = N) out of a wolf sheet: the full width,
    // and one quarter of the height.
    private static BufferedImage strip(BufferedImage sheet, int index) {
        int h = sheet.getHeight() / NUM_STRIPS;
        return sheet.getSubimage(0, index * h, sheet.getWidth(), h);
    }
    private static BufferedImage strip(BufferedImage sheet, int index, int startFrame, int numFrames) {
        int h = sheet.getHeight() / NUM_STRIPS;
        int frameW = sheet.getWidth() / numFrames;
        return sheet.getSubimage(startFrame * frameW, index * h, sheet.getWidth() - startFrame * frameW, h);
    }

    // Advances the in-progress move (if any) at the player's speed, one tile per
    // 1/speed seconds, then commits onto the destination cell. Also ticks the animation.
    // Takes no turns, so Game also calls it while the player's death fall plays, letting
    // a killing bite play out.
    public void update() {
        if (dying) {
            deathT += game.getDt();
            updateAnimationState();
            return;
        }
        if (moving) {
            moveT += game.getDt() * game.player().speed;
            if (moveT >= 1) {
                gridX = endX;
                gridY = endY;
                moving = false;
                swapHit = false;
                finishSquare();
            } else {
                renderX = startX + (endX - startX) * moveT;
                renderY = startY + (endY - startY) * moveT;
            }
        }
        updateAnimationState();
    }

    /**
     * The wolf's turn, taken the moment the player starts a move from {@code playerFrom}
     * to {@code playerTo} (each {x, y, z}). The wolf heads for {@code playerTo}, where the
     * player will be when this turn's moves finish: it takes one step along a shortest
     * path there. If the player is unreachable or outside the chase circle around the
     * wolf's spawn point, it takes a step back toward its spawn point instead, or, once
     * it is home, a random step that keeps it near the spawn (see homeStep); if it has
     * no useful step at all, it stays put this turn. If the player is walking onto this wolf's cell, the
     * wolf stays and bites, facing the cell the player came from. Exception: on a ramp
     * move (the player changes height) a wolf already standing on the landing cell steps
     * off it instead of waiting there.
     */
    public void takeTurn(int[] playerFrom, int[] playerTo) {
        if (moving || dying) {
            return;
        }
        lastPlayerTo = playerTo.clone();
        // The player moved: cut short a howl or a bite still playing from the last turn.
        // If the wolf steps this turn, setStateCharge picks the new animation.
        if (isOneShot(state)) {
            setState(faced("IDLE"));
        }
        // The player pushed a box onto this wolf's cell (BoxTile.canEnter only allows it
        // if the wolf can get out of the way): the wolf steps aside. If another wolf or a
        // boar has since taken every way out, the box crushes it.
        if (boxIncoming()) {
            int[] d = dodgeStep(playerFrom, playerTo);
            if (d == null) {
                crush();
                return;
            }
            setStateCharge(d[0], d[1], false);
            swapHit = false;
            return;
        }
        // A ramp move (climb or descent, so the player changes height) whose landing cell
        // this wolf is standing on: the wolf steps off it to a random open neighbour
        // instead of waiting there for the player. If it is boxed in it stays, and the
        // player lands on it. (Walking into a wolf on flat ground still kills.)
        boolean rampMove = playerFrom[2] != playerTo[2];
        boolean onLanding = gridX == playerTo[0] && gridY == playerTo[1] && gridZ == playerTo[2];
        // The player is walking onto this wolf's cell on flat ground: the wolf holds its
        // ground and bites, turned toward the cell the player is coming from. The player
        // dies when it lands here (hitPlayer).
        if (!rampMove && onLanding) {
            biteInPlace(playerFrom[0] - gridX, playerFrom[1] - gridY);
            return;
        }
        int[] d;
        if (rampMove && onLanding) {
            d = randomStep();
        } else {
            d = chaseStep(playerTo);
            if (d != null) {
                home = false;
            } else {
                d = homeStep();
            }
        }
        if (d == null || (d[0] == 0 && d[1] == 0)) {
            return;
        }
        // A step into the cell the player is leaving or the one it is heading to (which
        // covers swapping cells) is a bite: the wolf still slides into the cell, but
        // plays the bite animation instead of the walk.
        int nx = gridX + d[0];
        int ny = gridY + d[1];
        boolean bite = gridZ == playerFrom[2] && nx == playerFrom[0] && ny == playerFrom[1]
                || gridZ == playerTo[2] && nx == playerTo[0] && ny == playerTo[1];
        setStateCharge(d[0], d[1], bite);
        swapHit = endX == playerFrom[0] && endY == playerFrom[1] && gridZ == playerFrom[2]
                && playerTo[0] == gridX && playerTo[1] == gridY && playerTo[2] == gridZ;
    }

    // The wolf has just finished stepping into its cell. A bite keeps playing to its last
    // frame. Otherwise it howls if it can now see the player (where the player ends this
    // turn) and couldn't when it last finished a square, or the other way round (it has
    // lost sight of them), and goes idle if neither.
    private void finishSquare() {
        snapRenderToGrid();
        boolean seesPlayer = lastPlayerTo != null
                && canSee(lastPlayerTo[0], lastPlayerTo[1], lastPlayerTo[2]);
        if (!isBite(state)) {
            setState(seesPlayer != sawPlayer ? faced("HOWL") : faced("IDLE"));
        }
        sawPlayer = seesPlayer;
    }

    // One step toward `target` ({x, y, z}) along a shortest path. Returns null if the target
    // is outside the chase circle or can't be reached from here (wander instead), or {0, 0} if it
    // can but every step that gets closer is blocked by another wolf right now (wait this
    // turn). Ties between equally short routes are broken randomly so several wolves don't
    // all follow one line.
    private int[] chaseStep(int[] target) {
        if (target[2] != gridZ) {
            return null; // wolves can't change height, so another layer is unreachable
        }
        if (!inChaseCircle(target[0], target[1], target[2])) {
            return null;
        }
        int[][] dist = distancesTo(target[0], target[1]);
        int here = dist[gridX][gridY];
        if (here < 0) {
            return null;
        }
        ArrayList<int[]> closer = new ArrayList<>();
        for (int[] d : DIRS) {
            int nx = gridX + d[0];
            int ny = gridY + d[1];
            // canMove also rules out off-board cells, so dist[nx][ny] is in range here.
            if (canMove(nx, ny) && dist[nx][ny] >= 0 && dist[nx][ny] < here) {
                closer.add(d);
            }
        }
        if (closer.isEmpty()) {
            return new int[] {0, 0};
        }
        return closer.get((int) (Math.random() * closer.size()));
    }

    // True if a pushed box is taking this wolf's cell this turn: the box is already there
    // (a push away from the player moves the box's cell at once) or is sliding in (a
    // deferred push toward -x/-y moves it only once the slide ends).
    public boolean boxIncoming() {
        return !dying && (game.isPushableAt(gridX, gridY, gridZ)
                || game.isBoxHeadingTo(gridX, gridY, gridZ));
    }

    // True if this wolf can get out of the way of a box pushed along (dirX, dirY) onto its
    // cell: it is standing still and has an open cell to step into. BoxTile.canEnter asks
    // this before allowing the push.
    public boolean canDodgeBox(int dirX, int dirY) {
        return !moving && !dying && !dodgeSteps(dirX, dirY).isEmpty();
    }

    // The steps that take this wolf out of the way of a box pushed along (dirX, dirY) onto
    // its cell: any cell it can move into except the one the box is coming from.
    private ArrayList<int[]> dodgeSteps(int dirX, int dirY) {
        ArrayList<int[]> steps = new ArrayList<>();
        for (int[] d : DIRS) {
            if (d[0] == -dirX && d[1] == -dirY) {
                continue;
            }
            if (canMove(gridX + d[0], gridY + d[1])) {
                steps.add(d);
            }
        }
        return steps;
    }

    // The step this wolf takes to dodge a box the player is pushing onto its cell (the
    // push runs the same way as the player's move): toward the player if one of the ways
    // out gets closer, otherwise a random way out. Null if there is no way out.
    private int[] dodgeStep(int[] playerFrom, int[] playerTo) {
        int dirX = Integer.signum(playerTo[0] - playerFrom[0]);
        int dirY = Integer.signum(playerTo[1] - playerFrom[1]);
        ArrayList<int[]> steps = dodgeSteps(dirX, dirY);
        if (steps.isEmpty()) {
            return null;
        }
        int[] chase = chaseStep(playerTo);
        if (chase != null) {
            for (int[] d : steps) {
                if (Arrays.equals(d, chase)) {
                    home = false;
                    return d;
                }
            }
        }
        return steps.get((int) (Math.random() * steps.size()));
    }

    // True if (x, y, z) lies inside the chase circle: on the spawn layer and within
    // chaseRadius cells (straight-line distance) of the spawn point (sourceX, sourceY).
    private boolean inChaseCircle(int x, int y, int z) {
        if (z != sourceZ) {
            return false;
        }
        int dx = x - sourceX;
        int dy = y - sourceY;
        return dx * dx + dy * dy <= chaseRadius * chaseRadius;
    }

    // Breadth-first search outward from (tx, ty) on the wolf's layer, across every cell a
    // wolf can stand on. dist[x][y] is the number of steps from (x, y) to the target, or -1
    // if (x, y) can't reach it. Every step costs the same, so BFS distances are shortest
    // paths. Other wolves are ignored here: they move every turn, so they only block the
    // immediate step (checked by canMove in chaseStep).
    private int[][] distancesTo(int tx, int ty) {
        Level level = game.getCurLevel();
        int w = level.getXDim();
        int h = level.getYDim();
        int[][] dist = new int[w][h];
        for (int[] column : dist) {
            Arrays.fill(column, -1);
        }
        if (tx < 0 || ty < 0 || tx >= w || ty >= h) {
            return dist;
        }
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        dist[tx][ty] = 0;
        queue.add(new int[] {tx, ty});
        while (!queue.isEmpty()) {
            int[] cell = queue.poll();
            for (int[] d : DIRS) {
                int nx = cell[0] + d[0];
                int ny = cell[1] + d[1];
                if (nx < 0 || ny < 0 || nx >= w || ny >= h
                        || dist[nx][ny] >= 0 || !isWalkable(nx, ny)) {
                    continue;
                }
                dist[nx][ny] = dist[cell[0]][cell[1]] + 1;
                queue.add(new int[] {nx, ny});
            }
        }
        return dist;
    }

    // The step a wolf takes when it can't chase. Until it is home it heads for its spawn
    // point along a shortest path ({0, 0}, waiting, if another wolf or a boar is in the
    // way; a random step if the spawn can't be reached from here at all). Home means
    // standing on the spawn, or anywhere within idleRadius of it if the spawn cell itself
    // can't be stood on (a box was pushed onto it, say). Once home it takes a random step
    // that stays within idleRadius of the spawn in x and y (null if there is none).
    private int[] homeStep() {
        if (!nearSpawn(gridX, gridY)) {
            home = false; // knocked out of the home square (e.g. stepping off a ramp landing)
        } else if (gridX == sourceX && gridY == sourceY || !isWalkable(sourceX, sourceY)) {
            home = true;
        }
        if (home) {
            ArrayList<int[]> legal = new ArrayList<>();
            for (int[] d : DIRS) {
                int nx = gridX + d[0];
                int ny = gridY + d[1];
                if (nearSpawn(nx, ny) && canMove(nx, ny)) {
                    legal.add(d);
                }
            }
            return legal.isEmpty() ? null : legal.get((int) (Math.random() * legal.size()));
        }
        int[][] dist = distancesTo(sourceX, sourceY);
        int here = dist[gridX][gridY];
        if (here < 0) {
            return randomStep();
        }
        ArrayList<int[]> closer = new ArrayList<>();
        for (int[] d : DIRS) {
            int nx = gridX + d[0];
            int ny = gridY + d[1];
            if (canMove(nx, ny) && dist[nx][ny] >= 0 && dist[nx][ny] < here) {
                closer.add(d);
            }
        }
        if (closer.isEmpty()) {
            return new int[] {0, 0};
        }
        return closer.get((int) (Math.random() * closer.size()));
    }

    // True if (x, y) is within idleRadius of the spawn point in both x and y.
    private boolean nearSpawn(int x, int y) {
        return Math.abs(x - sourceX) <= idleRadius && Math.abs(y - sourceY) <= idleRadius;
    }

    // One step in a random direction the wolf can move to, or null if it is boxed in.
    private int[] randomStep() {
        ArrayList<int[]> legal = new ArrayList<>();
        for (int[] d : DIRS) {
            if (canMove(gridX + d[0], gridY + d[1])) {
                legal.add(d);
            }
        }
        if (legal.isEmpty()) {
            return null;
        }
        return legal.get((int) (Math.random() * legal.size()));
    }

    public State getState() {
        return state;
    }

    // Steps the animation one frame every ANIMATION_DT. Idle and walk loop. Howl and bite
    // play once: after showing their last frame they switch to idle (a bite that is
    // somehow still mid-step holds its last frame until the step ends). A bite that
    // missed howls next instead of going idle. Death plays once
    // and holds its last frame, marking the wolf ready for removal.
    private void updateAnimationState() {
        timeSinceLastFrameUpdate += game.getDt();
        if (timeSinceLastFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceLastFrameUpdate -= GamePanel.ANIMATION_DT;
            int frames = numAnimationFramesMap.get(state);
            if (isOneShot(state) && frameNum == frames - 1) {
                if (isDeath(state)) {
                    deathAnimDone = true;
                } else if (!moving) {
                    // A bite that missed (the player isn't dying) is followed by a howl,
                    // which the player's next move cuts short like any howl.
                    boolean missed = isBite(state) && game.getState() != Game.State.PLAYER_DYING;
                    setState(faced(missed ? "HOWL" : "IDLE"));
                }
            } else {
                frameNum = (frameNum + 1) % frames;
            }
        }
    }
    // Turn-based collision: the wolf and the player collide if they swap cells this turn
    // (at the midpoint, where they meet), or once both have finished moving and stand in
    // the same cell (both walked into the same cell, or the player walked into a wolf that
    // had nowhere to go).
    public boolean hitPlayer() {
        if (dying) {
            return false;
        }
        if (swapHit && moving && moveT >= 0.5) {
            return true;
        }
        Player p = game.player();
        return !moving && !p.isBusy()
                && gridX == p.getGridX() && gridY == p.getGridY() && gridZ == p.getGridZ();
    }
    // True if this wolf stands in (x,y,z) once the current turn's moves finish: its
    // destination while moving, its cell otherwise. Game checks this the frame the player
    // lands, so the catch registers even if the wolf's own move commits a frame later
    // (the two lerps accumulate dt slightly differently and can finish frames apart).
    public boolean endsTurnAt(int x, int y, int z) {
        if (dying || gridZ != z) {
            return false;
        }
        return moving ? endX == x && endY == y : gridX == x && gridY == y;
    }

    // A cell a wolf can stand on (ignoring other wolves): in bounds and open, with solid
    // ground beneath it (the wolf has no gravity, so it must not walk off a ledge), and
    // not the landing cell of a box that is mid-push.
    private boolean isWalkable(int x, int y) {
        // isWallAt as well as isSolidAt: a ramp is a wall but not solid (the player climbs
        // it rather than resting on it), and wolves can't pass through or climb ramps.
        // Goal tiles are off-limits too. (The solid check fails first for off-board cells,
        // so tileAt is only reached in bounds.)
        return !game.isSolidAt(x, y, gridZ) && !game.isWallAt(x, y, gridZ)
                && !(game.tileAt(x, y, gridZ) instanceof GoalTile)
                && game.isSolidAt(x, y, gridZ - 1)
                && !game.isBoxHeadingTo(x, y, gridZ);
    }

    // A cell the wolf may step into on its turn: walkable, and not already taken by
    // another wolf or a boar (where it stands or is headed).
    public boolean canMove(int x, int y) {
        if (!isWalkable(x, y)) {
            return false;
        }
        for (Wolf other : game.level().getWolves()) {
            if (other != this && other.claims(x, y, gridZ)) {
                return false;
            }
        }
        return game.boarAt(x, y, gridZ) == null;
    }

    // True if this wolf is standing in (x,y,z) or moving into it this turn. No other wolf
    // or pushed box may enter a claimed cell.
    public boolean claims(int x, int y, int z) {
        return !dying && gridZ == z && ((gridX == x && gridY == y) || (endX == x && endY == y));
    }
    /**
     * Starts the death fall. The wolf freezes wherever it is drawn (mid-step if it was
     * moving) and falls from there.
     */
    public void crush() {
        if (dying) {
            return;
        }
        dying = true;
        deathT = 0;
        moving = false;
        swapHit = false;
    }

    /**
     * Run over by a boar: the wolf leaves the game and plays its death animation where it
     * is drawn (mid-step if it was moving), facing the way it was.
     */
    public void trample() {
        if (dying) {
            return;
        }
        dying = true;
        trampled = true;
        moving = false;
        swapHit = false;
        setState(faced("DEATH"));
    }

    public boolean isDying() {
        return dying;
    }

    // True once the wolf can be removed: a trampled wolf's death animation has played; a
    // crushed wolf's death fall has carried the sprite a full tile below the panel's
    // bottom edge (the same test Game uses to end the player's death fall).
    public boolean deathFinished() {
        if (!dying) {
            return false;
        }
        if (trampled) {
            return deathAnimDone;
        }
        int[] screen = game.getPanel().spriteGridCoordsToPanelCoords(game.getCamera(), renderX, renderY, renderZ);
        return screen[1] + Player.deathYOff(deathT)
                >= game.getPanel().getHeight() + 32.0 * GamePanel.drawScale;
    }

    private boolean canSee(int x, int y, int z) {
        if (x != gridX && y != gridY || z != gridZ)
            return false;
        for (int i = 1; i < Math.abs(x - gridX); i++)
            if (game.isSolidAt(gridX + i * (int)Math.signum(x - gridX), gridY, gridZ))
                return false;
        for (int i = 1; i < Math.abs(y - gridY); i++)
            if (game.isSolidAt(gridX, gridY + i * (int)Math.signum(y - gridY), gridZ))
                return false;
        return true;
    }
    private int drawXOffset() {
        return -16 * GamePanel.drawScale;
    }
    private int drawYOffset() {
        return -16 * GamePanel.drawScale;
    }
    public void draw(Graphics g, GameContext ctx) {
        BufferedImage spritesheet = animationMap.get(state);
        if (spritesheet == null)
            throw new RuntimeException("WOLF ANIMATION SPRITESHEET NULL");

        // The wolf strips are not laid out on the fixed 32px grid the stag uses: each
        // frame's width is the strip width divided by its frame count, and its height
        // is the full strip height. Derive both from the loaded image so the frame box
        // is always exact.
        int frameW = spritesheet.getWidth() / numAnimationFramesMap.get(state);
        int frameH = spritesheet.getHeight();
        int scale = GamePanel.drawScale;

        int[] screen = game.getPanel().spriteGridCoordsToPanelCoords(game.getCamera(), renderX, renderY, renderZ);
        // Bottom-align the frame with the tile cell (the panel coords sit at the tile's
        // top-left in a spriteTileSize-tall cell), then draw at native aspect ratio.
        int drawX = screen[0] + drawXOffset();
        int drawY = screen[1] + drawYOffset();
        if (dying && !trampled) {
            drawX += Player.deathXOff(deathT);
            drawY += Player.deathYOff(deathT);
        }
        g.drawImage(spritesheet,
            drawX, drawY,
            drawX + frameW * scale, drawY + frameH * scale,
            frameNum * frameW, 0, (frameNum + 1) * frameW, frameH, game.getPanel());
    }

    // Continuous (render) position getters.
    public double getX() {
        return renderX;
    }
    public double getY() {
        return renderY;
    }
    public double getZ() {
        return renderZ;
    }
 
    // Integer grid (cell index) getters: the tile the wolf occupies.
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // Snaps the wolf to an absolute tile center. Useful for spawning and level setup.
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
        renderX = x;
        renderY = y;
        renderZ = z;
        endX = x;
        endY = y;
        moving = false;
        swapHit = false;
    }
    // Begins a one-cell move by (xo, yo) and faces the wolf that way, playing the walk
    // animation, or the bite animation if `bite`.
    private void setStateCharge(int xo, int yo, boolean bite) {
        startX = gridX;
        startY = gridY;
        endX = startX + xo;
        endY = startY + yo;
        moveT = 0;
        moving = true;
        if (bite) {
            startBite(xo, yo);
        } else {
            setState(State.valueOf("WALK_" + face(xo, yo)));
        }
    }
    // Bites without moving, facing the step (dx, dy) (toward where the player came from).
    private void biteInPlace(int dx, int dy) {
        startBite(Integer.signum(dx), Integer.signum(dy));
    }
    // Starts the bite animation facing the step (dx, dy). A bite always starts from its
    // first frame, even right after another bite.
    private void startBite(int dx, int dy) {
        state = State.valueOf("BITE_" + face(dx, dy));
        frameNum = 0;
        timeSinceLastFrameUpdate = 0;
    }
    // The face letter for a one-cell step: E for +x, W for -x, S for +y, N for -y.
    private static String face(int dx, int dy) {
        return dx > 0 ? "E" : dx < 0 ? "W" : dy > 0 ? "S" : "N";
    }
    private void snapRenderToGrid() {
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
    }
    // Switches animation, restarting it from the first frame if it actually changed (so
    // back-to-back steps keep the walk cycle going smoothly).
    private void setState(State next) {
        if (next != state) {
            state = next;
            frameNum = 0;
            timeSinceLastFrameUpdate = 0;
        }
    }
    // The state with the given action ("IDLE", "WALK", "HOWL", "BITE" or "DEATH") and the wolf's
    // current facing.
    private State faced(String action) {
        String name = state.name();
        return State.valueOf(action + name.substring(name.indexOf('_')));
    }
    private static boolean isBite(State state) {
        return state.name().startsWith("BITE_");
    }
    private static boolean isDeath(State state) {
        return state.name().startsWith("DEATH_");
    }
    // Howl, bite and death play once (howl and bite then return to idle); idle and walk
    // loop.
    private static boolean isOneShot(State state) {
        return isBite(state) || isDeath(state) || state.name().startsWith("HOWL_");
    }
    // The step the wolf is taking in `state`: its facing while walking or biting, {0, 0}
    // while idle or howling.
    public int[] getDir(State state) {
        String name = state.name();
        if (!name.startsWith("WALK_") && !name.startsWith("BITE_"))
            return new int[] {0, 0};
        switch (name.charAt(name.length() - 1)) {
            case 'N': return new int[] {0, -1};
            case 'E': return new int[] {1, 0};
            case 'S': return new int[] {0, 1};
            default:  return new int[] {-1, 0};
        }
    }
    public boolean isIdle() {
        return state == State.IDLE_N || state == State.IDLE_E || state == State.IDLE_S || state == State.IDLE_W;
    }
    public boolean isIdle(State state) {
        return state == State.IDLE_N || state == State.IDLE_E || state == State.IDLE_S || state == State.IDLE_W;
    }

    @Override
    public double zOrder(Game game) {
        return Drawable.depthKey(game, renderX, renderY, renderZ, true);
    }

    public String toString() {
        return String.format("state=%s frame=%d | (%d, %d, %d) | render=%.2f, %.2f, %.2f | sawPlayer=%b",
                state, frameNum, gridX, gridY, gridZ, renderX, renderY, renderZ, sawPlayer);
    }
}
