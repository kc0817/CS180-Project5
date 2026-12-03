package src;

public class Player {
    private Game game;
    public final double speed = 5; // pixels/s
    private double x;
    private double y;
    private double z;
    private double[] hitbox; // {left, top, right, bottom} offsets relative to the centered position

    public Player(Game game, double x, double y, double z) {
        this.game = game;
        this.x = x;
        this.y = y;
        this.z = z;
        // The hitbox is a square centered on the player's grid position (x, y).
        // "top" is the smaller y and "bottom" the larger y, matching the grid's
        // row ordering. The half-extent (0.2) is smaller than a tile (0.5) so
        // the player fits through one-tile corridors.
        hitbox = new double[] {-.2, -.2, .2, .2};
    }

    public double getX() {
        return x;
    }

    public void setX(double x) {
        this.x = x;
    }

    public double getY() {
        return y;
    }
    public double getZ() {
        return z;
    }

    public void setY(double y) {
        this.y = y;
    }

    public void setZ(double z) {
        this.z = z;
    }

    // Converts this frame's screen-space input into a grid-space displacement
    // {gx, gy} without applying it. The caller moves the player one axis at a
    // time so each axis can be collision-checked on its own.
    public double[] step(int dx, int dy) {
        double step = speed * game.getDt();
        boolean horizontal = dx != 0 && dy == 0;
        boolean vertical = dx == 0 && dy != 0;
        if (horizontal) {
            // Pure horizontal screen motion => grid delta (1, -1).
            // Divide by sqrt(2) so the grid-space step length equals `step`.
            double d = dx * step / Math.sqrt(2);
            return new double[] {d, -d};
        } else if (vertical) {
            // Pure vertical screen motion => grid delta (1, 1).
            double d = dy * step / Math.sqrt(2);
            return new double[] {d, d};
        } else {
            // Diagonal input => follow a single grid line.
            if (dy == dx)
                return new double[] {dx * step, 0};
            else
                return new double[] {0, dy * step};
        }
    }

    public double getHitboxLeft() {
        return x + hitbox[0];
    }
    public double getHitboxRight() {
        return x + hitbox[2];
    }
    public double getHitboxTop() {
        return y + hitbox[1];
    }
    public double getHitboxBottom() {
        return y + hitbox[3];
    }

    public String toString() {
        return String.format("%.2f, %.2f, %.2f", x, y, z);
    }
}
