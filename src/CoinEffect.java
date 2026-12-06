package src;

public class CoinEffect {
    public static final double riseLerpTime = .5;
    public static final int riseHeight = 4;
    public static final double fpsSpeedup = 1.25;
    private int frame;
    private int gridX, gridY, gridZ;
    private double t;

    public CoinEffect(int frame, int gridX, int gridY, int gridZ) {
        this.frame = frame;
        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
    }
    public int getFrame() {
        return frame;
    }

    public void addDt(double dt) {
        t += dt / riseLerpTime;
    }
    public double getT() {
        return t;
    }
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }
}
