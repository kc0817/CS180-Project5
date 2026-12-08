package tiles;

import java.awt.image.BufferedImage;

import main.GameContext;

/**
 * The level's goal / exit tile. Stepping onto it ends the level as a success.
 *
 * <p>It is fully passable ({@link #canEnter} returns {@code true}) and overrides
 * {@link #enter} so that the moment the player moves into the cell, the game restarts
 * with {@code success == true}. Nothing else happens on arrival; the restart owns the
 * transition.
 */
public class GoalTile extends Tile {
    public GoalTile(String name, BufferedImage spritesheet,
                int spritesheetX, int spritesheetY, int numFrames,
                int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, numFrames, gridX, gridY, gridZ);
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return true;
    }

    @Override
    public void onArrive(GameContext ctx) {
        ctx.restart(true);
    }
}
