package src;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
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
    public static int drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    public final int spriteTopPadding = 8; // empty rows above the top face's corner in each sprite cell, before draw scaling
    public static final double restartLerpTime = 1, restartWaitTime = 2, restartTextFadeRatio = .3;
    // Gap (px) between the drawn game area's top-left corner and the overlaid Home button,
    // so the button sits just inside the game rectangle rather than flush in its corner.
    public final int uiBuffer = 10;

    // buffer between the actual window screen and the game screen in which i draw in
    public final int screenBuffer = 50;

    private Supervisor supervisor;
    private Game game;
    private int left, top, screenWidth, screenHeight;
    // The Home button overlaid on top of the world. It is a child component positioned
    // every paint at (left + buffer, top + buffer); may be null until the Supervisor sets it.
    private JButton homeButton;
    // The Restart button, overlaid just to the right of Home (separated by uiBuffer). It
    // reuses the goal-reached restart infrastructure to reload the CURRENT level fresh.
    // Positioned every paint relative to the Home button; may be null until set.
    private JButton restartButton;
    // The bold pixel font (assets/boldpixels.ttf) in its BASE (unsized) form, used for the
    // right-aligned HUD status labels and the Home button. Derived each paint to the HUD row
    // height so the bitmap font scales by an integer factor and stays pixel-perfect.
    private Font uiFont;
    // The shared HUD row height in px: the nearest multiple of 16 to 8 * drawScale. The Home
    // button height, the coin sprite square, and the label font size all equal this so the
    // three read as one aligned, crisp row. Recomputed every paint (drawScale changes).
    private int hudRowHeight = 16;

    public GamePanel(Supervisor supervisor) {
        this.supervisor = supervisor;
        this.game = supervisor.getGame();
        // A JPanel only receives KeyEvents when it is focusable and focused,
        // so opt in and grab focus for the WASD controls below.
        setFocusable(true);
        addKeyListener(game.getInput());
        requestFocusInWindow();
    }

    /**
     * Installs the Home button as an overlaid child of this panel. The panel uses a null
     * layout so the button can be positioned (in paintComponent) at the top-left of the
     * drawn game area rather than being laid out in a strip that would shrink the panel.
     */
    public void setHomeButton(JButton homeButton) {
        this.homeButton = homeButton;
        setLayout(null);
        add(homeButton);
    }

    /**
     * Installs the Restart button as an overlaid child of this panel, mirroring {@link
     * #setHomeButton}. It is positioned each paint just to the right of the Home button
     * (a uiBuffer gap between them) so the two read as one aligned HUD control group.
     */
    public void setRestartButton(JButton restartButton) {
        this.restartButton = restartButton;
        setLayout(null);
        add(restartButton);
    }

    /**
     * Asks the Supervisor to return to the title page. Used by Game when the player beats
     * the final level (instead of looping back to level 1).
     */
    public void returnToTitle() {
        if (supervisor != null) {
            supervisor.returnToTitle();
        }
    }

    /**
     * Installs the font used to draw the HUD status labels. Kept out of the constructor so
     * the Supervisor can load and derive the TTF once, then hand the sized font to the panel.
     */
    public void setUIFont(Font uiFont) {
        this.uiFont = uiFont;
    }

    // these 2 conversion functions are for drawing images (because their anchor points are not the actual corner of a rendered grid cell)
    public int[] spriteGridCoordsToPanelCoords(Camera c, double x, double y, double z) { // returns left edge of isometric tile
        // if the camera is placed in the center of a grid cube, then 
        // that grid cube should be drawn in the center of the screen
        double x_ = x - c.getX();
        double y_ = y - c.getY();
        double z_ = z - c.getZ();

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

    public int left() {
        return left;
    }
    public int top() {
        return top;
    }
    public int screenWidth() {
        return screenWidth;
    }
    public int screenHeight() {
        return screenHeight;
    }
    

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);

        Camera c = game.getCamera();

        // Dynamically fit drawScale so the (cameraW x cameraH) viewport fills the inset
        // drawable region — the window minus a screenBuffer border on every side. Taking
        // the min of the two ratios picks the binding dimension, which accounts for BOTH
        // the camera aspect ratio (c.getWidth()/c.getHeight()) and the window aspect ratio
        // (getWidth()/getHeight(), folded into availW/availH).
        double availW = getWidth() - 2 * screenBuffer;
        double availH = getHeight() - 2 * screenBuffer;
        // The un-scaled viewport is spriteTileSize*W wide by spriteTileSize*H tall, so the
        // scale that fits each axis is avail/(spriteTileSize*dim). Clamp to >= 1: a window
        // smaller than the inset must not drive drawScale to 0, which would divide-by-zero
        // in the panel<->grid conversion functions.
        double scale = Math.min(availW / (spriteTileSize * c.getWidth()),
                                availH / (spriteTileSize * c.getHeight()));
        drawScale = Math.max(1, (int) scale);

        // calculating screen properties for which game will be drawn
        double dx = c.getWidth() / 2 * spriteTileSize * drawScale;
        double dy = c.getHeight() / 2 * spriteTileSize * drawScale;
        screenWidth = (int)(2 * dx);
        screenHeight = (int)(2 * dy);
        // Anchor the fitted box inside the inset region. Because the inset is symmetric
        // about the panel centre and the world is still projected about that centre, this
        // equals getWidth()/2 - dx; it is written in terms of screenBuffer to make the new
        // border explicit. The binding axis snaps the box flush to the screenBuffer border;
        // the other axis letterboxes inside it.
        left = (int)Math.round(screenBuffer + (availW - 2 * dx) / 2.);
        top = (int)Math.round(screenBuffer + (availH - 2 * dy) / 2.);

        // Shared HUD row height: the nearest multiple of 16 to 8 * drawScale (the factor of
        // 16 keeps the pixel font and the 32px coin sprite scaling by an integer / half
        // step, so nothing blurs). Used for the Home button and the status labels below.
        hudRowHeight = Math.max(16, (int) Math.round(8 * drawScale / 16.) * 16);

        // Re-pin the overlaid Home button just inside the drawn game area's top-left
        // corner. Done here (not via a layout/listener) because left/top are recomputed
        // every paint. Swing paints child components on top of this panel's output. Its
        // height is forced to the HUD row and its font derived from that row so the whole
        // HUD shares one pixel-perfect size.
        // The HUD buttons and status labels are hidden for the whole restart wipe so the
        // transition reads as a clean black screen. The buttons are child components, so
        // they must be explicitly hidden (setVisible) — they'd otherwise paint over the
        // wipe. (Bounds are still updated each paint so they reappear correctly aligned.)
        boolean hudHidden = game.restarting();
        if (homeButton != null) {
            homeButton.setVisible(!hudHidden);
            if (uiFont != null) {
                homeButton.setFont(uiFont.deriveFont(Font.BOLD, (float) hudRowHeight));
            }
            Dimension pref = homeButton.getPreferredSize();
            homeButton.setBounds(left + uiBuffer, top + uiBuffer, pref.width, hudRowHeight);

            // The Restart button sits to the right of Home with a uiBuffer gap between the
            // two, sharing the same top and HUD-row height so they form one aligned group.
            if (restartButton != null) {
                restartButton.setVisible(!hudHidden);
                if (uiFont != null) {
                    restartButton.setFont(uiFont.deriveFont(Font.BOLD, (float) hudRowHeight));
                }
                Dimension rPref = restartButton.getPreferredSize();
                int restartX = left + uiBuffer + pref.width + uiBuffer;
                restartButton.setBounds(restartX, top + uiBuffer, rPref.width, hudRowHeight);
            }
        }

        Level level = game.getCurLevel();
        int z_min = Math.max(0, (int)(c.getZ() - c.getHeight()*16/9.)-1);
        int z_max = Math.min(level.getZDim(), (int)(c.getZ() + c.getHeight()*16/9.)+1);
        
        Player player = game.getPlayer();
        int playerX = player.getGridX();
        int playerY = player.getGridY();
        int playerZ = player.getGridZ();
        boolean playerDrawn = false;

        ArrayList<Drawable> drawables = new ArrayList<>();

        for (int z = z_min; z < z_max; z++) {
            double[] topRight = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomLeft = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);
            double[] topLeft = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomRight = spritePanelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);

            int y_min = Math.max(0, (int)topRight[1]-1);
            int y_max = Math.min(level.getYDim(), (int)(bottomLeft[1])+1);
            double leftEdge  = Math.min(topLeft[0] - topLeft[1], bottomLeft[0] - bottomLeft[1]);
            double rightEdge = Math.max(topRight[0] - topRight[1], bottomRight[0] - bottomRight[1]);
            double topEdge    = Math.min(topLeft[0] + topLeft[1], topRight[0] + topRight[1]);
            double bottomEdge = Math.max(bottomLeft[0] + bottomLeft[1], bottomRight[0] + bottomRight[1]);
            for (int y = y_min; y < y_max; y++) {
                int x_min = Math.max(0, (int)Math.floor(Math.max(leftEdge + y, topEdge - y)) - 3);
                int x_max = Math.min(level.getXDim(), (int)Math.ceil(Math.min(rightEdge + y, bottomEdge - y)) + 1);
                for (int x = x_min; x < x_max; x++) {
                    if (!playerDrawn && (z > playerZ
                            || (z == playerZ && (y > playerY
                            || (y == playerY && x > playerX))))) {
                        insertSortedByZ(drawables, player);
                        playerDrawn = true;
                    }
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

        for (Drawable d : drawables) {
            d.draw(g, game);
        }

        Graphics2D g2 = (Graphics2D)g;
        Player p = player;
        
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
        
        for (CoinTile coin : game.getCollectingCoins()) {
            coin.drawCollectEffect(g, game);
        }

        g2.setColor(Color.black);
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

        // HUD status labels (coin count + level) drawn over the world and the wipe, the
        // same way the overlaid Home button paints on top of this panel's output. Skipped
        // during a restart wipe (along with the buttons) so the transition is just black.
        if (!game.restarting()) {
            drawStatusLabels(g2);
        }
    }

    /**
     * Draws the two right-aligned HUD labels at the top-right of the drawn game area:
     * a coin label on the left (the number of coins collected followed by the coin sprite)
     * and the level label on the right ("Level n", 1-indexed). Aligned like the Home button
     * — its top sits at (top + uiBuffer) and its right edge at
     * (left + screenWidth - uiBuffer), so the level text is the right-most element.
     */
    private void drawStatusLabels(Graphics2D g) {
        if (uiFont == null || game == null) {
            return;
        }
        BufferedImage coinSprite = game.coinCollectSpritesheet();
        if (coinSprite == null) {
            return;
        }

        String coinsStr = String.valueOf(game.getCoinsCollected());
        String levelStr = "Level " + (game.curLevel() + 1);
        final int rowH = hudRowHeight; // square sprite size + font size, shared with the Home button
        final int labelGap = uiBuffer; // gap between the coin label and the level label
        final int numSpriteGap = 4; // gap between the coin count and the coin sprite

        Font prevFont = g.getFont();
        Color prevColor = g.getColor();
        // Size the font to the HUD row height (a multiple of 16) for pixel-perfect glyphs.
        g.setFont(uiFont.deriveFont(Font.BOLD, (float) rowH));
        g.setColor(Color.black);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        try {
            FontMetrics fm = g.getFontMetrics();
            int levelW = fm.stringWidth(levelStr);
            int coinsW = fm.stringWidth(coinsStr);

            int rightAnchor = left + screenWidth - uiBuffer;
            int groupTop = top + uiBuffer;

            // The level label is the right-most element; everything else stacks to its left.
            int levelX = rightAnchor - levelW;
            int spriteX = levelX - labelGap - rowH;
            int coinsX = spriteX - numSpriteGap - coinsW;

            // Vertically centre the text baselines on the sprite's mid-line so the whole
            // group reads as a single aligned row.
            int midY = groupTop + rowH / 2;
            int baseline = midY - fm.getHeight() / 2 + fm.getAscent();

            g.drawString(coinsStr, coinsX, baseline);
            // Source is always the (0, 0, 32, 32) region; the destination is the square row.
            g.drawImage(coinSprite,
                    spriteX, groupTop, spriteX + rowH, groupTop + rowH,
                    10, 10, 22, 22, this);
            g.drawString(levelStr, levelX, baseline);
        } finally {
            g.setFont(prevFont);
            g.setColor(prevColor);
        }
    }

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
                drawRestartText(g, "Level " + (game.curLevel() + 1), alpha, W, H);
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
