package tiles;

import java.awt.image.BufferedImage;
import entities.Boar;
import entities.Wolf;
import main.GameContext;

/**
 * A solid block the player can shove along the grid (the rock, and the base of a
 * ramp). This class absorbs the old {@code Pushable} live-object: the block's own
 * lerp / deferred-slide state lives right here, and the grid cell points at this
 * very instance, so there is no separate board marker to keep in sync.
 *
 * <p>Per our agreed split, the tile decides and the context acts:
 * <ul>
 *   <li>{@link #canEnter} walks the line of blocks ahead to see if there is room to
 *       shove the whole chain (the collision gate, side-effect free).</li>
 *   <li>{@link #enter} asks the context to resolve the push (which also performs the
 *       genuinely cross-entity {@code -x/-y} deferred commit) and then starts the
 *       player's hop.</li>
 * </ul>
 * The render position is overridden to follow the slide animation, so drawing is just
 * the {@link Tile} default sprite at the lerped cell.
 */
public class BoxTile extends Tile {
    // Visual slide state (was Pushable). Logical grid stays at the source until the
    // chain is committed; render lerps source -> target the whole time.
    protected boolean lerping;
    protected boolean deferred;
    protected int fromX, fromY, fromZ;
    protected int targetX, targetY, targetZ;
    protected double t;
    // Seconds left before a slide started by pushTo begins to move (see delaySlide).
    protected double slideDelay;
    // Set by fallOneCell and consumed by takeFallStepEnd once that one-cell drop's lerp has
    // finished. fallCarry is how far (in cells) the lerp overshot the step's end on its
    // last frame, handed to the next step so a multi-cell fall keeps an even speed.
    protected boolean falling;
    protected double fallCarry;
    // Set by sink: the box has fallen into water and left the board. It keeps dropping
    // sinkDepth cells below its last cell until Game removes it.
    protected boolean sinking;
    protected double sinkDepth;

    public BoxTile(String name, BufferedImage spritesheet,
                        int spritesheetX, int spritesheetY,
                        int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, 0, gridX, gridY, gridZ);
        this.fromX = gridX;
        this.fromY = gridY;
        this.fromZ = gridZ;
        this.targetX = gridX;
        this.targetY = gridY;
        this.targetZ = gridZ;
    }

    @Override
    public boolean isSolid() {
        return true;
    }

    @Override
    public boolean isPushable() {
        // Required by the push chain: canEnter walks past pushable blocks to find the end
        // of the line, and Game.beginPushChain gathers them. Without it a box in front is
        // treated as the free end cell and gets overwritten by the box being pushed.
        return true;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        // The destination for the player is my cell; the push shoves me (and any
        // blocks behind me) along (dirX,dirY). The move is legal only if that whole
        // line ends on a free, in-bounds cell. A wall, the board edge, or a
        // non-pushable blocker anywhere along the line stops the push, and so does a
        // wolf or boar in the cell the front block would land in, unless it can get out of
        // the way this turn (a standing wolf with an open cell to step to, or a boar with
        // somewhere to walk).
        // A box that is still falling can't be shoved (its cell is already the landing
        // cell, but it is visibly mid-air), and neither can a line that contains one.
        if (lerping) {
            return false;
        }
        int fx = gridX + dirX;
        int fy = gridY + dirY;
        while (true) {
            if (!ctx.inBounds(fx, fy, gridZ) || ctx.isWallAt(fx, fy, gridZ)) {
                return false;
            }
            if (ctx.isPushableAt(fx, fy, gridZ)) {
                if (((BoxTile) ctx.tileAt(fx, fy, gridZ)).lerping) {
                    return false;
                }
                fx += dirX;
                fy += dirY;
            } else {
                break;
            }
        }
        // Nor may the box end up sitting on a ramp's slope: refused if the cell it lands in
        // is directly above a ramp, or above one with only open cells (or coins, which a
        // falling box passes through) in between, so the box would drop onto it.
        if (landsOnRamp(ctx, fx, fy, gridZ)) {
            return false;
        }
        // The end of the line must be free: no other solid tile, and no wolf or boar
        // that can't move out of it.
        Wolf w = ctx.wolfAt(fx, fy, gridZ);
        Boar b = ctx.boarAt(fx, fy, gridZ);
        return !ctx.isSolidAt(fx, fy, gridZ)
                && (w == null || w.canDodgeBox(dirX, dirY))
                && (b == null || b.nextStep() != null);
    }

    // True if a box arriving at (x,y,z) would rest on a ramp: the first cell below it that
    // isn't open space or a coin holds a ramp.
    private static boolean landsOnRamp(GameContext ctx, int x, int y, int z) {
        for (int k = z - 1; k >= 0; k--) {
            Tile t = ctx.tileAt(x, y, k);
            if (!(t instanceof EmptyTile || t instanceof CoinTile)) {
                return t instanceof RampTile;
            }
        }
        return false;
    }

    @Override
    public void enter(GameContext ctx, int dirX, int dirY) {
        // Delegate the actual board rewrite / chain slide (including the -x/-y defer)
        // to the context, then begin the player's hop into my vacating cell.
        ctx.beginPushChain(this, dirX, dirY);
        ctx.startPlayerHop(dirX, dirY, 0);
    }

    /**
     * Moves the logical cell to (nx,ny,nz) immediately and starts a visual slide from
     * the old cell. Used for a push away from the player (+x/+y), where the block can
     * commit at once without ever sharing a cell with the player.
     */
    public void pushTo(int nx, int ny, int nz) {
        beginSlide(nx, ny, nz, false);
    }

    /**
     * Holds the slide just started by {@link #pushTo} still for {@code seconds} before it
     * moves. The logical cell has already moved, and the box still counts as mid-slide
     * (covering both cells) while it waits. Used when the player pushes a box at the
     * end of a longer move, such as a ramp descent, so the box starts moving when the
     * player reaches it.
     */
    public void delaySlide(double seconds) {
        slideDelay = seconds;
    }

    /**
     * Begins a DEFERRED slide toward (nx,ny,nz): the block animates there but its
     * logical cell stays put until {@link #commit()} runs. Used for a push toward
     * -x/-y, where the block slides into the cell the player is leaving.
     */
    public void slideTo(int nx, int ny, int nz) {
        beginSlide(nx, ny, nz, true);
    }

    /**
     * Drops one layer, to gridZ - 1. Like {@link #pushTo} the logical cell moves at once
     * (so nothing else can claim it) while the render lerps down at the same tiles-per-
     * second speed as a slide. Game's box-gravity pass calls this once per cell, so the
     * box's grid cell passes through every layer of a fall (and collects coins there).
     *
     * @param carry how far into this step to start, from {@link #takeFallStepEnd}
     */
    public void fallOneCell(double carry) {
        beginSlide(gridX, gridY, gridZ - 1, false);
        t = carry;
        falling = true;
    }

    /**
     * The box has fallen into water: it is off the board now (Game has cleared its cell)
     * and keeps dropping below its last cell, at the fall speed, until Game removes it.
     *
     * @param carry how far below the last cell to start, from {@link #takeFallStepEnd}
     */
    public void sink(double carry) {
        sinking = true;
        sinkDepth = carry;
    }

    /** True while the box is partway through a one-cell drop of a fall. */
    public boolean isFalling() {
        return falling && lerping;
    }

    public boolean isSinking() {
        return sinking;
    }

    /**
     * Returns a value at most once per {@link #fallOneCell}: the first time it is called
     * after that step's lerp has finished, it returns how far (in cells) the lerp ran past
     * the step's end, to pass to the next step. Returns -1 otherwise. Game uses it to
     * continue the fall, or to crush a wolf in the cell the box comes to rest on.
     */
    public double takeFallStepEnd() {
        if (falling && !lerping) {
            falling = false;
            double carry = fallCarry;
            fallCarry = 0;
            return carry;
        }
        return -1;
    }

    /**
     * True if this box is mid-push (a horizontal slide) and (x,y,z) is the cell it is
     * leaving or entering. Until the slide ends the box still visibly fills both, so
     * Game's box gravity treats them as occupied: a box stacked on top waits for the one
     * beneath to slide fully out before it drops, and nothing falls into the cell it's
     * sliding into.
     */
    public boolean slideCovers(int x, int y, int z) {
        if (!lerping || fromZ != targetZ) {
            return false;
        }
        return (fromX == x && fromY == y && fromZ == z)
                || (targetX == x && targetY == y && targetZ == z);
    }

    private void beginSlide(int nx, int ny, int nz, boolean defer) {
        fromX = gridX;
        fromY = gridY;
        fromZ = gridZ;
        targetX = nx;
        targetY = ny;
        targetZ = nz;
        if (!defer) {
            gridX = nx;
            gridY = ny;
            gridZ = nz;
        }
        deferred = defer;
        t = 0;
        slideDelay = 0;
        lerping = true;
    }

    /** Commits a deferred slide: the logical cell snaps to the target and anim ends. */
    public void commit() {
        gridX = targetX;
        gridY = targetY;
        gridZ = targetZ;
        deferred = false;
        lerping = false;
        t = 1.0;
    }

    public boolean isLerping() {
        return lerping;
    }
    public boolean isDeferred() {
        return deferred;
    }
    public int getTargetX() {
        return targetX;
    }
    public int getTargetY() {
        return targetY;
    }
    public int getTargetZ() {
        return targetZ;
    }

    @Override
    public void update(GameContext ctx) {
        if (sinking) {
            sinkDepth += ctx.dt() * ctx.playerSpeed();
            return;
        }
        if (!lerping) {
            return;
        }
        if (slideDelay > 0) {
            slideDelay = Math.max(0, slideDelay - ctx.dt());
            return;
        }
        // Constant tiles-per-second speed: a one-cell slide takes 1/speed seconds, and a
        // fall of n cells takes n/speed (matching the player's fall).
        int distance = Math.max(1, Math.abs(targetX - fromX) + Math.abs(targetY - fromY)
                + Math.abs(targetZ - fromZ));
        t += ctx.dt() * ctx.playerSpeed() / distance;
        if (t >= 1.0) {
            if (falling) {
                fallCarry = Math.min(0.99, (t - 1.0) * distance);
            }
            t = 1.0;
            if (!deferred) {
                lerping = false;
            }
        }
    }

    @Override
    public double renderX() {
        return fromX + (targetX - fromX) * t;
    }
    @Override
    public double renderY() {
        return fromY + (targetY - fromY) * t;
    }
    @Override
    public double renderZ() {
        if (sinking) {
            return gridZ - sinkDepth;
        }
        return fromZ + (targetZ - fromZ) * t;
    }

    @Override
    public String toString() {
        return String.format("%s(grid=(%d, %d, %d) target=(%d, %d, %d) render=(%.2f, %.2f, %.2f)%s)",
                name, gridX, gridY, gridZ, targetX, targetY, targetZ,
                renderX(), renderY(), renderZ(),
                sinking ? " sinking" : lerping ? (deferred ? " deferred-slide" : " lerping") : "");
    }
}
