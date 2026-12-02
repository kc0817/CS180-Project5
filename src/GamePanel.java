package src;
import java.awt.Graphics;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import javax.swing.JPanel;
import java.util.HashMap;
/**
 * The main drawing surface for the game.
 */
public class GamePanel extends JPanel {
    public final int drawScale = 4;
    public final int y_buffer = 10; // after draw scaling
    public final int tileHeight = 9; // before draw scaling
    private Game game;
    private HashMap<Integer, Tile> tileMap;
    private BufferedImage spritesheet;

    public GamePanel(Game game) {
        this.game = game;
        tileMap = new HashMap<>();
        tileMap.put(0, null);
        tileMap.put(1, new Tile("grass", 2, 2));
        tileMap.put(2, new Tile("dirt", 0, 0));
        tileMap.put(3, new Tile("stone", 6, 5));
        try {
            spritesheet = ImageIO.read(new File("assets/spritesheet.png"));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read spritesheet: assets/spritesheet.png", e);
        }
    }
    private int[] getSpritesheetLoc(int x, int y) {
        return new int[] {x * 32, y * 32, x * 32 + 32, y * 32 + 32};
    }
    private int[] gridCoordsToPanelCoords(int x, int y, int z) { // returns left edge of isometric tile
        // Swapped x/y axis: +x now runs the down-left diagonal and +y the up-left diagonal.
        int isoY = y_buffer + (8 * (x + y) - z * tileHeight) * drawScale;
        int isoX = getWidth()/2 + (16 * (x - y)) * drawScale;
        return new int[] {isoX, isoY};
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Level level = game.getCurLevel();
        for (int z = 0; z < level.getZDim(); z++) {
            for (int y = 0; y < level.getYDim(); y++) {
                for (int x = 0; x < level.getXDim(); x++) {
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
                    int[] sheet = getSpritesheetLoc(tile.spritesheetX(), tile.spritesheetY());
                    // Panel anchor: the tile's left-bottom corner.
                    int[] panel = gridCoordsToPanelCoords(x, y, z);
                    int cx = panel[0];
                    int cy = panel[1];
                    g.drawImage(spritesheet,
                            cx, cy, cx + 32 * drawScale, cy + 32 * drawScale,
                            sheet[0], sheet[1], sheet[2], sheet[3],
                            this);
                }
            }
        }
    }
}
