package src;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import java.util.HashMap;
import java.awt.Color;
/**
 * The main drawing surface for the game.
 */
public class GamePanel extends JPanel {
    public final int spriteTileSize = 32; // before draw scaling
    public final int drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    private Game game;
    private HashMap<Integer, Tile> tileMap;
    private BufferedImage tileSpritesheet;
    private BufferedImage playerSpritesheet;

    public GamePanel(Game game) {
        this.game = game;
        // A JPanel only receives KeyEvents when it is focusable and focused,
        // so opt in and grab focus for the WASD controls below.
        setFocusable(true);
        addKeyListener(game.getInput());
        requestFocusInWindow();
        tileMap = new HashMap<>();
        tileMap.put(0, null);
        tileMap.put(1, new Tile("grass", 2, 2));
        tileMap.put(2, new Tile("dirt", 0, 0));
        tileMap.put(3, new Tile("stone", 6, 5));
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

        int isoY = getWidth()/2 + (int)((8 * (x_ + y_) - z_ * tileHeight) * drawScale);
        int isoX = getHeight()/2 + (int)((16 * (x_ - y_)) * drawScale);
        return new int[] {isoX, isoY};
    }
    

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Level level = game.getCurLevel();
        Camera c = game.getCamera();
        for (int z = Math.max(c.getZMin(), 0); z < Math.min(c.getZMax(), level.getZDim()); z++) {
            for (int y = Math.max(c.getYMin(), 0); y < Math.min(c.getYMax(), level.getYDim()); y++) {
                for (int x = Math.max(c.getXMin(), 0); x < Math.min(c.getXMax(), level.getXDim()); x++) {
                    int code = level.tileAt(x, y, z);
                    // System.out.println(code + ", " + x + ", " + y + ", " + z);
                    if (!tileMap.containsKey(code)) {
                        throw new IllegalStateException("No tile defined for code "
                                + code + " at (" + x + ", " + y + ", " + z + ")");
                    }
                    Tile tile = tileMap.get(code);
                    if (tile == null) {
                        continue; // empty cell, nothing to draw
                    }
                    // Spritesheet bounding box: {left, top, right, bottom} in pixels.
                    int[] sheet = getTileSpritesheetLoc(tile.spritesheetX(), tile.spritesheetY());
                    // Panel anchor: the tile's left-bottom corner.
                    int[] panel = gridCoordsToPanelCoords(c, x, y, z);
                    int cx = panel[0] - spriteTileSize/2 * drawScale;
                    int cy = panel[1];
                    g.drawImage(tileSpritesheet,
                            cx, cy, cx + spriteTileSize * drawScale, cy + spriteTileSize * drawScale,
                            sheet[0], sheet[1], sheet[2], sheet[3],
                            this);
                }
            }
        }

        Graphics2D g2 = (Graphics2D)g;
        Player p = game.getPlayer();
        int[] playerIsoCoords = gridCoordsToPanelCoords(c, p.getX()-.5, p.getY()+.5, p.getZ());
        g2.setColor(Color.black);
        g2.drawRect(playerIsoCoords[0], playerIsoCoords[1], spriteTileSize * drawScale, spriteTileSize * drawScale);
    }
}
