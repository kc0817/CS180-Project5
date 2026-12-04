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
    public static final double pushSlowdownScale = .5;
    private ArrayList<Level> levels;
    private int curlevelI;
    private HashMap<Integer, Tile> tileMap;
    // Live pushable blocks tracked at continuous positions so they can straddle
    // up to four grid cells at once. The level board keeps a marker for each
    // block at its owner cell (the cell containing its center), synced as the
    // block is pushed.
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
        player = new Player(this, start[0] + .5, start[1] + .5, start[2]);
        camera = new Camera(player.getX(), player.getY(), player.getZ(), 10, 5);
        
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
    // centered on its cell. The board marker is left in place as the owner cell
    // so rendering and future pushes stay in sync.
    private void initPushables() {
        pushables = new ArrayList<>();
        Level level = getCurLevel();
        for (int x = 0; x < level.getXDim(); x++) {
            for (int y = 0; y < level.getYDim(); y++) {
                for (int z = 0; z < level.getZDim(); z++) {
                    int id = level.tileAt(x, y, z);
                    Tile t = tileMap.get(id);
                    if (t != null && t.type() == Tile.TileType.PUSHABLE) {
                        pushables.add(new Pushable(id, x, y, z, 0, 0, 0));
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
    // World-space rectangle the cell (cx, cy, cz) uses to block the player, as
    // {minX, minY, maxX, maxY}, or null when the cell is passable. An IMMOVABLE
    // tile's hitbox is a set of {left, top, right, bottom} offsets from its
    // cell's center (cell + 0.5), so the tile blocks exactly that rectangle
    // rather than its whole cell. An empty tile (id 0 maps to null) is passable;
    // anything off the edge of the board blocks its full cell so the player
    // cannot walk out of the level.
    private double[] blockingRect(int cx, int cy, int cz) {
        Level level = getCurLevel();
        if (cx < 0 || cx >= level.getXDim()
                || cy < 0 || cy >= level.getYDim()
                || cz < 0 || cz >= level.getZDim()) {
            return new double[] {cx, cy, cx + 1, cy + 1};
        }
        Tile t = tileMap.get(level.tileAt(cx, cy, cz));
        if (t == null || t.type() != Tile.TileType.IMMOVABLE) {
            return null;
        }
        double[] h = t.hitbox();
        return new double[] {
            cx + 0.5 + h[0],
            cy + 0.5 + h[1],
            cx + 0.5 + h[2],
            cy + 0.5 + h[3]
        };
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

    // World-space collision rectangle of a live pushable block, as
    // {minX, minY, maxX, maxY}. The tile's hitbox offsets are applied to the
    // block's continuous center (not a cell center), so the rectangle tracks the
    // block exactly wherever it sits, including while it straddles cells.
    private double[] pushableRect(Pushable p) {
        double[] h = tileMap.get(p.getTileId()).hitbox();
        double cx = p.getCenterX();
        double cy = p.getCenterY();
        return new double[] {cx + h[0], cy + h[1], cx + h[2], cy + h[3]};
    }

    // Translates a pushable along X by dx and keeps the level board marker in
    // sync: when its center crosses into a new cell, the old marker cell is
    // cleared and the new one is set, so rendering stays correct.
    private void pushBlockX(Pushable p, double dx) {
        int oldX = p.getGridX();
        p.setCenterX(p.getCenterX() + dx);
        if (p.getGridX() != oldX) {
            syncMarker(p, oldX, p.getGridY(), p.getGridZ());
        }
    }

    // Y counterpart of pushBlockX.
    private void pushBlockY(Pushable p, double dy) {
        int oldY = p.getGridY();
        p.setCenterY(p.getCenterY() + dy);
        if (p.getGridY() != oldY) {
            syncMarker(p, p.getGridX(), oldY, p.getGridZ());
        }
    }

    // Moves a block's board marker from the now-vacated cell (ox, oy, oz) to the
    // block's current owner cell. The old cell is only cleared if it still holds
    // this block's id, so overlapping blocks never erase each other's marker.
    private void syncMarker(Pushable p, int ox, int oy, int oz) {
        Level level = getCurLevel();
        if (level.tileAt(ox, oy, oz) == p.getTileId()) {
            level.set(ox, oy, oz, 0);
        }
        level.set(p.getGridX(), p.getGridY(), p.getGridZ(), p.getTileId());
    }

    // Distance the rectangle `rect` (a pushable being shoved along the X axis in
    // direction `pos`) can travel before it would hit something it cannot move:
    // an immovable blockingRect, another pushable, or the board edge. Returns
    // +infinity when nothing lies in the way. `self` is excluded from the
    // pushable scan so a block never blocks itself.
    private double blockFreeX(Pushable self, double[] rect, boolean pos, int z) {
        double far = pos ? rect[2] : rect[0];
        double crossLo = rect[1], crossHi = rect[3];
        double best = Double.POSITIVE_INFINITY;
        int cxLo = lowCell(rect[0]) - (pos ? 0 : 2);
        int cxHi = highCell(rect[2]) + (pos ? 2 : 0);
        for (int cx = cxLo; cx <= cxHi; cx++) {
            for (int cy = lowCell(rect[1]); cy <= highCell(rect[3]); cy++) {
                double[] w = blockingRect(cx, cy, z);
                if (w == null) continue;
                if (!(crossHi > w[1] + EDGE_EPS && crossLo < w[3] - EDGE_EPS)) continue;
                double face = pos ? w[0] : w[2];
                boolean ahead = pos ? face >= far - EDGE_EPS : face <= far + EDGE_EPS;
                if (!ahead) continue;
                double d = Math.max(0, pos ? face - far : far - face);
                if (d < best) best = d;
            }
        }
        for (Pushable q : pushables) {
            if (q == self || q.getGridZ() != z) continue;
            double[] qr = pushableRect(q);
            if (!(crossHi > qr[1] + EDGE_EPS && crossLo < qr[3] - EDGE_EPS)) continue;
            double near = pos ? qr[0] : qr[2];
            boolean ahead = pos ? near >= far - EDGE_EPS : near <= far + EDGE_EPS;
            if (!ahead) continue;
            double d = Math.max(0, pos ? near - far : far - near);
            if (d < best) best = d;
        }
        return best;
    }

    // Y counterpart of blockFreeX: `rect` travels along Y, cross-range is X, and
    // blockingRect faces are the rect's minY/maxY (indices 1 and 3).
    private double blockFreeY(Pushable self, double[] rect, boolean pos, int z) {
        double far = pos ? rect[3] : rect[1];
        double crossLo = rect[0], crossHi = rect[2];
        double best = Double.POSITIVE_INFINITY;
        int cyLo = lowCell(rect[1]) - (pos ? 0 : 2);
        int cyHi = highCell(rect[3]) + (pos ? 2 : 0);
        for (int cy = cyLo; cy <= cyHi; cy++) {
            for (int cx = lowCell(rect[0]); cx <= highCell(rect[2]); cx++) {
                double[] w = blockingRect(cx, cy, z);
                if (w == null) continue;
                if (!(crossHi > w[0] + EDGE_EPS && crossLo < w[2] - EDGE_EPS)) continue;
                double face = pos ? w[1] : w[3];
                boolean ahead = pos ? face >= far - EDGE_EPS : face <= far + EDGE_EPS;
                if (!ahead) continue;
                double d = Math.max(0, pos ? face - far : far - face);
                if (d < best) best = d;
            }
        }
        for (Pushable q : pushables) {
            if (q == self || q.getGridZ() != z) continue;
            double[] qr = pushableRect(q);
            if (!(crossHi > qr[0] + EDGE_EPS && crossLo < qr[2] - EDGE_EPS)) continue;
            double near = pos ? qr[1] : qr[3];
            boolean ahead = pos ? near >= far - EDGE_EPS : near <= far + EDGE_EPS;
            if (!ahead) continue;
            double d = Math.max(0, pos ? near - far : far - near);
            if (d < best) best = d;
        }
        return best;
    }

    // Moves the player along the X axis, resolving against immovable walls and
    // pushable blocks. The player advances at full speed until its leading edge
    // reaches the nearer of (a) an immovable wall and (b) the first pushable in
    // front. A wall simply stops the player flush against it. If a pushable is
    // reached first, the remaining motion shoves the block, but that shared
    // motion is scaled by pushSlowdownScale and capped by how far the block can
    // actually travel (blockFreeX); a fully blocked push leaves the player
    // stopped against the block, behaving like a wall. Correcting only this axis
    // preserves wall-sliding.
    private void moveAxisX(double gx, int z) {
        boolean pos = gx > 0;
        double startX = player.getX();
        double rightOff = player.getHitboxRight() - startX;
        double leftOff = player.getHitboxLeft() - startX;
        double leading = pos ? startX + rightOff : startX + leftOff;
        double crossLo = player.getHitboxTop();
        double crossHi = player.getHitboxBottom();

        // Nearest immovable wall face ahead (distance from leading edge).
        double gapWall = Double.POSITIVE_INFINITY;
        int cxLo = lowCell(player.getHitboxLeft()) - (pos ? 0 : 2);
        int cxHi = highCell(player.getHitboxRight()) + (pos ? 2 : 0);
        for (int cx = cxLo; cx <= cxHi; cx++) {
            for (int cy = lowCell(crossLo); cy <= highCell(crossHi); cy++) {
                double[] w = blockingRect(cx, cy, z);
                if (w == null) continue;
                if (!(crossHi > w[1] + EDGE_EPS && crossLo < w[3] - EDGE_EPS)) continue;
                double face = pos ? w[0] : w[2];
                boolean ahead = pos ? face >= leading - EDGE_EPS : face <= leading + EDGE_EPS;
                if (!ahead) continue;
                double d = Math.max(0, pos ? face - leading : leading - face);
                if (d < gapWall) gapWall = d;
            }
        }

        // Nearest pushable block ahead (distance from leading edge) and its rect.
        double gapBlock = Double.POSITIVE_INFINITY;
        Pushable theBlock = null;
        double[] theRect = null;
        for (Pushable p : pushables) {
            if (p.getGridZ() != z) continue;
            double[] pr = pushableRect(p);
            if (!(crossHi > pr[1] + EDGE_EPS && crossLo < pr[3] - EDGE_EPS)) continue;
            double near = pos ? pr[0] : pr[2];
            boolean ahead = pos ? near >= leading - EDGE_EPS : near <= leading + EDGE_EPS;
            if (!ahead) continue;
            double d = Math.max(0, pos ? near - leading : leading - near);
            if (d < gapBlock) { gapBlock = d; theBlock = p; theRect = pr; }
        }

        double maxTravel = Math.abs(gx);
        if (gapBlock <= gapWall) {
            if (theBlock == null || maxTravel <= gapBlock) {
                player.setX(startX + gx);
            } else {
                double rem = maxTravel - gapBlock;
                double push = Math.min(rem * pushSlowdownScale,
                        blockFreeX(theBlock, theRect, pos, z));
                if (push < 0) push = 0;
                pushBlockX(theBlock, pos ? push : -push);
                double newNear = (pos ? theRect[0] : theRect[2]) + (pos ? push : -push);
                player.setX(pos ? newNear - rightOff : newNear - leftOff);
            }
        } else {
            // A wall is nearer than any block: stop flush against it.
            player.setX(maxTravel <= gapWall ? startX + gx
                    : startX + (pos ? gapWall : -gapWall));
        }
    }

    // Y-axis counterpart of moveAxisX.
    private void moveAxisY(double gy, int z) {
        boolean pos = gy > 0;
        double startY = player.getY();
        double bottomOff = player.getHitboxBottom() - startY;
        double topOff = player.getHitboxTop() - startY;
        double leading = pos ? startY + bottomOff : startY + topOff;
        double crossLo = player.getHitboxLeft();
        double crossHi = player.getHitboxRight();

        double gapWall = Double.POSITIVE_INFINITY;
        int cyLo = lowCell(player.getHitboxTop()) - (pos ? 0 : 2);
        int cyHi = highCell(player.getHitboxBottom()) + (pos ? 2 : 0);
        for (int cy = cyLo; cy <= cyHi; cy++) {
            for (int cx = lowCell(crossLo); cx <= highCell(crossHi); cx++) {
                double[] w = blockingRect(cx, cy, z);
                if (w == null) continue;
                if (!(crossHi > w[0] + EDGE_EPS && crossLo < w[2] - EDGE_EPS)) continue;
                double face = pos ? w[1] : w[3];
                boolean ahead = pos ? face >= leading - EDGE_EPS : face <= leading + EDGE_EPS;
                if (!ahead) continue;
                double d = Math.max(0, pos ? face - leading : leading - face);
                if (d < gapWall) gapWall = d;
            }
        }

        double gapBlock = Double.POSITIVE_INFINITY;
        Pushable theBlock = null;
        double[] theRect = null;
        for (Pushable p : pushables) {
            if (p.getGridZ() != z) continue;
            double[] pr = pushableRect(p);
            if (!(crossHi > pr[0] + EDGE_EPS && crossLo < pr[2] - EDGE_EPS)) continue;
            double near = pos ? pr[1] : pr[3];
            boolean ahead = pos ? near >= leading - EDGE_EPS : near <= leading + EDGE_EPS;
            if (!ahead) continue;
            double d = Math.max(0, pos ? near - leading : leading - near);
            if (d < gapBlock) { gapBlock = d; theBlock = p; theRect = pr; }
        }

        double maxTravel = Math.abs(gy);
        if (gapBlock <= gapWall) {
            if (theBlock == null || maxTravel <= gapBlock) {
                player.setY(startY + gy);
            } else {
                double rem = maxTravel - gapBlock;
                double push = Math.min(rem * pushSlowdownScale,
                        blockFreeY(theBlock, theRect, pos, z));
                if (push < 0) push = 0;
                pushBlockY(theBlock, pos ? push : -push);
                double newNear = (pos ? theRect[1] : theRect[3]) + (pos ? push : -push);
                player.setY(pos ? newNear - bottomOff : newNear - topOff);
            }
        } else {
            player.setY(maxTravel <= gapWall ? startY + gy
                    : startY + (pos ? gapWall : -gapWall));
        }
    }

    // Moves the player by (gx, gy) in grid space, one axis at a time, resolving
    // immovable walls and pushable blocks as described in moveAxisX/moveAxisY.
    private void moveAndCollide(double gx, double gy) {
        int z = (int) Math.floor(player.getZ());
        if (gx != 0) moveAxisX(gx, z);
        if (gy != 0) moveAxisY(gy, z);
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