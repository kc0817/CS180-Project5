package src;

import java.util.ArrayList;

public class Player {
    private Game game;
    // Now interpreted as tiles per second: the player crosses one tile in
    // 1/speed seconds, so a single lerp (tile -> adjacent tile) takes that long.
    public final double speed = 5;

    // Logical grid position: the cell the player occupies. These are integers,
    // so the player can only ever "live" on tile centers. While moving, the grid
    // coordinates already hold the FINAL destination cell; the continuous render
    // coordinates below lag behind as they walk the path toward that cell.
    private int gridX;
    private int gridY;
    private int gridZ;

    // Continuous world position used for rendering/collision. x/y sit at the
    // center of a tile (grid + 0.5) when the player is snapped; z is the integer
    // height. getX/getY/getZ return these.
    private double renderX;
    private double renderY;
    private double renderZ;

    // Movement state. The player moves along a POLYLINE of waypoints expressed in
    // "grid-center space" (gp): render x/y == gp + 0.5, render z == gp z. A normal
    // hop/fall is a 2-waypoint (single-segment) path; a climb is a 4-waypoint
    // (3-segment) path. We walk the path at a constant tiles-per-second speed:
    // segment i has length |dX|+|dY|+|dZ| (Manhattan tile distance, matching the
    // old single-hop timing) and duration length/speed seconds. segT is progress
    // within the current segment; when it passes 1 we carry the overflow into the
    // next segment, and past the last waypoint we commit and stop.
    private boolean moving;
    private double[][] path;     // path[i] = {gpX, gpY, gpZ}
    private double[] durations;  // durations[i] = seconds for segment i
    private int seg;
    private double segT;

    public Player(Game game, int gridX, int gridY, int gridZ) {
        this.game = game;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        // Snap the render position to the center of the starting cell.
        this.renderX = gridX + 0.5;
        this.renderY = gridY + 0.5;
        this.renderZ = gridZ;
        this.moving = false;
    }

    // Advances the current move (if any) by this frame's dt. The player only ever
    // moves tile-to-tile (or, for a climb, along its fixed path): Game decides when
    // a NEW move may begin (after resolving collision, pushing, or a climb) and
    // calls startHop/startFall/startClimb; this just walks the in-progress path and
    // snaps onto the destination tile center when it finishes. Chaining moves while
    // a key is held is Game's job, re-checked next frame once isBusy() is false.
    public void update() {
        if (!moving) {
            return;
        }
        segT += game.getDt() / durations[seg];
        // A segment can finish "early" within a frame; carry the leftover time into
        // the next segment so the whole path stays constant-speed and exact.
        while (segT >= 1.0) {
            double over = (segT - 1.0) * durations[seg];
            seg++;
            if (seg >= path.length - 1) {
                commit();
                return;
            }
            segT = durations[seg] > 0 ? over / durations[seg] : 1.0;
        }
        applyRender();
    }

    // True while the player is mid-move (its render position is between tiles, or
    // traversing a climb path). Game blocks new moves and gravity while busy.
    public boolean isBusy() {
        return moving;
    }

    // Begins a hop along exactly ONE axis by a signed unit (ax, ay, az). Game
    // calls this only when the player is idle and the destination tile is legal
    // (collision and any push are already resolved).
    public void startHop(int ax, int ay, int az) {
        if (moving) {
            return; // already moving; Game only calls this when idle
        }
        beginPath(new double[][] {
            {gridX, gridY, gridZ},
            {gridX + ax, gridY + ay, gridZ + az},
        });
    }

    // Begins a vertical fall of dropTiles cells straight down (negative z). The
    // gridZ snaps to the landing cell at path start; renderZ lerps downward at the
    // same constant speed as a hop, so the whole fall takes dropTiles/speed seconds.
    // Game only calls this when the player is idle and has computed a legal landing.
    public void startFall(int dropTiles) {
        if (moving || dropTiles <= 0) {
            return;
        }
        beginPath(new double[][] {
            {gridX, gridY, gridZ},
            {gridX, gridY, gridZ - dropTiles},
        });
    }

    /**
     * Begins a climb/teleport onto the climbable tile adjacent to the player in the
     * entry direction (ex, ey) (exactly one of them a nonzero unit). The player is
     * at cell (gridX, gridY, gridZ); the climbable occupies the cell in front of it,
     * and teleports by (tx, ty, tz). The visual path is the three segments the
     * design specifies, giving the illusion of actually walking over and climbing:
     *
     * <ol>
     *   <li>slide 0.5 tile along the entry axis (z held), reaching the near edge of
     *       the climbable tile;</li>
     *   <li>traverse the teleport offset (tx, ty, tz) — the horizontal hop and the
     *       height change happen together;</li>
     *   <li>slide another 0.5 tile along the same entry axis to land centered on the
     *       destination tile at (climbX+tx, climbY+ty, climbZ+tz).</li>
     * </ol>
     *
     * Game only calls this when the player is idle, the climbable is enterable from
     * this side, and the destination cell is passable.
     */
    public void startClimb(int ex, int ey, int tx, int ty, int tz) {
        if (moving) {
            return;
        }
        double px = gridX, py = gridY, pz = gridZ;
        double halfX = 0.5 * ex, halfY = 0.5 * ey;
        beginPath(new double[][] {
            {px, py, pz},
            {px + halfX, py + halfY, pz},
            {px + halfX + tx, py + halfY + ty, pz + tz},
            {px + 2 * halfX + tx, py + 2 * halfY + ty, pz + tz},
        });
    }

    // Installs a polyline of waypoints (in grid-center space), sets the logical grid
    // cell to the final waypoint (so collision/gravity/rendering immediately see the
    // destination), computes each segment's duration, and begins walking the path.
    private void beginPath(double[][] wp) {
        path = wp;
        // The final waypoint is always an integer cell (a tile center). Snap the
        // logical grid to it up front, exactly as the old beginHop did.
        double[] last = wp[wp.length - 1];
        gridX = (int) Math.round(last[0]);
        gridY = (int) Math.round(last[1]);
        gridZ = (int) Math.round(last[2]);

        durations = new double[wp.length - 1];
        for (int i = 0; i < durations.length; i++) {
            double dx = Math.abs(wp[i + 1][0] - wp[i][0]);
            double dy = Math.abs(wp[i + 1][1] - wp[i][1]);
            double dz = Math.abs(wp[i + 1][2] - wp[i][2]);
            durations[i] = (dx + dy + dz) / speed;
        }
        seg = 0;
        segT = 0;
        moving = true;
        // Zero-length leading segment would divide by zero; skip straight past it.
        while (seg < durations.length && durations[seg] <= 0) {
            seg++;
        }
        applyRender();
    }

    // Sets the continuous render position to the point along the current segment at
    // progress segT. x/y land on tile centers (gp + 0.5); z is the height.
    private void applyRender() {
        if (seg >= path.length - 1) {
            return; // path exhausted; commit already handled the snap
        }
        double[] a = path[seg];
        double[] b = path[seg + 1];
        renderX = (a[0] + (b[0] - a[0]) * segT) + 0.5;
        renderY = (a[1] + (b[1] - a[1]) * segT) + 0.5;
        renderZ = a[2] + (b[2] - a[2]) * segT;
    }

    // Ends the current move: snap the render position exactly onto the destination
    // tile center and clear the moving flag.
    private void commit() {
        moving = false;
        seg = 0;
        segT = 0;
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

    // Snaps the player to an absolute tile center, canceling any move in
    // progress. Useful for spawning and level transitions.
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
        moving = false;
        seg = 0;
        segT = 0;
        renderX = x + 0.5;
        renderY = y + 0.5;
        renderZ = z;
    }

    public String toString() {
        return String.format("grid=(%d, %d, %d) render=%.2f, %.2f, %.2f",
                gridX, gridY, gridZ, renderX, renderY, renderZ);
    }
}
