package src;

public class Player {
    private Game game;
    public final double speed = 5; // pixels/s
    private double x;
    private double y;
    private double z;

    public Player(Game game, double x, double y, double z) {
        this.game = game;
        this.x = x;
        this.y = y;
        this.z = z;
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
    //
    // The panel renders an isometric view where, for a fixed z, the on-screen
    // horizontal coordinate grows with (x - y) and the on-screen vertical
    // coordinate grows with (x + y) (see GamePanel#gridCoordsToPanelCoords).
    // To make WASD feel screen-aligned we invert that transform:
    //   - horizontal input (dx!=0, dy==0) moves purely sideways on screen,
    //     which keeps (x + y) constant, i.e. a grid delta along (1, -1);
    //   - vertical input (dx==0, dy!=0) moves purely up/down on screen,
    //     which keeps (x - y) constant, i.e. a grid delta along (1, 1);
    //   - diagonal input (both non-zero) travels along a single isometric grid
    //     line, i.e. only one grid axis changes (here, x).
    public void move(int dx, int dy, int dz) {
        double step = speed * game.getDt();
        boolean horizontal = dx != 0 && dy == 0;
        boolean vertical = dx == 0 && dy != 0;
        // add to github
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
}
