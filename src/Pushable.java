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
    // the destination (targetX,targetY,targetZ) as t goes 0 -> 1, then lerping
    // flips off. For a push toward +x/+y the logical grid snaps to the target
    // immediately (grid == target), so collision and the board are always current.
    // For a push toward -x/-y the slide is DEFERRED: the logical grid stays at the
    // source (from) and the board markers stay put until Game commits the whole
    // chain the instant the moving player lands (commitDeferred). This keeps the
    // pushed block and the player from ever sharing a cell mid-slide, because the
    // block's logical source (tx) is exactly the cell the player is stepping into.
    private boolean lerping;
    private boolean deferred;
    private int fromX, fromY, fromZ;
    private int targetX, targetY, targetZ;
    private double t;

    public Pushable(int tileId, int gridX, int gridY, int gridZ) {
        this.tileId = tileId;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        this.fromX = gridX;
        this.fromY = gridY;
        this.fromZ = gridZ;
        this.targetX = gridX;
        this.targetY = gridY;
        this.targetZ = gridZ;
        this.lerping = false;
        this.deferred = false;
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
     * visual lerp from its previous cell to the new one. Used for a push toward
     * +x/+y, where the block slides AWAY from the player, so the logical cell can
     * snap to the destination at once without ever sharing a cell with the player.
     * Call this when the push is accepted (Game has validated the destination).
     */
    public void pushTo(int nx, int ny, int nz) {
        beginSlide(nx, ny, nz, false);
    }

    /**
     * Begins a DEFERRED slide: the block animates from its current cell to
     * (nx, ny, nz) but its LOGICAL cell (and the level board marker) stay at the
     * source until Game calls commit() once the chain has finished sliding. Used
     * for a push toward -x/-y, where the block slides TOWARD the cell the player
     * is leaving; deferring keeps the two from ever sharing a cell.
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

    // The cell this block is sliding toward (== its logical cell once committed).
    public int getTargetX() {
        return targetX;
    }
    public int getTargetY() {
        return targetY;
    }
    public int getTargetZ() {
        return targetZ;
    }

    // True while this block is in a deferred (not yet logically committed) slide.
    public boolean isDeferred() {
        return deferred;
    }

    /**
     * Commits a deferred slide: the logical cell snaps to the target and the
     * animation ends exactly on it. Game calls this for every block in a deferred
     * chain together, the frame the moving player lands, so the whole chain shifts
     * as one atomic step and the board is rewritten in the same sweep.
     */
    public void commit() {
        gridX = targetX;
        gridY = targetY;
        gridZ = targetZ;
        deferred = false;
        lerping = false;
        t = 1.0;
    }

    /**
     * Advances the push animation by {@code dt} seconds at {@code tilesPerSecond}
     * (pass the same speed the player hops at, so block and player stay in
     * lockstep). Once t reaches 1 the lerp ends and the render position equals
     * the target cell center. A deferred block keeps its stale logical cell until
     * Game commits it; the render getters already track the target so it still
     * lands visually on the new cell.
     */
    public void update(double dt, double tilesPerSecond) {
        if (!lerping) {
            return;
        }
        t += dt / (1.0 / tilesPerSecond);
        if (t >= 1.0) {
            t = 1.0;
            if (!deferred) {
                lerping = false;
            }
        }
    }

    // --- Continuous visual position for rendering ---
    // These are in the SAME integer grid space tiles are anchored to (see
    // GamePanel: tiles draw at the integer cell coord, not the cell center), so
    // a resting pushable lines up exactly with an immovable tile in the same
    // cell. They interpolate from the source cell to the TARGET cell, so a
    // deferred block (whose logical cell still reads the source) still slides to
    // and rests on its destination. At t=1 each returns the target coordinate.
    // The height is the block's cell z; add the tile top-face offset in the draw
    // call, as for normal tiles.
    public double getRenderX() {
        return fromX + (targetX - fromX) * t;
    }
    public double getRenderY() {
        return fromY + (targetY - fromY) * t;
    }
    public double getRenderZ() {
        return fromZ + (targetZ - fromZ) * t;
    }

    @Override
    public String toString() {
        return String.format("Pushable(grid=(%d, %d, %d) target=(%d, %d, %d) render=(%.2f, %.2f, %.2f)%s)",
                gridX, gridY, gridZ, targetX, targetY, targetZ,
                getRenderX(), getRenderY(), getRenderZ(),
                lerping ? (deferred ? " deferred-slide" : " lerping") : "");
    }
}
