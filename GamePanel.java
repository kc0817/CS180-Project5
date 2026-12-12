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
import java.awt.Rectangle;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Font;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.Transparency;
import java.util.ArrayList;
import java.util.Comparator;
/**
 * The main drawing surface for the game.
 */
public class GamePanel extends JPanel {
    public static final double ANIMATION_DT = 1/8.; // 8 fps
    public static final int spriteTileSize = 32; // before draw scaling
    // Screen px per sprite px. Fractional, so the camera's view fills the window exactly
    // (see paintComponent); sprite pixels then come out a mix of two neighbouring sizes.
    public static double drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    public final int spriteTopPadding = 8; // empty rows above the top face's corner in each sprite cell, before draw scaling
    public static final double restartLerpTime = .5, restartWaitTime = 1, restartTextFadeRatio = .3;
    // Gap (px) between the drawn game area's top-left corner and the overlaid Home button,
    // so the button sits just inside the game rectangle rather than flush in its corner.
    public final int uiBuffer = 10;

    // buffer between the actual window screen and the game screen in which i draw in
    public final int screenBuffer = 0;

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
    // The Pause button, overlaid just to the right of Restart (separated by uiBuffer). It
    // toggles Game's paused flag (which freezes the simulation in the Supervisor's loop).
    // Positioned every paint relative to the Restart button; may be null until set.
    private JButton pauseButton;
    // The bold pixel font (assets/boldpixels.ttf) in its BASE (unsized) form, used for the
    // right-aligned HUD status labels, derived to STATUS_LABEL_HEIGHT (a multiple of 16) so
    // the bitmap font scales by an integer factor and stays pixel-perfect.
    private Font uiFont;
    // The HUD row height in px: the height of the 3x Home/Restart plank. Fixed: the HUD
    // stays the same size whatever the window size or drawScale.
    private static final int HUD_ROW_HEIGHT = SpriteButton.HUD_PLANK.height * SpriteButton.SCALE;
    // The status labels' font size and apple width, in px. Smaller than the HUD row, so the
    // labels are centered vertically on the row to line up with the buttons.
    private static final int STATUS_LABEL_HEIGHT = 48;
    // How far the HUD apple is nudged up (px) so it sits level with the status text.
    private static final int HUD_APPLE_NUDGE = 12;
    // Where the HUD status labels (coins + level) were last drawn, so message bubbles can
    // avoid covering them. Null until the first time they are drawn.
    private Rectangle statusLabelBounds;

    // True for the panel behind the title screen, which shows a simulated game (see
    // Supervisor): it takes no keyboard input, draws no HUD or level banner, and scales the
    // world to cover the whole panel instead of fitting it inside black bars.
    private final boolean background;

    /**
     * @param game       the game this panel draws
     * @param background true for the title screen's simulated game (see {@link #background})
     */
    public GamePanel(Supervisor supervisor, Game game, boolean background) {
        this.supervisor = supervisor;
        this.game = game;
        this.background = background;
        if (!background) {
            // A JPanel only receives KeyEvents when it is focusable and focused,
            // so opt in and grab focus for the WASD controls below.
            setFocusable(true);
            addKeyListener(game.getInput());
            requestFocusInWindow();
        }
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
     * Installs the Pause button as an overlaid child of this panel, mirroring {@link
     * #setRestartButton}. It is positioned each paint just to the right of the Restart
     * button (a uiBuffer gap between them) so the three read as one aligned HUD control
     * group. Its action listener (set up by the Supervisor) toggles Game's paused flag.
     */
    public void setPauseButton(JButton pauseButton) {
        this.pauseButton = pauseButton;
        setLayout(null);
        add(pauseButton);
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
    public Font getUIFont() {
        return uiFont;
    }
    public void setUIFont(Font uiFont) {
        this.uiFont = uiFont;
    }

    // `spritePx` sprite pixels in screen px at the current drawScale, rounded.
    public static int px(double spritePx) {
        return (int) Math.round(spritePx * drawScale);
    }
    // The screen size of a whole sprite cell `spritePx` wide. Rounded UP: sprite positions
    // are floored, so rounding sizes down could open a 1 px seam between neighbouring
    // tiles; rounding up only ever overlaps them by a pixel.
    public static int spriteSpan(double spritePx) {
        return (int) Math.ceil(spritePx * drawScale);
    }

    // these 2 conversion functions are for drawing images (because their anchor points are not the actual corner of a rendered grid cell)
    public int[] spriteGridCoordsToPanelCoords(Camera c, double x, double y, double z) { // returns left edge of isometric tile
        // if the camera is placed in the center of a grid cube, then 
        // that grid cube should be drawn in the center of the screen
        // Floored, not truncated: truncation rounds toward 0, i.e. in opposite directions
        // either side of the screen centre, which could open seams between tiles there.
        // The point and the camera are floored separately (see cameraPxX), so a tile's
        // position only ever moves by whole pixels as the camera moves, and tiles drawn
        // into the cached water images (see ensureWaterCache) line up exactly with tiles
        // drawn straight to the panel.
        int screenX = (int) Math.floor((16 * x - 16 * y - 16) * drawScale) - cameraPxX(c) + getWidth()/2;
        int screenY = (int) Math.floor((8 * x + 8 * y - 9*z - 16) * drawScale) - cameraPxY(c) + getHeight()/2;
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
        // Camera floored separately, as in spriteGridCoordsToPanelCoords.
        int screenX = (int) Math.floor((16 * x - 16 * y) * drawScale) - cameraPxX(c) + getWidth()/2;
        int screenY = (int) Math.floor((8 * x + 8 * y - 9*z) * drawScale) - cameraPxY(c) + getHeight()/2;
        return new int[] {screenX, screenY};
    }
    // The camera's projected position in whole screen px (the grid->panel functions
    // subtract it, then add the panel centre).
    private static int cameraPxX(Camera c) {
        return (int) Math.floor((16 * c.getX() - 16 * c.getY()) * drawScale);
    }
    private static int cameraPxY(Camera c) {
        return (int) Math.floor((8 * c.getX() + 8 * c.getY() - 9 * c.getZ()) * drawScale);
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

    /**
     * True if `r` (panel px) overlaps a visible HUD element: the Home, Restart or Pause
     * button, or the status labels at the top-right.
     */
    public boolean overlapsHud(Rectangle r) {
        for (JButton b : new JButton[] {homeButton, restartButton, pauseButton}) {
            if (b != null && b.isVisible() && b.getBounds().intersects(r)) {
                return true;
            }
        }
        return statusLabelBounds != null && !game.restarting() && statusLabelBounds.intersects(r);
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
    

    /**
     * The drawScale this panel draws at for its current size (see paintComponent). Worked
     * out from the panel's size rather than read from the shared static drawScale, so it
     * is right for this panel even before it has painted at that size (e.g. during layout).
     */
    public double fitScale() {
        Camera c = game.getCamera();
        double availW = getWidth() - 2 * screenBuffer;
        double availH = getHeight() - 2 * screenBuffer;
        double fitW = availW / (spriteTileSize * c.getWidth());
        double fitH = availH / (spriteTileSize * c.getHeight());
        double scale = background ? Math.max(fitW, fitH) : Math.min(fitW, fitH);
        return Math.max(0.1, scale);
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
        // scale that fits each axis is avail/(spriteTileSize*dim). Kept fractional so the
        // view fills the window exactly. Clamped above 0: a collapsed window must not
        // drive drawScale to 0, which would divide-by-zero in the panel<->grid conversions.
        // The background panel takes the max instead, so the viewport covers the whole
        // panel (overflowing it along one axis) and no black bars are needed.
        drawScale = fitScale();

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

        // Re-pin the overlaid Home button just inside the drawn game area's top-left
        // corner. Done here (not via a layout/listener) because left/top are recomputed
        // every paint. Swing paints child components on top of this panel's output. Its
        // height is forced to the HUD row (its font is fixed, set by Supervisor) so the whole
        // HUD shares one pixel-perfect size.
        // The HUD buttons and status labels are hidden for the whole restart wipe so the
        // transition reads as a clean black screen. The buttons are child components, so
        // they must be explicitly hidden (setVisible) — they'd otherwise paint over the
        // wipe. (Bounds are still updated each paint so they reappear correctly aligned.)
        boolean hudHidden = game.restarting();
        if (homeButton != null) {
            homeButton.setVisible(!hudHidden);
            Dimension pref = homeButton.getPreferredSize();
            homeButton.setBounds(left + uiBuffer, top + uiBuffer, pref.width, HUD_ROW_HEIGHT);

            // The Restart button sits to the right of Home with a uiBuffer gap between the
            // two, sharing the same top and HUD-row height so they form one aligned group.
            int restartX = left + uiBuffer + pref.width + uiBuffer;
            int restartW = 0;
            if (restartButton != null) {
                restartButton.setVisible(!hudHidden);
                Dimension rPref = restartButton.getPreferredSize();
                restartW = rPref.width;
                restartButton.setBounds(restartX, top + uiBuffer, rPref.width, HUD_ROW_HEIGHT);
            }

            // The Pause button sits to the right of Restart with a uiBuffer gap between
            // them, sharing the same top and HUD-row height so Home/Restart/Pause read as
            // one aligned control group. Its preferred width changes with its label
            // (Pause/Resume), so it is re-measured every paint.
            if (pauseButton != null) {
                pauseButton.setVisible(!hudHidden);
                if (uiFont != null) {
                    pauseButton.setFont(uiFont.deriveFont(Font.BOLD, (float) HUD_ROW_HEIGHT));
                }
                Dimension pPref = pauseButton.getPreferredSize();
                int pauseX = restartX + restartW + uiBuffer;
                pauseButton.setBounds(pauseX, top + uiBuffer, pPref.width, HUD_ROW_HEIGHT);
            }
        }

        Player player = game.getPlayer();
        ArrayList<Drawable> drawables = new ArrayList<>();
        game.forEachTile(t -> {
            if (t.shouldDraw() && 
            (!game.opaqueAt(t.getGridX()+1, t.getGridY(), t.getGridZ()) || !game.opaqueAt(t.getGridX(), t.getGridY()+1, t.getGridZ())
                || !game.opaqueAt(t.getGridX(), t.getGridY(), t.getGridZ()+1) || !game.opaqueAt(t.getGridX()+1, t.getGridY(), t.getGridZ()+1)
                || !game.opaqueAt(t.getGridX(), t.getGridY()+1, t.getGridZ()+1)))
                drawables.add(t);
        });
        // Most of the water ring is drawn from two cached images (see ensureWaterCache):
        // the part behind the map now, the part in front of it after the sorted world.
        // Only the cells along the map's front edges, which have to sort in with the map,
        // are drawn one by one. While something is falling down the screen past the
        // water, the front part is sorted in cell by cell instead, so the fall still
        // passes behind it.
        boolean sortFrontWater = fallingPastWater();
        ensureWaterCache(c);
        drawWaterLayer(g, waterBack, c);
        addWater(drawables, c, sortFrontWater);
        drawables.add(player);
        for (Wolf w : game.level().getWolves())
            drawables.add(w);
        for (Boar b : game.level().getBoars())
            drawables.add(b);
        // Coins a box landed on are no longer in the grid; draw their rise here.
        drawables.addAll(game.collectingDisplacedCoins());
        // Boxes that fell into water have left the grid too.
        drawables.addAll(game.sinkingBoxes());
        // Back to front: plane x+y, then z bottom-up (see Drawable.depthKey). The sort is
        // stable, so equal keys keep their insertion order.
        drawables.sort(Comparator.comparingDouble(d -> d.zOrder(game)));

        for (Drawable d : drawables) {
            d.draw(g, game);
        }
        if (!sortFrontWater) {
            drawWaterLayer(g, waterFront, c);
        }
        // Message bubbles go over the whole world, so no tile in front of the player
        // (drawn later in depth order) can cover one.
        for (Drawable d : drawables) {
            if (d instanceof MessageTile m) {
                m.drawBubble(g, game);
            }
        }

        Graphics2D g2 = (Graphics2D)g;
        Player p = player;
        
        // double rx = p.getX();
        // double ry = p.getY();
        // double rz = p.getZ();
        // int[] c0 = nonSpriteGridCoordsToPanelCoords(c, rx,     ry,     rz);
        // int[] c1 = nonSpriteGridCoordsToPanelCoords(c, rx + 1, ry,     rz);
        // int[] c2 = nonSpriteGridCoordsToPanelCoords(c, rx + 1, ry + 1, rz);
        // int[] c3 = nonSpriteGridCoordsToPanelCoords(c, rx,     ry + 1, rz);
        // int[] px = {c0[0], c1[0], c2[0], c3[0]};
        // int[] py = {c0[1], c1[1], c2[1], c3[1]};
        // g2.setColor(new Color(0, 0, 0, 90));
        // g2.fillPolygon(px, py, 4);
        // g2.setColor(Color.black);
        // g2.drawPolygon(px, py, 4);

        g2.setColor(Color.black);
        if (background) {
            // The world covers the whole panel: no bars or outline.
        } else if (game.getInput().drawBlackBars) {
            g2.fillRect(0, 0, left, getHeight());
            g2.fillRect(0, 0, getWidth(), top);
            g2.fillRect(0, screenHeight + top, getWidth(), top);
            g2.fillRect(screenWidth + left, 0, left, getHeight());

            // g2.drawLine(0, getHeight()/2, getWidth(), getHeight()/2);
            // g2.drawLine(getWidth()/2, 0, getWidth()/2, getHeight());
        } else {
            g2.drawRect(left, top, screenWidth, screenHeight);
        }

        // Drawn LAST so it paints over the whole world. A screen-covering wipe that
        // announces the next level when Game.restart was triggered (e.g. by a Goal tile).
        drawRestartOverlay(g2);

        // HUD status labels (coin count + level) drawn over the world and the wipe, the
        // same way the overlaid Home button paints on top of this panel's output. Skipped
        // during a restart wipe (along with the buttons) so the transition is just black.
        if (!game.restarting() && !background) {
            drawStatusLabels(g2);
        }
    }

    // Height of the decorative water ring: level with the map's floor layer.
    private static final int WATER_Z = 0;
    // Extra cells past the visible range so sprite overhang never leaves a gap at the edge.
    private static final int WATER_PADDING = 2;

    /**
     * Adds a decorative {@link WaterTile} to the depth-sorted list for every visible cell
     * of the map's front edge band (see inFrontEdge), and, with {@code withFront}, of the
     * front layer past it (see inFrontLayer). They sort in with the map because at floor
     * height a water cell in front of the map must draw over the floor's side faces. The
     * edge cells are added first: two water cells with the same depth key (side by side,
     * overlapping by a pixel) then draw edge first, as they do when the front layer comes
     * from its cached image, so switching between the two changes nothing on screen.
     */
    private void addWater(ArrayList<Drawable> drawables, Camera c, boolean withFront) {
        BufferedImage sheet = game.tileSpritesheet();
        if (sheet == null) {
            return;
        }
        Level level = game.getCurLevel();
        int xDim = level.getXDim();
        int yDim = level.getYDim();
        int[] r = waterCellRange(c, new Rectangle(left, top, screenWidth, screenHeight));
        for (int pass = 0; pass < (withFront ? 2 : 1); pass++) {
            for (int x = r[0]; x <= r[1]; x++) {
                for (int y = r[2]; y <= r[3]; y++) {
                    boolean insideMap = x >= 0 && x < xDim && y >= 0 && y < yDim;
                    boolean add = pass == 0 ? inFrontEdge(x, y, xDim, yDim)
                                            : inFrontLayer(x, y, xDim, yDim);
                    if (!insideMap && add) {
                        drawables.add(new WaterTile(sheet, x, y, WATER_Z, level));
                    }
                }
            }
        }
    }

    // {minX, maxX, minY, maxY}: the water cells (at WATER_Z) whose sprites can reach into
    // `area` (panel px): its four corners unprojected onto the water's z plane, bounding
    // box, plus WATER_PADDING cells for sprite overhang.
    private int[] waterCellRange(Camera c, Rectangle area) {
        int[][] corners = {
            {area.x, area.y}, {area.x + area.width, area.y},
            {area.x, area.y + area.height}, {area.x + area.width, area.y + area.height}
        };
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (int[] corner : corners) {
            double[] grid = nonSpritePanelCoordsToGridCoords(c, corner[0], corner[1], WATER_Z);
            minX = Math.min(minX, grid[0]);
            maxX = Math.max(maxX, grid[0]);
            minY = Math.min(minY, grid[1]);
            maxY = Math.max(maxY, grid[1]);
        }
        return new int[] {
            (int) Math.floor(minX) - WATER_PADDING, (int) Math.ceil(maxX) + WATER_PADDING,
            (int) Math.floor(minY) - WATER_PADDING, (int) Math.ceil(maxY) + WATER_PADDING
        };
    }

    // --- Water cache -------------------------------------------------------------------
    // The water ring is static, so instead of drawing its ~400 cells every frame they are
    // drawn once into two images, which are then drawn with one drawImage each. The ring
    // splits three ways by draw order, so that every pair of overlapping sprites still
    // draws in the same order as the depth sort would put them (an open water sprite has
    // dark side faces that the cell in front normally covers):
    //   front edge (inFrontEdge): the two rows of cells along the map's +x and +y sides,
    //       which overlap the map's own sprites. Not cached: sorted in with the map.
    //   front (inFrontLayer): cells further out past those sides. Every sprite they
    //       overlap is behind them, so they are cached and drawn after the sorted world.
    //   back: everything else (behind the map, or off to its sides). Every sprite they
    //       overlap is in front of them, so they are cached and drawn before the world.
    // Within each image the cells are drawn back to front. Something falling down the
    // screen (a death fall, a sinking box) is the one thing that does cross cached cells,
    // the front ones, so while one is, the front cells are sorted in one by one instead
    // (see fallingPastWater). The back cells are never below the map on screen, so the
    // back image is always used.

    // How far past the visible game area (sprite px) the cache extends, so the camera can
    // move a few cells before it has to be rebuilt.
    private static final int WATER_CACHE_SLACK_X = 48, WATER_CACHE_SLACK_Y = 24;

    // One cached image and the panel position of its top-left at build time.
    private record WaterLayer(BufferedImage image, int x, int y) {}
    private WaterLayer waterBack, waterFront;
    // What the cache was built for: it is rebuilt when any of these change, or when the
    // visible area leaves `waterRegion` (panel px at build time).
    private Level waterLevel;
    private double waterScale;
    private int waterPanelW, waterPanelH;
    private int waterCamPxX, waterCamPxY;
    private Rectangle waterRegion;

    private static boolean inFrontEdge(int x, int y, int xDim, int yDim) {
        return x >= -1 && x <= xDim + 1 && y >= -1 && y <= yDim + 1
                && (x >= xDim || y >= yDim);
    }

    private static boolean inFrontLayer(int x, int y, int xDim, int yDim) {
        return x >= xDim + 2 || y >= yDim + 2;
    }

    // The visible part of the game area, in panel px.
    private Rectangle visibleGameArea() {
        return new Rectangle(left, top, screenWidth, screenHeight)
                .intersection(new Rectangle(0, 0, getWidth(), getHeight()));
    }

    // Rebuilds the cached water images if they are missing or out of date.
    private void ensureWaterCache(Camera c) {
        Level level = game.getCurLevel();
        Rectangle visible = visibleGameArea();
        if (waterRegion != null && level == waterLevel && drawScale == waterScale
                && getWidth() == waterPanelW && getHeight() == waterPanelH) {
            Rectangle region = new Rectangle(waterRegion);
            region.translate(waterCamPxX - cameraPxX(c), waterCamPxY - cameraPxY(c));
            if (region.contains(visible)) {
                return;
            }
        }
        BufferedImage sheet = game.tileSpritesheet();
        if (sheet == null) {
            return;
        }
        int slackX = (int) Math.ceil(WATER_CACHE_SLACK_X * drawScale);
        int slackY = (int) Math.ceil(WATER_CACHE_SLACK_Y * drawScale);
        Rectangle region = new Rectangle(visible.x - slackX, visible.y - slackY,
                visible.width + 2 * slackX, visible.height + 2 * slackY);

        int xDim = level.getXDim();
        int yDim = level.getYDim();
        ArrayList<int[]> back = new ArrayList<>();
        ArrayList<int[]> front = new ArrayList<>();
        int[] r = waterCellRange(c, region);
        for (int x = r[0]; x <= r[1]; x++) {
            for (int y = r[2]; y <= r[3]; y++) {
                boolean insideMap = x >= 0 && x < xDim && y >= 0 && y < yDim;
                if (insideMap || inFrontEdge(x, y, xDim, yDim)) {
                    continue;
                }
                (inFrontLayer(x, y, xDim, yDim) ? front : back).add(new int[] {x, y});
            }
        }
        if (waterBack != null) waterBack.image().flush();
        if (waterFront != null) waterFront.image().flush();
        waterBack = buildWaterLayer(c, sheet, level, back, region);
        waterFront = buildWaterLayer(c, sheet, level, front, region);

        waterLevel = level;
        waterScale = drawScale;
        waterPanelW = getWidth();
        waterPanelH = getHeight();
        waterCamPxX = cameraPxX(c);
        waterCamPxY = cameraPxY(c);
        waterRegion = region;
    }

    // Draws `cells` ({x, y} at WATER_Z), back to front, into an image just big enough for
    // their sprites within `region`. Null if none of them reach into it.
    private WaterLayer buildWaterLayer(Camera c, BufferedImage sheet, Level level,
                                       ArrayList<int[]> cells, Rectangle region) {
        cells.sort(Comparator.comparingInt(cell -> cell[0] + cell[1]));
        int span = spriteSpan(spriteTileSize);
        Rectangle bounds = null;
        for (int[] cell : cells) {
            int[] p = spriteGridCoordsToPanelCoords(c, cell[0], cell[1], WATER_Z);
            Rectangle sprite = new Rectangle(p[0], p[1], span, span).intersection(region);
            if (!sprite.isEmpty()) {
                bounds = bounds == null ? sprite : bounds.union(sprite);
            }
        }
        if (bounds == null) {
            return null;
        }
        GraphicsConfiguration gc = getGraphicsConfiguration();
        BufferedImage image = gc != null
                ? gc.createCompatibleImage(bounds.width, bounds.height, Transparency.TRANSLUCENT)
                : new BufferedImage(bounds.width, bounds.height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D ig = image.createGraphics();
        try {
            ig.translate(-bounds.x, -bounds.y);
            for (int[] cell : cells) {
                new WaterTile(sheet, cell[0], cell[1], WATER_Z, level).draw(ig, game);
            }
        } finally {
            ig.dispose();
        }
        return new WaterLayer(image, bounds.x, bounds.y);
    }

    // Draws a cached water image where it belongs for the camera's current position.
    private void drawWaterLayer(Graphics g, WaterLayer layer, Camera c) {
        if (layer == null) {
            return;
        }
        g.drawImage(layer.image(),
                layer.x() + waterCamPxX - cameraPxX(c),
                layer.y() + waterCamPxY - cameraPxY(c), null);
    }

    // True while something is dropping down the screen past the water ring: the player's
    // death fall, a crushed wolf or boar, or a box sinking into water. The depth sort
    // draws the front water over them as they fall, which its cached image can't do.
    private boolean fallingPastWater() {
        if (game.getState() == Game.State.PLAYER_DYING || !game.sinkingBoxes().isEmpty()) {
            return true;
        }
        for (Wolf w : game.level().getWolves()) {
            if (w.isDying()) {
                return true;
            }
        }
        for (Boar b : game.level().getBoars()) {
            if (b.isDying()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Draws the two right-aligned HUD labels at the top-right of the drawn game area, each
     * on its own Home/Restart plank: the apple label on the left (the number of apples
     * collected followed by the apple sprite) and the level label on the right ("Level n",
     * 1-indexed). The planks line up with the HUD buttons: tops at (top + uiBuffer), the
     * level plank's right edge at (left + screenWidth - uiBuffer), and uiBuffer between the
     * two planks, the same gap as between the buttons.
     */
    private void drawStatusLabels(Graphics2D g) {
        if (uiFont == null || game == null) {
            return;
        }
        BufferedImage coinSprite = game.coinSpritesheet();
        if (coinSprite == null) {
            return;
        }

        String coinsStr = String.valueOf(game.getLevelCoins());
        String levelStr = "Level " + (game.curLevel() + 1);
        final int rowH = STATUS_LABEL_HEIGHT; // apple width + font size
        final int numSpriteGap = 10; // gap between the apple count and the apple sprite
        final int plankW = SpriteButton.HUD_PLANK.width * SpriteButton.SCALE;
        final int plankH = HUD_ROW_HEIGHT;

        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);

        int plankY = top + uiBuffer;
        int levelPlankX = left + screenWidth - uiBuffer - plankW;
        int applePlankX = levelPlankX - uiBuffer - plankW;
        int midY = plankY + plankH / 2;
        statusLabelBounds = new Rectangle(applePlankX, plankY,
                levelPlankX + plankW - applePlankX, plankH);

        // Status font: STATUS_LABEL_HEIGHT (a multiple of 16) for pixel-perfect glyphs, or
        // smaller if the label wouldn't fit on its plank (e.g. "Level 10").
        Font statusFont = SpriteButton.fitFont(uiFont.deriveFont(Font.BOLD),
                SpriteButton.HUD_PLANK, rowH, coinsStr, levelStr);

        // Level plank: the label centered on it.
        SpriteButton.drawPlank(g, SpriteButton.HUD_PLANK, levelPlankX, plankY);
        SpriteButton.drawLabel(g, levelStr, statusFont, SpriteButton.LABEL_COLOR,
                levelPlankX + plankW / 2, midY);

        // Apple plank: the count and the apple, centered on it together as one group.
        SpriteButton.drawPlank(g, SpriteButton.HUD_PLANK, applePlankX, plankY);
        int coinsW = (int) Math.round(SpriteButton.labelBounds(g, coinsStr, statusFont).getWidth());
        int groupW = coinsW + numSpriteGap + rowH;
        int coinsCenterX = applePlankX + (plankW - groupW) / 2 + coinsW / 2;
        int spriteX = applePlankX + (plankW - groupW) / 2 + coinsW + numSpriteGap;
        SpriteButton.drawLabel(g, coinsStr, statusFont, SpriteButton.LABEL_COLOR,
                coinsCenterX, midY);
        // The apple is drawn 14 source px tall (vs 12 wide) so its bottom isn't clipped;
        // that height is scaled by the same factor as the width. Its top sits
        // HUD_APPLE_NUDGE above the text row's top so the apple reads level with the text.
        int appleH = Math.round(rowH * 14 / 12f);
        int appleY = midY - rowH / 2 - HUD_APPLE_NUDGE;
        // Source is the 12x14 apple region of the first frame (rows 10-23, so the
        // apple's bottom rows are included); width fills the row, height keeps aspect.
        g.drawImage(coinSprite,
                spriteX, appleY, spriteX + rowH, appleY + appleH,
                10, 10, 22, 24, this);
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
                if (!background) {
                    drawRestartText(g, "Level " + (game.curLevel() + 1), alpha, W, H);
                }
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

    // Centres the restart banner in white, in the pixel UI font, scaled to the panel and
    // faded by alpha. The size is about an eighth of the panel height, rounded to a
    // multiple of 16 so the pixel font scales by a whole factor and stays crisp.
    private void drawRestartText(Graphics2D g, String text, double alpha, int W, int H) {
        if (alpha <= 0) {
            return;
        }
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
        int fontSize = Math.max(16, (int) Math.round(H / 8 / 16.0) * 16);
        Font base = uiFont != null ? uiFont : g.getFont();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        SpriteButton.drawLabel(g, text, base.deriveFont(Font.BOLD, (float) fontSize),
                Color.white, W / 2, H / 2);
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }
}
