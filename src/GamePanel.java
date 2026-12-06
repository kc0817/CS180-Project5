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
    private Game game;

    public GamePanel(Game game) {
        this.game = game;
        // A JPanel only receives KeyEvents when it is focusable and focused,
        // so opt in and grab focus for the WASD controls below.
        setFocusable(true);
        addKeyListener(game.getInput());
        requestFocusInWindow();
    }
    private int[] getTileSpritesheetLoc(int x, int y) {
        return new int[] {x * spriteTileSize, y * spriteTileSize, x * spriteTileSize + spriteTileSize, y * spriteTileSize + spriteTileSize};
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
                        player.draw(g);
                        playerDrawn = true;
                    }
                    int code = level.tileAt(x, y, z);
                    // System.out.println(code + ", " + x + ", " + y + ", " + z);
                    if (!game.getTileMap().containsKey(code)) {
                        throw new IllegalStateException("No tile defined for code "
                                + code + " at (" + x + ", " + y + ", " + z + ")");
                    }
                    Tile tile = game.getTileMap().get(code);
                    if (tile == null) {
                        continue; // empty cell, nothing to draw OR the tile will be drawn in a separate loop to create smooth pushing visuals
                    }
                    // Spritesheet bounding box: {left, top, right, bottom} in pixels.
                    int off = tile.getNumFrames() == 0 ? 0 : game.getFrame() % tile.getNumFrames();
                    int[] sheet = getTileSpritesheetLoc(tile.spritesheetX() + off, tile.spritesheetY());
                    // Panel anchor: the top corner of the block's top face. Block z
                    // fills heights [z, z+1], so its top face sits at height z+1
                    // (where something standing on it has its feet).
                    int[] panel = null;
                    CoinEffect e = null;
                    if (tile.containsType(Tile.TileType.COIN) && (e = game.getCoinEffect(x, y, z)) != null) {
                        // Clamp the progress to [0,1] so the final frame (t > 1 is
                        // only observed after the next update removes it) never
                        // drives the offsets or alpha out of range.
                        double t = Math.min(1.0, Math.max(0.0, e.getT()));
                        panel = spriteGridCoordsToPanelCoords(c, x, y, z + t * CoinEffect.riseHeight);
                        // Play the collect sprite once across the effect's life by
                        // deriving the frame from t (which runs monotonically 0->1).
                        // Previously this used game.getTimeSinceFrameUpdate(), which
                        // WRAPS to ~0 on every global frame tick, so the animation
                        // froze near its first frame instead of advancing.
                        int numFrames = tile.getNumFrames();
                        int frameN = Math.min((int)(t * numFrames), numFrames - 1);
                        // Fade the rising coin from fully opaque to invisible as t -> 1.
                        // Draw through a derived Graphics2D so the translucent composite
                        // does not leak into the rest of the frame (footprint, black bars).
                        Graphics2D eg = (Graphics2D) g.create();
                        eg.setComposite(AlphaComposite.getInstance(
                                AlphaComposite.SRC_OVER, (float)(1.0 - t)));
                        eg.drawImage(game.getCoinCollectSpritesheet(),
                            panel[0], panel[1], panel[0] + spriteTileSize * drawScale, panel[1] + spriteTileSize * drawScale,
                            frameN * 32, 0, (frameN+1) * 32, 32,
                            this);
                        eg.dispose();
                    }
                    else {
                        if (tile.containsType(Tile.TileType.PUSHABLE)) {
                            Pushable p = game.pushableAt(x, y, z);

                            panel = spriteGridCoordsToPanelCoords(c, p.getRenderX(), p.getRenderY(), p.getRenderZ());
                        }
                        
                        else
                            panel = spriteGridCoordsToPanelCoords(c, x, y, z);
                        // int panelX = panel[0] - spriteTileSize * drawScale / 2;
                        int panelX = panel[0];
                        // The sprite has transparent rows above the top face's corner.
                        // int panelY = panel[1] - spriteTopPadding * drawScale;
                        int panelY = panel[1];
                        g.drawImage(tile.getSpritesheet(),
                            panelX, panelY, panelX + spriteTileSize * drawScale, panelY + spriteTileSize * drawScale,
                            sheet[0], sheet[1], sheet[2], sheet[3],
                            this);
                        }
                }
            }
        }

        Graphics2D g2 = (Graphics2D)g;
        if (!playerDrawn) {
            // Player sorts at or after the last drawn tile: draw it on top.
            player.draw(g);
        }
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
    }
}
