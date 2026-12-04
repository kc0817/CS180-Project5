package src;

public record Tile(String name, int spritesheetX, int spritesheetY, double[] hitbox, TileType type) {
    public enum TileType {
        IMMOVABLE,
        PUSHABLE,
        COLLECTABLE
    }
}