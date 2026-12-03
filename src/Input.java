package src;
import java.awt.event.KeyListener;
import java.awt.event.KeyEvent;

public class Input implements KeyListener {
    public int dx;
    public int dy;
    public int dz;
    public boolean drawBlackBars = true;

    // --- WASD keyboard controls -------------------------------------------
    // w/s move along the y axis (0, ±1); a/d move along the x axis (±1, 0).
    @Override
    public void keyPressed(KeyEvent e) {
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W:
                dy = -1;
                break;
            case KeyEvent.VK_S:
                dy = 1;
                break;
            case KeyEvent.VK_A:
                dx = -1;
                break;
            case KeyEvent.VK_D:
                dx = 1;
                break;
            case KeyEvent.VK_E:
                dz = 1;
                break;
            case KeyEvent.VK_Q:
                dz = -1;
                break;
            default:
                return; // ignore other keys
        }
    }

    @Override
    public void keyReleased(KeyEvent e) {
        System.out.println(e.getKeyCode());
        switch (e.getKeyCode()) {
            case KeyEvent.VK_W:
                dy = 0;
                break;
            case KeyEvent.VK_S:
                dy = 0;
                break;
            case KeyEvent.VK_A:
                dx = 0;
                break;
            case KeyEvent.VK_D:
                dx = 0;
                break;
            case KeyEvent.VK_E:
                dz = 0;
                break;
            case KeyEvent.VK_Q:
                dz = 0;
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
    }

    @Override
    public void keyTyped(KeyEvent e) {
    }

    @Override
    public String toString() {
        return dx + ", " + dy;
    }
}