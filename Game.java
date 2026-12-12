
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;


import java.awt.image.BufferedImage;

/**
 * The game orchestrator: owns the levels (a grid of {@link Tile} objects now, instead
 * of a grid of int codes plus a separate id->prototype map), the player, camera and
 * input, and the per-frame update/draw scheduling. It also implements {@link GameContext}
 * so the tiles it drives can query the world and request cross-entity changes.
 *
 * <p>Live animation lists ({@link #pushables}, {@link #climbables}, {@link #collectingCoins})
 * hold REFERENCES to tile instances already living in the grid — they exist only so the
 * per-frame update and the climb lookups don't have to scan the whole board. Because a
 * tile object is itself the grid cell, moving a block relocates the reference and the
 * climbable identity rides along for free (a {@link RampTile} is its own pushable AND
 * climbable), so the old twin/board-id synchronisation bookkeeping is gone.
 */
public class Game implements GameContext {
    public enum State {
        PLAYING, LEVEL_TRANSITION, CAMERA_PANNING, PLAYER_DYING
    }
    private State state;
    private double deathProgress; // the parabola's x: seconds since the death started
    private ArrayList<Level> levels;
    // Parallel to `levels`: the on-disk source file for each parsed level, so a restart
    // can re-read (and thus rebuild) the level fresh instead of reusing the mutated
    // in-memory board (collected coins, pushed blocks, etc.).
    private ArrayList<Path> levelPaths;
    private int curLevelI;

    // A push toward -x or -y is DEFERRED so the block never shares a cell with the
    // player; we hold the chain mid-slide here and commit it the instant the player
    // lands (see beginPushChain / commitDeferredChain). Null when none is in flight.
    private ArrayList<BoxTile> pendingDeferredChain;

    // Coins a pushed or falling box has landed on. The box takes over the coin's grid cell,
    // so the coin is kept here instead: it is collected (as if the player had rested on it)
    // once the box finishes sliding or falling in, and dropped when its animation ends.
    private record DisplacedCoin(CoinTile coin, BoxTile box) {}
    private final ArrayList<DisplacedCoin> displacedCoins = new ArrayList<>();

    // Boxes that fell into water. They are off the board, so Game updates them here and
    // GamePanel draws them, until they have dropped past the bottom of the screen.
    private final ArrayList<BoxTile> sinkingBoxes = new ArrayList<>();
    // Safety cap on how far a sinking box falls (in cells) if it never leaves the screen.
    private static final double MAX_SINK_DEPTH = 64;

    // Grass auto-tiling: each `g` in a level file becomes g, g2 or g3, picked at random
    // with these relative weights. They needn't add up to 1: each one's chance is its
    // weight divided by the sum. The level-file codes `g2` and `g3` still place that exact
    // tile.
    public static final double GRASS_WEIGHT = 0.6;
    public static final double GRASS2_WEIGHT = 0.2;
    public static final double GRASS3_WEIGHT = 0.2;
    // Picks the grass variants while a level is parsed. parseLevel seeds it from the level's
    // file name, so a level gets the same grass every time it is loaded or restarted.
    private Random grassRandom = new Random();

    // Every level holds this many apples; the title screen shows one apple per slot.
    public static final int APPLES_PER_LEVEL = 3;
    // Apples collected in the CURRENT attempt at the current level: reset to 0 whenever a
    // level is (re)started, so dying and replaying doesn't double-count. The HUD shows it.
    // A coin tile replaces its grid cell only after its collect animation finishes, so
    // CoinTile.onArrive guards against double-counting; the counter itself lives here
    // (scoring is Game's job).
    private int levelCoins;
    // Per level (parallel to `levels`): the most apples the player has held when reaching
    // that level's goal. Drives the apple row under each title-screen level button.
    private int[] bestCoins;
    // Messages already shown this session, as "level:x,y,z". Kept here rather than on the
    // MessageTile because a restart re-reads the level and builds new tiles.
    private final HashSet<String> seenMessages = new HashSet<>();

    private GamePanel panel;
    private Input input;
    private Camera camera;
    private Player player;
    private double timeSinceRestart;

    // CAMERA_PANNING: entered when the player enters a level from the title screen (see
    // startLevel), or when a LEVEL_TRANSITION ends on a level they haven't seen before
    // this session (never after a death or a restart), if the level's goal is off
    // screen. The camera lerps from where it starts the level to where it would sit with
    // the player on the goal (PAN_TIME s), holds there (PAN_HOLD_TIME s), then lerps back
    // (PAN_TIME s) and play resumes. The world is frozen meanwhile; only animations run.
    public static final double PAN_TIME = 1.0, PAN_HOLD_TIME = 0.75;
    private double panT;                // seconds since the pan began
    private double[] panFrom, panTo;    // camera {x, y, z} at the start and at the goal
    // False for the title screen's simulated game, which never pans.
    private boolean goalPanEnabled = true;
    // Parallel to `levels`: whether each level has been started yet this session.
    private boolean[] levelSeen;
    // Whether the LEVEL_TRANSITION in progress ends with a goal pan: set when the screen
    // is black and the new level is loaded, true if that level hadn't been seen before.
    private boolean panAfterTransition;
    // True once the restart wipe has fully covered the screen and we've swapped the
    // player onto the (new) level's start; guards the swap to happen exactly once.
    private boolean restartPlayerReset;
    // Whether this restart should ADVANCE to the next level (true) or reload the current
    // one (false). The increment is DEFERRED to respawnAtLevelStart — i.e. the instant the
    // wipe fully covers the screen — so the outgoing level's tiles stay visible for the
    // entire wipe-in instead of being swapped the moment restart() is called.
    private boolean pendingAdvanceLevel;
    // Edge-detection for the per-arrival rest effect: true once onArrive has fired for
    // the cell the player is currently resting on, re-armed whenever the player moves.
    // Makes onArrive a one-shot-per-arrival instead of a per-frame rest poll.
    private boolean restNotified;
    // Input buffer: a direction key tapped while the player is still moving is queued for
    // this many seconds, so it starts the next move if the player frees up in time, even
    // if the key was already released.
    public static final double MOVE_BUFFER_TIME = 0.05;

    // While true, input can't start a player move (see setPlayerLocked).
    private boolean playerLocked;

    // Whether E was pressed since the last frame; set at the start of each update, and
    // only while PLAYING, so a press during a pan or a level transition is dropped.
    private boolean interactPressed;

    private double dt;
    private int frame; // global animation frame for all animatable tiles
    private double timeSinceFrameUpdate;

    private BufferedImage tileSpritesheet;
    private BufferedImage coinSpritesheet;
    private BufferedImage coinShadowSpritesheet;
    private BufferedImage messageSpritesheet;
    private BufferedImage[] sporeFrames; // goal-tile particle animation, in frame order

    /** A game of every level file in the levels/ directory, controlled by input. */
    public Game(Input input) {
        this(input, findLevelFiles());
    }

    /** A game of just the given level files, played in order, controlled by input. */
    public Game(Input input, List<Path> levelFiles) {
        state = State.PLAYING;
        loadSprites();

        levels = new ArrayList<>();
        levelPaths = new ArrayList<>();
        for (Path file : levelFiles) {
            levels.add(parseLevel(file));
            levelPaths.add(file);
        }
        bestCoins = new int[levels.size()];
        levelSeen = new boolean[levels.size()];

        this.input = input;
        int[] start = getCurLevel().getStart();
        player = new Player(this, start[0], start[1], start[2]);
        camera = new Camera(player.getX(), player.getY(), player.getZ(), 7, 4);
        followPlayer();
    }

    // Sprites are loaded BEFORE levels are parsed because parseLevel now instantiates
    // real Tile objects, which each capture their sprite sheet at construction.
    private void loadSprites() {
        try {
            tileSpritesheet = ImageIO.read(new File("assets/tileSpritesheet.png"));
            coinSpritesheet = ImageIO.read(new File("assets/misc/coin.png"));
            coinShadowSpritesheet = ImageIO.read(new File("assets/misc/coin_shadow.png"));
            messageSpritesheet = ImageIO.read(new File("assets/misc/message.png"));
            sporeFrames = new BufferedImage[40];
            for (int i = 0; i < sporeFrames.length; i++) {
                sporeFrames[i] = ImageIO.read(new File(String.format("assets/Spores/Spores_%03d.png", i)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read a spritesheet", e);
        }
    }

    /**
     * Maps a level-file tile CODE to a fresh Tile instance for cell (x,y,z). This is the
     * one place that knows the numeric vocabulary of the level format; everything
     * downstream deals in Tile objects and their behaviour, not codes.
     */
    private Tile makeTile(String code, int x, int y, int z) {
        switch (code) {
            case "e":
                return EmptyTile.INSTANCE; // shared flyweight; its grid cell is unused
            case "f":
                return new EmptyTile("f1", tileSpritesheet, 8, 3, x, y, z);
            case "f2":
                return new EmptyTile("f2", tileSpritesheet, 9, 3, x, y, z);
            case "f3":
                return new EmptyTile("f3", tileSpritesheet, 10, 3, x, y, z);
            case "g":
                return makeTile(pickGrassCode(), x, y, z);
            case "g1":
                return new ImmovableTile("grass", tileSpritesheet, 2, 2, x, y, z, true);
            case "dg":
                return new ImmovableTile("dark grass", tileSpritesheet, 7, 3, x, y, z, true);
            case "dg2":
                return new ImmovableTile("dark grass2", tileSpritesheet, 0, 3, x, y, z, true);
            case "dg3":
                return new ImmovableTile("dark grass3", tileSpritesheet, 1, 3, x, y, z, true);
            case "dg4":
                return new ImmovableTile("dark grass4", tileSpritesheet, 2, 3, x, y, z, true);
            case "dg5":
                return new ImmovableTile("dark grass5", tileSpritesheet, 3, 3, x, y, z, true);
            case "g2":
                return new ImmovableTile("grass2", tileSpritesheet, 0, 2, x, y, z, true);
            case "g3":
                return new ImmovableTile("grass3", tileSpritesheet, 1, 2, x, y, z, true);
            case "b":
                return new ImmovableTile("bush", tileSpritesheet, 4, 3, x, y, z, true);
            case "b2":
                return new ImmovableTile("bush2", tileSpritesheet, 5, 3, x, y, z, true);
            case "b3":
                return new ImmovableTile("bush3", tileSpritesheet, 6, 3, x, y, z, true);
            case "l":
                return new ImmovableTile("log", tileSpritesheet, 4, 4, x, y, z, false);
            case "l2":
                return new ImmovableTile("log2", tileSpritesheet, 5, 4, x, y, z, false);
            case "l3":
                return new ImmovableTile("log3", tileSpritesheet, 6, 4, x, y, z, false);
            case "l4":
                return new ImmovableTile("log4", tileSpritesheet, 7, 4, x, y, z, false);
            case "l5":
                return new ImmovableTile("log5", tileSpritesheet, 8, 4, x, y, z, false);
            case "d":
                return new ImmovableTile("dirt", tileSpritesheet, 9, 0, x, y, z, true);
            case "d2":
                return new ImmovableTile("dirt2", tileSpritesheet, 3, 0, x, y, z, true);
            case "dl":
                return new ImmovableTile("dirtL", tileSpritesheet, 0, 0, x, y, z, true);
            case "du":
                return new ImmovableTile("dirtU", tileSpritesheet, 5, 0, x, y, z, true);
            case "dr":
                return new ImmovableTile("dirtR", tileSpritesheet, 1, 0, x, y, z, true);
            case "dd":
                return new ImmovableTile("dirtD", tileSpritesheet, 4, 0, x, y, z, true);
            case "s":
                return new ImmovableTile("stone", tileSpritesheet, 6, 5, x, y, z, true);
            case "s2":
                return new ImmovableTile("stone", tileSpritesheet, 7, 5, x, y, z, false);
            case "s3":
                return new ImmovableTile("stone2", tileSpritesheet, 8, 5, x, y, z, true);
            case "s4":
                return new ImmovableTile("stone", tileSpritesheet, 9, 5, x, y, z, false);
            case "s5":
                return new ImmovableTile("stone", tileSpritesheet, 10, 5, x, y, z, false);
            case "s6":
                return new ImmovableTile("stone", tileSpritesheet, 0, 6, x, y, z, false);
            case "s7":
                return new ImmovableTile("stone", tileSpritesheet, 1, 6, x, y, z, false);
            case "box":
                return new BoxTile("box", tileSpritesheet, 11, 3, x, y, z);
            case "er": {
                boolean[] sides = {false, false, true, false}; // {-x,-y,+x,+y}
                return new RampTile("eastRamp", tileSpritesheet, 12, 0, x, y, z,
                        sides, -1, 0, 1);
            }
            case "sr": {
                boolean[] sides = {false, false, false, true}; // {-x,-y,+x,+y}
                return new RampTile("southRamp", tileSpritesheet, 11, 0, x, y, z,
                        sides, 0, -1, 1);
            }
            case "wr": {
                boolean[] sides = {true, false, false, false}; // {-x,-y,+x,+y}
                return new RampTile("westRamp", tileSpritesheet, 11, 1, x, y, z,
                        sides, 1, 0, 1);
            }
            case "nr": {
                boolean[] sides = {false, true, false, false}; // {-x,-y,+x,+y}
                return new RampTile("northRamp", tileSpritesheet, 12, 1, x, y, z,
                        sides, 0, 1, 1);
            }
            case "c":
                return new CoinTile("coin", coinSpritesheet, coinShadowSpritesheet, 0, 0, 8, x, y, z);
            case "w":
                return new WaterTile(tileSpritesheet, x, y, z);
            case "goal":
                return new GoalTile("goal", tileSpritesheet, 0, 4, 0, x, y, z, sporeFrames);
            default:
                throw new IllegalStateException("No tile defined for code " + code
                        + " at (" + x + ", " + y + ", " + z + ")");
        }
    }

    // Picks which grass tile a `g` becomes: "g1" (plain grass), "g2" or "g3", weighted by
    // GRASS_WEIGHT, GRASS2_WEIGHT and GRASS3_WEIGHT.
    private String pickGrassCode() {
        double roll = grassRandom.nextDouble() * (GRASS_WEIGHT + GRASS2_WEIGHT + GRASS3_WEIGHT);
        if (roll < GRASS_WEIGHT) {
            return "g1";
        }
        if (roll < GRASS_WEIGHT + GRASS2_WEIGHT) {
            return "g2";
        }
        return "g3";
    }

    public void setPanel(GamePanel panel) {
        this.panel = panel;
    }
    public GamePanel getPanel() {
        return panel;
    }
    @Override
    public GamePanel panel() {
        return panel;
    }

    public Input getInput() {
        return input;
    }
    @Override
    public Input input() {
        return input;
    }

    @Override
    public boolean interactPressed() {
        return interactPressed;
    }

    public Player getPlayer() {
        return player;
    }
    @Override
    public Player player() {
        return player;
    }

    public Camera getCamera() {
        return camera;
    }
    @Override
    public Camera camera() {
        return camera;
    }

    public double getDt() {
        return dt;
    }
    @Override
    public double dt() {
        return dt;
    }
    // Apples collected so far in this attempt at the current level.
    public int getLevelCoins() {
        return levelCoins;
    }

    public boolean opaqueAt(int x, int y, int z) {
        Level l = level();
        if (x < 0 || x >= l.getXDim() || y < 0 || y >= l.getYDim() || z < 0 || z >= l.getZDim())
            return false;
        return l.tileAt(x, y, z).isOpaque();
    }

    // Advances the simulation by exactly one frame's worth of time. Pure step: it
    // integrates state for the supplied dt and does NOT own the clock, the target frame
    // rate, or repainting — the Supervisor paces the calls, measures dt, and triggers the
    // paint. (The self-running run() loop and nanoTime gating that used to live here have
    // moved into Supervisor.)
    public void update(double dt) {
        this.dt = dt;
        // Taken every frame, whatever the state, so a press is never held over.
        interactPressed = input.takeInteractPress() && state == State.PLAYING;

        // The game is a state machine; which branch runs depends on `state`. The Supervisor
        // only calls update() while its mode is PLAYING (i.e. not paused / on the title
        // screen), so the PLAYING branch here is the "unpaused simulation" path.
        switch(state) {
            // While a restart wipe is in progress the world is FROZEN: no tile/player
            // updates, no gravity, no input, and no arrival effect. We run only the wipe
            // timeline, swapping the player onto the new level's start the instant the
            // screen is fully black. When the timeline runs its course, return to PLAYING.
            case LEVEL_TRANSITION: {
                timeSinceRestart += dt;
                if (!restartPlayerReset && timeSinceRestart >= GamePanel.restartLerpTime) {
                    respawnAtLevelStart();
                    restartPlayerReset = true;
                }
                followPlayer();
                // wipe-in + hold + wipe-out. Once the timeline ends, pan to the goal if
                // this is the player's first look at the level and the goal is off screen,
                // else go straight back to PLAYING.
                if (timeSinceRestart >= GamePanel.restartLerpTime * 2 + GamePanel.restartWaitTime) {
                    state = panAfterTransition && startGoalPan()
                            ? State.CAMERA_PANNING : State.PLAYING;
                }
                break;
            }
            // Showing the player where the goal is (see startGoalPan). No input, turns or
            // gravity: only the camera moves, and the world keeps animating in place.
            case CAMERA_PANNING: {
                panT += dt;
                tickAnimationFrame();
                forEachTile(t -> {
                    t.update(this);
                });
                player.update();
                for (Wolf w : level().getWolves()) {
                    w.update();
                }
                for (Boar b : level().getBoars()) {
                    b.update();
                }
                if (panT >= 2 * PAN_TIME + PAN_HOLD_TIME) {
                    state = State.PLAYING;
                    followPlayer();
                    break;
                }
                // How far along from panFrom (0) to panTo (1): out, hold, back.
                double a;
                if (panT < PAN_TIME) {
                    a = panT / PAN_TIME;
                } else if (panT < PAN_TIME + PAN_HOLD_TIME) {
                    a = 1;
                } else {
                    a = 1 - (panT - PAN_TIME - PAN_HOLD_TIME) / PAN_TIME;
                }
                camera.setX(panFrom[0] + (panTo[0] - panFrom[0]) * a);
                camera.setY(panFrom[1] + (panTo[1] - panFrom[1]) * a);
                camera.setZ(panFrom[2] + (panTo[2] - panFrom[2]) * a);
                break;
            }
            // The player was just hit: play the downward parabolic death-fall in SCREEN
            // space. The world and camera stay FROZEN (no tile/player updates, no turns);
            // only the player's rendered Y is offset, so it visually drops out of the bottom.
            // Wolves alone keep animating (and finish any step in progress) so the bite
            // that killed the player plays out. When the player has cleared the panel, kick
            // off the restart wipe (reload the current level).
            case PLAYER_DYING: {
                for (Wolf w : level().getWolves()) {
                    w.update();
                }

                deathProgress += dt;
                player.setDeathLerpT(deathProgress);
                // Mirror Player.draw's -5 tweak to get the sprite's true screen-Y, then add the
                // fall offset; compare against the bottom-of-screen threshold (a full sprite
                // below the panel edge) to know when the player has fully fallen away.
                int[] screen = panel.spriteGridCoordsToPanelCoords(
                        camera, player.getX(), player.getY(), player.getZ());
                if (screen[1] + player.getDeathYOff() >= panel.getHeight() + 32.0 * GamePanel.drawScale) {
                    restart(false);
                }
                break;
            }
            // The normal, unpaused simulation step.
            case PLAYING:
            default: {
                tickAnimationFrame();
                forEachTile(t -> {
                    t.update(this);
                });
                updateDisplacedCoins();
                updateSinkingBoxes();

                for (Wolf w : level().getWolves()) {
                    w.update();
                    if (w.hitPlayer()) {
                        enterPlayerDeathState();
                        break;
                    }
                }
                for (Boar b : level().getBoars()) {
                    b.update();
                    // A boar running into a wolf kills it.
                    for (Wolf w : level().getWolves()) {
                        if (b.tramples(w)) {
                            w.trample();
                        }
                    }
                    if (b.hitPlayer()) {
                        enterPlayerDeathState();
                        break;
                    }
                }
                // A dead wolf or boar is removed once its death plays out (a crushed one's
                // fall leaves the screen; a trampled wolf's death animation ends).
                level().getWolves().removeIf(Wolf::deathFinished);
                level().getBoars().removeIf(Boar::deathFinished);
                // A death this frame flipped us to PLAYER_DYING; skip the rest of the live
                // simulation so the player only performs its fall arc (no move/gravity/input).
                if (state != State.PLAYING) {
                    break;
                }
                // Advance the player's in-progress hop (if any).
                player.update();
                // If a deferred (-x/-y) push was sliding the player here and it has now
                // landed, commit that whole block chain in one atomic step before reading
                // positions again.
                if (pendingDeferredChain != null && !player.isBusy()) {
                    commitDeferredChain();
                }
                // Turn-end collision: the player has landed, so a wolf or boar ending its turn on
                // the same cell catches it. This must run BEFORE tryStartHop: with a key
                // held the player re-hops (and the wolves take their next turn) this same
                // frame, so the wolf loop above, which needs both idle, would never see it.
                if (enemyCaughtPlayer()) {
                    enterPlayerDeathState();
                    break;
                }
                // Drop any box left without support (pushed off a ledge, or the box under
                // it slid away). Before the player's gravity, so a player standing on a box
                // that starts falling this frame falls with it.
                applyBoxGravity();
                // Fire the rest effect (coins, the goal) BEFORE starting the next hop: with
                // a direction key held the player re-hops the same frame it lands, so
                // running this after tryStartHop found the player busy and SKIPPED the tile
                // just entered (the "run past a coin, it never collects" bug).
                arrivalEffect();
                // If the player is now idle and nothing solid is beneath it, fall.
                // Gravity is checked BEFORE input so that a held key cannot override the
                // obligation to fall when stepping onto an unsupported tile.
                applyGravity();
                // Once this cell's effect has resolved, a held direction key may start the
                // next hop, gated by the destination tile's own canEnter/enter behaviour.
                // The input gets its per-frame update first (SimInput picks its move here).
                input.update(dt, player.isBusy());
                tryStartHop();

                followPlayer();
                break;
            }
        }
    }
    // Advances the global tile animation frame at 1/ANIMATION_DT fps.
    private void tickAnimationFrame() {
        timeSinceFrameUpdate += dt;
        if (timeSinceFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceFrameUpdate -= GamePanel.ANIMATION_DT;
            frame++;
        }
    }

    // Sets up CAMERA_PANNING if the current level's goal tile isn't fully inside the view
    // from the camera's current position (the player's start). Returns false, setting
    // nothing up, if there's no goal, it's already in view, or panning is turned off.
    private boolean startGoalPan() {
        if (!goalPanEnabled) {
            return false;
        }
        int[] goal = findGoal();
        if (goal == null || inView(goal[0], goal[1], goal[2])) {
            return false;
        }
        panFrom = new double[] {camera.getX(), camera.getY(), camera.getZ()};
        panTo = cameraPosFor(goal[0], goal[1], goal[2]);
        panT = 0;
        return true;
    }

    /** Turns the goal pan (CAMERA_PANNING) on or off; on by default. */
    public void setGoalPanEnabled(boolean enabled) {
        goalPanEnabled = enabled;
    }

    // The {x, y, z} of the current level's first goal tile, or null if it has none.
    private int[] findGoal() {
        Level level = getCurLevel();
        for (int z = 0; z < level.getZDim(); z++) {
            for (int y = 0; y < level.getYDim(); y++) {
                for (int x = 0; x < level.getXDim(); x++) {
                    if (level.tileAt(x, y, z) instanceof GoalTile) {
                        return new int[] {x, y, z};
                    }
                }
            }
        }
        return null;
    }

    // True if cell (x, y, z) is drawn entirely inside the camera's viewport: its top
    // face's diamond (32 px wide, 16 tall) plus the 9 px side face below it. In unscaled
    // screen px, under the same projection as followPlayer.
    private boolean inView(int x, int y, int z) {
        double halfW = camera.getWidth() / 2 * GamePanel.spriteTileSize;
        double halfH = camera.getHeight() / 2 * GamePanel.spriteTileSize;
        double camU = 16 * (camera.getX() - camera.getY());
        double camV = 8 * (camera.getX() + camera.getY()) - 9 * camera.getZ();
        double u = 16 * (x - y);
        double v = 8 * (x + y) - 9 * z;
        return u - 16 >= camU - halfW && u + 16 <= camU + halfW
                && v - 8 >= camV - halfH && v + 8 + 9 <= camV + halfH;
    }

    // True if the player is at rest and some wolf or boar stands, or is about to stand, in
    // its cell.
    private boolean enemyCaughtPlayer() {
        if (player.isBusy()) {
            return false;
        }
        int x = player.getGridX(), y = player.getGridY(), z = player.getGridZ();
        for (Wolf w : level().getWolves()) {
            if (w.endsTurnAt(x, y, z)) {
                return true;
            }
        }
        for (Boar b : level().getBoars()) {
            if (b.endsTurnAt(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private void enterPlayerDeathState() {
        state = State.PLAYER_DYING;
        deathProgress = 0;
    }
    public void forEachTile(TileOperation r) {
        Camera c = camera();

        int z_min = Math.max(0, (int)(c.getZ() - c.getHeight()*16/9.)-1);
        int z_max = Math.min(level().getZDim(), (int)(c.getZ() + c.getHeight()*16/9.)+1);
        for (int z = z_min; z < z_max; z++) {
            double[] topRight = panel.spritePanelCoordsToGridCoords(c, (int)(panel.getWidth()/2 + c.getWidth()/2 * 32 * GamePanel.drawScale), (int)(panel.getHeight()/2 - c.getHeight()/2 * 32 * GamePanel.drawScale), z);
            double[] bottomLeft = panel.spritePanelCoordsToGridCoords(c, (int)(panel.getWidth()/2 - c.getWidth()/2 * 32 * GamePanel.drawScale), (int)(panel.getHeight()/2 + c.getHeight()/2 * 32 * GamePanel.drawScale), z);
            double[] topLeft = panel.spritePanelCoordsToGridCoords(c, (int)(panel.getWidth()/2 - c.getWidth()/2 * 32 * GamePanel.drawScale), (int)(panel.getHeight()/2 - c.getHeight()/2 * 32 * GamePanel.drawScale), z);
            double[] bottomRight = panel.spritePanelCoordsToGridCoords(c, (int)(panel.getWidth()/2 + c.getWidth()/2 * 32 * GamePanel.drawScale), (int)(panel.getHeight()/2 + c.getHeight()/2 * 32 * GamePanel.drawScale), z);

            int y_min = Math.max(0, (int)topRight[1]-1);
            int y_max = Math.min(level().getYDim(), (int)(bottomLeft[1])+1);
            double leftEdge  = Math.min(topLeft[0] - topLeft[1], bottomLeft[0] - bottomLeft[1]);
            double rightEdge = Math.max(topRight[0] - topRight[1], bottomRight[0] - bottomRight[1]);
            double topEdge    = Math.min(topLeft[0] + topLeft[1], topRight[0] + topRight[1]);
            double bottomEdge = Math.max(bottomLeft[0] + bottomLeft[1], bottomRight[0] + bottomRight[1]);
            for (int y = y_min; y < y_max; y++) {
                int x_min = Math.max(0, (int)Math.floor(Math.max(leftEdge + y, topEdge - y)) - 3);
                int x_max = Math.min(level().getXDim(), (int)Math.ceil(Math.min(rightEdge + y, bottomEdge - y)) + 1);
                for (int x = x_min; x < x_max; x++) {
                    r.run(level().tileAt(x, y, z));
                }
            }
        }
    }

    public double getTimeSinceFrameUpdate() {
        return timeSinceFrameUpdate;
    }

    @Override
    public int frame() {
        return frame;
    }

    @Override
    public double playerSpeed() {
        return player.speed;
    }
    @Override
    public void restart(boolean success) {
        // Reaching the goal finishes the level: record this attempt's apples if it's the
        // best so far. Guarded so a repeat call during the wipe can't record twice.
        if (success && state != State.LEVEL_TRANSITION) {
            bestCoins[curLevelI] = Math.max(bestCoins[curLevelI],
                    Math.min(levelCoins, APPLES_PER_LEVEL));
        }
        // Don't change curLevelI here: doing so would make getCurLevel() return the NEXT
        // level while paintComponent is still drawing the wipe-in, so the current level's
        // tiles would disappear before the black rectangle covers them. Just record the
        // intent; respawnAtLevelStart performs the advance once the screen is fully black.
        pendingAdvanceLevel = success;
        state = State.LEVEL_TRANSITION;
        timeSinceRestart = 0;
        restartPlayerReset = false;
    }

    // Snap the player onto the current level's start cell and refresh the live tile
    // lists so they reference the (possibly new) level. The level's board is RE-READ from
    // its source file here, so a (re)start always begins from the level's pristine state.
    // Called from update() the instant the restart wipe fully covers the screen, so the
    // swap is invisible. Advancing the level index happens here too, keeping the tile
    // swap and the player reset atomic — both occur under the black cover, not the wipe-in.
    private void respawnAtLevelStart() {
        if (pendingAdvanceLevel) {
            int next = curLevelI + 1;
            if (next >= levels.size()) {
                // The player beat the FINAL level: return to the home screen instead of
                // wrapping around to level 1.
                finishGameAndReturnToTitle();
                return;
            }
            curLevelI = next;
        }
        // Re-read the level file so the board is FRESH: replaying the current level
        // restores its collected coins and un-pushes its blocks (the in-memory Level
        // object is mutated during play), and looping back around to an earlier level
        // likewise starts clean.
        levels.set(curLevelI, parseLevel(levelPaths.get(curLevelI)));
        panAfterTransition = !levelSeen[curLevelI];
        levelSeen[curLevelI] = true;
        int[] start = getCurLevel().getStart();
        player.setGridPosition(start[0], start[1], start[2]);
        input.reset();
        restNotified = false;
        playerLocked = false;
        displacedCoins.clear();
        sinkingBoxes.clear();
        levelCoins = 0;
    }

    // Called the instant the screen is fully black after the player beats the last level.
    // Reset to a clean first level (so a later Play/level pick starts fresh rather than
    // resuming the finished run) and ask the Supervisor to show the title page.
    private void finishGameAndReturnToTitle() {
        startLevel(0, false);
        if (panel != null) {
            panel.returnToTitle();
        }
    }
    public boolean restarting() {
        return state == State.LEVEL_TRANSITION;
    }
    public State getState() {
        return state;
    }
    public double timeSinceRestart() {
        return timeSinceRestart;
    }
    @Override
    public int curLevel() {
        return curLevelI;
    }

    // How many levels were loaded from the levels/ directory; drives the title screen's
    // per-level selection buttons.
    // How much open water (in tiles) the camera may show past the map's projected edge
    // when following the player on a map too big for the screen. 1 tile = 32 px across,
    // 16 px down (one floor diamond), before draw scaling.
    private static final double CAMERA_EDGE_MARGIN_TILES = 1.0;

    // Positions the camera, deciding each SCREEN direction (horizontal, vertical) on its own:
    //  - if the map's projected footprint fits in the viewport along that direction, the map
    //    is centered there and the camera never moves along it;
    //  - otherwise the camera follows the player along it, clamped so at most
    //    CAMERA_EDGE_MARGIN_TILES of water shows past the map's edge.
    // Works in unscaled screen px relative to grid origin, under the projection
    // screenX = 16(x - y), screenY = 8(x + y) - 9z (a sprite is centered on its grid cell).
    private void followPlayer() {
        double[] pos = cameraPosFor(player.getX(), player.getY(), player.getZ());
        camera.setX(pos[0]);
        camera.setY(pos[1]);
        camera.setZ(pos[2]);
    }

    // The camera {x, y, z} followPlayer would pick with the player at (x, y, z).
    private double[] cameraPosFor(double x, double y, double z) {
        Level level = getCurLevel();
        int xDim = level.getXDim();
        int yDim = level.getYDim();

        // Map footprint. Horizontally the floor diamond spans from cell (0, yDim-1)'s left
        // corner to cell (xDim-1, 0)'s right corner. Vertically from the top corner of the
        // highest occupied layer at cell (0,0) to the bottom of the floor's front side face
        // (8 px to the diamond's bottom corner + 9 px of side face).
        double mapLeft = -16.0 * yDim;
        double mapRight = 16.0 * xDim;
        double mapTop = -8 - 9.0 * highestOccupiedZ(level);
        double mapBottom = 8.0 * (xDim + yDim - 2) + 8 + 9;

        double halfW = camera.getWidth() / 2 * GamePanel.spriteTileSize;
        double halfH = camera.getHeight() / 2 * GamePanel.spriteTileSize;

        double playerU = 16 * (x - y);
        double playerV = 8 * (x + y) - 9 * z;

        double u = cameraAxis(playerU, mapLeft, mapRight, halfW, 32 * CAMERA_EDGE_MARGIN_TILES);
        double v = cameraAxis(playerV, mapTop, mapBottom, halfH, 16 * CAMERA_EDGE_MARGIN_TILES);

        // Back to grid coords: u = 16(cx - cy), v = 8(cx + cy) - 9cz. cz only shifts the
        // view vertically, which v already accounts for, so keep it at the player's level
        // (forEachTile culls layers around it) and solve for cx, cy.
        double cz = Math.max(0, z);
        double diff = u / 16;               // cx - cy
        double sum = (v + 9 * cz) / 8;      // cx + cy
        return new double[] {(sum + diff) / 2, (sum - diff) / 2, cz};
    }

    // One screen direction of followPlayer: center if [lo, hi] fits within the viewport's
    // 2*half, else follow target clamped so the viewport stays within [lo - margin, hi + margin].
    private static double cameraAxis(double target, double lo, double hi, double half, double margin) {
        if (hi - lo <= 2 * half) {
            return (lo + hi) / 2;
        }
        double min = lo - margin + half;
        double max = hi + margin - half;
        return Math.max(min, Math.min(target, max));
    }

    // The highest z layer holding any non-empty tile (0 for an empty level).
    private static int highestOccupiedZ(Level level) {
        for (int z = level.getZDim() - 1; z > 0; z--) {
            for (int x = 0; x < level.getXDim(); x++) {
                for (int y = 0; y < level.getYDim(); y++) {
                    if (!(level.tileAt(x, y, z) instanceof EmptyTile)) {
                        return z;
                    }
                }
            }
        }
        return 0;
    }

    public int numLevels() {
        return levels.size();
    }

    // The most apples (0..APPLES_PER_LEVEL) collected in a completed run of level `index`.
    public int bestCoins(int index) {
        return bestCoins[index];
    }

    /**
     * Begins a fresh run of a specific level (0-indexed), used by the title screen's level
     * buttons. Selects the level, re-reads it pristine from disk, and resets the player,
     * camera, score, and live tile lists, plus clears any in-flight restart/deferred push.
     * No wipe is triggered: the caller (Supervisor) flips to PLAYING immediately. An
     * out-of-range index is clamped to a valid level.
     *
     * @param panToGoal true when the player is entering the level from the title screen:
     *                  the game then starts in CAMERA_PANNING if the goal is off screen
     */
    public void startLevel(int index, boolean panToGoal) {
        curLevelI = Math.max(0, Math.min(index, levels.size() - 1));
        levels.set(curLevelI, parseLevel(levelPaths.get(curLevelI)));
        int[] start = getCurLevel().getStart();
        player.setGridPosition(start[0], start[1], start[2]);
        input.reset();
        followPlayer();
        levelCoins = 0;
        restNotified = false;
        playerLocked = false;
        pendingDeferredChain = null;
        displacedCoins.clear();
        sinkingBoxes.clear();
        levelSeen[curLevelI] = true;
        state = panToGoal && startGoalPan() ? State.CAMERA_PANNING : State.PLAYING;
    }

    // When the player is idle (snapped to a tile center), consult this frame's input
    // and, if the destination tile allows it, begin a single-tile hop along exactly one
    // axis. Priority is horizontal (x, then y) then vertical. The DESCENT rule (stepping
    // back down a ramp whose top the player is standing on) spans two cells, so it lives
    // here; everything else about entering a cell is that tile's own canEnter/enter.
    private void tryStartHop() {
        if (player.isBusy() || playerLocked) {
            return;
        }
        int[] from = {player.getGridX(), player.getGridY(), player.getGridZ()};
        startPlayerMoveFromInput();
        if (player.isBusy()) {
            input.clearPress(); // the buffered press (if any) has been used up
        }
        // Turn-based enemies: any move the player actually starts (hop, push, climb,
        // descent) gives every wolf and boar one turn, animated alongside the player's move.
        // Gravity falls are not turns: applyGravity starts those, not this.
        if (player.isBusy()) {
            // The player is leaving its cell: let that tile react (e.g. a message hides),
            // and re-arm the arrival hook for wherever this move ends.
            tileAt(from[0], from[1], from[2]).onExit(this);
            restNotified = false;
            int[] to = player.getDestination();
            // A wolf dodging a box pushed onto its cell moves first, so no other wolf
            // takes the cell it was going to escape into.
            ArrayList<Wolf> wolves = new ArrayList<>(level().getWolves());
            wolves.sort(Comparator.comparing(w -> !w.boxIncoming()));
            for (Wolf w : wolves) {
                w.takeTurn(from, to);
            }
            for (Boar b : level().getBoars()) {
                b.takeTurn(from, to);
            }
        }
    }

    // Reads this frame's input and starts the player's move if the destination allows it.
    // A held direction key wins; with none held, a direction tapped within the last
    // MOVE_BUFFER_TIME seconds (and not yet used) is taken instead.
    private void startPlayerMoveFromInput() {
        int gx = 0, gy = 0, gz = 0;
        int[] buffered = input.bufferedPress(MOVE_BUFFER_TIME);
        if (input.dx != 0)
            gx = Integer.signum(input.dx);
        else if (input.dy != 0)
            gy = Integer.signum(input.dy);
        else if (buffered != null) {
            gx = buffered[0];
            gy = buffered[1];
        }
        else if (input.dz != 0)
            gz = Integer.signum(input.dz);
        else
            return;

        if (gz != 0) {
            player.startHop(0, 0, gz);
            return;
        }
        int tx = player.getGridX() + gx;
        int ty = player.getGridY() + gy;
        int tz = player.getGridZ();
        if (!inBounds(tx, ty, tz)) {
            return;
        }
        // DESCEND first: the player stands on a ramp's top and is stepping back toward
        // its column. That ramp is NOT the tile at (tx,ty,tz) (which is the open cell
        // above the ramp), so it cannot decide this move itself.
        if (tryStartDescent(tx, ty, gx, gy)) {
            return;
        }
        // The cell directly above a ramp may only be entered from the ramp's top side,
        // i.e. moving opposite the ramp's teleport offset (the way a descent walks back
        // down it). From any other side the move is refused. Ramps aren't solid, so
        // otherwise the player would hop over the ramp and drop into it.
        if (tz > 0 && tileAt(tx, ty, tz - 1) instanceof RampTile ramp
                && (gx != -ramp.getTeleportXOff() || gy != -ramp.getTeleportYOff())) {
            return;
        }
        Tile target = tileAt(tx, ty, tz);
        // A passable cell over water can't be walked into (a box can still be pushed
        // there: it is solid, so it skips this check, and it falls in).
        if (!target.isSolid() && !target.isWall() && isOverWater(tx, ty, tz)) {
            return;
        }
        // Nor can it step under a falling box, which would otherwise stop in mid-air on top.
        if (boxFallingOnto(tx, ty, tz)) {
            return;
        }
        if (target.canEnter(this, gx, gy)) {
            target.enter(this, gx, gy);
        }
    }

    // Handles a move from the player's current cell back down the ramp in column (tx,ty).
    // Returns false if this isn't such a move (no ramp there was climbed to reach the
    // player's cell), and true if it is, whether or not the descent (rendered as walking
    // back down the ramp) started. The ramp whose ascent would land exactly where the
    // player now stands is the one being descended; it must be enterable from the same
    // side the ascent used (mirrored), and the base cell it returns to must be open, or
    // hold a box that can be pushed on in the direction of travel. A box there is pushed
    // the same way, timed so it starts moving as the player reaches it. If the descent
    // can't be made the player doesn't move: a plain step into the cell above the ramp
    // would drop them onto the ramp itself.
    private boolean tryStartDescent(int tx, int ty, int gx, int gy) {
        RampTile down = climbableAscendedFrom(tx, ty);
        if (down == null
                || !down.enterableFrom(-down.getTeleportXOff(), -down.getTeleportYOff())) {
            return false;
        }
        int ox = -down.getTeleportXOff();
        int oy = -down.getTeleportYOff();
        int oz = -down.getTeleportZOff();
        // Landing cell is player.cell + (gx+ox, gy+oy, oz), the same endpoint formula
        // Player.startClimb walks. Must be in bounds and free of any solid tile/block.
        int dx = player.getGridX() + gx + ox;
        int dy = player.getGridY() + gy + oy;
        int dz = player.getGridZ() + oz;
        if (!inBounds(dx, dy, dz) || isOverWater(dx, dy, dz)) {
            return true;
        }
        Tile landing = tileAt(dx, dy, dz);
        if (landing.isPushable()) {
            // The player arrives travelling (gx,gy), so the box goes that way.
            if (!landing.canEnter(this, gx, gy)) {
                return true;
            }
            // The descent walks 1 + |ox|+|oy|+|oz| cells of path; the box moves over the
            // last one, like an ordinary push, so both finish together.
            double delay = (Math.abs(ox) + Math.abs(oy) + Math.abs(oz)) / player.speed;
            pushChainNow((BoxTile) landing, gx, gy, delay);
        } else if (isSolidAt(dx, dy, dz)) {
            return true;
        }
        player.startClimb(gx, gy, ox, oy, oz);
        return true;
    }

    // Pushes the line of blocks starting at origin one cell along (dirX,dirY), committing
    // it to the grid at once whichever way it goes, with each block's slide held still
    // for delay seconds first. Unlike beginPushChain there's no -x/-y deferral: that
    // exists so a block can slide into the cell the player is leaving, which a ramp
    // climb or descent never does.
    @Override
    public void pushChainNow(BoxTile origin, int dirX, int dirY, double delay) {
        ArrayList<BoxTile> chain = pushChain(origin, dirX, dirY);
        shiftChainNow(chain, dirX, dirY, origin.getGridZ());
        for (BoxTile b : chain) {
            b.delaySlide(delay);
        }
    }

    // The ramp whose ASCENT would place the player at the player's CURRENT cell, given
    // it occupies column (tx,ty) and the player is resting on its top. Returns null if
    // none (so the player is not standing atop a ramp in that column).
    private RampTile climbableAscendedFrom(int tx, int ty) {
        int px = player.getGridX();
        int py = player.getGridY();
        int pz = player.getGridZ();
        RampTile[] r = {null};
        forEachTile(t -> {
            if (t instanceof RampTile c
                && c.getGridX() == tx && c.getGridY() == ty
                && c.getGridX() + c.getTeleportXOff() == px
                && c.getGridY() + c.getTeleportYOff() == py
                && c.getGridZ() + c.getTeleportZOff() == pz
            ) 
                r[0] = c;
        });
        return r[0];
    }

    // Resolves a push the destination tile has already validated as legal (via
    // PushableTile.canEnter). Gathers the full chain of blocks in front of the origin,
    // then either commits it now (+x/+y, block slides away) or registers a DEFERRED
    // slide (-x/-y, block slides into the cell the player is leaving) so player and
    // block never share a cell mid-move; commitDeferredChain finishes the deferred one
    // the frame the player lands.
    @Override
    public void beginPushChain(BoxTile origin, int dirX, int dirY) {
        int tz = origin.getGridZ();
        ArrayList<BoxTile> chain = pushChain(origin, dirX, dirY);
        if (dirX < 0 || dirY < 0) {
            for (BoxTile p : chain) {
                p.slideTo(p.getGridX() + dirX, p.getGridY() + dirY, tz);
            }
            pendingDeferredChain = chain;
        } else {
            shiftChainNow(chain, dirX, dirY, tz);
        }
    }

    // The line of blocks a push along (dirX,dirY) moves: origin and every pushable block
    // directly behind it, nearest first.
    private ArrayList<BoxTile> pushChain(BoxTile origin, int dirX, int dirY) {
        int tz = origin.getGridZ();
        ArrayList<BoxTile> chain = new ArrayList<>();
        chain.add(origin);
        int fx = origin.getGridX() + dirX;
        int fy = origin.getGridY() + dirY;
        while (isPushableAt(fx, fy, tz)) {
            chain.add((BoxTile) tileAt(fx, fy, tz));
            fx += dirX;
            fy += dirY;
        }
        return chain;
    }

    // Completes a deferred push: advances every block in the chain to its target cell and
    // rewrites the grid. Called the frame the pushing player lands.
    private void commitDeferredChain() {
        ArrayList<BoxTile> chain = pendingDeferredChain;
        pendingDeferredChain = null;
        shiftChainNow(chain, 0, 0, 0);
    }

    // Shared grid rewrite for an accepted push chain. For the immediate path (dir nonzero)
    // each block snaps forward via pushTo; for the deferred commit (dir 0) each block's
    // slide target is already set, so we commit it. Either way the grid is rewritten
    // near-to-far: clear every source cell first, then place each (moved) block at its
    // NEW cell. Because the object itself is the cell, relocating the reference keeps the
    // climbable identity of a moved ramp perfectly in sync — no twin bookkeeping.
    private void shiftChainNow(ArrayList<BoxTile> chain, int dirX, int dirY, int tz) {
        for (BoxTile p : chain) {
            setCell(p.getGridX(), p.getGridY(), p.getGridZ(), EmptyTile.INSTANCE);
        }
        for (BoxTile p : chain) {
            if (dirX != 0 || dirY != 0) {
                p.pushTo(p.getGridX() + dirX, p.getGridY() + dirY, tz);
            } else {
                p.commit();
            }
            // The front block may slide onto a coin: keep the coin so it can still be
            // collected, since the block is about to overwrite its cell.
            if (tileAt(p.getGridX(), p.getGridY(), p.getGridZ()) instanceof CoinTile coin) {
                displacedCoins.add(new DisplacedCoin(coin, p));
            }
            setCell(p.getGridX(), p.getGridY(), p.getGridZ(), p);
        }
    }

    // Collects each coin a box has landed on once the box's slide or fall has finished,
    // then advances its collect animation (the grid no longer holds the coin, so the
    // per-tile update pass never reaches it) and drops it when the animation ends.
    private void updateDisplacedCoins() {
        for (DisplacedCoin d : displacedCoins) {
            if (d.coin().isCollecting()) {
                d.coin().update(this);
            } else if (!d.box().isLerping()) {
                d.coin().onArrive(this);
            }
        }
        displacedCoins.removeIf(d -> d.coin().isFinished());
    }

    /** Coins boxes have landed on that are currently playing their collect animation. */
    public List<CoinTile> collectingDisplacedCoins() {
        List<CoinTile> coins = new ArrayList<>();
        for (DisplacedCoin d : displacedCoins) {
            if (d.coin().isCollecting()) {
                coins.add(d.coin());
            }
        }
        return coins;
    }

    // Box gravity. Scans the whole board bottom-up and drops every resting box with nothing
    // under it ONE cell at a time: each step moves its grid cell down a layer, and the next
    // step starts the frame the previous one's lerp ends, so the box's grid z passes through
    // every layer of the fall (collecting any coin on the way). It stops once the cell below
    // is occupied (any tile, the player, or a box mid-slide) or it reaches the bottom layer;
    // if the cell below is water it leaves the board and sinks (see sinkingBoxes). Bottom-up
    // order lets a stack fall together: the lower box moves first, so the one above sees it
    // gone in the same pass and follows at the same speed.
    private void applyBoxGravity() {
        Level level = getCurLevel();
        ArrayList<BoxTile> boxes = new ArrayList<>();
        for (int z = 0; z < level.getZDim(); z++) {
            for (int x = 0; x < level.getXDim(); x++) {
                for (int y = 0; y < level.getYDim(); y++) {
                    if (level.tileAt(x, y, z) instanceof BoxTile b) {
                        boxes.add(b);
                    }
                }
            }
        }
        // `boxes` is in ascending z, so lower boxes are handled first.
        for (BoxTile b : boxes) {
            // How far the step that just finished overshot, or -1 if the box wasn't falling.
            double carry = b.takeFallStepEnd();
            if (b.isLerping()) {
                continue;
            }
            int x = b.getGridX(), y = b.getGridY(), z = b.getGridZ();
            if (z > 0 && !blocksBoxFall(x, y, z - 1, boxes)) {
                setCell(x, y, z, EmptyTile.INSTANCE);
                if (tileAt(x, y, z - 1) instanceof WaterTile) {
                    // Into the water: off the board for good. The water cell stays put.
                    b.sink(Math.max(0, carry));
                    sinkingBoxes.add(b);
                    continue;
                }
                b.fallOneCell(Math.max(0, carry));
                // A box falling onto a coin collects it, like a pushed box sliding onto one.
                if (tileAt(x, y, z - 1) instanceof CoinTile coin) {
                    displacedCoins.add(new DisplacedCoin(coin, b));
                }
                setCell(x, y, z - 1, b);
                continue;
            }
            // A box that just came to rest after a fall crushes any wolf or boar standing
            // in, or stepping into, its landing cell. Cells it only passed through don't.
            if (carry >= 0) {
                for (Wolf wolf : level.getWolves()) {
                    if (wolf.endsTurnAt(x, y, z)) {
                        wolf.crush();
                    }
                }
                for (Boar boar : level.getBoars()) {
                    if (boar.endsTurnAt(x, y, z)) {
                        boar.crush();
                    }
                }
            }
        }
    }

    // Advances each box sinking through water and drops it once it is drawn entirely below
    // the bottom of the panel.
    private void updateSinkingBoxes() {
        for (BoxTile b : sinkingBoxes) {
            b.update(this);
        }
        sinkingBoxes.removeIf(b -> {
            if (b.getGridZ() - b.renderZ() > MAX_SINK_DEPTH) {
                return true;
            }
            if (panel == null) {
                return false;
            }
            int[] screen = panel.spriteGridCoordsToPanelCoords(
                    camera, b.renderX(), b.renderY(), b.renderZ());
            return screen[1] >= panel.getHeight();
        });
    }

    /** Boxes that fell into water and are dropping off the board. */
    public List<BoxTile> sinkingBoxes() {
        return sinkingBoxes;
    }

    // True if a box is falling down column (x,y) toward (x,y,z) with nothing in between to
    // stop it. A box falls one cell at a time, so the cell it will land in isn't held for
    // it until it gets there.
    private boolean boxFallingOnto(int x, int y, int z) {
        for (int k = z + 1; k < level().getZDim(); k++) {
            Tile t = tileAt(x, y, k);
            if (t instanceof BoxTile b && b.isFalling()) {
                return true;
            }
            if (!(t instanceof EmptyTile || t instanceof CoinTile)) {
                return false;
            }
        }
        return false;
    }

    // True if the first non-empty tile below (x,y,z) is water: a passable cell there would
    // drop whatever stands in it into the water, so the player may not move in. Any solid
    // tile or wall in between (ground, a box, a ramp) holds it up instead, except a box
    // that is itself falling: it may be on its way into the same water.
    private boolean isOverWater(int x, int y, int z) {
        for (int k = z - 1; k >= 0; k--) {
            Tile t = tileAt(x, y, k);
            if (t instanceof WaterTile) {
                return true;
            }
            if (t instanceof BoxTile b && b.isFalling()) {
                continue;
            }
            if (t.isSolid() || t.isWall()) {
                return false;
            }
        }
        return false;
    }

    // True if a falling box must stop on top of (x,y,z). Wolves and boars don't stop it: a
    // box that lands on one crushes it (see applyBoxGravity). Coins don't either: a box
    // that lands on one collects it. Nor does water: a box falls into it and sinks.
    private boolean blocksBoxFall(int x, int y, int z, ArrayList<BoxTile> boxes) {
        Tile t = tileAt(x, y, z);
        if (!(t instanceof EmptyTile || t instanceof CoinTile || t instanceof WaterTile)) {
            return true;
        }
        for (BoxTile b : boxes) {
            if (b.slideCovers(x, y, z)) {
                return true;
            }
        }
        // The player: any cell its (continuous) body overlaps, plus where its current move
        // ends, so a box never drops onto it or into the cell it is stepping into.
        if (Math.abs(player.getX() - x) < 1 && Math.abs(player.getY() - y) < 1
                && Math.abs(player.getZ() - z) < 1) {
            return true;
        }
        int[] dest = player.getDestination();
        return dest[0] == x && dest[1] == y && dest[2] == z;
    }

    // Gravity. When the player is idle and nothing solid is directly beneath it, drop it
    // straight down the column to rest on top of the next solid block below. Throws if no
    // solid cell exists anywhere beneath (the level has no floor to catch it — yet).
    private void applyGravity() {
        if (player.isBusy()) {
            return;
        }
        int gx = player.getGridX();
        int gy = player.getGridY();
        for (int k = player.getGridZ() - 1; k >= 0; k--) {
            if (isSolidAt(gx, gy, k)) {
                int drop = player.getGridZ() - (k + 1);
                if (drop > 0) {
                    // Falling out of the cell counts as leaving it.
                    tileAt(gx, gy, player.getGridZ()).onExit(this);
                    restNotified = false;
                    player.startFall(drop);
                }
                return;
            }
        }
        throw new IllegalStateException(
                "Player at column (" + gx + ", " + gy + ") fell with no solid tile "
                        + "beneath it (gridZ=" + player.getGridZ() + ").");
    }

    // Fires the rest effect for the tile the player has just come to rest on. This is a
    // ONE-SHOT per arrival, not a per-frame poll: restNotified latches after the hook
    // runs and only re-arms once the player moves again (becomes busy). So hopping onto a
    // coin or the goal triggers it exactly once, and standing still on it does not re-fire
    // every frame (which would otherwise reset the goal's restart clock each tick).
    private void arrivalEffect() {
        if (player.isBusy()) {
            restNotified = false; // left the cell (mid-hop): re-arm for the next landing
            return;
        }
        if (restNotified) {
            return; // already fired for this arrival
        }
        restNotified = true;
        tileAt(player.getGridX(), player.getGridY(), player.getGridZ()).onArrive(this);
    }

    @Override
    public Level level() {
        return getCurLevel();
    }

    public Level getCurLevel() {
        return levels.get(curLevelI);
    }

    public BufferedImage coinSpritesheet() {
        return coinSpritesheet;
    }

    public BufferedImage tileSpritesheet() {
        return tileSpritesheet;
    }

    // --- GameContext world queries (bounds-safe) ---
    @Override
    public boolean inBounds(int x, int y, int z) {
        Level level = getCurLevel();
        return x >= 0 && x < level.getXDim()
                && y >= 0 && y < level.getYDim()
                && z >= 0 && z < level.getZDim();
    }

    @Override
    public Tile tileAt(int x, int y, int z) {
        return getCurLevel().tileAt(x, y, z);
    }

    @Override
    public boolean isSolidAt(int x, int y, int z) {
        return !inBounds(x, y, z) || tileAt(x, y, z).isSolid();
    }

    @Override
    public boolean isWallAt(int x, int y, int z) {
        return !inBounds(x, y, z) || tileAt(x, y, z).isWall();
    }

    @Override
    public boolean isPushableAt(int x, int y, int z) {
        return inBounds(x, y, z) && tileAt(x, y, z).isPushable();
    }

    @Override
    public Wolf wolfAt(int x, int y, int z) {
        for (Wolf w : level().getWolves()) {
            if (w.claims(x, y, z)) {
                return w;
            }
        }
        return null;
    }
    @Override
    public Boar boarAt(int x, int y, int z) {
        for (Boar b : level().getBoars()) 
            if (b.claims(x, y, z))
                return b;
        return null;
    }

    // True if a box in a deferred (-x/-y) push is sliding into (x,y,z). Its grid cell only
    // moves when the slide ends, so until then the landing cell still reads as open;
    // wolves and boars check this so they never step into a cell a box is about to occupy.
    public boolean isBoxHeadingTo(int x, int y, int z) {
        if (pendingDeferredChain == null) {
            return false;
        }
        for (BoxTile box : pendingDeferredChain) {
            if (box.getTargetX() == x && box.getTargetY() == y && box.getTargetZ() == z) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void setCell(int x, int y, int z, Tile tile) {
        getCurLevel().set(x, y, z, tile);
    }

    @Override
    public void startPlayerHop(int dirX, int dirY, int dirZ) {
        player.startHop(dirX, dirY, dirZ);
    }

    @Override
    public void startPlayerClimb(int entryX, int entryY, int offX, int offY, int offZ) {
        player.startClimb(entryX, entryY, offX, offY, offZ);
    }

    @Override
    public boolean messageSeen(int x, int y, int z) {
        return seenMessages.contains(messageKey(x, y, z));
    }
    @Override
    public void markMessageSeen(int x, int y, int z) {
        seenMessages.add(messageKey(x, y, z));
    }
    private String messageKey(int x, int y, int z) {
        return curLevelI + ":" + x + "," + y + "," + z;
    }

    @Override
    public void setPlayerLocked(boolean locked) {
        playerLocked = locked;
    }

    @Override
    public void incrementCoins() {
        levelCoins++;
    }

    // --- Level loading ---
    // A level file's name: "level" + its number + ".txt", e.g. level3.txt. Levels are
    // played in order of that number; any other file in levels/ is ignored. (At most 9
    // digits, so the number always fits in an int.)
    private static final Pattern LEVEL_FILE = Pattern.compile("level(\\d{1,9})\\.txt");

    // The level files in the levels/ directory, in play order.
    private static List<Path> findLevelFiles() {
        Path dir = Paths.get("levels");
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("levels directory does not exist: "
                    + dir.toAbsolutePath());
        }
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> levelFiles = files
                    .filter(Files::isRegularFile)
                    .filter(f -> levelNumber(f) >= 0)
                    .sorted(Comparator.comparingInt(Game::levelNumber))
                    .toList();
            for (int i = 0; i < levelFiles.size(); i++) {
                Path file = levelFiles.get(i);
                // Two names for one number (level3.txt and level03.txt) would leave
                // their order up to chance.
                if (i > 0 && levelNumber(file) == levelNumber(levelFiles.get(i - 1))) {
                    throw new IllegalStateException("Two level files have number "
                            + levelNumber(file) + ": " + levelFiles.get(i - 1).getFileName()
                            + " and " + file.getFileName());
                }
            }
            return levelFiles;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read levels directory: "
                    + dir.toAbsolutePath(), e);
        }
    }

    // The number in a level file's name (3 for level3.txt), or -1 if the name isn't
    // "level<n>.txt".
    private static int levelNumber(Path file) {
        Matcher m = LEVEL_FILE.matcher(file.getFileName().toString());
        return m.matches() ? Integer.parseInt(m.group(1)) : -1;
    }

    // Parses a single level file into a Level whose board is a grid of Tile objects.
    private Level parseLevel(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read level file: "
                    + file.toAbsolutePath(), e);
        }
        if (lines.size() < 2)
            throw new IllegalStateException("Level file " + file.toAbsolutePath() + " is missing metadata");
        if (lines.isEmpty() || lines.get(0).trim().isEmpty()) {
            throw new IllegalStateException("Level file " + file.toAbsolutePath()
                    + " is missing its dimension header.");
        }

        int[] dims = new int[3];
        int[] start = new int[3];
        String[] dimsStr = lines.get(0).trim().split("\\s+");
        String[] startStr = lines.get(1).trim().split("\\s+");
        if (dimsStr.length != 3 && startStr.length != 3)
            throw new IllegalStateException("Level file " + file.toAbsolutePath() + " has malformed metadata");
        for (int i = 0; i < 3; i++) {
            try {
                dims[i] = Integer.parseInt(dimsStr[i]);
                start[i] = Integer.parseInt(startStr[i]);
            } catch (NumberFormatException e) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath() + " has malformed metadata");
            }
        }

        Tile[][][] board = new Tile[dims[0]][dims[1]][dims[2]];
        grassRandom = new Random(file.getFileName().toString().hashCode());
        ArrayList<Wolf> wolves = new ArrayList<>();
        ArrayList<Boar> boars = new ArrayList<>();
        // `msg` lines are placed once the whole grid is read (see parseMessage).
        ArrayList<String> messageLines = new ArrayList<>();
        int currentZ = 0;
        int currentY = 0;
        // Layout: index 0 = dims, 1 = start, 2 = blank separator, 3 = first data row.
        // After the z-layers, each line `boar <z> x,y x,y ...` adds a patrolling boar, and
        // each line `msg x,y,z "text" "more text" ...` puts a message tile at (x,y,z).
        for (int i = 3; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.trim().isEmpty()) {
                currentY = 0;
                currentZ++;
                continue;
            }
            String first = line.trim().split("\\s+")[0];
            if (first.equals("boar")) {
                boars.add(parseBoar(file, line, dims));
                continue;
            }
            if (first.equals("msg")) {
                messageLines.add(line);
                continue;
            }
            if (currentZ >= dims[2]) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares z=" + dims[2] + " but contains more z-levels.");
            }
            if (currentY >= dims[1]) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares y=" + dims[1] + " but contains more rows in z-level "
                        + currentZ + ".");
            }
            String[] tokens = line.trim().split("\\s+");
            if (tokens.length < dims[0]) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares x=" + dims[0] + " but row has only " + tokens.length
                        + " value(s) in z-level " + currentZ + ", row " + currentY + ".");
            }
            for (int xx = 0; xx < dims[0]; xx++) {
                if (tokens[xx].equals("wolf")) {
                    wolves.add(new Wolf(this, xx, currentY, currentZ));
                    board[xx][currentY][currentZ] = EmptyTile.INSTANCE;
                }
                else
                    board[xx][currentY][currentZ] = makeTile(tokens[xx], xx, currentY, currentZ);
            }
            currentY++;
        }

        // Placed after the grid so a msg line's cell is already filled in, wherever in the
        // file the line appears.
        for (String line : messageLines) {
            parseMessage(file, line, dims, board);
        }

        autoTileWater(board, dims);

        return new Level(board, start, wolves, boars);
    }

    // Auto-tiles the level's water: once the whole grid is read, each water cell is
    // replaced by one whose sprite has a white shoreline edge on every side (north = -y,
    // south = +y, west = -x, east = +x) where the neighbouring cell on the same z level
    // holds a solid block. A "solid block" here is a wall that isn't water: an immovable
    // block or a ramp. Boxes don't count, since they can be pushed away and the shoreline
    // would be left behind. Cells off the edge of the map count as open water, matching
    // the decorative water drawn there.
    private void autoTileWater(Tile[][][] board, int[] dims) {
        for (int z = 0; z < dims[2]; z++) {
            for (int y = 0; y < dims[1]; y++) {
                for (int x = 0; x < dims[0]; x++) {
                    if (board[x][y][z] instanceof WaterTile) {
                        board[x][y][z] = new WaterTile(tileSpritesheet, x, y, z,
                                isShoreBlock(board, dims, x, y - 1, z),
                                isShoreBlock(board, dims, x + 1, y, z),
                                isShoreBlock(board, dims, x, y + 1, z),
                                isShoreBlock(board, dims, x - 1, y, z));
                    }
                }
            }
        }
    }

    // True if (x,y,z) is in bounds and holds a solid block that water should draw a
    // shoreline against (see autoTileWater).
    private static boolean isShoreBlock(Tile[][][] board, int[] dims, int x, int y, int z) {
        if (x < 0 || x >= dims[0] || y < 0 || y >= dims[1]) {
            return false;
        }
        Tile t = board[x][y][z];
        return t != null && t.isWall() && !(t instanceof WaterTile);
    }

    // Parses a level-file message line, `msg x,y,z "text" "more text" ...`, and puts a
    // MessageTile holding those strings (one entry per quoted string) at (x,y,z). Inside a
    // string, \n starts a new line, \" is a literal quote and \\ a literal backslash. The cell must be empty
    // (`e`) in the grid: anything else there is an error, so a message never silently
    // replaces a tile.
    private void parseMessage(Path file, String line, int[] dims, Tile[][][] board) {
        String where = "Level file " + file.toAbsolutePath() + " msg line \"" + line.trim() + "\"";
        String rest = line.trim().substring("msg".length()).trim();

        // The x,y,z cell: everything up to the first whitespace.
        int space = 0;
        while (space < rest.length() && !Character.isWhitespace(rest.charAt(space))) {
            space++;
        }
        String[] xyz = rest.substring(0, space).split(",");
        if (xyz.length != 3) {
            throw new IllegalStateException(where + ": expected `msg x,y,z \"text\" ...`");
        }
        int x, y, z;
        try {
            x = Integer.parseInt(xyz[0]);
            y = Integer.parseInt(xyz[1]);
            z = Integer.parseInt(xyz[2]);
        } catch (NumberFormatException e) {
            throw new IllegalStateException(where + ": coordinates must be integers");
        }
        if (x < 0 || x >= dims[0] || y < 0 || y >= dims[1] || z < 0 || z >= dims[2]) {
            throw new IllegalStateException(where + ": cell " + x + "," + y + "," + z
                    + " is outside the level");
        }

        // The quoted strings.
        ArrayList<String> text = new ArrayList<>();
        int i = space;
        while (true) {
            while (i < rest.length() && Character.isWhitespace(rest.charAt(i))) {
                i++;
            }
            if (i >= rest.length()) {
                break;
            }
            if (rest.charAt(i) != '"') {
                throw new IllegalStateException(where + ": text must be in double quotes");
            }
            StringBuilder sb = new StringBuilder();
            i++;
            boolean closed = false;
            while (i < rest.length()) {
                char c = rest.charAt(i++);
                if (c == '\\' && i < rest.length()) {
                    char escaped = rest.charAt(i++);
                    sb.append(escaped == 'n' ? '\n' : escaped);
                } else if (c == '"') {
                    closed = true;
                    break;
                } else {
                    sb.append(c);
                }
            }
            if (!closed) {
                throw new IllegalStateException(where + ": missing closing quote");
            }
            text.add(sb.toString());
        }
        if (text.isEmpty()) {
            throw new IllegalStateException(where + ": needs at least one quoted message");
        }

        // Safety interlock: only an empty cell may hold a message.
        Tile existing = board[x][y][z];
        if (!(existing instanceof EmptyTile)) {
            throw new IllegalStateException(where + ": cell " + x + "," + y + "," + z
                    + " already holds " + (existing == null ? "nothing (row missing)" : existing.name())
                    + "; a message needs an empty (e) cell");
        }
        board[x][y][z] = new MessageTile(messageSpritesheet, text, x, y, z);
    }

    // Parses a level-file boar line, `boar <z> x,y x,y ...`: the layer the boar walks on,
    // then its patrol route's corner points (it spawns on the first; see Boar).
    private Boar parseBoar(Path file, String line, int[] dims) {
        String[] tokens = line.trim().split("\\s+");
        String where = "Level file " + file.toAbsolutePath() + " boar line \"" + line.trim() + "\"";
        if (tokens.length < 3) {
            throw new IllegalStateException(where + ": expected `boar <z> x,y x,y ...`");
        }
        int z;
        ArrayList<int[]> path = new ArrayList<>();
        try {
            z = Integer.parseInt(tokens[1]);
            for (int t = 2; t < tokens.length; t++) {
                String[] xy = tokens[t].split(",");
                if (xy.length != 2) {
                    throw new IllegalStateException(where + ": point \"" + tokens[t]
                            + "\" is not x,y");
                }
                path.add(new int[] {Integer.parseInt(xy[0]), Integer.parseInt(xy[1])});
            }
        } catch (NumberFormatException e) {
            throw new IllegalStateException(where + ": coordinates must be integers");
        }
        if (z < 0 || z >= dims[2]) {
            throw new IllegalStateException(where + ": z=" + z + " is outside the level");
        }
        for (int[] p : path) {
            if (p[0] < 0 || p[0] >= dims[0] || p[1] < 0 || p[1] >= dims[1]) {
                throw new IllegalStateException(where + ": point " + p[0] + "," + p[1]
                        + " is outside the level");
            }
        }
        try {
            return new Boar(this, path, z);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(where + ": " + e.getMessage());
        }
    }
}
