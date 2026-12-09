package main;

import java.util.ArrayList;

import tiles.EmptyTile;
import tiles.Tile;
import entities.Boar;
import entities.Wolf;

/**
 * A level's data: the 3D grid of {@link Tile} objects plus the player's start and the
 * goal cells.
 *
 * <p>The board used to be an {@code int[][][]} of tile CODES with every sprite and
 * behaviour resolved through an external id->prototype map. It now stores the tiles
 * themselves, one live instance per occupied cell (empty cells share the
 * {@link EmptyTile} flyweight). A tile's own {@code gridX/gridY/gridZ} mirror its slot,
 * so moving a block is just relocating the object reference between slots (see
 * {@link Game}'s push handling) — no code lookups, no id bookkeeping.
 */
public class Level {
    private final Tile[][][] board;
    private int[] start;
    private ArrayList<Wolf> wolves;
    private ArrayList<Boar> boars;

    public Level(Tile[][][] board, int[] start, ArrayList<Wolf> wolves, ArrayList<Boar> boars) {
        this.board = board;
        this.start = start;
        this.wolves = wolves;
        this.boars = boars;
    }

    public int[] getStart() {
        return start;
    }
    public ArrayList<Wolf> getWolves() {
        return wolves;
    }
    public ArrayList<Boar> getBoars() {
        return boars;
    }

    /** Bounds-checked access; throws with a descriptive message on out-of-range. */
    public Tile tileAt(int x, int y, int z) {
        check(x, y, z);
        return board[x][y][z];
    }

    public void set(int x, int y, int z, Tile tile) {
        check(x, y, z);
        board[x][y][z] = tile;
    }

    private void check(int x, int y, int z) {
        if (x < 0 || x >= board.length
                || y < 0 || y >= board[0].length
                || z < 0 || z >= board[0][0].length) {
            throw new IllegalArgumentException("coordinates out of range of board: "
                    + x + ", " + y + ", " + z + ", with dimensions: "
                    + getXDim() + ", " + getYDim() + ", " + getZDim());
        }
    }

    public int getXDim() {
        return board.length;
    }
    public int getYDim() {
        return board[0].length;
    }
    public int getZDim() {
        return board[0][0].length;
    }

    // Prints the board one z-level at a time, each rendered as rows of y by x, showing
    // each tile's short name (empty cells as ".").
    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (int z = 0; z < getZDim(); z++) {
            sb.append("z = ").append(z).append(":\n");
            for (int y = 0; y < getYDim(); y++) {
                for (int x = 0; x < getXDim(); x++) {
                    sb.append(board[x][y][z].name());
                    if (x < getXDim() - 1) {
                        sb.append(" ");
                    }
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }
}
