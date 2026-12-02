package src;

public class Camera {
    private double x, y, z;
    private double sightX, sightY, sightZ;

    public Camera(double x, double y, double z, double sightX, double sightY, double sightZ) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.sightX = sightX;
        this.sightY = sightY;
        this.sightZ = sightZ;
    }

    public double getX() {
        return x;
    }
    public double getY() {
        return y;
    }
    public double getZ() {
        return z;
    }
    public void setX(double x) {
        this.x = x;
    }
    public void setY(double y) {
        this.y = y;
    }
    public void setZ(double z) {
        this.z = z;
    }

    public int getXMin() {
        return (int)(x - sightX/2);
    }
    public int getXMax() {
        return (int)(x + sightX/2) + 1;
    }
    public int getYMin() {
        return (int)(y - sightY/2);
    }
    public int getYMax() {
        return (int)(y + sightY/2) + 1;
    }
    public int getZMin() {
        return (int)(z - sightZ/2);
    }
    public int getZMax() {
        return (int)(z + sightZ/2) + 1;
    }

    public double getSightX() {
        return sightX;
    }
    public double getSightY() {
        return sightY;
    }
    public double getSightZ() {
        return sightZ;
    }
}