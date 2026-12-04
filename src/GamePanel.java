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
/**
 * The main drawing surface for the game.
 */
public class GamePanel extends JPanel {
    public final int spriteTileSize = 32; // before draw scaling
    public final int drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    public final int spriteTopPadding = 8; // empty rows above the top face's corner in each sprite cell, before draw scaling
    private Game game;
    private BufferedImage tileSpritesheet;
    private BufferedImage playerSpritesheet;

    public GamePanel(Game game) {
        this.game = game;
        // A JPanel only receives KeyEvents when it is focusable and focused,
        // so opt in and grab focus for the WASD controls below.
        setFocusable(true);
        addKeyListener(game.getInput());
        requestFocusInWindow();
        try {
            tileSpritesheet = ImageIO.read(new File("assets/tileSpritesheet.png"));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read tileSpritesheet: assets/tileSpritesheet.png", e);
        }
        try {
            playerSpritesheet = ImageIO.read(new File("assets/tileSpritesheet.png"));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read tileSpritesheet: assets/tileSpritesheet.png", e);
        }
    }
    private int[] getTileSpritesheetLoc(int x, int y) {
        return new int[] {x * spriteTileSize, y * spriteTileSize, x * spriteTileSize + spriteTileSize, y * spriteTileSize + spriteTileSize};
    }
    private int[] gridCoordsToPanelCoords(Camera c, double x, double y, double z) { // returns left edge of isometric tile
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
    private double[] panelCoordsToGridCoords(Camera c, int sx, int sy, double gridZ) {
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
        // In gridCoordsToPanelCoords, isoX ∝ (x - y) and isoY ∝ (x + y) with no
        // √2 term, so these basis vectors must stay UN-normalized: the screen
        // corner offset is exactly i.mult(width/2).add(j.mult(height)).
        // Vector2 i = new Vector2(1, -1), j = new Vector2(-1, -1);

        // Vector2 diag = i.mult(c.getWidth()/2.).add(j.mult(c.getHeight())); // from camera to top right of camera frame (expressed in grid coords)
        // Vector2 topRight = origin.add(diag); 
        // Vector2 bottomLeft = origin.sub(diag);

        for (int z = z_min; z < z_max; z++) {
            // double zShift = (z - c.getZ()) * tileHeight / 16.0;
            // int y_min = Math.max(0, (int) Math.floor(topRight.y + zShift)-1);
            // int y_max = Math.min(level.getYDim(), (int) Math.floor(bottomLeft.y + zShift) + 1);
            double[] topRight = panelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomLeft = panelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);
            double[] topLeft = panelCoordsToGridCoords(c, (int)(getWidth()/2 - c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 - c.getHeight()/2 * 32 * drawScale), z);
            double[] bottomRight = panelCoordsToGridCoords(c, (int)(getWidth()/2 + c.getWidth()/2 * 32 * drawScale), (int)(getHeight()/2 + c.getHeight()/2 * 32 * drawScale), z);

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
                int x_min = Math.max(0, (int)Math.floor(Math.max(leftEdge + y, topEdge - y)) - 1);
                int x_max = Math.min(level.getXDim(), (int)Math.ceil(Math.min(rightEdge + y, bottomEdge - y)) + 1);
                for (int x = x_min; x < x_max; x++) {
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
                    int[] sheet = getTileSpritesheetLoc(tile.spritesheetX(), tile.spritesheetY());
                    // Panel anchor: the top corner of the block's top face. Block z
                    // fills heights [z, z+1], so its top face sits at height z+1
                    // (where something standing on it has its feet).
                    int[] panel = null;
                    
                    if (tile.type() == Tile.TileType.PUSHABLE) {
                        Pushable p = game.pushableAt(x, y, z);

                        panel = gridCoordsToPanelCoords(c, p.getRenderX(), p.getRenderY(), p.getRenderZ()+1);

                    }
                    else
                        panel = gridCoordsToPanelCoords(c, x, y, z+1);
                    int panelX = panel[0] - spriteTileSize * drawScale / 2;
                    // The sprite has transparent rows above the top face's corner.
                    int panelY = panel[1] - spriteTopPadding * drawScale;
                    g.drawImage(tileSpritesheet,
                            panelX, panelY, panelX + spriteTileSize * drawScale, panelY + spriteTileSize * drawScale,
                            sheet[0], sheet[1], sheet[2], sheet[3],
                            this);
                }
            }
        }

        Graphics2D g2 = (Graphics2D)g;
        Player p = game.getPlayer();
        int[] playerIsoCoords = gridCoordsToPanelCoords(c, p.getX(), p.getY(), (int)p.getZ());
        g2.setColor(Color.black);
        int s = spriteTileSize * drawScale;
        g2.drawRect(playerIsoCoords[0]-spriteTileSize/2*drawScale, playerIsoCoords[1]-16*drawScale, s, s);
        int[] test = gridCoordsToPanelCoords(c, p.getGridX(), p.getGridY(), p.getGridZ());
        g2.fillOval(test[0]-10, test[1]-10, 20, 20);
        // The hitbox is an axis-aligned square in grid space, which projects to
        // a diamond in this isometric view, so draw the four projected corners
        // as a polygon rather than a screen-axis-aligned rectangle.
        int[] hTL = gridCoordsToPanelCoords(c, p.getHitboxLeft(),  p.getHitboxTop(),    (int)p.getZ());
        int[] hTR = gridCoordsToPanelCoords(c, p.getHitboxRight(), p.getHitboxTop(),    (int)p.getZ());
        int[] hBR = gridCoordsToPanelCoords(c, p.getHitboxRight(), p.getHitboxBottom(), (int)p.getZ());
        int[] hBL = gridCoordsToPanelCoords(c, p.getHitboxLeft(),  p.getHitboxBottom(), (int)p.getZ());
        int[] hx = {hTL[0], hTR[0], hBR[0], hBL[0]};
        int[] hy = {hTL[1], hTR[1], hBR[1], hBL[1]};
        g2.drawPolygon(hx, hy, 4);
        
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
        } else {
            g2.drawRect(left, top, screenWidth, screenHeight);
        }
    }
}
