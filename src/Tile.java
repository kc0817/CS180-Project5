package src;
import java.util.ArrayList;
import java.awt.image.BufferedImage;
public class Tile {
    public enum TileType {
        IMMOVABLE,
        PUSHABLE,
        CLIMBABLE,
        COLLECTABLE
    }
    private ArrayList<TileType> traits;
    private String name;
    private BufferedImage spritesheet;
    private int spritesheetX, spritesheetY;
    private int numFrames;
    public Tile(String name, BufferedImage spritesheet, int spritesheetX, int spritesheetY, int numFrames, TileType type) {
        this.name = name;
        this.spritesheetX = spritesheetX;
        this.spritesheetY = spritesheetY;
        this.spritesheet = spritesheet;
        this.numFrames = numFrames;
        traits = new ArrayList<>();
        traits.add(type);
    }
    public Tile(String name, BufferedImage spritesheet, int spritesheetX, int spritesheetY, TileType type) {
        this.name = name;
        this.spritesheet = spritesheet;
        this.spritesheetX = spritesheetX;
        this.spritesheetY = spritesheetY;
        traits = new ArrayList<>();
        traits.add(type);
    }
    public BufferedImage getSpritesheet() {
        return spritesheet;
    }
    public int getNumFrames() {
        return numFrames;
    }
    public void addType(TileType type) {
        traits.add(type);
    }
    public boolean containsType(TileType type) {
        for (TileType t : traits)
            if (t == type)
                return true;
        return false;
    }
    public String name() {
        return name;
    }
    public int spritesheetX() {
        return spritesheetX;
    }
    public int spritesheetY() {
        return spritesheetY;
    }

}