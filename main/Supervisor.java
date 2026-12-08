package main;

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
import java.awt.FontFormatException;
import java.io.File;
import java.io.IOException;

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
 * screen until something flips the mode to {@link Mode#GAME_ACTIVE}.
 */
public class Supervisor {
    public enum Mode {
        TITLE,
        LEVELS,
        GAME_ACTIVE,
        PAUSED
    }

    public static final int FPS = 60;
    private final long desiredDtNanos = (long) (1e9 / FPS);

    // CardLayout names for the two simulated "pages" of the app.
    public static final String CARD_TITLE = "title";
    public static final String CARD_GAME = "game";

    // Pixel font (assets/boldpixels.ttf) used for the title label and all button text.
    // The base font is registered once and derived to the needed size per component.
    public static final String UI_FONT_PATH = "assets/boldpixels.ttf";
    private Font uiFont;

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
            
            if (mode == Mode.GAME_ACTIVE) {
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
        uiFont = loadUIFont();

        panel = new GamePanel(this);
        game.setPanel(panel);
        // Hand the panel the BASE HUD font; it derives the pixel size each paint from the
        // HUD row height so the labels and the Home button stay pixel-perfect at any scale.
        panel.setUIFont(uiFont);

        rootPane = new JPanel(cards = new CardLayout());

        rootPane.add(buildTitleCard(), CARD_TITLE);
        rootPane.add(buildGameCard(), CARD_GAME);

        // Start on the title page.
        cards.show(rootPane, CARD_TITLE);

        JFrame frame = new JFrame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1200, 1000);
        frame.add(rootPane);
        frame.setResizable(true);
        frame.setVisible(true);
    }

    // Loads the pixel TTF from assets so it can be applied to the title and buttons. Throws
    // on a missing/bad file, matching how the sprite assets are loaded elsewhere.
    private Font loadUIFont() {
        try {
            return Font.createFont(Font.TRUETYPE_FONT, new File(UI_FONT_PATH));
        } catch (FontFormatException | IOException e) {
            throw new RuntimeException("Could not load UI font: " + UI_FONT_PATH, e);
        }
    }

    // The title page: a centered title label above a Play button. Play flips the CardLayout
    // to the game wrapper and switches the Supervisor into GAME_ACTIVE mode so the frame loop
    // starts advancing/drawing the world.
    private JPanel buildTitleCard() {
        JPanel title = new JPanel(new BorderLayout());

        JLabel titleLabel = new JLabel("CS180 Isometric Game", SwingConstants.CENTER);
        titleLabel.setFont(uiFont.deriveFont(Font.BOLD, 48f));
        title.add(titleLabel, BorderLayout.CENTER);

        JButton playButton = new JButton("Play");
        playButton.setFont(uiFont.deriveFont(20f));
        playButton.setFocusable(false);
        playButton.addActionListener(e -> {
            cards.show(rootPane, CARD_GAME);
            setMode(Mode.GAME_ACTIVE);
            // The GamePanel only receives KeyEvents when focused; grab focus on the EDT.
            panel.requestFocusInWindow();
        });

        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER));
        footer.add(playButton);
        // One button per loaded level ("Level n", 1-indexed). Each starts a fresh run of
        // that level via Game.startLevel and jumps straight into the game page (no wipe).
        for (int i = 0; i < game.numLevels(); i++) {
            final int levelIndex = i;
            JButton levelButton = new JButton("Level " + (i + 1));
            levelButton.setFont(uiFont.deriveFont(20f));
            levelButton.setFocusable(false);
            levelButton.addActionListener(e -> {
                game.startLevel(levelIndex);
                cards.show(rootPane, CARD_GAME);
                setMode(Mode.GAME_ACTIVE);
                panel.requestFocusInWindow();
            });
            footer.add(levelButton);
        }
        title.add(footer, BorderLayout.SOUTH);

        return title;
    }

    // The game wrapper page. There is NO separate top bar: the GamePanel fills the entire
    // card. The Home button is handed to the panel, which overlays it just inside the drawn
    // game area's top-left corner so it floats above the rendered world. The button returns
    // to the title page and stops the simulation.
    private JPanel buildGameCard() {
        JPanel wrapper = new JPanel(new BorderLayout());

        JButton homeButton = new JButton("Home");
        homeButton.setFont(uiFont.deriveFont(20f));
        homeButton.setFocusable(false);
        homeButton.addActionListener(e -> {
            setMode(Mode.TITLE);
            cards.show(rootPane, CARD_TITLE);
        });

        // The Restart button reuses the goal-reached restart pipeline: passing success=false
        // reloads the CURRENT level (no advance). Game's restart path also re-reads the level
        // file, so the board comes back fresh (coins restored, blocks un-pushed).
        JButton restartButton = new JButton("Restart");
        restartButton.setFont(uiFont.deriveFont(20f));
        restartButton.setFocusable(false);
        restartButton.addActionListener(e -> {
            // Ignore presses while a wipe is already in flight to avoid re-triggering.
            if (!game.restarting() && mode == Mode.GAME_ACTIVE) {
                game.restart(false);
            }
        });

        // The panel owns the overlay: it positions the button at (left + buffer, top +
        // buffer) on every repaint, tracking the recalculated game-area origin.
        panel.setHomeButton(homeButton);
        // The Restart button is positioned by the panel just to the right of Home (uiBuffer
        // gap between them) on every repaint.
        panel.setRestartButton(restartButton);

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

    /**
     * Returns to the title page and stops the simulation. Safe to call from the frame-loop
     * thread: the {@code mode} flag is read by that same loop (so setting it halts the world
     * this tick), and only the CardLayout swap is posted to the EDT.
     */
    public void returnToTitle() {
        setMode(Mode.TITLE);
        SwingUtilities.invokeLater(() -> cards.show(rootPane, CARD_TITLE));
    }
    public Game getGame() {
        return game;
    }
}
