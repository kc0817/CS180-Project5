
import java.awt.Graphics;
import java.awt.image.BufferedImage;


/**
 * Abstract base for every tile on the level board.
 *
 * <p>The level used to store small {@code int} codes and look sprites/beha viour up
 * in a shared {@code Map<Integer,Tile>} flyweight. That forced any per-tile custom
 * state to be bolted on through external side-lists. Now the board stores one
 * {@code Tile} instance per occupied cell; each instance owns its own grid cell
 * ({@link #gridX} ...) and its own mutable state, and everything type-specific is
 * expressed by subclassing.
 *
 * <p>Behaviour hooks (all given a {@link GameContext} so a tile can query the world
 * and request changes without depending on Game):
 * <ul>
 *   <li>{@link #canEnter(GameContext, int, int)} — may the player move INTO me from
 *       the given direction? Side-effect free; it is the collision/legality gate.</li>
 *   <li>{@link #enter(GameContext, int, int)} — the player IS moving into me; perform
 *       the consequences (initiate the hop, push a block, climb). Only called after
 *       {@code canEnter} returned {@code true}.</li>
 *   <li>{@link #onArrive(GameContext)} — the player has come to REST on me (after a
 *       completed hop or a fall). Used for rest effects like coins.</li>
 * </ul>
 *
 * <p>Rendering is virtual: {@link #draw} draws the tile's sprite at its continuous
 * {@link #renderX render} position, which by default equals its logical grid cell but
 * is overridden by animated tiles (a pushable sliding, a coin rising).
 */
public abstract class Tile implements Drawable {
    protected final String name;
    protected final BufferedImage spritesheet;
    protected final int spritesheetX;
    protected final int spritesheetY;
    protected final int numFrames;

    // The logical cell this tile occupies. Mutable: a pushed block updates it, and the
    // grid slot that points to this object is moved in lockstep by Game.
    protected int gridX, gridY, gridZ;
    protected boolean opaque;

    protected Tile(String name, BufferedImage spritesheet,
                   int spritesheetX, int spritesheetY, int numFrames,
                   int gridX, int gridY, int gridZ) {
        this.name = name;
        this.spritesheet = spritesheet;
        this.spritesheetX = spritesheetX;
        this.spritesheetY = spritesheetY;
        this.numFrames = numFrames;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
    }
    protected Tile(String name, BufferedImage spritesheet,
                   int spritesheetX, int spritesheetY, int numFrames,
                   int gridX, int gridY, int gridZ, boolean opaque) {
        this.name = name;
        this.spritesheet = spritesheet;
        this.spritesheetX = spritesheetX;
        this.spritesheetY = spritesheetY;
        this.numFrames = numFrames;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        this.opaque = opaque;
    }

    // --- Identity / sprite metadata ---
    public String name() {
        return name;
    }
    public BufferedImage getSpritesheet() {
        return spritesheet;
    }
    public int getNumFrames() {
        return numFrames;
    }
    public int spritesheetX() {
        return spritesheetX;
    }
    public int spritesheetY() {
        return spritesheetY;
    }

    // --- Logical cell ---
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }
    public boolean isOpaque() {
        return opaque;
    }
    /**
     * Relabels this tile's logical cell. Game keeps the grid slot and this cell in sync
     * (see Game.shiftChainNow); the climbable identity of a ramp rides along for free
     * because the same object is in both the grid and the climbables list.
     */
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
    }

    // --- Behaviour predicates (used by cross-tile algorithms in Game) ---
    /** Blocks gravity / a climb landing. True for walls, pushables, ramps. */
    public boolean isSolid() {
        return false;
    }
    /** An immovable wall specifically (not a pushable). */
    public boolean isWall() {
        return false;
    }
    /** May be shoved along the grid by the player. */
    public boolean isPushable() {
        return false;
    }

    // --- Move / arrival hooks (defaults describe an ordinary passable tile) ---
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return true;
    }
    public void enter(GameContext ctx, int dirX, int dirY) {
        // Default: an empty/passable tile simply lets the player hop into it.
        ctx.startPlayerHop(dirX, dirY, 0);
    }
    public void onArrive(GameContext ctx) {
        // Default: nothing happens when the player comes to rest here.
    }
    /** The player has just started a move (hop, push, climb, descent or fall) OUT of my cell. */
    public void onExit(GameContext ctx) {
        // Default: nothing happens when the player leaves.
    }

    // --- Per-frame tick for animated tiles (sliding blocks, rising coins). ---
    // Game calls update on every tile in its live-animation lists each frame; the
    // default is inert. Tiles override it to advance their own animation using the
    // context's dt/speed (so the tile owns its timing, Game owns the scheduling).
    public void update(GameContext ctx) {
        // Default: static tile, nothing to advance.
    }

    // --- Continuous position used for rendering (grid cell by default) ---
    public double renderX() {
        return gridX;
    }
    public double renderY() {
        return gridY;
    }
    public double renderZ() {
        return gridZ;
    }
    public boolean shouldDraw() {
        return true;
    }
    @Override
    public double zOrder(Game game) {
        // A tile whose render position has left its grid cell (a sliding box, a rising
        // coin) is mid-move and sorts like the player/wolf; see Drawable.depthKey.
        boolean moving = renderX() != gridX || renderY() != gridY || renderZ() != gridZ;
        return Drawable.depthKey(game, renderX(), renderY(), renderZ(), moving);
    }

    /**
     * Draws this tile's sprite. The default draws one frame (or cycles {@code numFrames}
     * of a horizontal strip using the global animation frame) at the tile's render
     * position. Animated tiles override this (or, for a pure position change like a
     * sliding block, just override the render getters and reuse it).
     */
    @Override
    public void draw(Graphics g, GameContext ctx) {
        int s = GamePanel.spriteTileSize;
        int span = GamePanel.spriteSpan(s);
        int off = numFrames == 0 ? 0 : ctx.frame() % numFrames;
        int sx = (spritesheetX + off) * s;
        int sy = spritesheetY * s;
        int[] panel = ctx.panel().spriteGridCoordsToPanelCoords(
                ctx.camera(), renderX(), renderY(), renderZ());
        g.drawImage(spritesheet,
                panel[0], panel[1], panel[0] + span, panel[1] + span,
                sx, sy, sx + s, sy + s, ctx.panel());
    }

    @Override
    public String toString() {
        return name + "(" + gridX + ", " + gridY + ", " + gridZ + ")";
    }
}
