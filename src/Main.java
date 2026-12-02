package src;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public class Main {
    
    public static void main(String[] args) {
        int FPS = 60;
        Game game = new Game();
        SwingUtilities.invokeLater(() -> createGUI(game));

        long desiredDtNanos = (long)(1e9/FPS);
        long prevNanos = 0;
        while (true) {
            long dtNanos = System.nanoTime() - prevNanos;
            if (dtNanos < desiredDtNanos) {
                try {
                    Thread.sleep((desiredDtNanos - dtNanos) / (long)1e6);
                } catch (InterruptedException e) {
                    System.out.println("dt loop interrupted, stopping main thread");
                    break;
                }
            }
            prevNanos = System.nanoTime();
            game.update();
        }
    }
    public static void createGUI(Game game) {
        GamePanel panel = new GamePanel(game);
        game.setPanel(panel);

        JFrame frame = new JFrame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(800, 800);
        frame.add(panel);
        frame.setVisible(true);
    }
}
