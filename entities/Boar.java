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

public class Boar implements Drawable {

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
        state = State.IDLE_N;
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

        this.gridX = gridX;
        this.gridY = gridY;
        this.gridZ = gridZ;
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
        int drawX = screen[0];
        int drawY = screen[1] + (GamePanel.spriteTileSize - frameH) * scale;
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
