
import java.awt.image.BufferedImage;


/**
 * The narrow "world" handle that {@link Tile}s are given so their behaviour hooks
 * ({@link Tile#canEnter}, {@link Tile#enter}, {@link Tile#onArrive}, {@link Tile#draw})
 * can query neighbours and request world changes WITHOUT {@link Tile} depending on the
 * whole {@link Game}.
 *
 * <p>This is the boundary we agreed on: a Tile decides what should happen, the context
 * performs the cross-entity mutation (moving the player, rewriting the board, pushing a
 * chain). Keeping these primitives here is what lets new tile types be added as pure
 * subclasses while the delicate, genuinely multi-entity algorithms (the {@code -x/-y}
 * deferred push commit, camera, scoring) stay owned by {@link Game}.
 *
 * <p>{@link Game} is the only implementer. Bounds-safety convention: the {@code *At}
 * queries treat out-of-bounds as solid/wall and non-pushable, so a tile never has to
 * special-case the board edge unless it wants a different reaction.
 */
public interface GameContext {
    // --- Read-only world handles ---
    Level level();
    Player player();
    Input input();
    Camera camera();
    GamePanel panel();

    int curLevel();

    int frame();               // global animation frame
    double dt();               // seconds since last tick
    double playerSpeed();      // tiles/sec the player (and blocks it pushes) move at
    boolean interactPressed(); // E was pressed since the last frame (true for one frame per press)

    boolean inBounds(int x, int y, int z);
    Tile tileAt(int x, int y, int z);            // may throw if OOB; guard with inBounds
    boolean isSolidAt(int x, int y, int z);      // OOB -> true
    boolean isWallAt(int x, int y, int z);       // OOB -> true
    boolean isPushableAt(int x, int y, int z);   // OOB -> false
    Wolf wolfAt(int x, int y, int z);         // the wolf standing in or moving into it (or null)
    Boar boarAt(int x, int y, int z);         // returns the specified boar (or null)

    // --- World mutations a tile may request ---
    void setCell(int x, int y, int z, Tile tile);

    /** Begin the player's single-axis hop (may itself defer on -x/-y). */
    void startPlayerHop(int dirX, int dirY, int dirZ);
    /** Begin the player's climb along a ramp (entry dir + signed teleport offsets). */
    void startPlayerClimb(int entryX, int entryY, int offX, int offY, int offZ);
    /**
     * Resolve a push that started on {@code origin}, moving in (dirX,dirY): gather the
     * full chain of blocks and either commit it now (+x/+y) or register it as a deferred
     * slide (-x/-y) that lands the frame the pushing player arrives. Only called after
     * {@link BoxTile#canEnter} confirmed the line is clear.
     */
    void beginPushChain(BoxTile origin, int dirX, int dirY);

    /**
     * Push the line of blocks starting at {@code origin} one cell along (dirX,dirY) at the
     * end of a ramp climb or descent: the grid is updated at once (no -x/-y deferral) and
     * each block's slide waits {@code delay} seconds, so it starts as the player reaches
     * it. Only called after {@link BoxTile#canEnter} confirmed the line is clear.
     */
    void pushChainNow(BoxTile origin, int dirX, int dirY, double delay);

    /**
     * While locked, the player can't start a move from input (gravity still applies). A
     * level (re)start unlocks the player.
     */
    void setPlayerLocked(boolean locked);

    /** True if the message at (x,y,z) in the current level has been shown before. */
    boolean messageSeen(int x, int y, int z);
    /** Records that the message at (x,y,z) in the current level has been shown. */
    void markMessageSeen(int x, int y, int z);

    /** Bump the collected-coin counter (scoring stays owned by Game). */
    void incrementCoins();

    // so that certain tiles can trigger game restarts/progressions
    void restart(boolean success);
}
