package src;

import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * A ramp: solid, pushable AND climbable. It extends {@link PushableTile} (so a ramp
 * shoved by the player slides and defers exactly like any block) and implements
 * {@link Climbable} (so its ascent entry and teleport offsets travel with the very
 * object that moves — no separate climbable twin to resync).
 *
 * <p>The move-into behaviour is the union of its two natures, and the ramp resolves the
 * priority itself: ASCEND if it can be entered from the player's side and its top is
 * open, otherwise fall back to a normal PUSH. This is what replaces the old
 * {@code tryStartClimb}-before-{@code canStepInto} ordering in Game. The DESCENT case
 * (stepping back off a ramp you are standing on top of) spans two cells, so it stays in
 * Game and drives this class through the {@link Climbable} interface.
 */
public class RampTile extends PushableTile implements Climbable {
    // which sides may be entered, indexed {-x, -y, +x, +y}
    private final boolean[] climbSides;
    private final int teleportXOff;
    private final int teleportYOff;
    private final int teleportZOff;

    public RampTile(String name, BufferedImage spritesheet,
                    int spritesheetX, int spritesheetY,
                    int gridX, int gridY, int gridZ,
                    boolean[] climbSides, int teleportXOff, int teleportYOff, int teleportZOff) {
        super(name, spritesheet, spritesheetX, spritesheetY, gridX, gridY, gridZ);
        this.climbSides = climbSides;
        this.teleportXOff = teleportXOff;
        this.teleportYOff = teleportYOff;
        this.teleportZOff = teleportZOff;
    }

    @Override
    public boolean isClimbable() {
        return true;
    }

    @Override
    public boolean enterableFrom(int relX, int relY) {
        if (relX == -1 && relY == 0) return climbSides[0];
        if (relX == 0  && relY == -1) return climbSides[1];
        if (relX == 1  && relY == 0)  return climbSides[2];
        if (relX == 0  && relY == 1)  return climbSides[3];
        return false;
    }

    @Override
    public int getTeleportXOff() {
        return teleportXOff;
    }
    @Override
    public int getTeleportYOff() {
        return teleportYOff;
    }
    @Override
    public int getTeleportZOff() {
        return teleportZOff;
    }

    /** Whether an ASCENT from the player (moving in dirX,dirY into me) is legal here. */
    private boolean ascentLegal(GameContext ctx, int dirX, int dirY) {
        // The player sits at myCell - dir, so its side relative to me is -dir.
        if (!enterableFrom(-dirX, -dirY)) {
            return false;
        }
        // Landing cell is my cell + teleport offsets: must be in bounds and free.
        int lx = gridX + teleportXOff;
        int ly = gridY + teleportYOff;
        int lz = gridZ + teleportZOff;
        return ctx.inBounds(lx, ly, lz) && !ctx.isSolidAt(lx, ly, lz);
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return ascentLegal(ctx, dirX, dirY) || super.canEnter(ctx, dirX, dirY);
    }

    @Override
    public void enter(GameContext ctx, int dirX, int dirY) {
        if (ascentLegal(ctx, dirX, dirY)) {
            ctx.startPlayerClimb(dirX, dirY, teleportXOff, teleportYOff, teleportZOff);
        } else {
            super.enter(ctx, dirX, dirY); // push it like a block
        }
    }

    @Override
    public String toString() {
        return String.format("RampTile[%s]", super.toString());
    }
}
