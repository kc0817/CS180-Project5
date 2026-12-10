package tiles;

import java.awt.image.BufferedImage;

import main.Game;
import main.GameContext;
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

    // True for the off-board ring GamePanel draws; false for water in the level board.
    private final boolean decorative;

    /** Board water at (gridX, gridY, gridZ). */
    public WaterTile(BufferedImage spritesheet, int spritesheetX, int spritesheetY, int gridX, int gridY, int gridZ) {
        this(spritesheet, spritesheetX, spritesheetY, gridX, gridY, gridZ, false);
    }

    /**
     * @param decorative true for the off-board water GamePanel draws around the map
     */
    public WaterTile(BufferedImage spritesheet, int spritesheetX, int spritesheetY, int gridX, int gridY, int gridZ, boolean decorative) {
        super("water", spritesheet, spritesheetX, spritesheetY, 0, gridX, gridY, gridZ);
        this.decorative = decorative;
    }

    // --- Decorative water around the map ---
    // Within COAST_BAND tiles of the map, each water cell is picked at random (but the same
    // every frame, see decorativeSprite) from plain water and stones in water. Past that,
    // it is OPEN_WATER.
    public static final int COAST_BAND = 4;
    // Chance that a cell right against the map is plain water; the rest is stones.
    public static double WATER_CHANCE = 0.6;
    // How much the stones' total chance drops for each tile further from the map.
    public static double STONE_FALLOFF = 0.15;
    // Spritesheet cells: plain water (w, w2, w3), all equally likely.
    public static final int[][] WATER_SPRITES = {{6, 8}, {7, 8}, {8, 8}};
    // Spritesheet cells of the stones in water (s4w, s7w, s8w, s9w) and their relative
    // weights within the stones' share: s8w and s9w come up a bit more often.
    public static final int[][] STONE_SPRITES = {{2, 7}, {1, 7}, {9, 6}, {10, 6}};
    public static double[] STONE_WEIGHTS = {1, 1, 1.5, 1.5};
    // Spritesheet cell of the water past the band.
    public static final int[] OPEN_WATER = {6, 8};

    /**
     * The spritesheet cell to draw for decorative water at (x, y), a cell outside the
     * xDim-by-yDim map. A cell's distance from the map is how many rings out it is (1 for
     * the cells touching the map, corners included). Within {@link #COAST_BAND}, the stones
     * get (1 - WATER_CHANCE) at distance 1, minus STONE_FALLOFF per ring after that; the rest
     * is plain water. The pick comes from a hash of (x, y, seed), so it is random-looking
     * but the same on every frame.
     *
     * @param seed varies the pattern, e.g. per level
     */
    public static int[] decorativeSprite(int x, int y, int xDim, int yDim, long seed) {
        int dx = Math.max(0, Math.max(-x, x - (xDim - 1)));
        int dy = Math.max(0, Math.max(-y, y - (yDim - 1)));
        int distance = Math.max(dx, dy);
        if (distance > COAST_BAND) {
            return OPEN_WATER;
        }
        double stoneChance = Math.max(0, (1 - WATER_CHANCE) - STONE_FALLOFF * (distance - 1));
        double r = random(x, y, seed);
        if (r >= stoneChance) {
            // Plain water: spread the remaining [stoneChance, 1) evenly over the sprites.
            double t = (r - stoneChance) / (1 - stoneChance);
            return WATER_SPRITES[Math.min(WATER_SPRITES.length - 1, (int) (t * WATER_SPRITES.length))];
        }
        double totalWeight = 0;
        for (double w : STONE_WEIGHTS) {
            totalWeight += w;
        }
        double pick = r / stoneChance * totalWeight;
        for (int i = 0; i < STONE_SPRITES.length; i++) {
            pick -= STONE_WEIGHTS[i];
            if (pick < 0) {
                return STONE_SPRITES[i];
            }
        }
        return STONE_SPRITES[STONE_SPRITES.length - 1];
    }

    // A uniform value in [0, 1) determined by (x, y, seed): the SplitMix64 mixer, so
    // neighbouring cells get unrelated values.
    private static double random(int x, int y, long seed) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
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
