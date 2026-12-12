import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


/**
 * Gameplay tests. Each test writes its own small level file(s) to a temporary folder, builds
 * a real Game on them, and plays it by setting the Input's direction for one frame and then
 * stepping the simulation forward, the same way the Supervisor's loop drives it.
 *
 * <p>Run from the project root: the game loads its sprites from assets/ by relative path.
 */
public class GameTest {
    // One simulation frame at 60 fps.
    private static final double DT = 1.0 / 60;
    // Frames to let one move fully play out: a hop takes 0.2 s, a coin's collect animation
    // 0.5 s, and a box falling one layer another 0.2 s.
    private static final int SETTLE_FRAMES = 60;

    @TempDir
    Path tempDir;

    private Game game;
    private Input input;

    // ---------------------------------------------------------------- block pushing

    /** Valid pushes move the box and the player; pushes into a wall or off the map do not. */
    @Test
    void pushValidAndInvalid() throws IOException {
        load(level("6 3 2", "2 1 1",
                floor(6, 3),
                """
                e  e   e  e   e  e
                d  box e  box e  e
                e  e   e  e   e  e
                """));

        // Invalid: the box at (1,1) has a wall at (0,1) behind it.
        move(-1, 0);
        assertPlayerAt(2, 1, 1);
        assertBox(1, 1, 1);

        // Valid +x pushes: the box slides ahead and the player takes its old cell.
        move(1, 0);
        assertPlayerAt(3, 1, 1);
        assertBox(4, 1, 1);
        assertNotBox(3, 1, 1);
        move(1, 0);
        assertPlayerAt(4, 1, 1);
        assertBox(5, 1, 1);

        // Invalid: the box is on the map's edge, so there is nowhere to push it.
        move(1, 0);
        assertPlayerAt(4, 1, 1);
        assertBox(5, 1, 1);

        // Valid -y push (the deferred direction): walk around below the box and push up.
        move(0, 1);
        move(1, 0);
        assertPlayerAt(5, 2, 1);
        move(0, -1);
        assertPlayerAt(5, 1, 1);
        assertBox(5, 0, 1);
        assertNotBox(5, 1, 1);
    }

    /** Pushing a line of boxes moves the whole line; if the far end is blocked, none move. */
    @Test
    void pushChainOfBoxes() throws IOException {
        load(level("6 3 2", "0 1 1",
                floor(6, 3),
                """
                e e   e   e e e
                e box box e d e
                e e   e   e e e
                """));

        move(1, 0);
        assertPlayerAt(1, 1, 1);
        assertBox(2, 1, 1);
        assertBox(3, 1, 1);
        assertNotBox(1, 1, 1);

        // The front box now sits against the wall at (4,1): the whole chain is stuck.
        move(1, 0);
        assertPlayerAt(1, 1, 1);
        assertBox(2, 1, 1);
        assertBox(3, 1, 1);
    }

    /** A box pushed onto an apple collects it, and the box takes the apple's cell. */
    @Test
    void pushBoxOntoApple() throws IOException {
        load(level("5 3 2", "1 1 1",
                floor(5, 3),
                """
                e e e   e e
                e e box c e
                e e e   e e
                """));
        assertEquals(0, game.getLevelCoins());

        move(1, 0);
        assertPlayerAt(2, 1, 1);
        assertBox(3, 1, 1);
        assertEquals(1, game.getLevelCoins());

        // Settling longer doesn't count the apple again.
        tickFor(1);
        assertEquals(1, game.getLevelCoins());
    }

    /** A box pushed off a ledge falls onto the wolf below and crushes it. */
    @Test
    void pushBoxOffLedgeSquishesWolf() throws IOException {
        // The wolf stands in a one-cell pit at (3,1,1), walled in so it can't step away.
        // The player and box start on the raised ground next to it, at z = 2.
        load(level("5 3 3", "1 1 2",
                floor(5, 3),
                """
                d d d d    d
                d d d wolf d
                d d d d    d
                """,
                """
                e e e   e e
                e e box e e
                e e e   e e
                """));
        Wolf wolf = game.getCurLevel().getWolves().get(0);
        assertFalse(wolf.isDying());

        move(1, 0);
        assertPlayerAt(2, 1, 2);
        assertBox(3, 1, 1);           // fell from z = 2 into the pit
        assertNotBox(3, 1, 2);
        assertTrue(wolf.isDying());
        assertEquals(Game.State.PLAYING, game.getState()); // only the wolf died

        // The crushed wolf is removed once its death fall has played out.
        tickFor(3);
        assertTrue(game.getCurLevel().getWolves().isEmpty());
    }

    // ---------------------------------------------------------------- world scrolling

    /**
     * On a level wider than the screen the camera follows the player, but stops at the map's
     * edges instead of showing more than a margin of empty water past them.
     */
    @Test
    void cameraScrollsWithPlayer() throws IOException {
        String row = "e ".repeat(20) + "\n";
        load(level("20 3 2", "1 1 1", floor(20, 3), row.repeat(3)));
        Camera camera = game.getCamera();

        // Near the left edge the camera is clamped, so it isn't centred on the player
        // (for the player at (1,1), x - y is 0).
        double startX = camera.getX();
        assertNotEquals(0, camera.getX() - camera.getY(), 1e-9);

        // In the middle of the map it is centred exactly on the player.
        for (int i = 0; i < 9; i++) {
            move(1, 0);
        }
        assertPlayerAt(10, 1, 1);
        assertTrue(camera.getX() > startX, "camera should have scrolled right");
        assertEquals(10, camera.getX(), 1e-9);
        assertEquals(1, camera.getY(), 1e-9);
        assertEquals(1, camera.getZ(), 1e-9);

        // At the right edge it is clamped again and stops short of the player.
        for (int i = 0; i < 9; i++) {
            move(1, 0);
        }
        assertPlayerAt(19, 1, 1);
        double cameraDiff = camera.getX() - camera.getY();
        assertTrue(cameraDiff < 19 - 1, "camera should stop before the right edge");
        // Taking one step back doesn't move the clamped camera.
        move(-1, 0);
        assertEquals(cameraDiff, camera.getX() - camera.getY(), 1e-9);
    }

    // ---------------------------------------------------------------- collision

    /** The player can't walk into immovable tiles, off the map, or onto a cell over water. */
    @Test
    void collisionWithWallsAndWater() throws IOException {
        load(level("5 3 2", "1 1 1",
                """
                d d d d d
                d d w d d
                d d d d d
                """,
                """
                e d e e e
                e e e e e
                e e e e e
                """));

        // Wall at (1,0,1).
        move(0, -1);
        assertPlayerAt(1, 1, 1);
        assertInstanceOf(ImmovableTile.class, game.getCurLevel().tileAt(1, 0, 1));

        // (2,1,1) is open, but only water is beneath it.
        move(1, 0);
        assertPlayerAt(1, 1, 1);

        // Open ground is still walkable...
        move(-1, 0);
        assertPlayerAt(0, 1, 1);
        // ...but not past the map's edge.
        move(-1, 0);
        assertPlayerAt(0, 1, 1);
    }

    // ---------------------------------------------------------------- ramps

    /**
     * An east ramp is climbed from its east side (moving -x) and walked back down from its
     * top. Entering it from any other side, going up or coming down, is refused.
     */
    @Test
    void climbableRamp() throws IOException {
        // East ramp at (2,1,1): enter from (3,1,1) moving -x, land on top at (1,1,2).
        load(level("5 3 3", "3 1 1",
                floor(5, 3),
                """
                d d d  d d
                d d er e e
                d d e  e e
                """,
                """
                e e e e e
                e e e e e
                e e e e e
                """));

        // Wrong-side ascent: walk to (2,2,1), just south of the ramp, and try to go up it.
        move(0, 1);
        move(-1, 0);
        assertPlayerAt(2, 2, 1);
        move(0, -1);
        assertPlayerAt(2, 2, 1);

        // Correct ascent: back to (3,1,1) and climb it moving -x.
        move(1, 0);
        move(0, -1);
        assertPlayerAt(3, 1, 1);
        move(-1, 0);
        assertPlayerAt(1, 1, 2);

        // Wrong-side descent: from (2,0,2), north of the ramp's top, step onto it.
        move(0, -1);
        move(1, 0);
        assertPlayerAt(2, 0, 2);
        move(0, 1);
        assertPlayerAt(2, 0, 2);

        // Correct descent: from the top (1,1,2) move +x back down the ramp.
        move(-1, 0);
        move(0, 1);
        assertPlayerAt(1, 1, 2);
        move(1, 0);
        assertPlayerAt(3, 1, 1);
    }

    // ---------------------------------------------------------------- apples

    /** Walking onto an apple collects it once; the apple then disappears from the board. */
    @Test
    void collectApples() throws IOException {
        load(level("5 3 2", "0 1 1",
                floor(5, 3),
                """
                e e e e e
                e c e c e
                e e e e e
                """));
        assertEquals(0, game.getLevelCoins());

        move(1, 0);
        assertEquals(1, game.getLevelCoins());
        assertInstanceOf(EmptyTile.class, game.getCurLevel().tileAt(1, 1, 1));

        // Stepping off and back on doesn't collect it again.
        move(1, 0);
        move(-1, 0);
        assertEquals(1, game.getLevelCoins());

        move(1, 0);
        move(1, 0);
        assertPlayerAt(3, 1, 1);
        assertEquals(2, game.getLevelCoins());
    }

    // ---------------------------------------------------------------- goal

    /** Stepping onto the goal plays the transition and starts the next level fresh. */
    @Test
    void goalAdvancesToNextLevel() throws IOException {
        Path first = writeLevel(0, level("4 3 2", "0 1 1",
                floor(4, 3),
                """
                e e e    e
                e c goal e
                e e e    e
                """));
        Path second = writeLevel(1, level("3 3 2", "2 0 1",
                floor(3, 3),
                """
                e e e
                e e e
                e e e
                """));
        load(List.of(first, second));

        move(1, 0);
        assertEquals(1, game.getLevelCoins());
        move(1, 0);

        // The wipe has started, but the level only changes once the screen is covered.
        assertEquals(Game.State.LEVEL_TRANSITION, game.getState());
        assertEquals(0, game.curLevel());

        tickFor(GamePanel.restartLerpTime * 2 + GamePanel.restartWaitTime + 0.5);
        assertEquals(Game.State.PLAYING, game.getState());
        assertEquals(1, game.curLevel());
        assertPlayerAt(2, 0, 1);
        assertEquals(0, game.getLevelCoins());
        assertEquals(1, game.bestCoins(0));
    }

    // ---------------------------------------------------------------- enemies

    /**
     * A boar walks its patrol route one step per player move, turns around at the ends, and
     * kills the player when they run into each other.
     */
    @Test
    void boarPatrolsAndKillsPlayer() throws IOException {
        load(level("8 3 2", "0 1 1",
                floor(8, 3),
                """
                d d d d d d d d
                e e e e e e e e
                d d d d d d d d
                """)
                + "boar 1 5,1 7,1\n");
        Boar boar = game.getCurLevel().getBoars().get(0);
        assertEquals(5, boar.getGridX());

        // It only moves when the player does.
        tickFor(1);
        assertEquals(5, boar.getGridX());

        // Out to the far end of its route (7), then back toward the start (5), then out again.
        int[] expected = {6, 7, 6, 5, 6, 7};
        for (int i = 0; i < expected.length; i++) {
            move(1, 0);
            assertPlayerAt(i + 1, 1, 1);
            assertEquals(expected[i], boar.getGridX(), "boar x after player move " + (i + 1));
            assertEquals(1, boar.getGridY());
            assertEquals(Game.State.PLAYING, game.getState());
        }

        // The player steps toward 7 just as the boar turns back toward 6: they collide.
        move(1, 0);
        assertEquals(Game.State.PLAYER_DYING, game.getState());
        assertLevelRestarts(0, 1, 1);
    }

    /** A wolf chases the player one step per player move and kills them when it catches them. */
    @Test
    void wolfChasesAndKillsPlayer() throws IOException {
        load(level("7 3 2", "0 1 1",
                floor(7, 3),
                """
                d d d d d d d
                e e e e e e wolf
                d d d d d d d
                """));
        Wolf wolf = game.getCurLevel().getWolves().get(0);
        assertEquals(6, wolf.getGridX());

        // It only moves when the player does.
        tickFor(1);
        assertEquals(6, wolf.getGridX());

        move(1, 0);
        assertEquals(5, wolf.getGridX());
        move(1, 0);
        assertEquals(4, wolf.getGridX());
        assertEquals(Game.State.PLAYING, game.getState());

        // Player steps to 3 and the wolf, at 4, lunges into the same cell.
        move(1, 0);
        assertEquals(Game.State.PLAYER_DYING, game.getState());
        assertLevelRestarts(0, 1, 1);
        assertEquals(6, game.getCurLevel().getWolves().get(0).getGridX());
    }

    // ---------------------------------------------------------------- helpers

    // A level file's text: dimensions "x y z", start "x y z", then each z layer (bottom
    // first) as rows of tile codes, layers separated by a blank line.
    private static String level(String dims, String start, String... layers) {
        StringBuilder sb = new StringBuilder();
        sb.append(dims).append('\n').append(start).append("\n\n");
        for (int i = 0; i < layers.length; i++) {
            sb.append(layers[i].strip()).append('\n');
            if (i < layers.length - 1) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    // A solid dirt layer xDim wide and yDim deep.
    private static String floor(int xDim, int yDim) {
        return ("d ".repeat(xDim) + "\n").repeat(yDim);
    }

    private Path writeLevel(int number, String text) throws IOException {
        Path file = tempDir.resolve("level" + number + ".txt");
        Files.writeString(file, text);
        return file;
    }

    private void load(String levelText) throws IOException {
        load(List.of(writeLevel(0, levelText)));
    }

    // Builds a game on the given level files with a real (unshown) panel, which the game
    // uses to work out which tiles are on screen, and starts the first level.
    private void load(List<Path> files) {
        input = new Input();
        game = new Game(input, new ArrayList<>(files));
        GamePanel panel = new GamePanel(null, game, false);
        panel.setSize(1800, 1000);
        game.setPanel(panel);
        game.startLevel(0, false);
        tickFor(0.1);
    }

    // Holds a direction for one frame (enough to start the move), releases it, then lets the
    // move play out. Stops early if the game leaves normal play (the player died or won).
    private void move(int dx, int dy) {
        input.dx = dx;
        input.dy = dy;
        game.update(DT);
        input.dx = 0;
        input.dy = 0;
        for (int i = 0; i < SETTLE_FRAMES && game.getState() == Game.State.PLAYING; i++) {
            game.update(DT);
        }
    }

    private void tickFor(double seconds) {
        for (int i = 0; i < Math.round(seconds / DT); i++) {
            game.update(DT);
        }
    }

    // After a death: the player's fall plays out, the wipe runs, and the same level starts
    // over with the player back on its start cell.
    private void assertLevelRestarts(int x, int y, int z) {
        tickFor(5);
        assertEquals(Game.State.PLAYING, game.getState());
        assertEquals(0, game.curLevel());
        assertPlayerAt(x, y, z);
    }

    private void assertPlayerAt(int x, int y, int z) {
        Player p = game.getPlayer();
        assertFalse(p.isBusy(), "player should be at rest");
        assertArrayEquals(new int[] {x, y, z},
                new int[] {p.getGridX(), p.getGridY(), p.getGridZ()}, "player cell");
    }

    private void assertBox(int x, int y, int z) {
        Tile t = game.getCurLevel().tileAt(x, y, z);
        assertInstanceOf(BoxTile.class, t, "expected a box at " + x + "," + y + "," + z);
        assertFalse(((BoxTile) t).isLerping(), "box should have stopped moving");
    }

    private void assertNotBox(int x, int y, int z) {
        Tile t = game.getCurLevel().tileAt(x, y, z);
        assertFalse(t instanceof BoxTile, "expected no box at " + x + "," + y + "," + z);
        assertFalse(t instanceof CoinTile, "expected no coin left at " + x + "," + y + "," + z);
    }
}
