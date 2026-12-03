package src;

public class Player {
    private Game game;
    public final double speed = 5; // pixels/s
    private double x;
    private double y;
    private double z;
    private double[] hitbox; // defined as top left, bottom right

    public Player(Game game, double x, double y, double z) {
        this.game = game;
        this.x = x;
        this.y = y;
        this.z = z;
        hitbox = new double[] {.2, .2, .8, .8};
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
    // Offsets both x and y based on input triggers.
    public void move(int dx, int dy, int dz) {
        double step = speed * game.getDt();
        boolean horizontal = dx != 0 && dy == 0;
        boolean vertical = dx == 0 && dy != 0;
        z += dz * step;
        if (horizontal) {
            // Pure horizontal screen motion => grid delta (1, -1).
            // Divide by sqrt(2) so the grid-space step length equals `step`.
            double d = dx * step / Math.sqrt(2);
            this.x += d;
            this.y -= d;
        } else if (vertical) {
            // Pure vertical screen motion => grid delta (1, 1).
            double d = dy * step / Math.sqrt(2);
            this.x += d;
            this.y += d;
        } else {
            // Diagonal input => follow a single grid line: change only x.
            // -1 -1
            if (dy == dx)
                this.x += dx * step;
            else
                this.y += dy * step;
        }
    }

    public double[] getHitBox() {
        return hitbox;
    }
}
