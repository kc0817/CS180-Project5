package tiles;

import java.awt.image.BufferedImage;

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
public class PushableTile extends Tile {
    // Visual slide state (was Pushable). Logical grid stays at the source until the
    // chain is committed; render lerps source -> target the whole time.
    protected boolean lerping;
    protected boolean deferred;
    protected int fromX, fromY, fromZ;
    protected int targetX, targetY, targetZ;
    protected double t;

    public PushableTile(String name, BufferedImage spritesheet,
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
        return true;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        // The destination for the player is my cell; the push shoves me (and any
        // blocks behind me) along (dirX,dirY). The move is legal only if that whole
        // line ends on a free, in-bounds cell. A wall, the board edge, or a
        // non-pushable blocker anywhere along the line stops the push.
        int fx = gridX + dirX;
        int fy = gridY + dirY;
        while (true) {
            if (!ctx.inBounds(fx, fy, gridZ) || ctx.isWallAt(fx, fy, gridZ)) {
                return false;
            }
            if (ctx.isPushableAt(fx, fy, gridZ)) {
                fx += dirX;
                fy += dirY;
            } else {
                break;
            }
        }
        return true;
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
     * Begins a DEFERRED slide toward (nx,ny,nz): the block animates there but its
     * logical cell stays put until {@link #commit()} runs. Used for a push toward
     * -x/-y, where the block slides into the cell the player is leaving.
     */
    public void slideTo(int nx, int ny, int nz) {
        beginSlide(nx, ny, nz, true);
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
        if (!lerping) {
            return;
        }
        t += ctx.dt() / (1.0 / ctx.playerSpeed());
        if (t >= 1.0) {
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
        return fromZ + (targetZ - fromZ) * t;
    }

    @Override
    public String toString() {
        return String.format("%s(grid=(%d, %d, %d) target=(%d, %d, %d) render=(%.2f, %.2f, %.2f)%s)",
                name, gridX, gridY, gridZ, targetX, targetY, targetZ,
                renderX(), renderY(), renderZ(),
                lerping ? (deferred ? " deferred-slide" : " lerping") : "");
    }
}
