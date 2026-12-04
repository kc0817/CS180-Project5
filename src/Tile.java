package src;
import java.util.ArrayList;

public class Tile {
    public enum TileType {
        IMMOVABLE,
        PUSHABLE,
        CLIMBABLE,
        COLLECTABLE
    }
    private ArrayList<TileType> traits;
    private String name;
    private int spritesheetX, spritesheetY;
    public Tile(String name, int spritesheetX, int spritesheetY, TileType type) {
        this.name = name;
        this.spritesheetX = spritesheetX;
        this.spritesheetY = spritesheetY;
        traits = new ArrayList<>();
        traits.add(type);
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