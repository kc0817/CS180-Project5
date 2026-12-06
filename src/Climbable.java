package src;

/**
 * Behaviour a tile has when the player may climb/teleport through it (a ramp). This
 * used to be a separate live {@code Climbable} object that mirrored a pushable block's
 * cell; now it is just an interface on the tile itself, so a ramp IS its own climbable
 * and no twin state needs syncing when it is pushed.
 *
 * <p>{@link #enterableFrom} and the teleport offsets are consumed by {@link RampTile}'s
 * own ascent logic AND by Game's cross-cell DESCENT logic (stepping back down a ramp
 * you are standing on top of), which is why they live on the interface rather than
 * being purely private to the tile.
 */
public interface Climbable {
    /**
     * Whether the player may enter this climbable when standing at the cell given
     * RELATIVE to the climbable by (relX, relY) — i.e. playerCell - climbableCell.
     * Only the four orthogonal side cells are considered; any other relative position
     * (diagonal or out-of-plane) is rejected, so a climbable is entered only from a
     * side it explicitly allows.
     */
    boolean enterableFrom(int relX, int relY);

    int getTeleportXOff();
    int getTeleportYOff();
    int getTeleportZOff();
}
