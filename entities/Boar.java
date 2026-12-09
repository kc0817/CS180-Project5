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
 * A turn-based enemy. The boar never moves on its own clock: every time the player starts
 * a move, Game calls {@link #takeTurn} and the boar steps one cell, animating at the
 * player's speed so both finish together. It chases the player along a shortest path
 * (breadth-first search over the cells a boar can stand on) when the player is within
 * {@link #chaseRadius} steps, and wanders randomly otherwise.
 */
public class Boar implements Drawable {
    public static final int idleRadius = 2; // currently ignored by movement
    // How close the player must be for the boar to chase, in path steps (cells the boar
    // would actually walk, around walls), not straight-line distance.
    public static final int chaseRadius = 10;

    // The four steps a boar can take on a turn: +x, -x, +y, -y.
    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    // Mirrors Player.State, except the moving animation is named CHARGE rather than
    // WALK. The four cardinal faces map to the boar spritesheet orientations exactly
    // as the player's do: W -> NW, N -> NE, E -> SE, S -> SW.
    public enum State {
        IDLE_W,
        IDLE_N,
        IDLE_E,
        IDLE_S,
        CHARGE_W,
        CHARGE_N,
        CHARGE_E,
        CHARGE_S
    }
    private State state;
    private int frameNum;
    private HashMap<State, Integer> numAnimationFramesMap;

    private Game game;

    // Logical grid position: the cell the boar occupies. These are integers, so the
    // boar can only ever "live" on tile centers.
    private int gridX;
    private int gridY;
    private int gridZ;

    // The current one-cell move: render lerps (startX,startY) -> (endX,endY) as moveT goes
    // 0 -> 1. The logical grid stays on the start cell until the move ends; endX/endY is
    // the cell the boar is headed to (equal to the grid cell when idle), which other boars
    // treat as taken when picking their own move.
    private int startX, endX;
    private int startY, endY;
    private boolean moving;
    private double moveT;
    // Set when this turn's move swaps cells with the player's move (each walks into the
    // other's cell): they pass through each other, so it counts as a hit at the midpoint.
    private boolean swapHit;

    // Crushed by a falling box: the boar plays the player's death fall (Player.deathXOff /
    // deathYOff, in screen space) from where it was hit, takes no part in the game while
    // falling (no turns, no hits, claims no cells), and Game removes it once it has
    // dropped out of the bottom of the panel.
    private boolean dying;
    private double deathT;

    // the spawn coordinate (so the boar doesn't stray from this area)
    private int sourceX, sourceY, sourceZ;

    // Continuous world position used for rendering/z-ordering. x/y sit at the center
    // of a tile (grid + 0.5) when snapped; z is the integer height. getX/getY/getZ
    // return these. For now they simply track the grid position (no movement).
    private double renderX;
    private double renderY;
    private double renderZ;

    private double timeSinceLastFrameUpdate;
    private HashMap<State, BufferedImage> animationMap;

    public Boar(Game game, int gridX, int gridY, int gridZ) {
        this.game = game;
        state = State.IDLE_S;
        numAnimationFramesMap = new HashMap<>();
        // The boar idle strips hold 7 frames and the run strips hold 4.
        numAnimationFramesMap.put(State.IDLE_W, 7);
        numAnimationFramesMap.put(State.IDLE_N, 7);
        numAnimationFramesMap.put(State.IDLE_E, 7);
        numAnimationFramesMap.put(State.IDLE_S, 7);
        numAnimationFramesMap.put(State.CHARGE_W, 4);
        numAnimationFramesMap.put(State.CHARGE_N, 4);
        numAnimationFramesMap.put(State.CHARGE_E, 4);
        numAnimationFramesMap.put(State.CHARGE_S, 4);
        
        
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
            String boarPath = "assets/boar/";
            animationMap.put(State.IDLE_W,
                ImageIO.read(new File(boarPath + "boar_NW_idle_strip.png")));
            animationMap.put(State.IDLE_N,
                ImageIO.read(new File(boarPath + "boar_NE_idle_strip.png")));
            animationMap.put(State.IDLE_E,
                ImageIO.read(new File(boarPath + "boar_SE_idle_strip.png")));
            animationMap.put(State.IDLE_S,
                ImageIO.read(new File(boarPath + "boar_SW_idle_strip.png")));

            animationMap.put(State.CHARGE_W,
                ImageIO.read(new File(boarPath + "boar_NW_run_strip.png")));
            animationMap.put(State.CHARGE_N,
                ImageIO.read(new File(boarPath + "boar_NE_run_strip.png")));
            animationMap.put(State.CHARGE_E,
                ImageIO.read(new File(boarPath + "boar_SE_run_strip.png")));
            animationMap.put(State.CHARGE_S,
                ImageIO.read(new File(boarPath + "boar_SW_run_strip.png")));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read boar spritesheets: assets/boar/", e);
        }
    }

    // Advances the in-progress move (if any) at the player's speed, one tile per
    // 1/speed seconds, then commits onto the destination cell. Also ticks the animation.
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
                setStateIdle(); // also snaps render onto the grid cell
            } else {
                renderX = startX + (endX - startX) * moveT;
                renderY = startY + (endY - startY) * moveT;
            }
        }
        updateAnimationState();
    }

    /**
     * The boar's turn, taken the moment the player starts a move from {@code playerFrom}
     * to {@code playerTo} (each {x, y, z}). The boar heads for {@code playerTo}, where the
     * player will be when this turn's moves finish: it takes one step along a shortest
     * path there. If the player is unreachable or farther than chaseRadius steps, it
     * wanders one step in a random legal direction instead; if it has no useful step at
     * all, it stays put this turn. Exception: on a ramp move (the player changes height)
     * a boar already standing on the landing cell steps off it instead of waiting there.
     */
    public void takeTurn(int[] playerFrom, int[] playerTo) {
        if (moving || dying) {
            return;
        }
        // A ramp move (climb or descent, so the player changes height) whose landing cell
        // this boar is standing on: the boar steps off it to a random open neighbour
        // instead of waiting there for the player. If it is boxed in it stays, and the
        // player lands on it. (Walking into a boar on flat ground still kills.)
        boolean rampMove = playerFrom[2] != playerTo[2];
        boolean onLanding = gridX == playerTo[0] && gridY == playerTo[1] && gridZ == playerTo[2];
        int[] d;
        if (rampMove && onLanding) {
            d = randomStep();
        } else {
            d = chaseStep(playerTo);
            if (d == null) {
                d = randomStep();
            }
        }
        if (d == null || (d[0] == 0 && d[1] == 0)) {
            return;
        }
        setStateCharge(d[0], d[1]);
        swapHit = endX == playerFrom[0] && endY == playerFrom[1] && gridZ == playerFrom[2]
                && playerTo[0] == gridX && playerTo[1] == gridY && playerTo[2] == gridZ;
    }

    // One step toward `target` ({x, y, z}) along a shortest path. Returns null if the target
    // can't be reached from here within chaseRadius steps (wander instead), or {0, 0} if it
    // can but every step that gets closer is blocked by another boar right now (wait this
    // turn). Ties between equally short routes are broken randomly so several boars don't
    // all follow one line.
    private int[] chaseStep(int[] target) {
        if (target[2] != gridZ) {
            return null; // boars can't change height, so another layer is unreachable
        }
        int[][] dist = distancesTo(target[0], target[1]);
        int here = dist[gridX][gridY];
        if (here < 0 || here > chaseRadius) {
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

    // Breadth-first search outward from (tx, ty) on the boar's layer, across every cell a
    // boar can stand on. dist[x][y] is the number of steps from (x, y) to the target, or -1
    // if (x, y) can't reach it. Every step costs the same, so BFS distances are shortest
    // paths. Other boars are ignored here: they move every turn, so they only block the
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

    // One step in a random direction the boar can move to, or null if it is boxed in.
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

    private void updateAnimationState() {
        timeSinceLastFrameUpdate += game.getDt();
        if (timeSinceLastFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceLastFrameUpdate -= GamePanel.ANIMATION_DT;
            frameNum = (frameNum + 1) % numAnimationFramesMap.get(state);
        }
    }
    // Turn-based collision: the boar and the player collide if they swap cells this turn
    // (at the midpoint, where they meet), or once both have finished moving and stand in
    // the same cell (both walked into the same cell, or the player walked into a boar that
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
    // True if this boar stands in (x,y,z) once the current turn's moves finish: its
    // destination while moving, its cell otherwise. Game checks this the frame the player
    // lands, so the catch registers even if the boar's own move commits a frame later
    // (the two lerps accumulate dt slightly differently and can finish frames apart).
    public boolean endsTurnAt(int x, int y, int z) {
        if (dying || gridZ != z) {
            return false;
        }
        return moving ? endX == x && endY == y : gridX == x && gridY == y;
    }

    // A cell a boar can stand on (ignoring other boars): in bounds and open, with solid
    // ground beneath it (the boar has no gravity, so it must not walk off a ledge), and
    // not the landing cell of a box that is mid-push.
    private boolean isWalkable(int x, int y) {
        // isWallAt as well as isSolidAt: a ramp is a wall but not solid (the player climbs
        // it rather than resting on it), and boars can't pass through or climb ramps.
        // Goal tiles are off-limits too. (The solid check fails first for off-board cells,
        // so tileAt is only reached in bounds.)
        return !game.isSolidAt(x, y, gridZ) && !game.isWallAt(x, y, gridZ)
                && !(game.tileAt(x, y, gridZ) instanceof GoalTile)
                && game.isSolidAt(x, y, gridZ - 1)
                && !game.isBoxHeadingTo(x, y, gridZ);
    }

    // A cell the boar may step into on its turn: walkable, and not already taken by
    // another boar (where it stands or is headed).
    public boolean canMove(int x, int y) {
        if (!isWalkable(x, y)) {
            return false;
        }
        for (Boar other : game.level().getBoars()) {
            if (other != this && other.claims(x, y, gridZ)) {
                return false;
            }
        }
        return true;
    }

    // True if this boar is standing in (x,y,z) or moving into it this turn. No other boar
    // or pushed box may enter a claimed cell.
    public boolean claims(int x, int y, int z) {
        return !dying && gridZ == z && ((gridX == x && gridY == y) || (endX == x && endY == y));
    }
    /**
     * Starts the death fall. The boar freezes wherever it is drawn (mid-step if it was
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

    public boolean isDying() {
        return dying;
    }

    // True once the death fall has carried the sprite a full tile below the panel's bottom
    // edge (the same test Game uses to end the player's death fall).
    public boolean deathFinished() {
        if (!dying) {
            return false;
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
        return GamePanel.drawScale * -4;
        // return GamePanel.drawScale * (
        //     state == State.IDLE_E || state == State.CHARGE_E ? -2 : 
        //     state == State.IDLE_S || state == State.CHARGE_S ? -6 : 
        //     state == State.IDLE_W || state == State.CHARGE_W ? -6 : 0);
    }
    private int drawYOffset() {
        // return GamePanel.drawScale * (
        //     state == State.IDLE_E || state == State.CHARGE_E ? -1 : 
        //     state == State.IDLE_S || state == State.CHARGE_S ? -2 : 0);
        return GamePanel.drawScale * -1;
    }
    public void draw(Graphics g, GameContext ctx) {
        BufferedImage spritesheet = animationMap.get(state);
        if (spritesheet == null)
            throw new RuntimeException("BOAR ANIMATION SPRITESHEET NULL");

        // The boar strips are not laid out on the fixed 32px grid the stag uses: each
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
        int drawY = screen[1] + (GamePanel.spriteTileSize - frameH) * scale + drawYOffset();
        if (dying) {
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
 
    // Integer grid (cell index) getters: the tile the boar occupies.
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // Snaps the boar to an absolute tile center. Useful for spawning and level setup.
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
    // Begins a one-cell move by (xo, yo) and faces the boar that way.
    private void setStateCharge(int xo, int yo) {
        startX = gridX;
        startY = gridY;
        endX = startX + xo;
        endY = startY + yo;
        moveT = 0;
        moving = true;
        if (xo > 0) {
            state = State.CHARGE_E;
        } else if (xo < 0) {
            state = State.CHARGE_W;
        } else if (yo > 0) {
            state = State.CHARGE_S;
        } else if (yo < 0) {
            state = State.CHARGE_N;
        }
    }
    private void setStateIdle() {
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
        switch (state) {
            case CHARGE_N:
                state = State.IDLE_N;
                break;
            case CHARGE_E:
                state = State.IDLE_E;
                break;
            case CHARGE_S:
                state = State.IDLE_S;
                break;
            case CHARGE_W:
                state = State.IDLE_W;
                break;
            default:
                break;
        }
    }
    public int[] getDir(State state) {
        if (isIdle(state))
            return new int[] {0, 0};
        if (state == State.CHARGE_N)
            return new int[] {0, -1};
        if (state == State.CHARGE_E)
            return new int[] {1, 0};
        if (state == State.CHARGE_S)    
            return new int[] {0, 1};
        return new int[] {-1, 0};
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
        return String.format("state=%s | (%d, %d, %d) | render=%.2f, %.2f, %.2f",
                state, gridX, gridY, gridZ, renderX, renderY, renderZ);
    }
}
