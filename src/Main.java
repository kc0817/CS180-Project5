package src;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public class Main {
    
    public static void main(String[] args) {
        int FPS = 60;
        Game game = new Game(FPS);
        SwingUtilities.invokeLater(() -> createGUI(game));
        Thread debuggerThread = new Thread(new Debugger(game));
        debuggerThread.setDaemon(true);
        debuggerThread.start();
        while (true) {
            game.update();
        }
    }
    public static void createGUI(Game game) {
        GamePanel panel = new GamePanel(game);
        game.setPanel(panel);

        JFrame frame = new JFrame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1200, 1000);
        frame.add(panel);
        frame.setVisible(true);
    }
}
