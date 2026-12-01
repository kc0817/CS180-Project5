package src;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(Main::createGUI);
    }

    /**a
     * Builds the game window on the Event Dispatch Thread.
     */
    public static void createGUI() {
        JFrame frame = new JFame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(800, 800);
        frame.add(new GamePanel());
        frame.setVisible(true);
    }
}
