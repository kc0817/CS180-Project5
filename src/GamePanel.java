package src;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Comparator;
/**
 * The main drawing surface for the game.
 */
public class GamePanel extends JPanel {
    public static final double ANIMATION_DT = 1/8.; // 8 fps
    public static final int spriteTileSize = 32; // before draw scaling
    public static final int drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    public final int spriteTopPadding = 8; // empty rows above the top face's corner in each sprite cell, before draw scaling
    public static final double restartLerpTime = 1, restartWaitTime = 2, restartTextFadeRatio = .3;
    private Game game;

    public GamePanel(Game game) {
        this.game = game;
        // A JPanel only receives KeyEvents when it is focusable and focused,
        // so opt in and grab focus for the WASD controls below.
        setFocusable(true);
        addKeyListener(game.getInput());
        requestFocusInWindow();
    }

    // these 2 conversion functions are for drawing images (because their anchor points are not the actual corner of a rendered grid cell)
    public int[] spriteGridCoordsToPanelCoords(Camera c, double x, double y, double z) { // returns left edge of isometric tile
        // if the camera is placed in the center of a grid cube, then 
        // that grid cube should be drawn in the center of the screen
        double x_ = x - c.getX();
        double y_ = y - c.getY();
        double z_ = z - c.getZ();

        // int isoY = getHeight()/2 + (int)((8 * (x_ + y_) - z_ * tileHeight) * drawScale);
        // int isoX = getWidth()/2 + (int)((16 * (x_ - y_)) * drawScale);
        int screenX = (int)((16 * x_ - 16 * y_ - 16) * drawScale) + getWidth()/2;
        int screenY = (int)((8 * x_ + 8 * y_ - 9*z_ - 16) * drawScale) + getHeight()/2;
        return new int[] {screenX, screenY};
    }
    public double[] spritePanelCoordsToGridCoords(Camera c, int sx, int sy, double gridZ) {
        Vector2 arg = new Vector2(
            (sx-getWidth()/2)/drawScale + 16,
            (sy-getHeight()/2)/drawScale + 9 * (gridZ - c.getZ()) + 16
        );
        double i = 1/256. * (8 * arg.x + 16 * arg.y) + c.getX();
        double j = 1/256. * (-8 * arg.x + 16 * arg.y) + c.getY();

        return new double[] {i, j};
    }

    // this is for anything that is not an image that I want to draw in the isometric screen space
    public int[] nonSpriteGridCoordsToPanelCoords(Camera c, double x, double y, double z) { // returns left edge of isometric tile
        // if the camera is placed in the center of a grid cube, then 
        // that grid cube should be drawn in the center of the screen
        double x_ = x - c.getX();
        double y_ = y - c.getY();
        double z_ = z - c.getZ();

        // int isoY = getHeight()/2 + (int)((8 * (x_ + y_) - z_ * tileHeight) * drawScale);
        // int isoX = getWidth()/2 + (int)((16 * (x_ - y_)) * drawScale);
        int screenX = (int)((16 * x_ - 16 * y_) * drawScale) + getWidth()/2;
        int screenY = (int)((8 * x_ + 8 * y_ - 9*z_) * drawScale) + getHeight()/2;
        return new int[] {screenX, screenY};
    }
    public double[] nonSpritePanelCoordsToGridCoords(Camera c, int sx, int sy, double gridZ) {
        Vector2 arg = new Vector2(
            (sx-getWidth()/2)/drawScale,
            (sy-getHeight()/2)/drawScale + 9 * (gridZ - c.getZ())
        );
        double i = 1/256. * (8 * arg.x + 16 * arg.y) + c.getX();
        double j = 1/256. * (-8 * arg.x + 16 * arg.y) + c.getY();

        return new double[] {i, j};
    }
    

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Level level = game.getCurLevel();
        Camera c = game.getCamera();
        // int z_min = 0, z_max = level.getZDim();
        int z_min = Math.max(0, (int)(c.getZ() - c.getHeight()*16/9.)-1);
        int z_max = Math.min(level.getZDim(), (int)(c.getZ() + c.getHeight()*16/9.)+1);
        // int y_min = 0;
        // int y_max = level.getYDim();
        // Vector2 origin = new Vector2(c.getX(), c.getY());
        // Grid-space directions of the screen's horizontal and vertical axes.
        // In spriteGridCoordsToPanelCoords, isoX ∝ (x - y) and isoY ∝ (x + y) with no
        // √2 term, so these basis vectors must stay UN-normalized: the screen
        // corner offset is exactly i.mult(width/2).add(j.mult(height)).
        // Vector2 i = new Vector2(1, -1), j = new Vector2(-1, -1);

        // Vector2 diag = i.mult(c.getWidth()/2.).add(j.mult(c.getHeight())); // from camera to top right of camera frame (expressed in grid coords)
        // Vector2 topRight = origin.add(diag); 
        // Vector2 bottomLeft = origin.sub(diag);

        // The player's current tile drives both the depth ordering and the
        // translucency rule below. Use its integer grid cell so the comparisons
        // line up with the (x, y, z) tile indices the loops iterate.
        Player player = game.getPlayer();
        int playerX = player.getGridX();
        int playerY = player.getGridY();
        int playerZ = player.getGridZ();
        boolean playerDrawn = false;

        // Collect every visible Drawable into a single list, then draw it back-to-
        // front. Normal tiles are appended in the loop's (z, y, x) painter order, so
        // the list is already depth-correct for them. A tile whose customZOrder() is
        // true is instead inserted into its sorted (ascending zOrder) slot so it lands
        // in the right depth relative to everything already gathered. The player is
        // added at the same painter-order point it used to be drawn, and a final
        // fallback covers the case where it sorts after the last visible tile.
        ArrayList<Drawable> drawables = new ArrayList<>();

        for (int z = z_min; z < z_max; z++) {
            // double zShift = (z - c.getZ()) * tileHeight / 16.0;
            // int y_min = Math.max(0, (int) Math.floor(topRight.y + zShift)-1);
            // int y_max = Math.min(level.getYDim(), (int) Math.floor(bottomLeft.y + zShift) + 1);
            double[] topRight = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomLeft = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);
            double[] topLeft = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomRight = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);

            int y_min = Math.max(0, (int)topRight[1]-1);
            int y_max = Math.min(level.getYDim(), (int)(bottomLeft[1])+1);
            // screenX depends only on (x - y) and screenY (at fixed z) only on (x + y),
            // so the four screen edges are lines of constant (x - y) or (x + y). The
            // visible grid region is the parallelogram they bound. For a fixed y:
            //   left/right edges  ->  x in [leftEdge + y,  rightEdge + y]
            //   top/bottom edges  ->  x in [topEdge - y,   bottomEdge - y]
            // Intersecting both pairs tightens every row to its true span, so the
            // triangular off-screen swaths at all four edges are skipped.
            double leftEdge  = Math.min(topLeft[0] - topLeft[1], bottomLeft[0] - bottomLeft[1]);
            double rightEdge = Math.max(topRight[0] - topRight[1], bottomRight[0] - bottomRight[1]);
            double topEdge    = Math.min(topLeft[0] + topLeft[1], topRight[0] + topRight[1]);
            double bottomEdge = Math.max(bottomLeft[0] + bottomLeft[1], bottomRight[0] + bottomRight[1]);
            for (int y = y_min; y < y_max; y++) {
                int x_min = Math.max(0, (int)Math.floor(Math.max(leftEdge + y, topEdge - y)) - 3);
                int x_max = Math.min(level.getXDim(), (int)Math.ceil(Math.min(rightEdge + y, bottomEdge - y)) + 1);
                for (int x = x_min; x < x_max; x++) {
                    // Painter's order: the loops sort by (z, y, x) ascending, so
                    // emit the player just before the first tile that sorts after
                    // its cell. That way tiles nearer the camera are drawn on top
                    // of the player and tiles behind it are drawn underneath.
                    if (!playerDrawn && (z > playerZ
                            || (z == playerZ && (y > playerY
                            || (y == playerY && x > playerX))))) {
                        insertSortedByZ(drawables, player);
                        playerDrawn = true;
                    }
                    // The grid now stores live Tile objects, so each cell contributes
                    // itself to the draw list. Drawing stays fully polymorphic: a static
                    // tile uses Tile's default sprite draw, a sliding block animates via
                    // its own render position, a collecting coin runs its rising/fading
                    // animation, and an EmptyTile draws nothing. Custom-Z-order tiles are
                    // woven into their sorted depth slot; every other drawable is appended
                    // (the loop's (z, y, x) order already matches its depth).
                    Tile tile = level.tileAt(x, y, z);
                    if (tile.customZOrder()) {
                        insertSortedByZ(drawables, tile);
                    } else {
                        drawables.add(tile);
                    }
                }
            }
        }

        if (!playerDrawn) {
            // Player sorts at or after the last visible tile: insert it so it draws on top.
            insertSortedByZ(drawables, player);
            playerDrawn = true;
        }

        // Front-to-back: the list is maintained in ascending draw-key (depth) order —
        // normal tiles were appended in the loops' (z, y, x) order, the player at its
        // painter-order slot, and every custom-Z tile was inserted into its sorted
        // position — so a single forward pass paints back-to-front correctly.
        for (Drawable d : drawables) {
            d.draw(g, game);
        }

        Graphics2D g2 = (Graphics2D)g;
        Player p = player;
        // Draw the player's footprint as the isometric unit-square it occupies at
        // its current height. The four base corners of the tile (rx,ry)-(rx+1,ry+1)
        // where rx/ry are the continuous tile-corner coords (render center - 0.5),
        // projected through the same iso transform as tiles at height renderZ, form
        // the parallelogram (a diamond in screen space). Using renderX/Y/Z instead
        // of the snapped grid cell makes it slide smoothly during hops and climbs.
        // double rx = p.getX() - 0.5;
        // double ry = p.getY() - 0.5;
        double rx = p.getX();
        double ry = p.getY();
        double rz = p.getZ();
        int[] c0 = nonSpriteGridCoordsToPanelCoords(c, rx,     ry,     rz);
        int[] c1 = nonSpriteGridCoordsToPanelCoords(c, rx + 1, ry,     rz);
        int[] c2 = nonSpriteGridCoordsToPanelCoords(c, rx + 1, ry + 1, rz);
        int[] c3 = nonSpriteGridCoordsToPanelCoords(c, rx,     ry + 1, rz);
        int[] px = {c0[0], c1[0], c2[0], c3[0]};
        int[] py = {c0[1], c1[1], c2[1], c3[1]};
        g2.setColor(new Color(0, 0, 0, 90));
        g2.fillPolygon(px, py, 4);
        g2.setColor(Color.black);
        g2.drawPolygon(px, py, 4);

        // Deferred overlay pass: draw every collecting coin's rising/fading effect on top of
        // the world (and the player). The world loop skips these coins (see CoinTile.draw),
        // so this is the only place the collect animation renders; drawing it last guarantees
        // higher-z tiles painted in later grid passes can't clip it. The tradeoff is the
        // sparkle also floats over genuinely-foreground tiles, which reads correctly for a
        // brief rising-fade. See docs/DECISIONS.md.
        for (CoinTile coin : game.getCollectingCoins()) {
            coin.drawCollectEffect(g, game);
        }

        g2.setColor(Color.black);
        double dx = c.getWidth() / 2 * spriteTileSize * drawScale;
        double dy = c.getHeight() / 2 * spriteTileSize * drawScale;
        int left = (int)(getWidth()/2. - dx);
        int top = (int)(getHeight()/2. - dy);
        int screenWidth = (int)(2 * dx);
        int screenHeight = (int)(2 * dy);
        if (game.getInput().drawBlackBars) {
            g2.fillRect(0, 0, left, getHeight());
            g2.fillRect(0, 0, getWidth(), top);
            g2.fillRect(0, screenHeight + top, getWidth(), top);
            g2.fillRect(screenWidth + left, 0, left, getHeight());

            g2.drawLine(0, getHeight()/2, getWidth(), getHeight()/2);
            g2.drawLine(getWidth()/2, 0, getWidth()/2, getHeight());
        } else {
            g2.drawRect(left, top, screenWidth, screenHeight);
        }

        // Drawn LAST so it paints over the whole world. A screen-covering wipe that
        // announces the next level when Game.restart was triggered (e.g. by a Goal tile).
        drawRestartOverlay(g2);
    }

    // The restart transition, drawn over the finished frame. It runs as a single
    // timeline keyed off game.timeSinceRestart(), in four sequential phases:
    //   1. WIPE IN  (restartLerpTime): a full-height black rect grows from the left
    //      edge until it covers the screen.
    //   2. HOLD     (restartWaitTime): fully black; "Level N" fades in, sits, fades out.
    //      The text alpha uses restartTextFadeRatio of the hold for each edge fade.
    //   3. WIPE OUT (restartLerpTime): the rect's LEFT edge sweeps right until the
    //      screen is clear again.
    // After the final phase Game's flag is cleared (see Game.update), so this only
    // draws while the animation is actually in flight.
    private void drawRestartOverlay(Graphics2D g) {
        if (!game.restarting()) {
            return;
        }
        int W = getWidth();
        int H = getHeight();
        double t = game.timeSinceRestart();
        double fade = restartWaitTime * restartTextFadeRatio; // each text edge, seconds
        double wipeInEnd = restartLerpTime;
        double holdEnd = wipeInEnd + restartWaitTime;
        double wipeOutEnd = holdEnd + restartLerpTime;

        // Past the very end: nothing to draw (Game clears the flag the same tick).
        if (t >= wipeOutEnd) {
            return;
        }

        Color prev = g.getColor();
        Composite prevComp = g.getComposite();
        g.setColor(Color.black);
        try {
            if (t < wipeInEnd) {
                // Phase 1: width grows 0 -> W from the left edge.
                double p = clamp01(t / restartLerpTime);
                g.fillRect(0, 0, (int) Math.round(W * p), H);
            } else if (t < holdEnd) {
                // Phase 2: screen fully black, with the level banner fading in/out.
                g.fillRect(0, 0, W, H);
                double ht = t - wipeInEnd; // 0 -> restartWaitTime within the hold
                double alpha;
                if (ht < fade) {
                    alpha = clamp01(ht / fade);                 // fade in
                } else if (ht > restartWaitTime - fade) {
                    alpha = clamp01((restartWaitTime - ht) / fade); // fade out
                } else {
                    alpha = 1.0;                                // full hold
                }
                drawRestartText(g, "Level " + (game.getCurLevelI() + 1), alpha, W, H);
            } else {
                // Phase 3: left edge sweeps 0 -> W, shrinking the panel from the left.
                double p = clamp01((t - holdEnd) / restartLerpTime);
                int edge = (int) Math.round(W * p);
                g.fillRect(edge, 0, W - edge, H);
            }
        } finally {
            g.setComposite(prevComp);
            g.setColor(prev);
        }
    }

    // Centres the restart banner in white, scaled to the panel and faded by alpha.
    private void drawRestartText(Graphics2D g, String text, double alpha, int W, int H) {
        if (alpha <= 0) {
            return;
        }
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        g.setColor(Color.white);
        int fontSize = Math.max(24, H / 8);
        g.setFont(g.getFont().deriveFont(Font.BOLD, (float) fontSize));
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        FontMetrics fm = g.getFontMetrics();
        int tx = (W - fm.stringWidth(text)) / 2;
        int ty = (H - fm.getHeight()) / 2 + fm.getAscent();
        g.drawString(text, tx, ty);
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }

    /**
     * Inserts {@code d} into {@code drawables}, which is kept sorted by ascending
     * {@link #drawKey}, so the list stays back-to-front after every insertion. A stable
     * (first-slot-that-does-not-exceed) placement preserves painter order among equal
     * depths.
     */
    private void insertSortedByZ(ArrayList<Drawable> drawables, Drawable d) {
        double key = d.zOrder(game);
        int i = drawables.size();
        while (i > 0 && drawables.get(i - 1).zOrder(game) > key) {
            i--;
        }
        drawables.add(i, d);
    }
}
