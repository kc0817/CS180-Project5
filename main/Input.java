package main;
import java.awt.event.KeyListener;
import java.awt.event.KeyEvent;

public class Input implements KeyListener {
    public int dx;
    public int dy;
    public int dz;
    public boolean drawBlackBars = true;
    // True while E (the interact key, e.g. reading a message tile) is held.
    public boolean eDown;

    // --- WASD keyboard controls -------------------------------------------
    // The player can only move along grid lines, so only ONE of dx/dy may be
    // nonzero at a time. Each direction key is tracked individually, and
    // pressing a key on one axis releases the other axis, so the most recently
    // pressed direction always wins (last-press-wins).
    private boolean up, down, left, right;

    // Recomputes dx/dy from the held keys. Because a keypress clears the
    // opposite axis, at most one of dx/dy is ever nonzero.
    private void recomputeAxes() {
        dx = (right ? 1 : 0) + (left ? -1 : 0);
        dy = (down ? 1 : 0) + (up ? -1 : 0);
    }

    @Override
    public void keyPressed(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W:
                up = true;
                down = false;
                left = false; // vertical input wins: drop the horizontal axis
                right = false;
                break;
            case KeyEvent.VK_S:
                down = true;
                up = false;
                left = false;
                right = false;
                break;
            case KeyEvent.VK_A:
                left = true;
                right = false;
                up = false; // horizontal input wins: drop the vertical axis
                down = false;
                break;
            case KeyEvent.VK_D:
                right = true;
                left = false;
                up = false;
                down = false;
                break;
            case KeyEvent.VK_Q:
                dz = -1;
                break;
            case KeyEvent.VK_E:
                eDown = true;
                break;
            default:
                return; // ignore other keys
        }
        recomputeAxes();
    }

    @Override
    public void keyReleased(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W:
                up = false;
                break;
            case KeyEvent.VK_S:
                down = false;
                break;
            case KeyEvent.VK_A:
                left = false;
                break;
            case KeyEvent.VK_D:
                right = false;
                break;
            case KeyEvent.VK_Q:
                dz = 0;
                break;
            case KeyEvent.VK_E:
                eDown = false;
                break;
            case KeyEvent.VK_T:
                drawBlackBars = true;
                break;
            case KeyEvent.VK_Y:
                drawBlackBars = false;
                break;
            default:
                return; // ignore other keys
        }
        recomputeAxes();
    }

    @Override
    public void keyTyped(KeyEvent e) {
    }

    @Override
    public String toString() {
        return dx + ", " + dy;
    }
}
