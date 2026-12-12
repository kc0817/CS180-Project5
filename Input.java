import java.awt.event.KeyListener;
import java.awt.event.KeyEvent;

public class Input implements KeyListener {
    public int dx;
    public int dy;
    public int dz;
    public boolean drawBlackBars = true;
    // True while E (the interact key, e.g. reading a message tile) is held. Read and
    // written only on the Swing thread, to tell a fresh press from a held key's repeats.
    private boolean eDown;
    // Set by a fresh E press and kept until Game takes it (see takeInteractPress), so a
    // quick tap still counts even if it is released before the game loop next looks.
    private boolean interactPending;

    // Set when R is pressed; the game loop takes it (see takeReloadRequest) and re-reads
    // the current level from its file. rDown ignores the key's auto-repeat while held.
    private volatile boolean reloadRequested;
    private boolean rDown;

    // --- WASD keyboard controls -------------------------------------------
    // The player can only move along grid lines, so only ONE of dx/dy may be
    // nonzero at a time. Each direction key is tracked individually, and
    // pressing a key on one axis releases the other axis, so the most recently
    // pressed direction always wins (last-press-wins).
    private boolean up, down, left, right;

    // The last fresh direction press (one step, {pressX, pressY}) and when it happened, kept
    // until Game starts a move. A tap released before the player could move still counts
    // if the player frees up within Game.MOVE_BUFFER_TIME of it (see bufferedPress).
    // Updated on the Swing thread and read on the game loop's, hence synchronized.
    private int pressX, pressY;
    private long pressNanos;
    private boolean pressPending;

    // Records a direction press. Only a fresh press counts: a held key's auto-repeat
    // presses are ignored, or releasing a held key mid-move would buffer one extra step.
    private synchronized void recordPress(boolean alreadyHeld, int x, int y) {
        if (alreadyHeld) {
            return;
        }
        pressX = x;
        pressY = y;
        pressNanos = System.nanoTime();
        pressPending = true;
    }

    // The last direction press ({x, y}) if Game hasn't used it yet and it is at most
    // maxAgeSeconds old, else null.
    public synchronized int[] bufferedPress(double maxAgeSeconds) {
        if (!pressPending || System.nanoTime() - pressNanos > maxAgeSeconds * 1e9) {
            return null;
        }
        return new int[] {pressX, pressY};
    }

    // True once per R press: whether the level should be re-read from its file. Called by
    // the game loop every frame, so a press made on the title screen is simply discarded.
    public boolean takeReloadRequest() {
        boolean requested = reloadRequested;
        reloadRequested = false;
        return requested;
    }

    // True once per fresh E press: whether E was pressed since the last call. Game calls
    // this once per frame.
    public synchronized boolean takeInteractPress() {
        boolean pressed = interactPending;
        interactPending = false;
        return pressed;
    }

    private synchronized void recordInteractPress() {
        interactPending = true;
    }

    // Marks the buffered press as used (Game calls this whenever a move starts).
    public synchronized void clearPress() {
        pressPending = false;
    }

    // Called by Game once per simulation frame, just before it reads dx/dy to start the
    // player's next move. playerBusy is true while the player is mid-move. The keyboard
    // needs nothing here; SimInput uses it to play its scripted moves.
    public void update(double dt, boolean playerBusy) {
    }

    // Called by Game whenever the level (re)starts. Nothing to do for the keyboard;
    // SimInput restarts its script.
    public void reset() {
    }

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
                recordPress(up, 0, -1);
                up = true;
                down = false;
                left = false; // vertical input wins: drop the horizontal axis
                right = false;
                break;
            case KeyEvent.VK_S:
                recordPress(down, 0, 1);
                down = true;
                up = false;
                left = false;
                right = false;
                break;
            case KeyEvent.VK_A:
                recordPress(left, -1, 0);
                left = true;
                right = false;
                up = false; // horizontal input wins: drop the vertical axis
                down = false;
                break;
            case KeyEvent.VK_D:
                recordPress(right, 1, 0);
                right = true;
                left = false;
                up = false;
                down = false;
                break;
            case KeyEvent.VK_Q:
                dz = -1;
                break;
            case KeyEvent.VK_E:
                if (!eDown) {
                    recordInteractPress();
                }
                eDown = true;
                break;
            case KeyEvent.VK_R:
                if (!rDown) {
                    reloadRequested = true;
                }
                rDown = true;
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
            case KeyEvent.VK_R:
                rDown = false;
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
