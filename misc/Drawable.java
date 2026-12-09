package misc;

import java.awt.Graphics;

import main.Game;
import main.GameContext;
import main.Level;

public interface Drawable {
    public void draw(Graphics g, GameContext ctx);
    public double zOrder(Game game);

    // Extra z ranks above the map so things drawn above the top layer (a coin rises
    // CoinTile.RISE_HEIGHT cells while being collected) still sort correctly.
    int Z_HEADROOM = 8;

    /**
     * The painter's-order key shared by everything drawn in the world: draw in ascending
     * order and the scene comes out back to front.
     *
     * <p>Picture a vertical plane holding the z axis and the vector (x, -y), i.e. every cell
     * with the same {@code x + y}. The plane starts at the back corner (x + y = 0) and steps
     * forward one cell at a time; within a plane, cells are drawn bottom (low z) to top.
     * Cells with the same plane and z sit side by side on screen and never overlap, so x is
     * only a deterministic tiebreaker there.
     *
     * <p>Something {@code moving} (player, wolf, sliding box, rising coin) can sit between
     * two planes or z levels. It ranks in the FORWARD plane and the UPPER z level (ceil), so
     * e.g. the floor tile it is hopping onto never draws over it; and it draws BEFORE the
     * static tiles of that same plane and z, since one of those can be in front of the cell
     * it is leaving.
     */
    static double depthKey(Game game, double x, double y, double z, boolean moving) {
        Level level = game.getCurLevel();
        int xSpan = level.getXDim() + 1; // tiebreak slots: 0 = moving, 1..xDim = tile x + 1
        int zSpan = level.getZDim() + Z_HEADROOM;
        double eps = 1e-9; // absorb float noise so a resting position isn't bumped up a rank
        long plane = (long) Math.ceil(x + y - eps);
        long zRank = Math.max(0, Math.min(zSpan - 1, (long) Math.ceil(z - eps)));
        double tie = moving ? 0 : x + 1;
        return ((double) plane * zSpan + zRank) * xSpan + tie;
    }
}
