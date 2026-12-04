package src;

/**
 * A movable pushable block (e.g. a log) living at a continuous world position
 * rather than an integer cell, so it can straddle up to four grid cells at once
 * while it is being pushed.
 *
 * <p>The position is stored as an "owner cell" plus a fractional offset of the
 * block's center from that cell's center:
 * <pre>center = grid + 0.5 + off,   with off kept in [-0.5, 0.5)</pre>
 * Keeping the offset in that range guarantees the owner cell is exactly the
 * integer cell that contains the center (grid = floor(center)). When a push
 * moves the center across a cell boundary, {@link #setCenterX} (and the Y/Z
 * twins) carry the integer part into the grid fields, so the owner cell updates
 * automatically and Game can sync the level board to match.
 */
public class Pushable {
    // The tile-map id of this block's tile (e.g. 4 for the rock), used to look
    // up its hitbox offsets when computing its world-space collision rectangle.
    private final int tileId;
    private int gridX, gridY, gridZ;
    private double xOff, yOff, zOff;

    public Pushable(int tileId, int gridX, int gridY, int gridZ, double xOff, double yOff, double zOff) {
        this.tileId = tileId;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        this.xOff = xOff;
        this.yOff = yOff;
        this.zOff = zOff;
    }

    // --- Tile-map id of this block ---
    public int getTileId() {
        return tileId;
    }

    // --- Owner cell (the integer cell containing the center) ---
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // --- Raw offsets from the owner cell's center ---
    public double getXOff() {
        return xOff;
    }
    public double getYOff() {
        return yOff;
    }
    public double getZOff() {
        return zOff;
    }

    // --- Continuous world-space center ---
    public double getCenterX() {
        return gridX + 0.5 + xOff;
    }
    public double getCenterY() {
        return gridY + 0.5 + yOff;
    }
    public double getCenterZ() {
        return gridZ + 0.5 + zOff;
    }

    // --- Setters that renormalize the owner cell from a continuous center ---

    public void setCenterX(double cx) {
        gridX = (int) Math.floor(cx);
        xOff = cx - 0.5 - gridX;
    }
    public void setCenterY(double cy) {
        gridY = (int) Math.floor(cy);
        yOff = cy - 0.5 - gridY;
    }
    public void setCenterZ(double cz) {
        gridZ = (int) Math.floor(cz);
        zOff = cz - 0.5 - gridZ;
    }

    /** Translates the block's center by (dx, dy, dz), updating the owner cell. */
    public void moveBy(double dx, double dy, double dz) {
        setCenterX(getCenterX() + dx);
        setCenterY(getCenterY() + dy);
        setCenterZ(getCenterZ() + dz);
    }

    @Override
    public String toString() {
        return String.format("Pushable(%.2f, %.2f, %.2f)",
                getCenterX(), getCenterY(), getCenterZ());
    }
}
