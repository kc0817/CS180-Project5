package src;

import java.awt.AlphaComposite;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * A collectable coin. It absorbs the old {@code CoinEffect}: the per-coin collect
 * animation state ({@link #t}, {@link #collecting}) lives here, and because the grid
 * slot points at this very object, finishing a collection just means replacing this
 * cell with {@link EmptyTile}.
 *
 * <p>Coins are a REST effect, not a move-in effect: they are passable (the player can
 * stand on the cell), so {@link #onArrive} — fired whenever the player comes to rest on
 * the tile, including after a gravity fall — starts the collection. {@code canEnter}
 * and {@code enter} stay the passable defaults, so a coin never blocks a hop.
 */
public class CoinTile extends Tile {
    public static final double RISE_LERP_TIME = 0.5;
    public static final int RISE_HEIGHT = 4;

    private boolean collecting;
    private double t;

    public CoinTile(String name, BufferedImage spritesheet,
                    int spritesheetX, int spritesheetY, int numFrames,
                    int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, numFrames, gridX, gridY, gridZ);
    }

    public boolean isCollecting() {
        return collecting;
    }

    /** True once the collect animation has played fully; Game then clears the cell. */
    public boolean isFinished() {
        return collecting && t > 1.0;
    }

    @Override
    public void onArrive(GameContext ctx) {
        if (collecting) {
            return; // counted once; the cell stays a coin until the effect finishes
        }
        collecting = true;
        t = 0;
        ctx.incrementCoins();
        ctx.addCollectingCoin(this);
    }

    @Override
    public void update(GameContext ctx) {
        if (!collecting) {
            return;
        }
        t += ctx.dt() / RISE_LERP_TIME;
    }

    @Override
    public double renderZ() {
        // While collecting, the coin rises with the effect; clamped so the render never
        // overshoots on the final (>1) frame before Game clears the cell.
        if (!collecting) {
            return gridZ;
        }
        return gridZ + Math.min(1.0, t) * RISE_HEIGHT;
    }

    @Override
    public boolean customZOrder() {
        return collecting;
    }
    @Override
    public double zOrder(Game game) {
        // While rising, key depth off the same lerped height the sprite is drawn at
        // (renderZ) rather than the static cell, so the coin sorts in front of / behind
        // other drawables according to where it actually appears mid-rise. Otherwise it
        // uses the ordinary grid-cell ordering.
        if (!collecting) {
            return super.zOrder(game);
        }
        int xDim = game.getCurLevel().getXDim();
        int area = xDim * game.getCurLevel().getYDim();
        return renderZ() * area + gridY * xDim + gridX;
    }

    @Override
    public void draw(Graphics g, GameContext ctx) {
        // While collecting, the rising/fading effect is NOT drawn here. The world loop
        // paints strictly by grid z, so the coin (still living at its original cell) would
        // be overpainted by higher-z tiles as it rises. Instead it is skipped here and drawn
        // on top in GamePanel's deferred overlay pass via drawCollectEffect. The idle coin
        // sits at its cell like any tile, so it draws normally.
        if (!collecting) {
            super.draw(g, ctx); // idle, frame-cycling coin strip
        }
    }

    /**
     * Draws the rising/fading collect effect on top of the world. Invoked by GamePanel's
     * overlay pass for every coin currently in Game's collecting list, after the grid loop
     * and the player have finished, so no tile can clip the animation.
     */
    public void drawCollectEffect(Graphics g, GameContext ctx) {
        if (!collecting) {
            return;
        }
        // Rising, fading coin-collect sprite once across the effect's life. t runs
        // monotonically 0->1, so derive the frame from it (the old bug used a value that
        // wrapped on every global frame tick and froze the animation).
        double tc = Math.min(1.0, Math.max(0.0, t));
        int s = GamePanel.spriteTileSize;
        int ds = GamePanel.drawScale;
        int frameN = Math.min((int) (tc * numFrames), numFrames - 1);
        int[] panel = ctx.panel().spriteGridCoordsToPanelCoords(
                ctx.camera(), renderX(), renderY(), renderZ());
        Graphics2D eg = (Graphics2D) g.create();
        eg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (1.0 - tc)));
        eg.drawImage(ctx.coinCollectSpritesheet(),
                panel[0], panel[1], panel[0] + s * ds, panel[1] + s * ds,
                frameN * s, 0, (frameN + 1) * s, s,
                ctx.panel());
        eg.dispose();
    }
}
