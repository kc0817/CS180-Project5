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
    private ArrayList<Climbable> climbables;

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
        tileMap.put(1, new Tile("grass", 2, 2, Tile.TileType.IMMOVABLE));
        tileMap.put(2, new Tile("dirt", 9, 0, Tile.TileType.IMMOVABLE));
        tileMap.put(3, new Tile("stone", 6, 5, Tile.TileType.IMMOVABLE));
        tileMap.put(4, new Tile("log", 4, 4, Tile.TileType.IMMOVABLE));
        tileMap.put(5, new Tile("rock", 3, 5, Tile.TileType.PUSHABLE));
        Tile rampTile = new Tile("rightRamp", 12, 0, Tile.TileType.PUSHABLE);
        rampTile.addType(Tile.TileType.CLIMBABLE);
        tileMap.put(6, rampTile);
        initPushables();
        initClimbables();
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
                    if (t != null && t.containsType(Tile.TileType.PUSHABLE)) {
                        pushables.add(new Pushable(id, x, y, z));
                    }
                }
            }
        }
    }
    private void initClimbables() {
        climbables = new ArrayList<>();
        Level level = getCurLevel();
        for (int x = 0; x < level.getXDim(); x++) {
            for (int y = 0; y < level.getYDim(); y++) {
                for (int z = 0; z < level.getZDim(); z++) {
                    int id = level.tileAt(x, y, z);
                    Tile t = tileMap.get(id);
                    if (t != null && t.containsType(Tile.TileType.CLIMBABLE)) {
                        switch (tileMap.get(id).name()) {
                            case "leftRamp":
                                climbables.add(new Climbable(id, x, y, z, 
                                    new boolean[] {true, false, false, false}, 
                                    1, 0, 1));
                                break;
                            case "rightRamp":
                                climbables.add(new Climbable(id, x, y, z, 
                                    new boolean[] {false, false, true, false}, 
                                    -1, 0, 1
                                ));    
                                break;
                            case "upRamp":
                                climbables.add(new Climbable(id, x, y, z,
                                    new boolean[] {false, true, false, false},
                                    0, 1, 1 
                                ));
                                break;
                            case "downRamp":
                                climbables.add(new Climbable(id, x, y, z,
                                    new boolean[] {false, false, false, true},
                                    0, -1, 1
                                ));
                                break;
                        }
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

    // Debug accessors: the live lists of pushable/climbable objects so the
    // Debugger can inspect them.
    public ArrayList<Pushable> getPushables() {
        return pushables;
    }
    public ArrayList<Climbable> getClimbables() {
        return climbables;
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
        // If the player is now idle and nothing solid is beneath it, fall.
        applyGravity();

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
        int tx = player.getGridX() + gx;
        int ty = player.getGridY() + gy;
        int tz = player.getGridZ();
        // Climbables take priority over pushing: if the tile in front is a
        // climbable the player may enter from this side, and the tile it would
        // teleport onto is passable, climb it (a "teleport" hop rendered as a
        // walk-up-and-over). Otherwise fall through to the normal push/collision
        // check, so a ramp entered from a non-canEnter side behaves like any
        // other pushable block.
        if (tryStartClimb(tx, ty, tz, gx, gy)) {
            return;
        }
        if (canStepInto(tx, ty, tz)) {
            player.startHop(gx, gy, 0);
        }
    }

    // Attempts to climb the CLIMBABLE tile at (tx, ty, tz) that the player is
    // entering from direction (gx, gy) (the signed unit the player pressed). The
    // player sits at (tx-gx, ty-gy), so its position RELATIVE to the climbable is
    // (-gx, -gy); the climb is only allowed if canEnter opens that side and the
    // destination cell (climbable + teleport offsets) is in bounds and free of
    // walls/blocks. On success starts the climb hop and returns true; on any
    // failure returns false and the caller proceeds to normal push/collision.
    private boolean tryStartClimb(int tx, int ty, int tz, int gx, int gy) {
        Climbable c = climbableAt(tx, ty, tz);
        if (c == null || !c.enterableFrom(-gx, -gy)) {
            return false;
        }
        int dx = c.getGridX() + c.getTeleportXOff();
        int dy = c.getGridY() + c.getTeleportYOff();
        int dz = c.getGridZ() + c.getTeleportZOff();
        if (!inBounds(dx, dy, dz) || isImmovable(dx, dy, dz)
                || pushableAt(dx, dy, dz) != null) {
            return false;
        }
        player.startClimb(gx, gy, c.getTeleportXOff(), c.getTeleportYOff(),
                c.getTeleportZOff());
        return true;
    }

    // The climbable whose logical cell is (x, y, z), or null if none.
    private Climbable climbableAt(int x, int y, int z) {
        for (Climbable c : climbables) {
            if (c.getGridX() == x && c.getGridY() == y && c.getGridZ() == z) {
                return c;
            }
        }
        return null;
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
            // Accept the push. The whole chain (the first block plus any blocks it
            // shoves) shifts one cell along the direction. Every cell touched must
            // be rewritten, not just the ends: when blocks of different types push
            // one another (e.g. a rock shoving a ramp), leaving the interior cells
            // stale swaps their tileIds on the board. So first zero every source
            // cell, then advance each block and stamp its OWN tileId at its NEW
            // cell. We iterate the chain near-to-far (block first, then others in
            // scan order) so each block's destination is written after it was
            // cleared, never clobbered by a later block's old value.
            ArrayList<Pushable> chain = new ArrayList<>();
            chain.add(block);
            chain.addAll(others);
            for (Pushable p : chain) {
                level.set(p.getGridX(), p.getGridY(), p.getGridZ(), 0);
            }
            for (Pushable p : chain) {
                int oldX = p.getGridX(), oldY = p.getGridY(), oldZ = p.getGridZ();
                p.pushTo(p.getGridX() + dirX, p.getGridY() + dirY, tz);
                level.set(p.getGridX(), p.getGridY(), p.getGridZ(), p.getTileId());
                // A ramp is BOTH pushable and climbable and lives in both lists.
                // When its block moves, slide the matching climbable along so the
                // teleport entry keeps tracking the tile's actual cell. We look up
                // the climbable by the block's OLD cell (before it shifted).
                Climbable co = climbableAt(oldX, oldY, oldZ);
                if (co != null) {
                    co.setGridPosition(p.getGridX(), p.getGridY(), p.getGridZ());
                }
            }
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
        return t != null && t.containsType(Tile.TileType.IMMOVABLE);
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

    // True if the cell (x, y, z) can hold the player standing in the cell
    // directly above it: it contains an IMMOVABLE tile or a live Pushable block.
    // Empty air and out-of-bounds cells are not support.
    private boolean isSupport(int x, int y, int z) {
        if (!inBounds(x, y, z)) {
            return false;
        }
        if (pushableAt(x, y, z) != null) {
            return true;
        }
        Tile t = tileMap.get(getCurLevel().tileAt(x, y, z));
        return t != null && t.containsType(Tile.TileType.IMMOVABLE);
    }

    // Gravity. When the player is idle and nothing solid is directly beneath it,
    // drop it straight down the column to rest on top of the next solid block
    // below. The player's gridZ snaps to the landing cell immediately and renderZ
    // lerps at constant speed (Player.startFall). If no solid cell exists anywhere
    // beneath the player, throw: the level has no floor to catch it (yet).
    private void applyGravity() {
        if (player.isBusy()) {
            return;
        }
        int gx = player.getGridX();
        int gy = player.getGridY();
        for (int k = player.getGridZ() - 1; k >= 0; k--) {
            if (isSupport(gx, gy, k)) {
                int drop = player.getGridZ() - (k + 1);
                if (drop > 0) {
                    player.startFall(drop);
                }
                return;
            }
        }
        throw new IllegalStateException(
                "Player at column (" + gx + ", " + gy + ") fell with no solid tile "
                        + "beneath it (gridZ=" + player.getGridZ() + ").");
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
