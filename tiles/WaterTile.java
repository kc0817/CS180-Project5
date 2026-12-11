package tiles;

import java.awt.image.BufferedImage;

import main.Game;
import main.GameContext;
import main.Level;
import misc.Drawable;

/**
 * Water. It comes in two forms:
 * <ul>
 *   <li>Board water, placed in a level file with the code {@code w}. The player can't
 *       walk into it, and can't walk into a passable cell whose first non-empty tile
 *       below is water (see Game.isOverWater). It is not solid, so a box pushed over it
 *       falls straight through and off the bottom of the map.</li>
 *   <li>Decorative water drawn around the outside of the map to fill the screen's empty
 *       corners. It is NEVER stored in a {@link main.Level} board, so collision, wolves,
 *       camera clamping and level files are unaffected; {@link main.GamePanel} creates
 *       these each paint for the visible cells that fall outside the board and sorts
 *       them in with everything else.</li>
 * </ul>
 */
public class WaterTile extends Tile {
    // Spritesheet row of the water tiles. Each column is named for the side(s) of the
    // cell that carry a white shoreline edge (north = -y, south = +y, west = -x, east = +x).
    // Column 10 on this row is not a water tile and is never used.
    public static final int SHEET_ROW = 10;
    public static final int OPEN = 0;
    public static final int SHORE_N = 1, SHORE_W = 2, SHORE_E = 3, SHORE_S = 4;
    public static final int SHORE_NW = 5, SHORE_SE = 6, SHORE_SW = 7, SHORE_NE = 8;
    public static final int SHORE_ALL = 9;

    // Sprite column for each combination of solid neighbours, indexed by a bitmask:
    // 1 = north, 2 = east, 4 = south, 8 = west. There is no sprite for three edges or for
    // two opposite edges; three solid sides use a two-edge corner whose edges both face
    // solids, and two opposite sides use one of the two single-edge tiles.
    private static final int[] SHORE_COLUMNS = {
        OPEN,      // 0:  none
        SHORE_N,   // 1:  N
        SHORE_E,   // 2:  E
        SHORE_NE,  // 3:  N E
        SHORE_S,   // 4:  S
        SHORE_N,   // 5:  N S     (no N+S tile)
        SHORE_SE,  // 6:  E S
        SHORE_NE,  // 7:  N E S   (three sides)
        SHORE_W,   // 8:  W
        SHORE_NW,  // 9:  N W
        SHORE_W,   // 10: E W     (no E+W tile)
        SHORE_NW,  // 11: N E W   (three sides)
        SHORE_SW,  // 12: S W
        SHORE_NW,  // 13: N S W   (three sides)
        SHORE_SW,  // 14: E S W   (three sides)
        SHORE_ALL, // 15: all four
    };

    // True for the off-board ring GamePanel draws; false for water in the level board.
    private final boolean decorative;

    /** Board water at (gridX, gridY, gridZ), drawn as open water. */
    public WaterTile(BufferedImage spritesheet, int gridX, int gridY, int gridZ) {
        this(spritesheet, OPEN, gridX, gridY, gridZ, false);
    }

    /**
     * Board water at (gridX, gridY, gridZ) with a white shoreline edge on each side that
     * touches a solid block.
     */
    public WaterTile(BufferedImage spritesheet, int gridX, int gridY, int gridZ,
                     boolean solidN, boolean solidE, boolean solidS, boolean solidW) {
        this(spritesheet, shoreColumn(solidN, solidE, solidS, solidW), gridX, gridY, gridZ, false);
    }

    /**
     * Decorative water outside the board of {@code level}. Its shoreline edge (if any) is
     * picked against the board cell it borders at the same z; see {@link #ringColumn}.
     */
    public WaterTile(BufferedImage spritesheet, int gridX, int gridY, int gridZ, Level level) {
        this(spritesheet, ringColumn(gridX, gridY, gridZ, level), gridX, gridY, gridZ, true);
    }

    private WaterTile(BufferedImage spritesheet, int column, int gridX, int gridY, int gridZ,
                      boolean decorative) {
        super("water", spritesheet, column, SHEET_ROW, 0, gridX, gridY, gridZ);
        this.decorative = decorative;
    }

    /** The sprite column for a water cell with solid blocks on the given sides. */
    public static int shoreColumn(boolean solidN, boolean solidE, boolean solidS, boolean solidW) {
        int mask = (solidN ? 1 : 0) | (solidE ? 2 : 0) | (solidS ? 4 : 0) | (solidW ? 8 : 0);
        return SHORE_COLUMNS[mask];
    }

    // Picks the sprite column for decorative water: a shoreline tile if this cell shares a
    // full edge with the map (the row/column just outside it), with the white edge on the
    // side facing the map; open water otherwise. The bordering map cell at the same z
    // (the "coastal" cell) is checked first: if it is water itself, there is no shore
    // there, so this cell is open water too. Cells diagonal to a map corner only touch
    // it at a point, so they are open water.
    private static int ringColumn(int x, int y, int z, Level level) {
        int xDim = level.getXDim(), yDim = level.getYDim();
        boolean alongX = x >= 0 && x < xDim;
        boolean alongY = y >= 0 && y < yDim;
        if (alongX && y == yDim) return coastColumn(level, x, yDim - 1, z, SHORE_N); // south of the map
        if (alongY && x == xDim) return coastColumn(level, xDim - 1, y, z, SHORE_W); // east of the map
        if (alongY && x == -1)   return coastColumn(level, 0, y, z, SHORE_E);        // west of the map
        if (alongX && y == -1)   return coastColumn(level, x, 0, z, SHORE_S);        // north of the map
        return OPEN;
    }

    // `shore` unless the coastal map cell (cx, cy, z) is water, in which case OPEN.
    private static int coastColumn(Level level, int cx, int cy, int z, int shore) {
        boolean coastIsWater = z >= 0 && z < level.getZDim()
                && level.tileAt(cx, cy, z) instanceof WaterTile;
        return coastIsWater ? OPEN : shore;
    }

    /**
     * A wall sideways: the player can't walk into it, a box can't be pushed into it, and
     * wolves and boars won't step into it. It is still not solid, so it doesn't hold up a
     * box (or anything else) from above.
     */
    @Override
    public boolean isWall() {
        return true;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return false;
    }

    /**
     * Decorative water uses the depth key's "moving" tiebreak slot (0) rather than the
     * static one (x + 1): it lives outside the board, so x can be negative or >= the
     * board's x dimension, which would overflow the static slot into a neighbouring z rank.
     * Within one plane and z level, cells never overlap on screen, so the tiebreak doesn't
     * affect the picture. Board water sorts like any other tile.
     */
    @Override
    public double zOrder(Game game) {
        if (!decorative) {
            return super.zOrder(game);
        }
        return Drawable.depthKey(game, gridX, gridY, gridZ, true);
    }
}
