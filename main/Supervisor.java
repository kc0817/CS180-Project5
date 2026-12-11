package main;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.LayoutManager;
import java.awt.GridLayout;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Paths;
import java.util.List;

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

    // --- Title screen simulation -------------------------------------------------------
    // Behind the title page a second Game plays TITLE_LEVEL_PATH by itself, driven by a
    // SimInput that plays TITLE_SIM_COMMANDS in order and then starts over. Before each
    // command the deer stands still for a random time between SIM_MIN_WAIT and
    // SIM_MAX_WAIT seconds. Commands: SimInput.UP (-y), DOWN (+y), LEFT (-x), RIGHT (+x),
    // and WAIT (stand still for SimInput.WAIT_TIME more).
    public static final String TITLE_LEVEL_PATH = "levels/titlelevel.txt";
    public static final double SIM_MIN_WAIT = 0;
    public static final double SIM_MAX_WAIT = .2;
    private static final List<Integer> TITLE_SIM_COMMANDS = List.of(
        SimInput.RIGHT,
        SimInput.RIGHT,
        SimInput.RIGHT,
        SimInput.WAIT,
        SimInput.WAIT,
        SimInput.RIGHT,
        SimInput.RIGHT,
        SimInput.WAIT,
        SimInput.RIGHT,
        SimInput.RIGHT,
        SimInput.DOWN,
        SimInput.WAIT,
        SimInput.RIGHT,
        SimInput.DOWN,
        SimInput.DOWN,
        SimInput.WAIT,
        SimInput.WAIT,
        SimInput.DOWN,
        SimInput.DOWN,
        SimInput.DOWN,
        SimInput.DOWN,
        SimInput.WAIT,
        SimInput.DOWN,
        SimInput.LEFT,
        SimInput.DOWN,
        SimInput.LEFT,
        SimInput.LEFT,
        SimInput.WAIT,
        SimInput.LEFT,
        SimInput.LEFT,
        SimInput.LEFT,
        SimInput.WAIT,
        SimInput.LEFT,
        SimInput.LEFT,
        SimInput.UP,
        SimInput.UP,
        SimInput.UP,
        SimInput.UP,
        SimInput.WAIT,
        SimInput.UP,
        SimInput.UP,
        SimInput.UP,
        SimInput.UP,
        SimInput.WAIT,
        SimInput.UP,
        SimInput.WAIT,
        SimInput.WAIT
        // e.g. SimInput.RIGHT, SimInput.RIGHT, SimInput.UP, SimInput.WAIT, SimInput.LEFT, ...
    );
    private Font uiFont;

    // The single source of truth for all game state, created eagerly so every other class
    // can reach the world through the Supervisor regardless of the current mode.
    private final Game game;
    // The simulated game behind the title page, and the panel that draws it. Volatile:
    // the panel is created on the EDT and read by the frame loop.
    private final Game titleGame;
    private volatile GamePanel titlePanel;
    private GamePanel panel;
    private Mode mode;

    // The CardLayout that swaps between the title page and the game wrapper page.
    private CardLayout cards;
    private JPanel rootPane;

    public Supervisor() {
        game = new Game(new Input());
        titleGame = new Game(new SimInput(TITLE_SIM_COMMANDS, SIM_MIN_WAIT, SIM_MAX_WAIT),
                List.of(Paths.get(TITLE_LEVEL_PATH)));
        // The title screen's simulation never stops to show the goal.
        titleGame.setGoalPanEnabled(false);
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

            // R re-reads the level the player is on from its file, instantly (no wipe).
            // Taken every frame so a press on the title/level screens does nothing.
            if (game.getInput().takeReloadRequest()
                    && (mode == Mode.GAME_ACTIVE || mode == Mode.PAUSED)) {
                reloadCurrentLevel();
            }

            if (mode == Mode.GAME_ACTIVE) {
                game.update(dt);
                if (panel != null) {
                    panel.repaint();
                }
            } else if (mode == Mode.TITLE) {
                // The title page shows the simulated game instead. Only once its panel is
                // up: Game reads the panel's size to update.
                GamePanel tp = titlePanel;
                if (tp != null && tp.isShowing()) {
                    titleGame.update(dt);
                    tp.repaint();
                }
            }
        }
    }

    // Re-reads the current level from its file and restarts it. A file with an error in it
    // (say, mid-edit) is reported and the level is left as it was, rather than crashing.
    private void reloadCurrentLevel() {
        try {
            game.startLevel(game.curLevel(), false);
        } catch (RuntimeException e) {
            System.err.println("Could not reload level " + (game.curLevel() + 1) + ": "
                    + e.getMessage());
            return;
        }
        if (panel != null) {
            panel.repaint();
        }
    }

    // Builds the window on the EDT (dispatched from run()). The whole UI is a single
    // CardLayout root with two "pages": a title page and a game wrapper page. The freshly
    // created GamePanel is handed to Game as its GameContext render surface.
    private void createGUI() {
        uiFont = loadUIFont();

        panel = new GamePanel(this, game, false);
        game.setPanel(panel);
        // Hand the panel the BASE HUD font; it derives the pixel size each paint from the
        // HUD row height so the labels and the Home button stay pixel-perfect at any scale.
        panel.setUIFont(uiFont);

        GamePanel tp = new GamePanel(this, titleGame, true);
        titleGame.setPanel(tp);
        tp.setUIFont(uiFont);
        titlePanel = tp;

        rootPane = new JPanel(cards = new CardLayout());

        rootPane.add(buildTitleCard(), CARD_TITLE);
        rootPane.add(buildGameCard(), CARD_GAME);

        // Start on the title page.
        cards.show(rootPane, CARD_TITLE);

        JFrame frame = new JFrame("Game");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1800, 1000);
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

    // Title-screen level buttons are the level plank from buttons.png at 3x (192x144):
    // "Level n" above the plank's seam, and a row of apples (one per apple in the level)
    // below it. LEVEL_LABEL_CENTER_Y puts the label midway between the plank's top border
    // and the seam (sheet rows 2 and 22 of the plank, at 3x).
    private static final int LEVEL_LABEL_CENTER_Y = 36;
    // The apple sprite region is 12x14 px, drawn at 3x.
    private static final int APPLE_W = 36, APPLE_H = 42;
    private static final int APPLE_GAP = 8;       // horizontal gap between apples
    private static final int APPLE_BOTTOM_PAD = 20; // apple row's gap above the button bottom
    // How far below the window's vertical centre the top of the first row of level
    // buttons sits, in unscaled sprite px: multiplied by the title game's drawScale, so
    // the gap grows and shrinks with the simulation behind it.
    private static final int LEVEL_GRID_BELOW_CENTER = 10;
    // How far below the window's vertical centre the bottom of the title sign sits, in
    // unscaled sprite px (negative: above the centre), scaled like LEVEL_GRID_BELOW_CENTER.
    private static final int TITLE_BELOW_CENTER = -16;
    // Level buttons are laid out in a grid this many columns wide, filled left to right,
    // top to bottom (so level 5 sits below level 1).
    private static final int LEVEL_GRID_COLS = 4;
    private static final int LEVEL_GRID_GAP = 20;

    // The title page: a centered title label above a row of level buttons, laid over the
    // simulated title game (titlePanel). Each button starts that level, flips the CardLayout
    // to the game wrapper, and switches the Supervisor into GAME_ACTIVE mode so the frame
    // loop starts advancing/drawing the world.
    private JPanel buildTitleCard() {
        GamePanel title = titlePanel;

        // The title text, on the sign from buttons.png at SpriteButton.SCALE (3x). The sign
        // is drawn first so it sits over the title game but under the text, and is centred
        // on the label, as the text is.
        JLabel titleLabel = new JLabel("Hungry Hungry Deer", SwingConstants.CENTER) {
            @Override
            protected void paintComponent(Graphics g) {
                Rectangle sign = SpriteButton.TITLE_SIGN;
                int w = sign.width * SpriteButton.SCALE;
                int h = sign.height * SpriteButton.SCALE;
                SpriteButton.drawPlank((Graphics2D) g, sign,
                        (getWidth() - w) / 2, (getHeight() - h) / 2);
                super.paintComponent(g);
            }
        };
        titleLabel.setFont(uiFont.deriveFont(Font.BOLD, 60f));
        titleLabel.setForeground(SpriteButton.LABEL_COLOR);
        title.add(titleLabel);

        // The grid holds the buttons, each cell at the buttons' preferred size.
        JPanel grid = new JPanel(new GridLayout(0, LEVEL_GRID_COLS, LEVEL_GRID_GAP, LEVEL_GRID_GAP));
        // See-through, so the title game shows around the buttons.
        grid.setOpaque(false);
        // One button per loaded level ("Level n", 1-indexed). Each starts a fresh run of
        // that level via Game.startLevel and jumps straight into the game page (no wipe).
        for (int i = 0; i < game.numLevels(); i++) {
            final int levelIndex = i;
            JButton levelButton = new LevelButton(levelIndex);
            levelButton.setFont(uiFont.deriveFont(28f));
            levelButton.addActionListener(e -> {
                game.startLevel(levelIndex, true);
                cards.show(rootPane, CARD_GAME);
                setMode(Mode.GAME_ACTIVE);
                // The GamePanel only receives KeyEvents when focused; grab focus on the EDT.
                panel.requestFocusInWindow();
            });
            grid.add(levelButton);
        }
        title.add(grid);

        // The grid's top sits LEVEL_GRID_BELOW_CENTER (scaled by the title game's
        // drawScale) below the window's vertical centre, centred horizontally at its
        // preferred size. The title label is the sign's height, its bottom
        // TITLE_BELOW_CENTER (scaled the same way) below the centre; the sign and the text
        // are both centred in it.
        title.setLayout(new LayoutManager() {
            @Override
            public void layoutContainer(Container parent) {
                int w = parent.getWidth(), h = parent.getHeight();
                double scale = title.fitScale();
                int gridTop = h / 2 + (int) Math.round(LEVEL_GRID_BELOW_CENTER * scale);
                Dimension g = grid.getPreferredSize();
                grid.setBounds((w - g.width) / 2, gridTop, g.width, g.height);
                int signH = SpriteButton.TITLE_SIGN.height * SpriteButton.SCALE;
                int titleBottom = h / 2 + (int) Math.round(TITLE_BELOW_CENTER * scale);
                titleLabel.setBounds(0, titleBottom - signH, w, signH);
            }

            @Override
            public Dimension preferredLayoutSize(Container parent) {
                return grid.getPreferredSize();
            }

            @Override
            public Dimension minimumLayoutSize(Container parent) {
                return grid.getMinimumSize();
            }

            @Override
            public void addLayoutComponent(String name, Component comp) {}

            @Override
            public void removeLayoutComponent(Component comp) {}
        });

        return title;
    }

    // A title-screen level button: "Level n" along the top, and below it one apple per
    // apple in the level. Collected apples (the level's best completed run) are drawn
    // opaque from the left; the uncollected rest, i.e. from the rightmost apple inward,
    // are drawn at 50% opacity. Reads the best count live on every paint, so the row is
    // current whenever the title page is shown.
    private class LevelButton extends SpriteButton {
        private final int levelIndex;

        LevelButton(int levelIndex) {
            super("Level " + (levelIndex + 1), SpriteButton.LEVEL_PLANK);
            this.levelIndex = levelIndex;
        }

        @Override
        protected int labelCenterY() {
            return LEVEL_LABEL_CENTER_Y;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            BufferedImage sheet = game.coinSpritesheet();
            if (sheet == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                int n = Game.APPLES_PER_LEVEL;
                int collected = game.bestCoins(levelIndex);
                int rowW = n * APPLE_W + (n - 1) * APPLE_GAP;
                int x0 = (getWidth() - rowW) / 2;
                int y = getHeight() - APPLE_BOTTOM_PAD - APPLE_H;
                for (int i = 0; i < n; i++) {
                    float alpha = i < collected ? 1f : 0.5f;
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                    int x = x0 + i * (APPLE_W + APPLE_GAP);
                    // Same 12x14 apple region of the first frame the in-game HUD uses.
                    g2.drawImage(sheet, x, y, x + APPLE_W, y + APPLE_H,
                            10, 10, 22, 24, null);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    // The game wrapper page. There is NO separate top bar: the GamePanel fills the entire
    // card. The Home button is handed to the panel, which overlays it just inside the drawn
    // game area's top-left corner so it floats above the rendered world. The button returns
    // to the title page and stops the simulation.
    private JPanel buildGameCard() {
        JPanel wrapper = new JPanel(new BorderLayout());

        // Home and Restart share one font, the largest that fits "Restart" (the longer
        // label) inside the fixed HUD plank, so the two labels match.
        Font hudButtonFont = SpriteButton.fitFont(uiFont.deriveFont(Font.BOLD),
                SpriteButton.HUD_PLANK, "Home", "Restart");
        JButton homeButton = new SpriteButton("Home", SpriteButton.HUD_PLANK);
        homeButton.setFont(hudButtonFont);
        homeButton.addActionListener(e -> {
            setMode(Mode.TITLE);
            cards.show(rootPane, CARD_TITLE);
        });

        // The Restart button reuses the goal-reached restart pipeline: passing success=false
        // reloads the CURRENT level (no advance). Game's restart path also re-reads the level
        // file, so the board comes back fresh (coins restored, blocks un-pushed).
        JButton restartButton = new SpriteButton("Restart", SpriteButton.HUD_PLANK);
        restartButton.setFont(hudButtonFont);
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
