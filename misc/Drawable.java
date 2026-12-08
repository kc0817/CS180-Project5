package misc;

import java.awt.Graphics;

import main.Game;
import main.GameContext;

public interface Drawable {
    public void draw(Graphics g, GameContext ctx);
    public boolean customZOrder();
    public double zOrder(Game game);
}
