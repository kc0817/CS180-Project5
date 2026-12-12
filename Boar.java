
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.awt.Graphics;


/**
 * A turn-based enemy that patrols a fixed route. Like the wolf it never moves on its own
 * clock: every time the player starts a move, Game calls {@link #takeTurn} and the boar
 * steps one cell along its path, animating at the player's speed so both finish together.
 *
 * <p>The path is a list of CORNER points ({x, y}) on a single z level. The boar spawns on
 * the first point and walks in a straight line toward the next one, one cell per turn;
 * after the last point it heads back to the first, looping forever. Consecutive points
 * (including last -> first) must therefore share an x or a y. If the next cell is blocked
 * (a box, a wolf, another boar, a wall, or a gap in the floor) the boar turns around and
 * walks the route the other way; if both ways are blocked it waits.
 *
 * <p>The player dies if it ends a turn on the boar's cell, or if the two swap cells.
 */
public class Boar implements Drawable {
    // Two animations, walk and idle, each with the four cardinal faces. They map to the
    // boar spritesheet orientations as the player's do: W -> NW, N -> NE, E -> SE, S -> SW.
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
    private HashMap<State, Integer> numAnimationFramesMap;

    private Game game;

    // The patrol route's corner points, each {x, y}, all on layer gridZ.
    private final ArrayList<int[]> path;
    // Index into path of the corner the boar is currently walking toward.
    private int target;
    // +1 walks the path in list order, -1 walks it backwards (after turning around).
    private int dir = 1;

    // Logical grid position: the cell the boar occupies. Boars never change height.
    private int gridX;
    private int gridY;
    private final int gridZ;

    // The current one-cell move: render lerps (startX,startY) -> (endX,endY) as moveT goes
    // 0 -> 1. The logical grid stays on the start cell until the move ends; endX/endY is
    // the cell the boar is headed to (equal to the grid cell when idle), which wolves and
    // other boars treat as taken.
    private int startX, endX;
    private int startY, endY;
    private boolean moving;
    private double moveT;
    // Set when this turn's move swaps cells with the player's move: they pass through each
    // other, so it counts as a hit at the midpoint.
    private boolean swapHit;
    // True for the one frame in which a swapping move (swapHit) finished. At a low frame
    // rate a whole move can pass in a single frame, skipping the midpoint check in
    // hitPlayer, so the hit is reported when the move ends instead. Cleared every update.
    private boolean swapFinished;

    // Crushed by a falling box: same death fall as the wolf (see Wolf.crush).
    private boolean dying;
    private double deathT;

    // Continuous world position used for rendering/z-ordering.
    private double renderX;
    private double renderY;
    private double renderZ;

    private double timeSinceLastFrameUpdate;
    private HashMap<State, BufferedImage> animationMap;

    /**
     * @param game the running game
     * @param path the patrol route's corner points, each {x, y}; the boar spawns on the
     *             first. Consecutive points (and the last and first) must share an x or a y.
     * @param z    the layer the boar walks on
     */
    public Boar(Game game, List<int[]> path, int z) {
        if (path == null || path.isEmpty()) {
            throw new IllegalArgumentException("Boar path needs at least one point");
        }
        this.path = new ArrayList<>();
        for (int[] p : path) {
            if (p == null || p.length != 2) {
                throw new IllegalArgumentException("Boar path points must be {x, y}");
            }
            this.path.add(new int[] {p[0], p[1]});
        }
        for (int i = 0; i < this.path.size(); i++) {
            int[] a = this.path.get(i);
            int[] b = this.path.get((i + 1) % this.path.size());
            if (a[0] != b[0] && a[1] != b[1]) {
                throw new IllegalArgumentException("Boar path points (" + a[0] + "," + a[1]
                        + ") and (" + b[0] + "," + b[1]
                        + ") must share an x or a y (the path loops from the last point to the first)");
            }
        }

        this.game = game;
        numAnimationFramesMap = new HashMap<>();
        // The boar idle strips hold 7 frames and the run strips hold 4.
        numAnimationFramesMap.put(State.IDLE_W, 7);
        numAnimationFramesMap.put(State.IDLE_N, 7);
        numAnimationFramesMap.put(State.IDLE_E, 7);
        numAnimationFramesMap.put(State.IDLE_S, 7);
        numAnimationFramesMap.put(State.WALK_W, 4);
        numAnimationFramesMap.put(State.WALK_N, 4);
        numAnimationFramesMap.put(State.WALK_E, 4);
        numAnimationFramesMap.put(State.WALK_S, 4);

        int[] spawn = this.path.get(0);
        gridX = spawn[0];
        gridY = spawn[1];
        gridZ = z;
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
        endX = gridX;
        endY = gridY;
        target = 0;

        // Face the first leg of the route.
        state = State.IDLE_S;
        int[] d = nextStep();
        if (d != null) {
            state = idleFacing(d[0], d[1]);
        }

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

            animationMap.put(State.WALK_W,
                ImageIO.read(new File(boarPath + "boar_NW_run_strip.png")));
            animationMap.put(State.WALK_N,
                ImageIO.read(new File(boarPath + "boar_NE_run_strip.png")));
            animationMap.put(State.WALK_E,
                ImageIO.read(new File(boarPath + "boar_SE_run_strip.png")));
            animationMap.put(State.WALK_S,
                ImageIO.read(new File(boarPath + "boar_SW_run_strip.png")));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read boar spritesheets: assets/boar/", e);
        }
    }

    // Advances the in-progress move (if any) at the player's speed, one tile per
    // 1/speed seconds, then commits onto the destination cell. Also ticks the animation.
    public void update() {
        swapFinished = false;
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
                swapFinished = swapHit;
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
     * to {@code playerTo} (each {x, y, z}). The boar steps one cell along its route. If
     * that cell is blocked it turns around and steps the other way instead; if that is
     * blocked too it waits (still facing the new way) and tries again next turn. The
     * player never blocks it: walking into the player is how it kills.
     */
    public void takeTurn(int[] playerFrom, int[] playerTo) {
        if (moving || dying) {
            return;
        }
        int[] d = nextStep();
        if (d == null) {
            return; // a one-point path (or every point the same cell): stand guard
        }
        if (!canMove(gridX + d[0], gridY + d[1])) {
            turnAround();
            d = nextStep();
            if (d == null || !canMove(gridX + d[0], gridY + d[1])) {
                if (d != null) {
                    state = idleFacing(d[0], d[1]);
                }
                return;
            }
        }
        setStateWalk(d[0], d[1]);
        swapHit = endX == playerFrom[0] && endY == playerFrom[1] && gridZ == playerFrom[2]
                && playerTo[0] == gridX && playerTo[1] == gridY && playerTo[2] == gridZ;
    }

    // The one-cell step {dx, dy} toward the current target corner. If the boar is already
    // standing on that corner, the target first moves on to the next corner in the current
    // direction (skipping repeated points). Null if every point is the boar's own cell.
    public int[] nextStep() {
        int n = path.size();
        for (int i = 0; i < n && atTarget(); i++) {
            target = Math.floorMod(target + dir, n);
        }
        if (atTarget()) {
            return null;
        }
        int[] t = path.get(target);
        return new int[] {Integer.signum(t[0] - gridX), Integer.signum(t[1] - gridY)};
    }

    private boolean atTarget() {
        int[] t = path.get(target);
        return t[0] == gridX && t[1] == gridY;
    }

    // Reverses along the route: the new target is the corner the boar was walking away
    // from. The boar always stands on the straight leg between those two corners.
    private void turnAround() {
        int previous = Math.floorMod(target - dir, path.size());
        dir = -dir;
        target = previous;
    }

    // A cell the boar may step into: open, not a ramp, with solid ground beneath, not the
    // landing cell of a box mid-push, and not claimed by another boar. A wolf doesn't
    // block it: the boar runs the wolf over (see tramples).
    // (isSolidAt treats off-board cells as solid, so those are ruled out too.)
    public boolean canMove(int x, int y) {
        if (game.isSolidAt(x, y, gridZ) || game.isWallAt(x, y, gridZ)
                || !game.isSolidAt(x, y, gridZ - 1)
                || game.isBoxHeadingTo(x, y, gridZ)) {
            return false;
        }
        for (Boar other : game.level().getBoars()) {
            if (other != this && other.claims(x, y, gridZ)) {
                return false;
            }
        }
        return true;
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
    // the same cell (the player walked onto the boar's cell, or the boar walked onto the
    // player's).
    public boolean hitPlayer() {
        if (dying) {
            return false;
        }
        if (swapHit && moving && moveT >= 0.5 || swapFinished) {
            return true;
        }
        Player p = game.player();
        return !moving && !p.isBusy()
                && gridX == p.getGridX() && gridY == p.getGridY() && gridZ == p.getGridZ();
    }

    // True if this boar runs over wolf `w`: it is past the midpoint of a step into the
    // cell where the wolf will be once this turn's moves finish (the wolf standing there,
    // or walking into it too). A wolf walking out of that cell escapes.
    public boolean tramples(Wolf w) {
        if (dying || !moving || moveT < 0.5) {
            return false;
        }
        return w.endsTurnAt(endX, endY, gridZ);
    }

    // True if this boar stands in (x,y,z) once the current turn's moves finish: its
    // destination while moving, its cell otherwise. Game checks this the frame the player
    // lands (see Wolf.endsTurnAt for why).
    public boolean endsTurnAt(int x, int y, int z) {
        if (dying || gridZ != z) {
            return false;
        }
        return moving ? endX == x && endY == y : gridX == x && gridY == y;
    }

    // True if this boar is standing in (x,y,z) or moving into it this turn. No wolf, other
    // boar or pushed box may enter a claimed cell.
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

    private int drawXOffset() {
        return GamePanel.px(-4);
    }
    private int drawYOffset() {
        return GamePanel.px(-1);
    }
    public void draw(Graphics g, GameContext ctx) {
        BufferedImage spritesheet = animationMap.get(state);
        if (spritesheet == null)
            throw new RuntimeException("BOAR ANIMATION SPRITESHEET NULL");

        // The boar strips are not laid out on a fixed 32px grid: each frame's width is the
        // strip width divided by its frame count, and its height is the full strip height.
        int frameW = spritesheet.getWidth() / numAnimationFramesMap.get(state);
        int frameH = spritesheet.getHeight();

        int[] screen = game.getPanel().spriteGridCoordsToPanelCoords(game.getCamera(), renderX, renderY, renderZ);
        // Bottom-align the frame with the tile cell, then draw at native aspect ratio.
        int drawX = screen[0] + drawXOffset();
        int drawY = screen[1] + GamePanel.px(GamePanel.spriteTileSize - frameH) + drawYOffset();
        if (dying) {
            drawX += Player.deathXOff(deathT);
            drawY += Player.deathYOff(deathT);
        }
        g.drawImage(spritesheet,
            drawX, drawY,
            drawX + GamePanel.spriteSpan(frameW), drawY + GamePanel.spriteSpan(frameH),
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

    // Begins a one-cell move by (xo, yo) and faces the boar that way.
    private void setStateWalk(int xo, int yo) {
        startX = gridX;
        startY = gridY;
        endX = startX + xo;
        endY = startY + yo;
        moveT = 0;
        moving = true;
        frameNum = 0; // the walk strip has fewer frames than the idle strip
        if (xo > 0) {
            state = State.WALK_E;
        } else if (xo < 0) {
            state = State.WALK_W;
        } else if (yo > 0) {
            state = State.WALK_S;
        } else if (yo < 0) {
            state = State.WALK_N;
        }
    }

    // Snaps render onto the grid cell and switches to the idle animation, keeping the facing.
    private void setStateIdle() {
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
        endX = gridX;
        endY = gridY;
        switch (state) {
            case WALK_N:
                state = State.IDLE_N;
                break;
            case WALK_E:
                state = State.IDLE_E;
                break;
            case WALK_S:
                state = State.IDLE_S;
                break;
            case WALK_W:
                state = State.IDLE_W;
                break;
            default:
                break;
        }
        frameNum %= numAnimationFramesMap.get(state);
    }

    // The idle state facing the step (dx, dy).
    private static State idleFacing(int dx, int dy) {
        if (dx > 0) {
            return State.IDLE_E;
        } else if (dx < 0) {
            return State.IDLE_W;
        } else if (dy > 0) {
            return State.IDLE_S;
        }
        return State.IDLE_N;
    }

    @Override
    public double zOrder(Game game) {
        return Drawable.depthKey(game, renderX, renderY, renderZ, true);
    }

    public String toString() {
        return String.format("state=%s | (%d, %d, %d) | target=%d dir=%d | render=%.2f, %.2f, %.2f",
                state, gridX, gridY, gridZ, target, dir, renderX, renderY, renderZ);
    }
}
