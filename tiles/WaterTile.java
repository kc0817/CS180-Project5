package tiles;

import java.awt.image.BufferedImage;

import main.Game;
import misc.Drawable;

/**
 * Purely decorative water drawn around the outside of the map to fill the screen's empty
 * corners. It is NEVER stored in a {@link main.Level} board, so collision, wolves, camera
 * clamping and level files are unaffected; {@link main.GamePanel} creates these each paint
 * for the visible cells that fall outside the board and sorts them in with everything else.
 */
public class WaterTile extends Tile {
    // Spritesheet row of the water tiles. Column 0 is open water; columns 1-4 are the
    // shoreline variants for cells directly against each side of the map.
    public static final int SHEET_ROW = 10;
    public static final int OPEN = 0, SOUTH = 1, EAST = 2, WEST = 3, NORTH = 4;

    /**
     * @param xDim the level's x dimension (cells 0..xDim-1)
     * @param yDim the level's y dimension (cells 0..yDim-1)
     */
    public WaterTile(BufferedImage spritesheet, int gridX, int gridY, int gridZ, int xDim, int yDim) {
        super("water", spritesheet, column(gridX, gridY, xDim, yDim), SHEET_ROW, 0, gridX, gridY, gridZ);
    }

    // Picks the sprite column: a shoreline tile if this cell shares a full edge with the
    // map (the row/column just outside it), open water otherwise. Cells diagonal to a
    // map corner only touch it at a point, so they are open water.
    private static int column(int x, int y, int xDim, int yDim) {
        boolean alongX = x >= 0 && x < xDim;
        boolean alongY = y >= 0 && y < yDim;
        if (alongX && y == yDim) return SOUTH;
        if (alongY && x == xDim) return EAST;
        if (alongY && x == -1)   return WEST;
        if (alongX && y == -1)   return NORTH;
        return OPEN;
    }

    /**
     * Uses the depth key's "moving" tiebreak slot (0) rather than the static one (x + 1):
     * water lives outside the board, so x can be negative or >= the board's x dimension,
     * which would overflow the static slot into a neighbouring z rank. Within one plane and
     * z level, cells never overlap on screen, so the tiebreak doesn't affect the picture.
     */
    @Override
    public double zOrder(Game game) {
        return Drawable.depthKey(game, gridX, gridY, gridZ, true);
    }
}
