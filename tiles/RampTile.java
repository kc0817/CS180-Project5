package tiles;

import java.awt.image.BufferedImage;
import java.util.Arrays;

import main.GameContext;

/**
 * A ramp: solid, pushable AND climbable. It extends {@link BoxTile} (so a ramp
 * shoved by the player slides and defers exactly like any block) and implements
 * {@link ClimbableTile} (so its ascent entry and teleport offsets travel with the very
 * object that moves — no separate climbable twin to resync).
 *
 * <p>The move-into behaviour is the union of its two natures, and the ramp resolves the
 * priority itself: ASCEND if it can be entered from the player's side and its top is
 * open, otherwise fall back to a normal PUSH. This is what replaces the old
 * {@code tryStartClimb}-before-{@code canStepInto} ordering in Game. The DESCENT case
 * (stepping back off a ramp you are standing on top of) spans two cells, so it stays in
 * Game and drives this class through the {@link ClimbableTile} interface.
 */
public class RampTile extends Tile {
    // which sides may be entered, indexed {-x, -y, +x, +y}
    private final boolean[] climbSides;
    private final int teleportXOff;
    private final int teleportYOff;
    private final int teleportZOff;

    public RampTile(String name, BufferedImage spritesheet,
                    int spritesheetX, int spritesheetY,
                    int gridX, int gridY, int gridZ,
                    boolean[] climbSides, int teleportXOff, int teleportYOff, int teleportZOff) {
        super(name, spritesheet, spritesheetX, spritesheetY, 0, gridX, gridY, gridZ);
        this.climbSides = climbSides;
        this.teleportXOff = teleportXOff;
        this.teleportYOff = teleportYOff;
        this.teleportZOff = teleportZOff;
    }

    public boolean enterableFrom(int relX, int relY) {
        if (relX == -1 && relY == 0) return climbSides[0];
        if (relX == 0  && relY == -1) return climbSides[1];
        if (relX == 1  && relY == 0)  return climbSides[2];
        if (relX == 0  && relY == 1)  return climbSides[3];
        return false;
    }

    
    public int getTeleportXOff() {
        return teleportXOff;
    }
    public int getTeleportYOff() {
        return teleportYOff;
    }
    public int getTeleportZOff() {
        return teleportZOff;
    }

    /**
     * Whether an ASCENT from the player (moving in dirX,dirY into me) is legal here. The
     * landing cell must be free, or hold a box that can be pushed on along (dirX,dirY),
     * the way the player is travelling.
     */
    private boolean ascentLegal(GameContext ctx, int dirX, int dirY) {
        // The player sits at myCell - dir, so its side relative to me is -dir.
        if (!enterableFrom(-dirX, -dirY)) {
            return false;
        }
        // Landing cell is my cell + teleport offsets.
        int lx = gridX + teleportXOff;
        int ly = gridY + teleportYOff;
        int lz = gridZ + teleportZOff;
        if (!ctx.inBounds(lx, ly, lz)) {
            return false;
        }
        Tile landing = ctx.tileAt(lx, ly, lz);
        if (landing.isPushable()) {
            return landing.canEnter(ctx, dirX, dirY);
        }
        return !ctx.isSolidAt(lx, ly, lz);
    }
    @Override
    public boolean isWall() {
        return true;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return ascentLegal(ctx, dirX, dirY);
    }

    @Override
    public void enter(GameContext ctx, int dirX, int dirY) {
        if (!ascentLegal(ctx, dirX, dirY)) {
            return;
        }
        // A box on the landing cell is pushed on the way the player is travelling. The
        // climb walks 1 + |offsets| cells of path; the box moves over the last one, like
        // an ordinary push, so both finish together.
        Tile landing = ctx.tileAt(gridX + teleportXOff, gridY + teleportYOff, gridZ + teleportZOff);
        if (landing instanceof BoxTile box) {
            double delay = (Math.abs(teleportXOff) + Math.abs(teleportYOff)
                    + Math.abs(teleportZOff)) / ctx.playerSpeed();
            ctx.pushChainNow(box, dirX, dirY, delay);
        }
        ctx.startPlayerClimb(dirX, dirY, teleportXOff, teleportYOff, teleportZOff);
    }

    @Override
    public String toString() {
        return String.format("RampTile[%s]", super.toString());
    }
}
