package src;

import java.io.File;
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

import javax.imageio.ImageIO;

import java.util.Arrays;
import java.awt.image.BufferedImage;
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
    // A push toward -x or -y is DEFERRED so the block never shares a cell with the
    // player (the block slides toward the cell the player is leaving, while the
    // player's own -x/-y hop is likewise deferred at its source). We hold the chain
    // of blocks mid-slide here and commit them all — logical cell, level board, and
    // climbable twins together — the instant the player lands, so the whole push
    // resolves as one atomic step. Null when no deferred push is in flight (at most
    // one at a time, since Game only starts a move when the player is idle).
    private ArrayList<Pushable> pendingDeferredChain;

    // Total number of COLLECTABLE "coin" tiles the player has walked onto. Each
    // such tile is removed from the level board the instant it is collected, so a
    // coin is counted at most once. See collectCoins().
    private int coinsCollected;
    private ArrayList<CoinEffect> coinEffects;

    private GamePanel panel;
    private Input input;
    private Camera camera;
    private Player player;

    private long prevNanos;
    private double dt;
    private long desiredDtNanos;
    private int frame; // stores global animation frame for all animatable tiles
    private double timeSinceFrameUpdate;

    private BufferedImage coinCollectSpritesheet;

    public Game(int FPS) {
        this.desiredDtNanos = (long)(1e9/FPS);
        this.prevNanos = System.nanoTime();

        levels = new ArrayList<>();
        readLevels();
        input = new Input();
        int[] start = getCurLevel().getStart();
        player = new Player(this, start[0], start[1], start[2]);
        camera = new Camera(player.getX(), player.getY(), player.getZ(), 8, 5);
        BufferedImage tileSpritesheet, coinSpritesheet;
        try {
            tileSpritesheet = ImageIO.read(new File("assets/tileSpritesheet.png"));
            coinSpritesheet = ImageIO.read(new File("assets/misc/coin.png"));
            coinCollectSpritesheet = ImageIO.read(new File("assets/misc/coinCollect.png"));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read a spritesheet", e);
        }
        tileMap = new HashMap<>();
        tileMap.put(0, null);
        tileMap.put(1, new Tile("grass", tileSpritesheet, 2, 2, Tile.TileType.IMMOVABLE));
        tileMap.put(2, new Tile("dirt", tileSpritesheet, 9, 0, Tile.TileType.IMMOVABLE));
        tileMap.put(3, new Tile("stone", tileSpritesheet, 6, 5, Tile.TileType.IMMOVABLE));
        tileMap.put(4, new Tile("log", tileSpritesheet, 4, 4, Tile.TileType.IMMOVABLE));
        tileMap.put(5, new Tile("rock", tileSpritesheet, 3, 5, Tile.TileType.PUSHABLE));
        Tile rampTile = new Tile("rightRamp", tileSpritesheet, 12, 0, Tile.TileType.PUSHABLE);
        rampTile.addType(Tile.TileType.CLIMBABLE);
        tileMap.put(6, rampTile);
        tileMap.put(7, new Tile("coin", coinSpritesheet, 0, 0, 8, Tile.TileType.COIN));

        initPushables();
        initClimbables();
        coinsCollected = 0;
        coinEffects = new ArrayList<>();
    }
    public BufferedImage getCoinCollectSpritesheet() {
        return coinCollectSpritesheet;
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
    public GamePanel getPanel() {
        return panel;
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
    public int getCoinsCollected() {
        return coinsCollected;
    }

    public void run() {
        while (true) {
            update();
        }
    }
    private void update() {
        long curNanos = System.nanoTime();
        long dtNanos = curNanos - prevNanos;
        if (dtNanos < desiredDtNanos) {
            return;
        }
        dt = dtNanos / 1e9;
        prevNanos = curNanos;

        timeSinceFrameUpdate += dt;
        if (timeSinceFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceFrameUpdate -= GamePanel.ANIMATION_DT;
            frame++;
        }
        for (int i = 0; i < coinEffects.size(); i++) {
            CoinEffect effect = coinEffects.get(i);
            effect.addDt(dt);
            if (effect.getT() > 1) {
                coinEffects.remove(i--);
                getCurLevel().set(effect.getGridX(), effect.getGridY(), effect.getGridZ(), 0);
            }
        }

        // Advance every pushable's visual push animation.
        for (Pushable p : pushables) {
            p.update(dt, player.speed);
        }
        // Advance the player's in-progress hop (if any).
        player.update();
        // If a deferred (-x/-y) push was sliding the player here and it has now
        // landed, commit that whole block chain in one atomic step (logical cells,
        // board, climbables) before we read any positions again below.
        if (pendingDeferredChain != null && !player.isBusy()) {
            commitDeferredChain();
        }
        // Once the player is resting on a tile, a held direction key may start
        // the next hop, gated by tile-based collision and pushing.
        tryStartHop();
        // If the player is now idle and nothing solid is beneath it, fall.
        applyGravity();
        // If the player has come to rest on a coin, remove it from the board and
        // count it (done last so the player's logical cell is settled).
        collectCoins();

        camera.setX(player.getX());
        camera.setY(player.getY());
        camera.setZ(player.getZ());
        if (panel != null) {
            panel.repaint();
        }
    }

    public double getTimeSinceFrameUpdate() {
        return timeSinceFrameUpdate;
    }
    public int getFrame() {
        return frame;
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
        // climbable the player may climb (or descend) through it and the tile it
        // would teleport onto is passable, perform that teleport (rendered as the
        // walk-up-and-over / walk-down-and-back lerp). Otherwise fall through to
        // the normal push/collision check, so a ramp entered from a non-climbable
        // side behaves like any other pushable block.
        if (tryStartClimb(tx, ty, tz, gx, gy)) {
            return;
        }
        if (canStepInto(tx, ty, tz)) {
            player.startHop(gx, gy, 0);
        }
    }

    // Attempts a climb through a CLIMBABLE tile in the cell the player is moving
    // into at (tx, ty, tz) from direction (gx, gy) (the signed unit pressed).
    //
    // ASCEND — the climbable is IN the target cell. The player sits at
    // (tx-gx, ty-gy), so its side RELATIVE to the climbable is (-gx, -gy); the
    // climb is allowed when canEnter opens that side, teleporting by the tile's
    // (+offsets) up to (climbable + offsets).
    //
    // DESCEND — the player is standing on a ramp's TOP, i.e. one cell above the
    // climbable (raised by its teleport z), so the climbable is NOT in the target
    // cell. It is the climbable whose ascent would have landed exactly where the
    // player now stands (climbableCell + offsets == playerCell). Pressing toward
    // that column reverses the climb: teleport by the NEGATED offsets, lerping the
    // player back down the way it came up. Gated on the same canEnter side the
    // ascent used, so descent is the precise mirror of a legal ascent.
    //
    // Either branch succeeds only if its destination cell is in bounds and free of
    // walls/blocks. Returns true if a climb/descend started; false otherwise so the
    // caller proceeds to normal push/collision.
    private boolean tryStartClimb(int tx, int ty, int tz, int gx, int gy) {
        // Ascend: climbable occupies the cell directly in front of the player.
        Climbable up = climbableAt(tx, ty, tz);
        if (up != null && up.enterableFrom(-gx, -gy)
                && startClimbIfOpen(up, gx, gy,
                        up.getTeleportXOff(), up.getTeleportYOff(), up.getTeleportZOff())) {
            return true;
        }
        // Descend: climbable is below the target column; the player rests on its
        // ascent-destination and is stepping back toward it.
        Climbable down = climbableAscendedFrom(tx, ty);
        if (down != null && down.enterableFrom(-down.getTeleportXOff(), -down.getTeleportYOff())
                && startClimbIfOpen(down, gx, gy,
                        -down.getTeleportXOff(), -down.getTeleportYOff(), -down.getTeleportZOff())) {
            return true;
        }
        return false;
    }

    // The climbable whose ascent would place the player at the player's CURRENT
    // cell, given the player is pressing toward column (tx, ty). Matches a
    // climbable occupying that column whose cell + teleport offsets equals the
    // player's grid cell (so the player is standing on its top, able to climb down).
    // Returns null if none.
    private Climbable climbableAscendedFrom(int tx, int ty) {
        int px = player.getGridX();
        int py = player.getGridY();
        int pz = player.getGridZ();
        for (Climbable c : climbables) {
            if (c.getGridX() == tx && c.getGridY() == ty
                    && c.getGridX() + c.getTeleportXOff() == px
                    && c.getGridY() + c.getTeleportYOff() == py
                    && c.getGridZ() + c.getTeleportZOff() == pz) {
                return c;
            }
        }
        return null;
    }

    // Begins a climb path (see Player.startClimb) with entry direction (gx, gy) and
    // signed teleport offsets (ox, oy, oz), but only if the cell the player will
    // actually LAND on is in bounds and free of walls/blocks. Returns true if the
    // climb started.
    //
    // The landing cell is derived from the SAME endpoint formula Player.startClimb
    // walks to — player's current cell plus (gx + ox, gy + oy, oz) — so the check
    // stays correct for both directions:
    //   * ASCENT: the player starts beside the climbable at its base, so the
    //     endpoint equals climbableCell + (ox, oy, oz) (the top), as before.
    //   * DESCENT: the player starts on the climbable's top and ox/oy/oz are the
    //     NEGATED offsets, so the endpoint lands back on the side cell at the
    //     climbable's BASE height. Validating against climbableCell + offsets here
    //     would wrongly test a cell one level too low (often out of bounds), which
    //     is why descent used to be silently rejected.
    private boolean startClimbIfOpen(Climbable c, int gx, int gy, int ox, int oy, int oz) {
        int dx = player.getGridX() + gx + ox;
        int dy = player.getGridY() + gy + oy;
        int dz = player.getGridZ() + oz;
        if (!inBounds(dx, dy, dz) || isImmovable(dx, dy, dz)
                || pushableAt(dx, dy, dz) != null) {
            return false;
        }
        player.startClimb(gx, gy, ox, oy, oz);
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
            // shoves) shifts one cell along the direction. Whether it commits now
            // or later depends on the direction (see pendingDeferredChain):
            //   • +x / +y  : the block slides AWAY from the player, so commit the
            //     logical cell + board immediately (startHop is non-deferred too).
            //   • -x / -y  : the block slides toward the cell the player is leaving;
            //     start each block on a DEFERRED slide (logical stays at source) and
            //     register the chain so commitDeferredChain resolves it — board,
            //     logical cells, and climbable twins — the frame the player lands.
            ArrayList<Pushable> chain = new ArrayList<>();
            chain.add(block);
            chain.addAll(others);
            if (dirX < 0 || dirY < 0) {
                for (Pushable p : chain) {
                    p.slideTo(p.getGridX() + dirX, p.getGridY() + dirY, tz);
                }
                pendingDeferredChain = chain;
            } else {
                shiftChainNow(chain, dirX, dirY, tz);
            }
            return true;
        }
        return !isImmovable(tx, ty, tz);
    }

    // Completes a deferred push: advances every block in the chain from its source
    // to its target, rewrites the board, and slides each block's climbable twin in
    // lockstep. Called the frame the pushing player lands. We mirror the immediate
    // (+x/+y) rewrite exactly: first zero every source cell, then commit each block
    // and stamp its OWN tileId at its NEW cell, iterating near-to-far so a
    // destination is always written after it was cleared.
    private void commitDeferredChain() {
        ArrayList<Pushable> chain = pendingDeferredChain;
        pendingDeferredChain = null;
        shiftChainNow(chain, 0, 0, 0);
    }

    // Shared board/logical rewrite for an accepted push chain. For the immediate
    // path (dirX/dirY nonzero) each block is snapped forward via pushTo; for the
    // deferred commit (dirX=dirY=0) each block's slide target is already set, so we
    // commit it. Either way the board is rewritten near-to-far and any climbable
    // riding on a moved block is slid to the block's new cell.
    private void shiftChainNow(ArrayList<Pushable> chain, int dirX, int dirY, int tz) {
        Level level = getCurLevel();
        for (Pushable p : chain) {
            level.set(p.getGridX(), p.getGridY(), p.getGridZ(), 0);
        }
        for (Pushable p : chain) {
            int oldX = p.getGridX(), oldY = p.getGridY(), oldZ = p.getGridZ();
            if (dirX != 0 || dirY != 0) {
                p.pushTo(oldX + dirX, oldY + dirY, tz);
            } else {
                p.commit();
            }
            level.set(p.getGridX(), p.getGridY(), p.getGridZ(), p.getTileId());
            // A ramp is BOTH pushable and climbable and lives in both lists. When
            // its block moves, slide the matching climbable along (looked up by the
            // block's OLD cell) so the teleport entry keeps tracking the tile.
            Climbable co = climbableAt(oldX, oldY, oldZ);
            if (co != null) {
                co.setGridPosition(p.getGridX(), p.getGridY(), p.getGridZ());
            }
        }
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

    // When the player is at rest on a COLLECTABLE "coin" tile, remove that tile
    // from the level board (set its cell to empty) and increment coinsCollected.
    // Only runs while the player is idle so a coin is collected once, on arrival,
    // rather than mid-hop.
    private void collectCoins() {
        if (player.isBusy()) {
            return;
        }
        Level level = getCurLevel();
        int x = player.getGridX();
        int y = player.getGridY();
        int z = player.getGridZ();
        Tile t = tileMap.get(level.tileAt(x, y, z));
        // The board cell is intentionally left as COIN until the collect effect
        // finishes (so the sprite can render), which means this runs every idle
        // frame the coin sits here. Only count/spawn ONCE by requiring no effect
        // is already in flight on this cell.
        if (t != null && t.name().equals("coin") && getCoinEffect(x, y, z) == null) {
            coinsCollected++;
            coinEffects.add(new CoinEffect(frame % t.getNumFrames(), x, y, z));
        }
    }
    public CoinEffect getCoinEffect(int x, int y, int z) {
        for (CoinEffect e : coinEffects)
            if (e.getGridX() == x && e.getGridY() == y && e.getGridZ() == z)
                return e;
        return null;
    }

    public ArrayList<CoinEffect> getCoinEffects() {
        return coinEffects;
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
