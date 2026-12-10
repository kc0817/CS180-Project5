package tiles;

import java.awt.AlphaComposite;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import main.Game;
import main.GameContext;
import main.GamePanel;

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
    public static final int drawYOffset = -5;

    private boolean collecting;
    private double t;

    // Same layout as the coin strip (numFrames frames, one row), so the shadow frame
    // always matches the coin frame drawn above it.
    private final BufferedImage shadowSpritesheet;

    public CoinTile(String name, BufferedImage spritesheet, BufferedImage shadowSpritesheet,
                    int spritesheetX, int spritesheetY, int numFrames,
                    int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, numFrames, gridX, gridY, gridZ);
        this.shadowSpritesheet = shadowSpritesheet;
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
    }

    @Override
    public void update(GameContext ctx) {
        if (!collecting) {
            return;
        }
        t += ctx.dt() / RISE_LERP_TIME;

        // Only clear the cell if it still holds this coin: a box pushed onto a coin
        // takes over the cell, and the coin finishes its animation off-grid.
        if (isFinished() && ctx.tileAt(gridX, gridY, gridZ) == this)
            ctx.level().set(gridX, gridY, gridZ, EmptyTile.INSTANCE);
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
    public void draw(Graphics g, GameContext ctx) {
        // While collecting, the rising/fading effect is NOT drawn here. The world loop
        // paints strictly by grid z, so the coin (still living at its original cell) would
        // be overpainted by higher-z tiles as it rises. Instead it is skipped here and drawn
        // on top in GamePanel's deferred overlay pass via drawCollectEffect. The idle coin
        // sits at its cell like any tile, so it draws normally.
        if (!collecting) {
            int frameN = numFrames == 0 ? 0 : ctx.frame() % numFrames;
            drawShadow(g, ctx, frameN, 1.0f);
            drawCoin(g, ctx, frameN, 1.0f); // idle, frame-cycling coin strip
        } else {
            // Rising, fading coin-collect sprite once across the effect's life. t runs
            // monotonically 0->1, so derive the frame from it (the old bug used a value that
            // wrapped on every global frame tick and froze the animation).
            double tc = Math.min(1.0, Math.max(0.0, t));
            int frameN = Math.min((int) (tc * numFrames), numFrames - 1);
            drawShadow(g, ctx, frameN, (float) (1.0 - tc));
            drawCoin(g, ctx, frameN, (float) (1.0 - tc));
        }
    }

    // Draws coin frame `frameN` at the render position, raised by drawYOffset (unscaled
    // sprite pixels; negative is up). Both the idle coin and the collect effect go through
    // here so the offset applies to both. The shadow is not offset: it stays on the ground.
    private void drawCoin(Graphics g, GameContext ctx, int frameN, float alpha) {
        int s = GamePanel.spriteTileSize;
        int span = GamePanel.spriteSpan(s);
        int sx = (spritesheetX + frameN) * s;
        int sy = spritesheetY * s;
        int[] panel = ctx.panel().spriteGridCoordsToPanelCoords(
                ctx.camera(), renderX(), renderY(), renderZ());
        panel[1] += GamePanel.px(drawYOffset);
        Graphics2D cg = (Graphics2D) g.create();
        cg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        cg.drawImage(getSpritesheet(),
                panel[0], panel[1], panel[0] + span, panel[1] + span,
                sx, sy, sx + s, sy + s, ctx.panel());
        cg.dispose();
    }

    /**
     * Draws the shadow on the first solid tile below the coin, i.e. in the cell just
     * above that ground tile (ground at z-2 puts the shadow at z-1; ground at z-1 puts
     * it in the coin's own cell). Nothing is drawn if there is no ground below, or if a
     * box has taken over the coin's cell (the coin is finishing its rise off-grid and
     * the shadow would paint over the box).
     */
    private void drawShadow(Graphics g, GameContext ctx, int frameN, float alpha) {
        if (shadowSpritesheet == null || ctx.tileAt(gridX, gridY, gridZ) != this) {
            return;
        }
        int shadowZ = -1;
        for (int z = gridZ - 1; z >= 0 && ctx.inBounds(gridX, gridY, z); z--) {
            if (ctx.tileAt(gridX, gridY, z).isSolid()) {
                shadowZ = z + 1;
                break;
            }
        }
        if (shadowZ < 0) {
            return;
        }

        int s = GamePanel.spriteTileSize;
        int span = GamePanel.spriteSpan(s);
        int sx = (spritesheetX + frameN) * s;
        int sy = spritesheetY * s;
        int[] panel = ctx.panel().spriteGridCoordsToPanelCoords(
                ctx.camera(), gridX, gridY, shadowZ);
        Graphics2D sg = (Graphics2D) g.create();
        sg.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        sg.drawImage(shadowSpritesheet,
                panel[0], panel[1], panel[0] + span, panel[1] + span,
                sx, sy, sx + s, sy + s, ctx.panel());
        sg.dispose();
    }
}
