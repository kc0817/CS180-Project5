package src;

import java.util.Arrays;

public class Climbable {
    private int tileId;
    private int gridX, gridY, gridZ;
    private boolean[] canEnter;
    private int teleportXOff;
    private int teleportYOff;
    private int teleportZOff;
    public Climbable(int tileId, int gridX, int gridY, int gridZ, 
        boolean[] canEnter, // in the form {-x, -y, +x, +y}
        int teleportXOff, int teleportYOff, int teleportZOff
    ) {
        this.tileId = tileId;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
        this.canEnter = canEnter;
        this.teleportXOff = teleportXOff;
        this.teleportYOff = teleportYOff;
        this.teleportZOff = teleportZOff;
    }

    public int getTileId() {
        return tileId;
    }
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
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

    // A climbable lives on the same cell as its pushable twin. When that block is
    // pushed, Game moves the logical cell here too so the climbable keeps tracking
    // the tile it belongs to (see Game.canStepInto).
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
    }

    /**
     * Whether the player may enter this climbable when standing at the cell given
     * RELATIVE to the climbable by (relX, relY) — i.e. playerCell - climbableCell.
     *
     * <p>canEnter is indexed {-x, -y, +x, +y}, matching the four orthogonal
     * sides of the climbable. Only the four unit side cells are enterable; any
     * other relative position (including diagonal or out-of-plane) is rejected,
     * so a climbable is entered only from a side it explicitly allows.
     */
    public boolean enterableFrom(int relX, int relY) {
        if (relX == -1 && relY == 0) return canEnter[0];
        if (relX == 0  && relY == -1) return canEnter[1];
        if (relX == 1  && relY == 0)  return canEnter[2];
        if (relX == 0  && relY == 1)  return canEnter[3];
        return false;
    }

    @Override
    public String toString() {
        return String.format(
            "Climbable(tileId=%d grid=(%d, %d, %d) canEnter=%s teleport=(%d, %d, %d))",
            tileId, gridX, gridY, gridZ, Arrays.toString(canEnter),
            teleportXOff, teleportYOff, teleportZOff);
    }
}