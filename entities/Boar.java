package entities;

import java.util.HashMap;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.awt.Graphics;

import main.Game;
import main.GameContext;
import main.GamePanel;
import misc.Drawable;
import tiles.EmptyTile;

public class Boar implements Drawable {
    public static final double speed = 5; // tiles per second
    public static final int idleRadius = 2;
    public static final double moveChance = 0.1;
    public static final double idleTime = 1;

    // Mirrors Player.State, except the moving animation is named CHARGE rather than
    // WALK. The four cardinal faces map to the boar spritesheet orientations exactly
    // as the player's do: W -> NW, N -> NE, E -> SE, S -> SW.
    public enum State {
        IDLE_W,
        IDLE_N,
        IDLE_E,
        IDLE_S,
        CHARGE_W,
        CHARGE_N,
        CHARGE_E,
        CHARGE_S
    }
    private State state;
    private int frameNum;
    private HashMap<State, Integer> numAnimationFramesMap;

    private Game game;

    // Logical grid position: the cell the boar occupies. These are integers, so the
    // boar can only ever "live" on tile centers.
    private int gridX;
    private int gridY;
    private int gridZ;

    // for lerping the movement motions
    private int startX, endX;
    private int startY, endY;
    private double timeSinceAction;

    // the spawn coordinate (so the boar doesn't stray from this area)
    private int sourceX, sourceY, sourceZ;

    // Continuous world position used for rendering/z-ordering. x/y sit at the center
    // of a tile (grid + 0.5) when snapped; z is the integer height. getX/getY/getZ
    // return these. For now they simply track the grid position (no movement).
    private double renderX;
    private double renderY;
    private double renderZ;

    private double timeSinceLastFrameUpdate;
    private HashMap<State, BufferedImage> animationMap;

    public Boar(Game game, int gridX, int gridY, int gridZ) {
        this.game = game;
        state = State.IDLE_S;
        numAnimationFramesMap = new HashMap<>();
        // The boar idle strips hold 7 frames and the run strips hold 4.
        numAnimationFramesMap.put(State.IDLE_W, 7);
        numAnimationFramesMap.put(State.IDLE_N, 7);
        numAnimationFramesMap.put(State.IDLE_E, 7);
        numAnimationFramesMap.put(State.IDLE_S, 7);
        numAnimationFramesMap.put(State.CHARGE_W, 4);
        numAnimationFramesMap.put(State.CHARGE_N, 4);
        numAnimationFramesMap.put(State.CHARGE_E, 4);
        numAnimationFramesMap.put(State.CHARGE_S, 4);
        
        
        sourceX = this.gridX = gridX;
        sourceY = this.gridY = gridY;
        sourceZ = this.gridZ = gridZ;
        // Snap the render position to the center of the starting cell.
        this.renderX = gridX;
        this.renderY = gridY;
        this.renderZ = gridZ;

        animationMap = new HashMap<State, BufferedImage>();
        try {
            String boarPath = "assets/boar/";
            animationMap.put(State.IDLE_W,
                ImageIO.read(new File(boarPath + "boar_NW_idle_strip.png")));
            animationMap.put(State.IDLE_N,
                ImageIO.read(new File(boarPath + "boar_NE_idle_strip.png")));
            animationMap.put(State.IDLE_E,
                ImageIO.read(new File(boarPath + "boar_SE_idle_strip.png")));
            animationMap.put(State.IDLE_S,
                ImageIO.read(new File(boarPath + "boar_SW_idle_strip.png")));

            animationMap.put(State.CHARGE_W,
                ImageIO.read(new File(boarPath + "boar_NW_run_strip.png")));
            animationMap.put(State.CHARGE_N,
                ImageIO.read(new File(boarPath + "boar_NE_run_strip.png")));
            animationMap.put(State.CHARGE_E,
                ImageIO.read(new File(boarPath + "boar_SE_run_strip.png")));
            animationMap.put(State.CHARGE_S,
                ImageIO.read(new File(boarPath + "boar_SW_run_strip.png")));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read boar spritesheets: assets/boar/", e);
        }
    }

    // Advances the animation clock by this frame's dt. Movement/behavior is not
    // implemented yet; when it is, this is where a CHARGE/idle transition and the
    // path-walking update (as in Player) would live.
    public void update() {
        timeSinceAction += game.getDt();
        if (isIdle() && timeSinceAction > idleTime) {
            chooseNewState();
        }

        // ending charge state if reached desired position or if something blocks it's way
        if (!isIdle()) {
            int[] dir = getDir(state);
            renderX = dir[0] * speed * timeSinceAction + startX;
            renderY = dir[1] * speed * timeSinceAction + startY;
            gridX = (int)Math.round(renderX);
            gridY = (int)Math.round(renderY);
            double lookahead = game.getDt() * speed;
            if (Math.signum(renderX + dir[0] * lookahead - endX) == dir[0] && Math.signum(renderY + dir[1] * lookahead - endY) == dir[1]) {
                setStateIdle();
            }
            if ((Math.abs(gridX - renderX) < .1 || Math.signum(renderX - gridX) == dir[0])
                && (Math.abs(gridY - renderY) < .1 || Math.signum(renderY - gridY) == dir[1])
                && game.isSolidAt(gridX+dir[0], gridY+dir[1], gridZ)) 
                setStateIdle();
        }
        updateAnimationState();
    }

    public State getState() {
        return state;
    }

    private void updateAnimationState() {
        timeSinceLastFrameUpdate += game.getDt();
        if (timeSinceLastFrameUpdate > GamePanel.ANIMATION_DT) {
            timeSinceLastFrameUpdate -= GamePanel.ANIMATION_DT;
            frameNum = (frameNum + 1) % numAnimationFramesMap.get(state);
        }
    }
    public boolean hitPlayer() {
        return gridX == game.player().getGridX() && gridY == game.player().getGridY() && gridZ == game.player().getGridZ();
    }
    public boolean canMove() {
        return canMove(gridX-1, gridY)
            || canMove(gridX+1, gridY)
            || canMove(gridX, gridY-1)
            || canMove(gridX, gridY+1);
    }
    public boolean canMove(int x, int y) {
        return !game.isSolidAt(x, y, gridZ);
            // && Math.abs(x - sourceX) <= idleRadius && Math.abs(y - sourceY) <= idleRadius;
    }
    private boolean canSee(int x, int y, int z) {
        if (x != gridX && y != gridY || z != gridZ)
            return false;
        for (int i = 1; i < Math.abs(x - gridX); i++)
            if (game.isSolidAt(gridX + i * (int)Math.signum(x - gridX), gridY, gridZ))
                return false;
        for (int i = 1; i < Math.abs(y - gridY); i++)
            if (game.isSolidAt(gridX, gridY + i * (int)Math.signum(y - gridY), gridZ))
                return false;
        return true;
    }
    private void chooseNewState() {
        timeSinceAction = 0;
        // If the boar can see the player, charge along that axis and stop here.
        // Without the return, control falls through into the wander block below,
        // whose trailing "else if (!isIdle())" immediately reverts the fresh
        // CHARGE_* state back to idle, so the boar never actually charges.
        if (canSee(game.player().getGridX(), game.player().getGridY(), game.player().getGridZ())) {
            setStateCharge(game.player().getGridX() - gridX, game.player().getGridY() - gridY);
            return;
        }
        double n = Math.random();
        if (n < moveChance && canMove()) {
            int xo = 0, yo = 0;
            for (int attempt = 0; attempt < 8; attempt++) {
                int dir = (int)(Math.random() * 4);
                xo = dir == 0 ? 1 : dir == 1 ? -1 : 0;
                yo = dir == 2 ? 1 : dir == 3 ? -1 : 0;

                if (canMove(gridX+xo, gridY+yo)) {
                    setStateCharge(xo, yo);
                    return;
                }
            }
        } else if (!isIdle()) {
            setStateIdle();
        }
    }
    private int drawXOffset() {
        return GamePanel.drawScale * -4;
        // return GamePanel.drawScale * (
        //     state == State.IDLE_E || state == State.CHARGE_E ? -2 : 
        //     state == State.IDLE_S || state == State.CHARGE_S ? -6 : 
        //     state == State.IDLE_W || state == State.CHARGE_W ? -6 : 0);
    }
    private int drawYOffset() {
        // return GamePanel.drawScale * (
        //     state == State.IDLE_E || state == State.CHARGE_E ? -1 : 
        //     state == State.IDLE_S || state == State.CHARGE_S ? -2 : 0);
        return GamePanel.drawScale * -1;
    }
    public void draw(Graphics g, GameContext ctx) {
        BufferedImage spritesheet = animationMap.get(state);
        if (spritesheet == null)
            throw new RuntimeException("BOAR ANIMATION SPRITESHEET NULL");

        // The boar strips are not laid out on the fixed 32px grid the stag uses: each
        // frame's width is the strip width divided by its frame count, and its height
        // is the full strip height. Derive both from the loaded image so the frame box
        // is always exact.
        int frameW = spritesheet.getWidth() / numAnimationFramesMap.get(state);
        int frameH = spritesheet.getHeight();
        int scale = GamePanel.drawScale;

        int[] screen = game.getPanel().spriteGridCoordsToPanelCoords(game.getCamera(), renderX, renderY, renderZ);
        // Bottom-align the frame with the tile cell (the panel coords sit at the tile's
        // top-left in a spriteTileSize-tall cell), then draw at native aspect ratio.
        int drawX = screen[0] + drawXOffset();
        int drawY = screen[1] + (GamePanel.spriteTileSize - frameH) * scale + drawYOffset();
        g.drawImage(spritesheet,
            drawX, drawY,
            drawX + frameW * scale, drawY + frameH * scale,
            frameNum * frameW, 0, (frameNum + 1) * frameW, frameH, game.getPanel());
    }

    // Continuous (render) position getters.
    public double getX() {
        return renderX;
    }
    public double getY() {
        return renderY;
    }
    public double getZ() {
        return renderZ;
    }
 
    // Integer grid (cell index) getters: the tile the boar occupies.
    public int getGridX() {
        return gridX;
    }
    public int getGridY() {
        return gridY;
    }
    public int getGridZ() {
        return gridZ;
    }

    // Snaps the boar to an absolute tile center. Useful for spawning and level setup.
    public void setGridPosition(int x, int y, int z) {
        gridX = x;
        gridY = y;
        gridZ = z;
        renderX = x;
        renderY = y;
        renderZ = z;
    }
    private void setStateCharge(int xo, int yo) {
        startX = gridX;
        startY = gridY;
        endX = startX + xo;
        endY = startY + yo;
        timeSinceAction = 0;
        if (xo > 0) {
            state = State.CHARGE_E;
        } else if (xo < 0) {
            state = State.CHARGE_W;
        } else if (yo > 0) {
            state = State.CHARGE_S;
        } else if (yo < 0) {
            state = State.CHARGE_N;
        }
    }
    private void setStateIdle() {
        renderX = gridX;
        renderY = gridY;
        renderZ = gridZ;
        timeSinceAction = 0;
        switch (state) {
            case CHARGE_N:
                state = State.IDLE_N;
                break;
            case CHARGE_E:
                state = State.IDLE_E;
                break;
            case CHARGE_S:
                state = State.IDLE_S;
                break;
            case CHARGE_W:
                state = State.IDLE_W;
                break;
            default:
                break;
        }
    }
    public int[] getDir(State state) {
        if (isIdle(state))
            return new int[] {0, 0};
        if (state == State.CHARGE_N)
            return new int[] {0, -1};
        if (state == State.CHARGE_E)
            return new int[] {1, 0};
        if (state == State.CHARGE_S)    
            return new int[] {0, 1};
        return new int[] {-1, 0};
    }
    public boolean isIdle() {
        return state == State.IDLE_N || state == State.IDLE_E || state == State.IDLE_S || state == State.IDLE_W;
    }
    public boolean isIdle(State state) {
        return state == State.IDLE_N || state == State.IDLE_E || state == State.IDLE_S || state == State.IDLE_W;
    }

    @Override
    public boolean customZOrder() {
        return true;
    }

    @Override
    public double zOrder(Game game) {
        int area = game.getCurLevel().getXDim() * game.getCurLevel().getYDim();
        return renderZ * area + renderY * game.getCurLevel().getXDim() + renderX;
    }

    public String toString() {
        return String.format("state=%s | (%d, %d, %d) | render=%.2f, %.2f, %.2f",
                state, gridX, gridY, gridZ, renderX, renderY, renderZ);
    }
}
