package misc;


public class Vector2 {
    public final double x;
    public final double y;

    public Vector2(double x, double y) {
        this.x = x;
        this.y = y;
    }

    public Vector2() {
        this(0, 0);
    }

    public Vector2 add(Vector2 v) {
        return new Vector2(this.x + v.x, this.y + v.y);
    }

    public Vector2 sub(Vector2 v) {
        return new Vector2(this.x - v.x, this.y - v.y);
    }

    public Vector2 mult(double scalar) {
        return new Vector2(this.x * scalar, this.y * scalar);
    }

    public Vector2 div(double scalar) {
        return new Vector2(this.x / scalar, this.y / scalar);
    }
    public String toString() {
        return String.format("[%.2f, %.2f]", x, y);
    }
}
