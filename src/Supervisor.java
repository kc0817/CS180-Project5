package src;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.awt.Font;

/**
 * The application's core coordinator and data-store owner. The whole program runs through
 * here: {@link Main} just does {@code new Supervisor().run()}.
 *
 * <p>Responsibilities split from the other classes:
 * <ul>
 *   <li>{@link Game} is the world model + a pure per-frame simulation step
 *       ({@link Game#update(double)}) and a {@link GameContext}; it owns no clock and never
 *       repaints.</li>
 *   <li>{@link GamePanel} is the render surface; it reads the model and the current
 *       {@link Mode} off the Supervisor to decide what to draw.</li>
 *   <li>{@code Supervisor} owns the {@link Game} instance, ALL frame-rate/{@code dt} timing,
 *       the GUI bootstrap, the {@link Debugger} console, and the frame loop — advancing the
 *       world only while playing and otherwise keeping the (title) screen repainted.</li>
 * </ul>
 *
 * <p>Defaults to {@link Mode#TITLE}, so on launch the user sees the (currently blank) title
 * screen until something flips the mode to {@link Mode#PLAYING}.
 */
public class Supervisor {
    public enum Mode {
        TITLE,
        LEVELS,
        PLAYING,
        LEVEL_TRANSITION
    }

    public static final int FPS = 60;
    private final long desiredDtNanos = (long) (1e9 / FPS);

    // CardLayout names for the two simulated "pages" of the app.
    public static final String CARD_TITLE = "title";
    public static final String CARD_GAME = "game";

    // The single source of truth for all game state, created eagerly so every other class
    // can reach the world through the Supervisor regardless of the current mode.
    private final Game game;
    private GamePanel panel;
    private Mode mode;

    // The CardLayout that swaps between the title page and the game wrapper page.
    private CardLayout cards;
    private JPanel rootPane;

    public Supervisor() {
        game = new Game();
        mode = Mode.TITLE;
    }

    /**
     * Owns the application lifecycle from here on: build the window on the Swing EDT, start
     * the (daemon) debugger console, then run the timing loop until the process exits. This
     * is the one thing {@link Main} calls.
     *
     * <p>The loop is the sole home of frame-rate pacing. It busy-gates on the wall clock to
     * hit the target FPS, converts the elapsed nanos into a {@code dt} (seconds), and feeds
     * that to {@link #step(double)}. {@link Game#update(double)} is now just an integrator —
     * the clock is no longer inside it.
     */
    public void run() {
        SwingUtilities.invokeLater(this::createGUI);

        Thread debuggerThread = new Thread(new Debugger(game));
        debuggerThread.setDaemon(true);
        debuggerThread.start();

        long prevNanos = System.nanoTime();
        while (true) {
            long curNanos = System.nanoTime();
            long dtNanos = curNanos - prevNanos;
            if (dtNanos < desiredDtNanos) {
                continue; // not time yet: spin until the next frame boundary
            }
            double dt = dtNanos / 1e9;
            prevNanos = curNanos;
            
            if (mode == Mode.PLAYING) {
                game.update(dt);
                if (panel != null) {
                    panel.repaint();
                }
            }
        }
    }

    // Builds the window on the EDT (dispatched from run()). The whole UI is a single
    // CardLayout root with two "pages": a title page and a game wrapper page. The freshly
    // created GamePanel is handed to Game as its GameContext render surface.
    private void createGUI() {
        panel = new GamePanel(this);
        game.setPanel(panel);

        rootPane = new JPanel(cards = new CardLayout());

        rootPane.add(buildTitleCard(), CARD_TITLE);
        rootPane.add(buildGameCard(), CARD_GAME);

        // Start on the title page.
        cards.show(rootPane, CARD_TITLE);

        JFrame frame = new JFrame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1200, 1000);
        frame.add(rootPane);
        frame.setVisible(true);
    }

    // The title page: a centered title label above a Play button. Play flips the CardLayout
    // to the game wrapper and switches the Supervisor into PLAYING mode so the frame loop
    // starts advancing/drawing the world.
    private JPanel buildTitleCard() {
        JPanel title = new JPanel(new BorderLayout());

        JLabel titleLabel = new JLabel("CS180 Isometric Game", SwingConstants.CENTER);
        titleLabel.setFont(titleLabel.getFont().deriveFont(Font.BOLD, 48f));
        title.add(titleLabel, BorderLayout.CENTER);

        JButton playButton = new JButton("Play");
        playButton.setFocusable(false);
        playButton.addActionListener(e -> {
            cards.show(rootPane, CARD_GAME);
            setMode(Mode.PLAYING);
            // The GamePanel only receives KeyEvents when focused; grab focus on the EDT.
            panel.requestFocusInWindow();
        });

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER));
        footer.add(playButton);
        title.add(footer, BorderLayout.SOUTH);

        return title;
    }

    // The game wrapper page: a top bar (with a Home button) on the north, and the GamePanel
    // filling the body. The Home button returns to the title page and stops the simulation.
    private JPanel buildGameCard() {
        JPanel wrapper = new JPanel(new BorderLayout());

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT));
        JButton homeButton = new JButton("Home");
        homeButton.setFocusable(false);
        homeButton.addActionListener(e -> {
            setMode(Mode.TITLE);
            cards.show(rootPane, CARD_TITLE);
        });
        topBar.add(homeButton);

        wrapper.add(topBar, BorderLayout.NORTH);
        wrapper.add(panel, BorderLayout.CENTER);
        return wrapper;
    }

    public void setPanel(GamePanel panel) {
        this.panel = panel;
    }
    public GamePanel getPanel() {
        return panel;
    }
    public Mode getMode() {
        return mode;
    }
    public void setMode(Mode mode) {
        this.mode = mode;
    }
    public Game getGame() {
        return game;
    }
}
