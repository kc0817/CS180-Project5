package src;

/**
 * A pushable block (e.g. a rock) that lives on a single integer grid cell.
 *
 * <p>The block's logical position is its cell ({@code gridX/gridY/gridZ}); that
 * is what the level board and collision logic use, and it updates the instant
 * the block is pushed. When a push happens we also record the cell it moved
 * {@code from} and a lerp progress {@code t}, so the renderer can slide the
 * sprite from the old cell to the new one (getRenderX/Y/Z). The logical cell is
 * therefore always correct for gameplay while the visual position trails behind
 * during the short push animation.
 */
public class Pushable {
    // Tile-map id (e.g. 5 for the rock), used to look up the sprite for drawing.
    private final int tileId;

    // Logical cell the block currently occupies. Immediately reflects a push.
    private int gridX, gridY, gridZ;

    // Visual lerp state: render position slides from (fromX,fromY,fromZ) toward
    // the current grid cell as t goes 0 -> 1, then lerping flips off.
    private boolean lerping;
    private int fromX, fromY, fromZ;
    private double t;

    public Pushable(int tileId, int gridX, int gridY, int gridZ) {
        this.tileId = tileId;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        this.fromX = gridX;
        this.fromY = gridY;
        this.fromZ = gridZ;
        this.lerping = false;
        this.t = 0;
    }

    public int getTileId() {
        return tileId;
    }

    // --- Logical cell (collision truth) ---
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    public boolean isLerping() {
        return lerping;
    }

    /**
     * Moves the block's logical cell to (nx, ny, nz) immediately and begins a
     * visual lerp from its previous cell to the new one. Call this when a push
     * is accepted (Game has already validated the destination and synced the
     * level board).
     */
    public void pushTo(int nx, int ny, int nz) {
        fromX = gridX;
        fromY = gridY;
        fromZ = gridZ;
        gridX = nx;
        gridY = ny;
        gridZ = nz;
        t = 0;
        lerping = true;
    }

    /**
     * Advances the push animation by {@code dt} seconds at {@code tilesPerSecond}
     * (pass the same speed the player hops at, so block and player stay in
     * lockstep). Once t reaches 1 the lerp ends and the render position equals
     * the logical cell center.
     */
    public void update(double dt, double tilesPerSecond) {
        if (!lerping) {
            return;
        }
        t += dt / (1.0 / tilesPerSecond);
        if (t >= 1.0) {
            t = 1.0;
            lerping = false;
        }
    }

    // --- Continuous visual position for rendering ---
    // These are in the SAME integer grid space tiles are anchored to (see
    // GamePanel: tiles draw at the integer cell coord, not the cell center), so
    // a resting pushable lines up exactly with an immovable tile in the same
    // cell. At t=1 each returns the plain integer grid coordinate. The height is
    // the block's cell z; add the tile top-face offset in the draw call, as for
    // normal tiles.
    public double getRenderX() {
        return fromX + (gridX - fromX) * t;
    }
    public double getRenderY() {
        return fromY + (gridY - fromY) * t;
    }
    public double getRenderZ() {
        return fromZ + (gridZ - fromZ) * t;
    }

    @Override
    public String toString() {
        return String.format("Pushable(grid=(%d, %d, %d) render=(%.2f, %.2f, %.2f)%s)",
                gridX, gridY, gridZ, getRenderX(), getRenderY(), getRenderZ(),
                lerping ? " lerping" : "");
    }
}
