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
    // Live pushable blocks, one per PUSHABLE tile on the board. Each stores its
    // own logical grid cell (updated the instant it is pushed) plus a visual lerp
    // used only for drawing the push animation. The level board keeps a marker at
    // each block's current cell, synced whenever the block is pushed.
    private ArrayList<Pushable> pushables;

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
        player = new Player(this, start[0], start[1], start[2]);
        camera = new Camera(player.getX(), player.getY(), player.getZ(), 8, 5);
        
        tileMap = new HashMap<>();
        tileMap.put(0, null);
        double[] fullHitbox = new double[] {-.5, -.5, .5, .5};
        tileMap.put(1, new Tile("grass", 2, 2, fullHitbox, Tile.TileType.IMMOVABLE));
        tileMap.put(2, new Tile("dirt", 0, 0, fullHitbox, Tile.TileType.IMMOVABLE));
        tileMap.put(3, new Tile("stone", 6, 5, fullHitbox, Tile.TileType.IMMOVABLE));
        tileMap.put(4, new Tile("log", 4, 4, new double[] {-.3, -.5, .3, .5}, Tile.TileType.IMMOVABLE));
        tileMap.put(5, new Tile("rock", 3, 5, new double[] {-.3, -.3, .3, .3}, Tile.TileType.PUSHABLE));
        initPushables();
    }

    // Scans the board for PUSHABLE tiles and creates one live Pushable for each,
    // on its cell. The board marker is left in place so rendering and future
    // pushes stay in sync with the block's logical cell.
    private void initPushables() {
        pushables = new ArrayList<>();
        Level level = getCurLevel();
        for (int x = 0; x < level.getXDim(); x++) {
            for (int y = 0; y < level.getYDim(); y++) {
                for (int z = 0; z < level.getZDim(); z++) {
                    int id = level.tileAt(x, y, z);
                    Tile t = tileMap.get(id);
                    if (t != null && t.type() == Tile.TileType.PUSHABLE) {
                        pushables.add(new Pushable(id, x, y, z));
                    }
                }
            }
        }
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

        // Advance every pushable's visual push animation.
        for (Pushable p : pushables) {
            p.update(dt, player.speed);
        }
        // Advance the player's in-progress hop (if any).
        player.update();
        // Once the player is resting on a tile, a held direction key may start
        // the next hop, gated by tile-based collision and pushing.
        tryStartHop();

        camera.setX(player.getX());
        camera.setY(player.getY());
        camera.setZ(player.getZ());
        if (panel != null) {
            panel.repaint();
        }
    }

    // When the player is idle (snapped to a tile center), consult this frame's
    // input and, if the destination tile is legal, begin a single-tile hop along
    // exactly one axis. Priority is horizontal (x, then y) then vertical, which
    // matches Input's guarantee that at most one axis is nonzero. Vertical hops
    // (Q/E) change height and are always allowed (no collision on that axis).
    private void tryStartHop() {
        if (player.isBusy()) {
            return;
        }
        int gx = 0, gy = 0, gz = 0;
        if (input.dx != 0)
            gx = Integer.signum(input.dx);
        else if (input.dy != 0)
            gy = Integer.signum(input.dy);
        else if (input.dz != 0)
            gz = Integer.signum(input.dz);
        else
            return;

        if (gz != 0) {
            player.startHop(0, 0, gz);
            return;
        }
        if (canStepInto(player.getGridX() + gx, player.getGridY() + gy, player.getGridZ())) {
            player.startHop(gx, gy, 0);
        }
    }

    // True if the player may hop from its current cell into cell (tx, ty, tz).
    // Side effects when the destination holds a pushable: the block's grid cell
    // and the level board marker update IMMEDIATELY and the block starts a visual
    // lerp, but only if the cell beyond it (continuing in the same direction) is
    // open. A wall, the board edge, or another block behind the pushed one
    // prevents the move (so a stuck block behaves like a wall). A single push
    // moves exactly one block by one tile (no chain pushing).
    private boolean canStepInto(int tx, int ty, int tz) {
        Level level = getCurLevel();
        if (!inBounds(tx, ty, tz)) {
            return false;
        }
        Pushable block = pushableAt(tx, ty, tz);
        if (block != null) {
            int dirX = tx - player.getGridX();
            int dirY = ty - player.getGridY();
            int fx = tx + dirX;
            int fy = ty + dirY;
            ArrayList<Pushable> others = new ArrayList<>();
            while (true) {
                if (!inBounds(fx, fy, tz) || isImmovable(fx, fy, tz)) {
                    return false;
                }
                Pushable o = pushableAt(fx, fy, tz);
                if (o != null) {
                    others.add(o);
                    fx += dirX;
                    fy += dirY;
                } else 
                    break;
            }
            // Accept the push: grid index + board update at once, lerp follows.
            block.pushTo(tx+dirX, ty+dirY, tz);
            for (Pushable p : others)
                p.pushTo(p.getGridX() + dirX, p.getGridY() + dirY, tz);
            level.set(tx, ty, tz, 0);
            level.set(fx, fy, tz, block.getTileId());
            return true;
        }
        return !isImmovable(tx, ty, tz);
    }

    // Whether the tile in cell (x, y, z) is an IMMOVABLE type (a wall). Cells off
    // the board are treated as blocking so the player cannot leave the level.
    private boolean isImmovable(int x, int y, int z) {
        if (!inBounds(x, y, z)) {
            return true;
        }
        Tile t = tileMap.get(getCurLevel().tileAt(x, y, z));
        return t != null && t.type() == Tile.TileType.IMMOVABLE;
    }

    // The live pushable whose logical cell is (x, y, z), or null if none.
    public Pushable pushableAt(int x, int y, int z) {
        for (Pushable p : pushables) {
            if (p.getGridX() == x && p.getGridY() == y && p.getGridZ() == z) {
                return p;
            }
        }
        return null;
    }

    private boolean inBounds(int x, int y, int z) {
        Level level = getCurLevel();
        return x >= 0 && x < level.getXDim()
                && y >= 0 && y < level.getYDim()
                && z >= 0 && z < level.getZDim();
    }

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
