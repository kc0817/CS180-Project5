package tiles;

import java.awt.Graphics;
import java.awt.image.BufferedImage;

import main.GameContext;
import main.GamePanel;

/**
 * The level's goal / exit tile. Stepping onto it ends the level as a success.
 *
 * <p>It is fully passable ({@link #canEnter} returns {@code true}) and overrides
 * {@link #enter} so that the moment the player moves into the cell, the game restarts
 * with {@code success == true}. Nothing else happens on arrival; the restart owns the
 * transition.
 *
 * <p>A looping spore-particle animation plays over the tile. It is drawn inside this
 * tile's own {@link #draw}, immediately after the tile sprite, so it shares the goal's
 * depth key: anything behind the goal is painted under the spores and anything in
 * front of it (nearer planes, a block above, the player hopping on) is painted over them.
 */
public class GoalTile extends Tile {
    /** Playback rate of the spore animation, independent of the global 8 fps frame. */
    public static final double SPORE_FPS = 12;

    private final BufferedImage[] sporeFrames; // each 32 wide x 64 tall
    private double sporeTime;                  // seconds since this goal was created

    public GoalTile(String name, BufferedImage spritesheet,
                int spritesheetX, int spritesheetY, int numFrames,
                int gridX, int gridY, int gridZ, BufferedImage[] sporeFrames) {
        super(name, spritesheet, spritesheetX, spritesheetY, numFrames, gridX, gridY, gridZ);
        this.sporeFrames = sporeFrames;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return true;
    }

    @Override
    public void onArrive(GameContext ctx) {
        ctx.restart(true);
    }

    @Override
    public void update(GameContext ctx) {
        sporeTime += ctx.dt();
    }

    @Override
    public void draw(Graphics g, GameContext ctx) {
        super.draw(g, ctx);
        if (sporeFrames == null || sporeFrames.length == 0) {
            return;
        }

        int s = GamePanel.spriteTileSize;
        int i = (int) (sporeTime * SPORE_FPS) % sporeFrames.length;
        BufferedImage frame = sporeFrames[i];
        int w = frame.getWidth();
        int h = frame.getHeight();

        // Same anchor as the tile sprite (its top-left). The spore image is taller than a
        // tile, so shift it up by the extra height so its bottom lines up with the tile's.
        int[] panel = ctx.panel().spriteGridCoordsToPanelCoords(
                ctx.camera(), renderX(), renderY(), renderZ());
        int left = panel[0];
        int bottom = panel[1] + GamePanel.spriteSpan(s);
        g.drawImage(frame,
                left, bottom - GamePanel.spriteSpan(h), left + GamePanel.spriteSpan(w), bottom,
                0, 0, w, h, ctx.panel());
    }
}
