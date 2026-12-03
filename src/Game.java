package src;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Stream;
import java.util.Arrays;
import java.util.HashMap;

public class Game {
    private ArrayList<Level> levels;
    private int curlevelI;
    private HashMap<Integer, Tile> tileMap;

    private GamePanel panel;
    private Input input;
    private Camera camera;
    private Player player;

    private long prevNanos;
    private double dt;
    private long desiredDtNanos;

    public Game(int FPS) {
        this.desiredDtNanos = (long)(1e9/FPS);
        this.prevNanos = System.nanoTime();

        levels = new ArrayList<>();
        readLevels();
        input = new Input();
        int[] start = getCurLevel().getStart();
        player = new Player(this, start[0] + .5, start[1] + .5, start[2]);
        camera = new Camera(player.getX(), player.getY(), player.getZ(), 10, 5);
        
        tileMap = new HashMap<>();
        tileMap.put(0, null);
        tileMap.put(1, new Tile("grass", 2, 2));
        tileMap.put(2, new Tile("dirt", 0, 0));
        tileMap.put(3, new Tile("stone", 6, 5));
    }
    public HashMap<Integer, Tile> getTileMap() {
        return tileMap;
    }
    public void setPanel(GamePanel panel) {
        this.panel = panel;
    }
    public Input getInput() {
        return input;
    }
    public Player getPlayer() {
        return player;
    }
    public Camera getCamera() {
        return camera;
    }
    public double getDt() {
        return dt;
    }

    public void update() {
        long curNanos = System.nanoTime();
        long dtNanos = curNanos - prevNanos;
        if (dtNanos < desiredDtNanos) {
            return;
        }
        dt = dtNanos / 1e9;
        prevNanos = curNanos;
        // System.out.println(input);
        player.setZ(player.getZ() + input.dz * player.speed * dt);
        double[] step = player.step(input.dx, input.dy);
        moveAndCollide(step[0], step[1]);
        camera.setX(player.getX());
        camera.setY(player.getY());
        camera.setZ(player.getZ());
        if (panel != null) {
            panel.repaint();
        }
    }
    private boolean immovable(Tile tile) {
        if (tile == null)
            return false;
        return tile.name().equals("grass") || tile.name().equals("dirt") || tile.name().equals("stone");
    }
    // True when the cell (x, y, z) blocks the player. An empty tile (id 0 maps
    // to null) is passable; anything off the edge of the board is treated as a
    // wall so the player cannot walk out of the level.
    private boolean solidAt(int x, int y, int z) {
        Level level = getCurLevel();
        if (x < 0 || x >= level.getXDim()
                || y < 0 || y >= level.getYDim()
                || z < 0 || z >= level.getZDim()) {
            return true;
        }
        return immovable(tileMap.get(level.tileAt(x, y, z)));
    }
    // Slack used when turning hitbox edges into cell indices. An edge sitting
    // exactly on a cell boundary (which is where a resolved collision leaves
    // it) must not count as overlapping the cell on the far side, or the
    // player sticks to walls it is merely touching.
    private static final double EDGE_EPS = 1e-9;

    // Index of the first cell a low edge (left/top) overlaps.
    private static int lowCell(double edge) {
        return (int) Math.floor(edge + EDGE_EPS);
    }

    // Index of the last cell a high edge (right/bottom) overlaps.
    private static int highCell(double edge) {
        return (int) Math.floor(edge - EDGE_EPS);
    }

    // Moves the player by (gx, gy) in grid space, one axis at a time. After
    // each axis moves, only the cells its leading edge entered are checked, so
    // we know which axis caused any overlap and which way to push back. That
    // lets the player slide along walls and never be shoved sideways by a
    // corner tile it was approaching from a different direction.
    private void moveAndCollide(double gx, double gy) {
        int z = (int) Math.floor(player.getZ());

        // --- X axis ---
        if (gx != 0) {
            player.setX(player.getX() + gx);
            int top = lowCell(player.getHitboxTop());
            int bottom = highCell(player.getHitboxBottom());
            if (gx > 0) {
                int col = highCell(player.getHitboxRight());
                for (int y = top; y <= bottom; y++) {
                    if (solidAt(col, y, z)) {
                        // Put the right edge flush against the wall's left side.
                        player.setX(col - (player.getHitboxRight() - player.getX()));
                        break;
                    }
                }
            } else {
                int col = lowCell(player.getHitboxLeft());
                for (int y = top; y <= bottom; y++) {
                    if (solidAt(col, y, z)) {
                        // Put the left edge flush against the wall's right side.
                        player.setX(col + 1 + (player.getX() - player.getHitboxLeft()));
                        break;
                    }
                }
            }
        }

        // --- Y axis --- (uses the x position resolved above)
        if (gy != 0) {
            player.setY(player.getY() + gy);
            int left = lowCell(player.getHitboxLeft());
            int right = highCell(player.getHitboxRight());
            if (gy > 0) {
                int row = highCell(player.getHitboxBottom());
                for (int x = left; x <= right; x++) {
                    if (solidAt(x, row, z)) {
                        player.setY(row - (player.getHitboxBottom() - player.getY()));
                        break;
                    }
                }
            } else {
                int row = lowCell(player.getHitboxTop());
                for (int x = left; x <= right; x++) {
                    if (solidAt(x, row, z)) {
                        player.setY(row + 1 + (player.getY() - player.getHitboxTop()));
                        break;
                    }
                }
            }
        }
    }
    // private double clip(double n, double low, double high) {
    //     return Math.max(Math.min(n, high), low);
    // }

    public Level getCurLevel() {
        return levels.get(curlevelI);
    }

    private void readLevels() {
        Path dir = Paths.get("levels");
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("levels directory does not exist: "
                    + dir.toAbsolutePath());
        }

        // Any failure while listing the directory or parsing a level is fatal:
        // the exception propagates out and stops the program.
        try (Stream<Path> files = Files.list(dir)) {
            // Sort by the integer in each "leveln.txt" name, lowest n first.
            List<Path> levelFiles = files
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparingInt(Game::levelNumber))
                    .toList();

            for (Path file : levelFiles) {
                if (file.toString().substring(7).startsWith("level")) {
                    levels.add(parseLevel(file));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read levels directory: "
                    + dir.toAbsolutePath(), e);
        }
    }

    // Every level file is named "leveln.txt", so the number n starts at index 5
    // of the file name (right after "level") and runs to the end, minus ".txt".
    private static int levelNumber(Path file) {
        String name = file.getFileName().toString();
        try {
            return Integer.parseInt(name.substring(5, name.length() - 4));
        } catch (NumberFormatException e) {
            return 1000;
        }
    }

    // Parses a single level file into a level object
    private Level parseLevel(Path file) {
        List<String> lines;
        try {
            lines = Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read level file: "
                    + file.toAbsolutePath(), e);
        }
        if (lines.size() < 3)   
            throw new IllegalStateException("Level file " + file.toAbsolutePath() + " is missing metadata");
        if (lines.isEmpty() || lines.get(0).trim().isEmpty()) {
            throw new IllegalStateException("Level file " + file.toAbsolutePath()
                    + " is missing its dimension header.");
        }

        // First line holds the grid dimensions "x y z".
        int[] dims = new int[3];
        int[] start = new int[3];
        int[] end = new int[3];
        String[] dimsStr = lines.get(0).trim().split("\\s+");
        String[] startStr = lines.get(1).trim().split("\\s+");
        String[] endStr = lines.get(2).trim().split("\\s+");
        if (dimsStr.length != 3 && startStr.length != 3 && endStr.length != 3)
            throw new IllegalStateException("Level file " + file.toAbsolutePath() + " has malformed metadata");
        for (int i = 0; i < 3; i++) {
            try {
                dims[i] = Integer.parseInt(dimsStr[i]);
                start[i] = Integer.parseInt(startStr[i]);
                end[i] = Integer.parseInt(endStr[i]);
            } catch (NumberFormatException e) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath() + " has malformed metadata");
            }
        }

        int[][][] board = new int[dims[0]][dims[1]][dims[2]];

        // Remaining lines are z-level blocks separated by blank lines, ordered
        // from the lowest z to the highest. A blank line advances to the next z.
        int currentZ = 0;
        int currentY = 0;
        for (int i = 4; i < lines.size(); i++) {
            String line = lines.get(i);

            if (line.trim().isEmpty()) {
                currentY = 0;
                currentZ++;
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

            String[] tokens = line.trim().split("\\s+"); // allows for multiple spaces between tiles
            if (tokens.length < dims[0]) {
                throw new IllegalStateException("Level file " + file.toAbsolutePath()
                        + " declares x=" + dims[0] + " but row has only " + tokens.length
                        + " value(s) in z-level " + currentZ + ", row " + currentY + ".");
            }
            for (int xx = 0; xx < dims[0]; xx++) {
                board[xx][currentY][currentZ] = Integer.parseInt(tokens[xx]);
            }
            currentY++;
        }

        return new Level(board, start, end);
    }
}