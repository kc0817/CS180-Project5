package src;
import java.awt.Graphics;

public interface Drawable {
    public void draw(Graphics g, GameContext ctx);
    public boolean customZOrder();
    public double zOrder(Game game);
}
