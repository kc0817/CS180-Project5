package main;

import java.util.ArrayList;
import java.util.HashMap;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

import misc.Drawable;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

public class Player implements Drawable {
    private static final double DEATH_A = .3;
    private static final double DEATH_K = 2000;
    private static final double DEATH_B = 200;
    // While dying, the sprite also spins about its center: DEATH_SPIN_ANGLE radians over
    // the first DEATH_SPIN_TIME seconds, then holds. Positive is clockwise on screen
    // (screen y points down, so a positive Java2D angle turns +x toward +y).
    private static final double DEATH_SPIN_TIME = 1.0;
    private static final double DEATH_SPIN_ANGLE = Math.PI;
    // One frame of a stag strip, in sheet px (frames sit side by side along the strip).
    private static final int FRAME_W = 32;
    private static final int FRAME_H = 41;

    public enum State {
        IDLE_W,
        IDLE_N,
        IDLE_E,
        IDLE_S,
        WALK_W,
        WALK_N,
        WALK_E,
        WALK_S
    }
    private State state;
    private int frameNum;

    // Idle animation. Normally only frames 0..IDLE_LOOP_END loop. Once the player has
    // stood still for more than IDLE_FIDGET_DELAY seconds, the next time the loop would
    // go past IDLE_LOOP_END it plays one of two longer parts instead, chosen 50/50:
    //   LONG:  carries on through frame IDLE_LONG_END, then back to 0.
    //   SHORT: jumps to IDLE_SHORT_START and plays to the strip's last frame, then back to 0.
    // When that part loops back to 0 the wait starts over: after another IDLE_FIDGET_DELAY
    // seconds of standing still a new part is chosen.
    private static final double IDLE_FIDGET_DELAY = .5;
    private static final int IDLE_LOOP_END = 2;
    private static final int IDLE_LONG_END = 20;
    private static final int IDLE_SHORT_START = 21;
    private enum IdleFidget { NONE, LONG, SHORT }
    private IdleFidget idleFidget = IdleFidget.NONE;
    // Seconds the player has stood still since they last moved or a fidget part ended.
    private double idleWait;
    private HashMap<State, Integer> numAnimationFramesMap;

    private Game game;
    // Now interpreted as tiles per second: the player crosses one tile in
    // 1/speed seconds, so a single lerp (tile -> adjacent tile) takes that long.
    public final double speed = 5;

    // Logical grid position: the cell the player occupies. These are integers,
    // so the player can only ever "live" on tile centers. While moving, the grid
    // coordinates already hold the FINAL destination cell; the continuous render
    // coordinates below lag behind as they walk the path toward that cell.
    private int gridX;
    private int gridY;
    private int gridZ;

    // Continuous world position used for rendering/collision. x/y sit at the
    // center of a tile (grid + 0.5) when the player is snapped; z is the integer
    // height. getX/getY/getZ return these.
    private double renderX;
    private double renderY;
    private double renderZ;

    // Extra SCREEN-space vertical offset applied when drawing, used by Game's death
    // animation (the player's WORLD render position is left untouched so camera/collision
    // stay put). 0 during normal play; positive drags the sprite down toward the bottom.
    private double deathLerpT;

    // Movement state. The player moves along a POLYLINE of waypoints expressed in
    // "grid-center space" (gp): render x/y == gp + 0.5, render z == gp z. A normal
    // hop/fall is a 2-waypoint (single-segment) path; a climb is a 4-waypoint
    // (3-segment) path. We walk the path at a constant tiles-per-second speed:
    // segment i has length |dX|+|dY|+|dZ| (Manhattan tile distance, matching the
    // old single-hop timing) and duration length/speed seconds. segT is progress
    // within the current segment; when it passes 1 we carry the overflow into the
    // next segment, and past the last waypoint we commit and stop.
    //
    // For a move toward -x or -y the LOGICAL commit is DEFERRED: gridX/Y/Z stay at
    // the source cell until the slide finishes (commit), instead of snapping to the
    // destination up front. This is the player's half of the "never share a cell"
    // rule with a pushed block (see Pushable): a -x/-y push slides the block toward
    // the cell the player is leaving, so both hold their source cells until the
    // chain commits together. deferred tracks that pending logical commit.
    private boolean moving;
    private boolean deferred;
    private double[][] path;     // path[i] = {gpX, gpY, gpZ}
    private double[] durations;  // durations[i] = seconds for segment i
    private int seg;
    private double segT;

    private double timeSinceLastFrameUpdate;
    private HashMap<State, BufferedImage> animationMap;


    public Player(Game game, int gridX, int gridY, int gridZ) {
        state = State.IDLE_N;
        numAnimationFramesMap = new HashMap<>();
        numAnimationFramesMap.put(State.IDLE_W, 26);
        numAnimationFramesMap.put(State.IDLE_N, 26);
        numAnimationFramesMap.put(State.IDLE_E, 26);
        numAnimationFramesMap.put(State.IDLE_S, 26);
        numAnimationFramesMap.put(State.WALK_W, 11);
        numAnimationFramesMap.put(State.WALK_N, 11);
        numAnimationFramesMap.put(State.WALK_E, 11);
        numAnimationFramesMap.put(State.WALK_S, 11);
        this.game = game;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        // Snap the render position to the center of the starting cell.
        this.renderX = gridX;
        this.renderY = gridY;
        this.renderZ = gridZ;
        this.moving = false;

        animationMap = new HashMap<State, BufferedImage>();
        try {
            String stagPath = "assets/stag/";
            animationMap.put(State.IDLE_W, 
                ImageIO.read(new File(stagPath + "NW_idle.png")));
            animationMap.put(State.IDLE_N, 
                ImageIO.read(new File(stagPath + "NE_idle.png")));
            animationMap.put(State.IDLE_E, 
                ImageIO.read(new File(stagPath + "SE_idle.png")));
            animationMap.put(State.IDLE_S, 
                ImageIO.read(new File(stagPath + "SW_idle.png")));
            
            animationMap.put(State.WALK_W, 
                ImageIO.read(new File(stagPath + "NW_walk.png")));
            animationMap.put(State.WALK_N, 
                ImageIO.read(new File(stagPath + "NE_walk.png")));
            animationMap.put(State.WALK_E, 
                ImageIO.read(new File(stagPath + "SE_walk.png")));
            animationMap.put(State.WALK_S, 
                ImageIO.read(new File(stagPath + "SW_walk.png")));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read tileSpritesheet: assets/tileSpritesheet.png", e);
        }
    }

    // Advances the current move (if any) by this frame's dt. The player only ever
    // moves tile-to-tile (or, for a climb, along its fixed path): Game decides when
    // a NEW move may begin (after resolving collision, pushing, or a climb) and
    // calls startHop/startFall/startClimb; this just walks the in-progress path and
    // snaps onto the destination tile center when it finishes. Chaining moves while
    // a key is held is Game's job, re-checked next frame once isBusy() is false.
    public void update() {
        if (moving) {
            idleWait = 0;
            idleFidget = IdleFidget.NONE;
        } else {
            idleWait += game.getDt();
        }
        updateAnimationState();
        if (!moving) {
            setStateIdle();
            return;
        }
        segT += game.getDt() / durations[seg];
        // A segment can finish "early" within a frame; carry the leftover time into
        // the next segment so the whole path stays constant-speed and exact.
        while (segT >= 1.0) {
            double over = (segT - 1.0) * durations[seg];
            seg++;
            if (seg >= path.length - 1) {
                commit();
                return;
            }
            segT = durations[seg] > 0 ? over / durations[seg] : 1.0;
        }
        applyRender();
    }
    public State getState() {
        return state;
    }
    private void updateAnimationState() {
        timeSinceLastFrameUpdate += game.getDt();
        if (timeSinceLastFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceLastFrameUpdate -= GamePanel.ANIMATION_DT;
            frameNum = isIdleState() ? nextIdleFrame() : (frameNum + 1) % numAnimationFramesMap.get(state);
        }
    }
    private boolean isIdleState() {
        return state == State.IDLE_W || state == State.IDLE_N
            || state == State.IDLE_E || state == State.IDLE_S;
    }
    // The idle frame after frameNum (see IDLE_FIDGET_DELAY).
    private int nextIdleFrame() {
        int lastFrame = numAnimationFramesMap.get(state) - 1;
        switch (idleFidget) {
            case LONG:
                if (frameNum >= IDLE_LONG_END) {
                    return endIdleFidget();
                }
                return frameNum + 1;
            case SHORT:
                if (frameNum >= lastFrame) {
                    return endIdleFidget();
                }
                return frameNum + 1;
            default:
                if (frameNum < IDLE_LOOP_END) {
                    return frameNum + 1;
                }
                if (idleWait > IDLE_FIDGET_DELAY) {
                    if (Math.random() < 0.5) {
                        idleFidget = IdleFidget.LONG;
                        return IDLE_LOOP_END + 1;
                    }
                    idleFidget = IdleFidget.SHORT;
                    return IDLE_SHORT_START;
                }
                return 0;
        }
    }
    // A fidget part has finished: back to the short loop, and the wait starts over.
    private int endIdleFidget() {
        idleFidget = IdleFidget.NONE;
        idleWait = 0;
        return 0;
    }
    private void setStateWalk(int inputX, int inputY) {
        State prevState = state;
        if (inputX == -1)
            state = State.WALK_W;
        else if (inputY == -1)
            state = State.WALK_N;
        else if (inputX == 1)
            state = State.WALK_E;
        else if (inputY == 1)
            state = State.WALK_S;
        if (prevState != state)
            frameNum = 0;
    }
    private void setStateIdle() {
        State prevState = state;
        if (state == State.WALK_W)
            state = State.IDLE_W;
        else if (state == State.WALK_N)
            state = State.IDLE_N;
        else if (state == State.WALK_E)
            state = State.IDLE_E;
        else if (state == State.WALK_S)
            state = State.IDLE_S;
        
        if (prevState != state)
            frameNum = 0;
    }
    public int getDeathYOff() {
        return deathYOff(deathLerpT);
    }

    // The death fall in screen px, t seconds after death: a short hop up, then a parabolic
    // drop, drifting right. Static so a dying Wolf plays the exact same arc.
    public static int deathXOff(double t) {
        return (int) Math.round(DEATH_B * t);
    }
    public static int deathYOff(double t) {
        return (int) Math.round(DEATH_K * Math.pow(t - DEATH_A, 2) - DEATH_K * DEATH_A * DEATH_A);
    }
    public void draw(Graphics g, GameContext ctx) {
        BufferedImage spritesheet = animationMap.get(state);
        if (spritesheet == null)
            throw new RuntimeException("PLAYER ANIMATION SPRITESHEET NULL");
        int[] playerScreenCoords = game.getPanel().spriteGridCoordsToPanelCoords(game.getCamera(), renderX, renderY, renderZ);
        playerScreenCoords[1] -= 5; // because the stag height is 41 and the grid height is 32
        playerScreenCoords[0] += deathXOff(deathLerpT);
        playerScreenCoords[1] += getDeathYOff();
        int s = GamePanel.spriteSpan(GamePanel.spriteTileSize);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // The death spin (0 while alive), about the center of the drawn sprite box.
            double spin = Math.min(1.0, deathLerpT / DEATH_SPIN_TIME) * DEATH_SPIN_ANGLE;
            if (spin == 0) {
                g2.drawImage(spritesheet,
                    playerScreenCoords[0], playerScreenCoords[1],
                    playerScreenCoords[0] + s, playerScreenCoords[1] + s,
                    frameNum * FRAME_W, 0, (frameNum + 1) * FRAME_W, FRAME_H, game.getPanel());
            } else {
                // A rotated drawImage with a source rectangle samples pixels just outside
                // it, so the neighbouring frames of the strip bleed in. Rotate a copy of
                // the current frame on its own instead, which has nothing around it.
                BufferedImage frame = new BufferedImage(FRAME_W, FRAME_H, BufferedImage.TYPE_INT_ARGB);
                Graphics2D fg = frame.createGraphics();
                fg.drawImage(spritesheet, 0, 0, FRAME_W, FRAME_H,
                    frameNum * FRAME_W, 0, (frameNum + 1) * FRAME_W, FRAME_H, null);
                fg.dispose();
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g2.rotate(spin, playerScreenCoords[0] + s / 2.0, playerScreenCoords[1] + s / 2.0);
                g2.drawImage(frame, playerScreenCoords[0], playerScreenCoords[1], s, s,
                    game.getPanel());
            }
        } finally {
            g2.dispose();
        }
    }

    // True while the player is mid-move (its render position is between tiles, or
    // traversing a climb path). Game blocks new moves and gravity while busy.
    public boolean isBusy() {
        return moving;
    }

    // Begins a hop along exactly ONE axis by a signed unit (ax, ay, az). Game
    // calls this only when the player is idle and the destination tile is legal
    // (collision and any push are already resolved).
    //
    // A horizontal move toward -x or -y is DEFERRED: the player's logical cell
    // stays at the source until the slide ends (see beginPath/commit), matching the
    // deferred block push so the player never shares a cell with a block sliding
    // into the cell it is leaving. +x/+y hops and vertical hops commit up front.
    public void startHop(int ax, int ay, int az) {
        if (moving) {
            return; // already moving; Game only calls this when idle
        }
        setStateWalk(ax, ay);
        boolean defer = az == 0 && (ax < 0 || ay < 0);
        beginPath(new double[][] {
            {gridX, gridY, gridZ},
            {gridX + ax, gridY + ay, gridZ + az},
        }, defer);
    }

    // Begins a vertical fall of dropTiles cells straight down (negative z). The
    // gridZ snaps to the landing cell at path start; renderZ lerps downward at the
    // same constant speed as a hop, so the whole fall takes dropTiles/speed seconds.
    // Game only calls this when the player is idle and has computed a legal landing.
    public void startFall(int dropTiles) {
        if (moving || dropTiles <= 0) {
            return;
        }
        beginPath(new double[][] {
            {gridX, gridY, gridZ},
            {gridX, gridY, gridZ - dropTiles},
        }, false);
    }

    /**
     * Begins a climb/teleport onto the climbable tile adjacent to the player in the
     * entry direction (ex, ey) (exactly one of them a nonzero unit). The player is
     * at cell (gridX, gridY, gridZ); the climbable occupies the cell in front of it,
     * and teleports by (tx, ty, tz). The visual path is the three segments the
     * design specifies, giving the illusion of actually walking over and climbing:
     *
     * ex and ey are the input movement directions
     * tx, ty, and tz are the teleport offsets
     */
    public void startClimb(int ex, int ey, int tx, int ty, int tz) {
        if (moving) {
            return;
        }

        setStateWalk(ex, ey);

        double px = gridX, py = gridY, pz = gridZ;
        double halfX = 0.5 * ex, halfY = 0.5 * ey;
        beginPath(new double[][] {
            {px, py, pz},
            {px + halfX, py + halfY, pz},
            {px + halfX + tx, py + halfY + ty, pz + tz},
            {px + 2 * halfX + tx, py + 2 * halfY + ty, pz + tz},
        }, false);
    }

    // Installs a polyline of waypoints (in grid-center space), computes each
    // segment's duration, and begins walking the path. When NOT deferred it also
    // snaps the logical grid to the final waypoint up front (collision/gravity/
    // rendering immediately see the destination). When deferred (a -x/-y hop) the
    // logical grid is left at the SOURCE; commit() finalizes it to the destination
    // once the slide ends, so the player and a block sliding into its old cell
    // never occupy the same cell mid-move. The render path always ends at the
    // destination, so the player still visually walks there either way.
    private void beginPath(double[][] wp, boolean defer) {
        path = wp;
        deferred = defer;
        double[] last = wp[wp.length - 1];
        if (!defer) {
            // The final waypoint is always an integer cell (a tile center).
            gridX = (int) Math.round(last[0]);
            gridY = (int) Math.round(last[1]);
            gridZ = (int) Math.round(last[2]);
        }

        durations = new double[wp.length - 1];
        for (int i = 0; i < durations.length; i++) {
            double dx = Math.abs(wp[i + 1][0] - wp[i][0]);
            double dy = Math.abs(wp[i + 1][1] - wp[i][1]);
            double dz = Math.abs(wp[i + 1][2] - wp[i][2]);
            durations[i] = (dx + dy + dz) / speed;
        }
        seg = 0;
        segT = 0;
        moving = true;
        // Zero-length leading segment would divide by zero; skip straight past it.
        while (seg < durations.length && durations[seg] <= 0) {
            seg++;
        }
        applyRender();
    }

    // Sets the continuous render position to the point along the current segment at
    // progress segT. x/y land on tile centers (gp + 0.5); z is the height.
    private void applyRender() {
        if (seg >= path.length - 1) {
            return; // path exhausted; commit already handled the snap
        }
        double[] a = path[seg];
        double[] b = path[seg + 1];
        renderX = (a[0] + (b[0] - a[0]) * segT);
        renderY = (a[1] + (b[1] - a[1]) * segT);
        renderZ = a[2] + (b[2] - a[2]) * segT;
    }

    // Ends the current move: snap the render position exactly onto the destination
    // tile center and clear the moving flag. For a DEFERRED move the logical grid
    // was still sitting at the source, so commit it to the destination now (the
    // last waypoint), in lockstep with the block chain Game commits this same frame.
    private void commit() {
        if (deferred) {
            double[] last = path[path.length - 1];
            gridX = (int) Math.round(last[0]);
            gridY = (int) Math.round(last[1]);
            gridZ = (int) Math.round(last[2]);
            deferred = false;
        }
        moving = false;
        seg = 0;
        segT = 0;
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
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

    // The cell the current move ends in (the current cell when idle). Unlike the grid
    // getters this is right for a deferred -x/-y hop too, whose grid still holds the source.
    public int[] getDestination() {
        if (!moving) {
            return new int[] {gridX, gridY, gridZ};
        }
        double[] last = path[path.length - 1];
        return new int[] {
            (int) Math.round(last[0]), (int) Math.round(last[1]), (int) Math.round(last[2])
        };
    }

    // Integer grid (cell index) getters: the tile the player occupies / is
    // heading toward.
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // Snaps the player to an absolute tile center, canceling any move in
    // progress. Useful for spawning and level transitions.
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
        moving = false;
        seg = 0;
        segT = 0;
        renderX = x;
        renderY = y;
        renderZ = z;
        // A fresh level start always begins with the player fully on-screen: zero the
        // death-fall lerp so no leftover arc offset carries into the new level.
        deathLerpT = 0;
    }

    // Sets the screen-space vertical death-fall offset applied in draw(). Game drives this
    // each PLAYER_DYING frame and resets it to 0 on respawn/start.
    public void setDeathLerpT(double t) {
        this.deathLerpT = t;
    }

    @Override
    public double zOrder(Game game) {
        return Drawable.depthKey(game, renderX, renderY, renderZ, true);
    }


    public String toString() {
        return String.format("state=%s | (%d, %d, %d) | render=%.2f, %.2f, %.2f",
                state, gridX, gridY, gridZ, renderX, renderY, renderZ);
    }
}
