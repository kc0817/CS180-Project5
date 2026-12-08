package tiles;

import main.GameContext;

/**
 * A solid wall tile the player can neither walk into nor fall through — grass,
 * dirt, stone, log. It replaces the old {@code IMMOVABLE} trait. Its only
 * behavioural contribution is that {@link #canEnter} forbids entry; rendering and
 * everything else use the {@link Tile} defaults.
 */
public class ImmovableTile extends Tile {

    public ImmovableTile(String name, java.awt.image.BufferedImage spritesheet,
                         int spritesheetX, int spritesheetY,
                         int gridX, int gridY, int gridZ) {
        super(name, spritesheet, spritesheetX, spritesheetY, 0, gridX, gridY, gridZ);
    }

    @Override
    public boolean isSolid() {
        return true;
    }

    @Override
    public boolean isWall() {
        return true;
    }

    @Override
    public boolean canEnter(GameContext ctx, int dirX, int dirY) {
        return false;
    }
}
