package tiles;

import java.awt.Graphics;
import java.awt.image.BufferedImage;
import main.GameContext;

/**
 * A passable, featureless cell. This is the one exception to "one instance per cell":
 * empty tiles hold no per-cell state (they are never pushed, climbed or collected),
 * so a single shared flyweight is used for every empty cell. That lets the draw/update
 * loops treat the grid uniformly (no {@code null} checks) while costing nothing.
 *
 * <p>It is inert: not solid, drawn as nothing, and inherits the passable
 * {@code canEnter}/{@code enter} behaviour (the player simply hops through).
 */
public class EmptyTile extends Tile {
    /** The single shared instance placed in every empty cell. */
    public static final EmptyTile INSTANCE = new EmptyTile();

    private EmptyTile() {
        super("empty", null, 0, 0, 0, 0, 0, 0);
    }
    public EmptyTile(String name, BufferedImage spritesheet, int spritesheetX, int spritesheetY, int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, 0, gridX, gridY, gridZ);
    }

    @Override
    public boolean shouldDraw() {
        return spritesheet != null;
    }

    @Override
    public void draw(Graphics g, GameContext ctx) {
        if (spritesheet != null)
            super.draw(g, ctx);
        // Empty cells render nothing.
    }
}
