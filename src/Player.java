package src;

public class Player {
    private Game game;
    // Now interpreted as tiles per second: the player crosses one tile in
    // 1/speed seconds, so a single lerp (tile -> adjacent tile) takes that long.
    public final double speed = 5;

    // Logical grid position: the cell the player occupies. These are integers,
    // so the player can only ever "live" on tile centers. During a hop, the grid
    // coordinates already hold the DESTINATION cell; the continuous render
    // coordinates below lag behind as they lerp toward that cell's center.
    private int gridX;
    private int gridY;
    private int gridZ;

    // Continuous world position used for rendering/collision. x/y sit at the
    // center of a tile (grid + 0.5) when the player is snapped; z is the integer
    // height. getX/getY/getZ return these.
    private double renderX;
    private double renderY;
    private double renderZ;

    // Hop (lerp) state. When hopping, render* is interpolated from the FROM cell
    // center to the (already-committed) grid cell center over hopT in [0, 1].
    private boolean hopping;
    private int fromX, fromY, fromZ;
    private double hopT;

    private double[] hitbox; // {left, top, right, bottom} offsets relative to the centered position

    public Player(Game game, int gridX, int gridY, int gridZ) {
        this.game = game;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        // Snap the render position to the center of the starting cell.
        this.renderX = gridX + 0.5;
        this.renderY = gridY + 0.5;
        this.renderZ = gridZ;
        this.hopping = false;
        // The hitbox is a square centered on the player's continuous position.
        // The half-extent (0.2) is smaller than a tile (0.5) so the player fits
        // through one-tile corridors.
        hitbox = new double[] {-.2, -.2, .2, .2};
    }

    // Advances the current hop (if any) by this frame's dt. The player only ever
    // moves tile-to-tile: Game decides when a NEW hop may begin (after resolving
    // collision and any push) and calls startHop; this just lerps the in-progress
    // hop and snaps it onto the destination tile center when it finishes. Chaining
    // hops while a key is held is Game's job, re-checked next frame once isBusy().
    public void update() {
        if (!hopping) {
            return;
        }
        double hopSeconds = 1.0 / speed;
        hopT += game.getDt() / hopSeconds;
        if (hopT >= 1.0) {
            commitHop();
        } else {
            applyRender();
        }
    }

    // True while the player is mid-hop (its render position is between tiles).
    public boolean isBusy() {
        return hopping;
    }

    // Begins a hop along exactly ONE axis by a signed unit (ax, ay, az). Game
    // calls this only when the player is idle and the destination tile is legal
    // (collision and any push are already resolved).
    public void startHop(int ax, int ay, int az) {
        if (hopping) {
            return; // already moving; Game only calls this when idle
        }
        beginHop(ax, ay, az);
    }

    // Starts a hop from the current (committed) cell toward the adjacent cell
    // given by (ax, ay, az). The grid coordinates immediately become the
    // destination; the render coordinates still sit at the start until lerp.
    private void beginHop(int ax, int ay, int az) {
        fromX = gridX;
        fromY = gridY;
        fromZ = gridZ;
        gridX += ax;
        gridY += ay;
        gridZ += az;
        hopT = 0;
        hopping = true;
    }

    // Sets the continuous render position to the lerp between the FROM cell
    // center and the destination (current grid) cell center at progress hopT.
    // x/y lerp between tile centers (cell + 0.5); z lerp between integer heights.
    private void applyRender() {
        renderX = (fromX + (gridX - fromX) * hopT) + 0.5;
        renderY = (fromY + (gridY - fromY) * hopT) + 0.5;
        renderZ = fromZ + (gridZ - fromZ) * hopT;
    }

    // Ends the current hop: snap the render position exactly onto the
    // destination tile center and clear the hopping flag.
    private void commitHop() {
        hopT = 1;
        hopping = false;
        renderX = gridX + 0.5;
        renderY = gridY + 0.5;
        renderZ = gridZ;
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

    // Integer grid (cell index) getters: the tile the player occupies / is
    // heading toward.
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // Snaps the player to an absolute tile center, canceling any hop in
    // progress. Useful for spawning and level transitions.
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
        hopping = false;
        hopT = 0;
        renderX = x + 0.5;
        renderY = y + 0.5;
        renderZ = z;
    }

    public double getHitboxLeft() {
        return renderX + hitbox[0];
    }
    public double getHitboxRight() {
        return renderX + hitbox[2];
    }
    public double getHitboxTop() {
        return renderY + hitbox[1];
    }
    public double getHitboxBottom() {
        return renderY + hitbox[3];
    }

    public String toString() {
        return String.format("grid=(%d, %d, %d) render=%.2f, %.2f, %.2f",
                gridX, gridY, gridZ, renderX, renderY, renderZ);
    }
}
