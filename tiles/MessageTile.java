package tiles;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import main.GameContext;
import main.GamePanel;
import main.Player;

/**
 * A cell that shows a speech bubble with a series of messages above it.
 *
 * <p>The bubble is three 32px sprite pieces: a left cap, a center piece stretched to any
 * width, and a right cap. The cap with the tail stays anchored at the tile while the
 * other cap slides away from it and the center stretches to fill the gap. The sprite
 * sheet has one bubble per row (see {@link #UP_LEFT}, {@link #UP_RIGHT}, {@link #DOWN}),
 * picked from the bubble's widest message so that it stays inside the drawn game area
 * and off the HUD: above the tile opening right if that fits, else above opening left,
 * else below the tile (opening right). Widths below are in sprite pixels (multiplied by
 * GamePanel.drawScale when drawn), so a window resize doesn't disturb an animation in
 * progress.
 *
 * <p>States:
 * <ul>
 *   <li>HIDDEN: nothing drawn.</li>
 *   <li>PREVIEW: the collapsed bubble (just the two caps) with an "E" prompt, shown once
 *       the player enters the cell. Returning here from a wider bubble shrinks it back
 *       (the "E" appears once it has shrunk).</li>
 *   <li>EXPANDING: the bubble is lerping to the width of the current message.</li>
 *   <li>TEXT: the bubble is at full width and shows the current message.</li>
 * </ul>
 * While the player stands on the cell, each press of E opens the bubble on the first
 * message ({@link #expand()}) or moves to the next one ({@link #nextMessage()}); after
 * the last message, E shrinks it back to PREVIEW. Presses while the bubble is still
 * resizing are ignored. Leaving the cell ({@link #onExit}) hides it.
 *
 * <p>The first time a message is shown in a session, it opens by itself on arrival and
 * the player is locked in place until they have pressed E through to the end and the
 * bubble closes back to PREVIEW. Later visits (including after a restart) start at
 * PREVIEW as above, with no lock.
 */
public class MessageTile extends Tile {
    // Where each bubble's sprite top sits relative to the tile's sprite cell, in sprite
    // px: an upward bubble's tail tip (row 30) touches the cell's top, and the downward
    // bubble's tail tip (row 1) touches the cell's bottom.
    public static final int yOffset = -30;
    public static final int DOWN_Y_OFFSET = 16;
    // Horizontal nudge of the tail tip, in sprite px, for the upward bubbles (both share
    // it, so their tails meet at one point) and for the downward bubble.
    public static final int xOffset = 10;
    public static final int DOWN_X_OFFSET = 20;
    // The bubbles, by sprite sheet row: above the tile with the tail on the right cap
    // (opens left), above with the tail on the left cap (opens right), and below the
    // tile with the tail on the left cap (opens right). All three share the body's rows
    // and columns.
    private static final int UP_LEFT = 0;
    private static final int UP_RIGHT = 1;
    private static final int DOWN = 2;
    // The rows each bubble's visible pixels span (tail included), end exclusive.
    private static final int UP_FIRST_ROW = 5;
    private static final int UP_END_ROW = 31;
    private static final int DOWN_FIRST_ROW = 1;
    private static final int DOWN_END_ROW = 27;
    public enum State {
        HIDDEN,
        PREVIEW,
        EXPANDING,
        TEXT
    }
    // Opacity of a bubble the player has already seen once (in an earlier appearance,
    // including before a restart).
    public static final float SEEN_ALPHA = 0.5f;
    // Seconds for the bubble to grow or shrink to a new width.
    public static final double LERP_TIME = 0.25;
    // Space, in sprite px, between the text and each side of the stretched center.
    public static final int TEXT_PADDING = 2;
    // The bubble body's inside, in sprite px from its top: the border is row 5 and
    // row 26, so text goes in rows 6-25.
    private static final int INTERIOR_TOP = 6;
    private static final int INTERIOR_HEIGHT = 20;
    // The inside's left and right edges: the left cap's border is column 24 of its piece
    // (so the inside starts 7 px left of the center piece), and the right cap's border
    // is column 6 of its piece (so the inside ends 6 px right of the center piece).
    private static final int LEFT_CAP_INSIDE = 7;
    private static final int RIGHT_CAP_INSIDE = 6;
    // The outermost border columns: column 24 of the left cap and column 6 of the right.
    private static final int LEFT_CAP_EDGE = 24;
    private static final int RIGHT_CAP_EDGE = 6;
    // The tail's tip, which both bubbles put at the same point over the tile: column 3 of
    // the right cap when opening left, column 27 of the left cap when opening right.
    private static final int LEFT_OPEN_TAIL = 3;
    private static final int RIGHT_OPEN_TAIL = 27;
    // Preferred line height in sprite px; more lines than fit in the text area shrink
    // the font so they all stay inside.
    private static final int LINE_HEIGHT = 6;
    // While a message is shown, an "E for next" hint sits in the bubble's bottom-right
    // corner in a smaller font. Its ink (2 px tall at this size) fills rows 23-24, one
    // row above the bottom border (row 26) and HINT_MARGIN columns in from the right border.
    private static final String HINT = "E for next";
    private static final int HINT_SIZE = 4;
    private static final int HINT_INK_BOTTOM = 25;
    private static final int HINT_MARGIN = 3;
    // The bubble's bottom-left corner is rounded: at the hint's rows the inside starts
    // 3 px right of the left cap's inside edge (plus HINT_MARGIN), so the bubble must be
    // at least this much wider than the hint.
    private static final int HINT_LEFT_INSET = 3;
    private static final Color HINT_COLOR = new Color(64, 64, 64);
    // The message text goes in rows 6-21, leaving row 22 clear above the hint.
    private static final int TEXT_AREA_HEIGHT = 16;

    private State state;
    // True while this bubble has the player locked in place: from the first time it is
    // shown, which opens it straight away, until the player closes it after the last
    // message.
    private boolean lockingPlayer;
    // Whether this appearance of the bubble is a repeat, so its preview is drawn at
    // SEEN_ALPHA. Decided on arrival, so the first appearance stays fully opaque until the
    // player leaves.
    private boolean seen;
    // The message's text, one entry per quoted string on its level-file `msg` line. A
    // "\n" in an entry starts a new line.
    private final ArrayList<String> text;
    // Index into text of the message being shown.
    private int page;
    // The pieces of each bubble, indexed by UP_LEFT, UP_RIGHT or DOWN.
    private final BufferedImage[] left = new BufferedImage[3];
    private final BufferedImage[] right = new BufferedImage[3];
    private final BufferedImage[] center = new BufferedImage[3];
    // Which bubble is used. Chosen while it is collapsed, from its widest message, so it
    // never changes between messages.
    private int bubble = UP_RIGHT;

    // The stretched center's width (sprite px) lerps from fromWidth to toWidth as lerpT
    // goes 0 -> 1. 0 is the collapsed (preview) bubble.
    private double fromWidth;
    private double toWidth;
    private double lerpT = 1;

    public MessageTile(BufferedImage spritesheet, ArrayList<String> text, int gridX, int gridY, int gridZ) {
        super("messageTile", spritesheet, 0, 0, 0, gridX, gridY, gridZ);
        this.text = new ArrayList<>(text);
        state = State.HIDDEN;
        try {
            for (int i = 0; i < 3; i++) {
                left[i] = spritesheet.getSubimage(0, 32 * i, 32, 32);
                center[i] = spritesheet.getSubimage(32, 32 * i, 32, 32);
                right[i] = spritesheet.getSubimage(64, 32 * i, 32, 32);
            }
        } catch (Exception e) {
            throw new RuntimeException("unable to parse message sprite sheet");
        }
    }

    public ArrayList<String> getText() {
        return text;
    }
    public State getState() {
        return state;
    }

    // Shown on arrival rather than in enter(): enter() only runs for a plain step into
    // this cell, while onArrive runs however the player got here (step, ramp climb or
    // descent, fall).
    @Override
    public void onArrive(GameContext ctx) {
        seen = ctx.messageSeen(gridX, gridY, gridZ);
        ctx.markMessageSeen(gridX, gridY, gridZ);
        state = State.PREVIEW;
        chooseDirection(ctx);
        // The first time this message is shown (this session, so a restart doesn't
        // repeat it), it opens by itself and the player can't move until they have read
        // to the end and closed it with E.
        if (!seen) {
            expand();
            lockingPlayer = true;
            ctx.setPlayerLocked(true);
        }
    }

    /**
     * Opens the bubble on the first message: it widens from its current width to fit
     * that message, then shows it.
     */
    public void expand() {
        page = 0;
        state = State.EXPANDING;
        pendingResize = true;
    }

    /**
     * Shows the next message, resizing the bubble to fit it first. After the last
     * message the bubble shrinks back to PREVIEW.
     */
    public void nextMessage() {
        page++;
        if (page >= text.size()) {
            page = 0;
            state = State.PREVIEW;
            lerpTo(0);
            return;
        }
        state = State.EXPANDING;
        pendingResize = true;
    }

    // The target width depends on font metrics, which need the panel, so expand() and
    // nextMessage() only flag the resize and the next update() measures and starts it.
    private boolean pendingResize;
    // Input.eDown as of the last update, so a held E counts as one press.
    private boolean eWasDown;

    // The player has left the cell: hide the bubble and reset it to collapsed, so it
    // starts from the preview next time.
    @Override
    public void onExit(GameContext ctx) {
        state = State.HIDDEN;
        page = 0;
        pendingResize = false;
        fromWidth = 0;
        toWidth = 0;
        lerpT = 1;
    }

    @Override
    public void update(GameContext ctx) {
        boolean eDown = ctx.input().eDown;
        boolean ePressed = eDown && !eWasDown;
        eWasDown = eDown;
        // Re-pick the bubble while collapsed (the camera may have moved since); once open,
        // keep it so the bubble doesn't jump around between messages.
        if (state == State.PREVIEW && toWidth == 0 && lerpT >= 1) {
            chooseDirection(ctx);
        }
        if (ePressed && playerRestingHere(ctx)) {
            if (state == State.PREVIEW) {
                expand();
            } else if (state == State.TEXT) {
                nextMessage();
            }
        }

        if (pendingResize) {
            pendingResize = false;
            lerpTo(targetWidth(ctx, page));
        }
        if (lerpT < 1) {
            lerpT = Math.min(1, lerpT + ctx.dt() / LERP_TIME);
        }
        if (state == State.EXPANDING && lerpT >= 1 && !pendingResize) {
            state = State.TEXT;
        }
        // Closed after the last message: free the player.
        if (lockingPlayer && state == State.PREVIEW) {
            lockingPlayer = false;
            ctx.setPlayerLocked(false);
        }
    }

    // True if the player is standing on this cell and not mid-move.
    private boolean playerRestingHere(GameContext ctx) {
        Player p = ctx.player();
        return !p.isBusy()
                && p.getGridX() == gridX && p.getGridY() == gridY && p.getGridZ() == gridZ;
    }

    // The center's width (sprite px) that fits message `index`: wide enough for its text,
    // and for the hint in the bottom-right corner.
    private double targetWidth(GameContext ctx, int index) {
        double forHint = hintWidth(ctx) + 2 * HINT_MARGIN + HINT_LEFT_INSET
                - LEFT_CAP_INSIDE - RIGHT_CAP_INSIDE;
        return Math.max(textWidth(ctx, index) + 2 * TEXT_PADDING, forHint);
    }

    // Picks the bubble for the widest message: above the tile opening right if that
    // stays clear, else above opening left if that does, else below the tile.
    private void chooseDirection(GameContext ctx) {
        double widest = 0;
        for (int i = 0; i < text.size(); i++) {
            widest = Math.max(widest, targetWidth(ctx, i));
        }
        int w = (int) Math.round(widest * GamePanel.drawScale);
        if (fits(ctx, UP_RIGHT, w)) {
            bubble = UP_RIGHT;
        } else if (fits(ctx, UP_LEFT, w)) {
            bubble = UP_LEFT;
        } else {
            bubble = DOWN;
        }
    }

    // True if bubble `b`, with a center `w` screen px wide, lies wholly inside the drawn
    // game area without covering any of the HUD.
    private boolean fits(GameContext ctx, int b, int w) {
        GamePanel panel = ctx.panel();
        int[] x = bubbleEdges(ctx, b, w);
        int top = bubbleTop(ctx, b);
        int y0 = top + GamePanel.px(b == DOWN ? DOWN_FIRST_ROW : UP_FIRST_ROW);
        int y1 = top + GamePanel.px(b == DOWN ? DOWN_END_ROW : UP_END_ROW);
        Rectangle r = new Rectangle(x[0], y0, x[1] - x[0], y1 - y0);
        Rectangle area = new Rectangle(panel.left(), panel.top(), panel.screenWidth(), panel.screenHeight());
        return area.contains(r) && !panel.overlapsHud(r);
    }

    // The screen y of bubble `b`'s sprite top.
    private int bubbleTop(GameContext ctx, int b) {
        int[] screen = ctx.panel().spriteGridCoordsToPanelCoords(ctx.camera(), gridX, gridY, gridZ);
        return screen[1] + GamePanel.px(b == DOWN ? DOWN_Y_OFFSET : yOffset);
    }

    // The screen x of the left cap's piece for bubble `b` with a center `w` screen px
    // wide. The tail tip is at the tile's x plus xOffset (upward) or DOWN_X_OFFSET
    // (downward); the cap with the tail stays there and the bubble opens away from it.
    private int leftCapX(GameContext ctx, int b, int w) {
        int[] screen = ctx.panel().spriteGridCoordsToPanelCoords(ctx.camera(), gridX, gridY, gridZ);
        int tailX = screen[0] + GamePanel.px((b == DOWN ? DOWN_X_OFFSET : xOffset) + LEFT_OPEN_TAIL);
        return b == UP_LEFT ? tailX - GamePanel.px(LEFT_OPEN_TAIL) - w - GamePanel.spriteSpan(32)
                : tailX - GamePanel.px(RIGHT_OPEN_TAIL);
    }

    // The screen x of bubble `b`'s leftmost and (exclusive) rightmost border pixels.
    private int[] bubbleEdges(GameContext ctx, int b, int w) {
        int x = leftCapX(ctx, b, w);
        return new int[] {x + GamePanel.px(LEFT_CAP_EDGE),
                x + 2 * GamePanel.spriteSpan(32) + w + GamePanel.px(RIGHT_CAP_EDGE + 1)};
    }

    // Starts the bubble lerping from wherever it is now to `width` (sprite px).
    private void lerpTo(double width) {
        fromWidth = currentWidth();
        toWidth = width;
        lerpT = fromWidth == toWidth ? 1 : 0;
    }

    // The center's width right now, eased so the cap decelerates as it arrives.
    private double currentWidth() {
        double t = 1 - (1 - lerpT) * (1 - lerpT); // ease-out
        return fromWidth + (toWidth - fromWidth) * t;
    }

    // The lines of message `index` (split on "\n").
    private String[] lines(int index) {
        return text.get(index).split("\n", -1);
    }

    // The font for `numLines` lines at the current draw scale: LINE_HEIGHT sprite px per
    // line, or smaller if that many lines wouldn't fit in the text area. A line's capitals
    // are about half its height tall, so n lines take (n - 0.5) line heights of ink, plus
    // a pixel for descenders.
    private Font font(GameContext ctx, int numLines) {
        int n = Math.max(1, numLines);
        int fit = (int) Math.floor((TEXT_AREA_HEIGHT - 1) / (n - 0.5));
        return sizedFont(ctx, Math.max(1, Math.min(LINE_HEIGHT, fit)));
    }

    // The UI font at `size` sprite px.
    private Font sizedFont(GameContext ctx, int size) {
        Font base = ctx.panel().getUIFont();
        if (base == null) {
            base = ctx.panel().getFont();
        }
        return base.deriveFont(Font.PLAIN, (float) (size * GamePanel.drawScale));
    }

    // The hint's width, in sprite px.
    private double hintWidth(GameContext ctx) {
        FontMetrics fm = ctx.panel().getFontMetrics(sizedFont(ctx, HINT_SIZE));
        return fm.stringWidth(HINT) / (double) GamePanel.drawScale;
    }

    // The widest line of message `index`, in sprite px.
    private double textWidth(GameContext ctx, int index) {
        String[] ls = lines(index);
        FontMetrics fm = ctx.panel().getFontMetrics(font(ctx, ls.length));
        int widest = 0;
        for (String l : ls) {
            widest = Math.max(widest, fm.stringWidth(l));
        }
        return widest / (double) GamePanel.drawScale;
    }

    // The bubble is drawn by GamePanel after the whole world (see drawBubble), not in
    // the world's depth order.
    @Override
    public void draw(Graphics g, GameContext ctx) {
    }

    /**
     * Draws the speech bubble, if showing. A preview the player has seen before (the
     * collapsed bubble with its "E" prompt) is drawn at SEEN_ALPHA; once opened with E it
     * is fully opaque again, and fades back only once it has shrunk to the preview.
     * Called after the world has been drawn.
     */
    public void drawBubble(Graphics g, GameContext ctx) {
        if (state == State.HIDDEN) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (seen && showsPreview()) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, SEEN_ALPHA));
            }
            drawBubbleBody(g2, ctx);
        } finally {
            g2.dispose();
        }
    }

    // True while the bubble is the collapsed preview with its "E" prompt: in PREVIEW and
    // finished shrinking back from an opened message.
    private boolean showsPreview() {
        return state == State.PREVIEW && toWidth == 0 && lerpT >= 1;
    }

    // Draws the bubble and its text with whatever composite `g` already has.
    private void drawBubbleBody(Graphics g, GameContext ctx) {
        double s = GamePanel.drawScale;
        int piece = GamePanel.spriteSpan(32);
        int top = bubbleTop(ctx, bubble);

        // Left cap, stretched center, right cap; the cap with the tail stays at the tile.
        int w = (int) Math.round(currentWidth() * s);
        int d = bubble;
        int centerX = leftCapX(ctx, bubble, w) + piece;
        int rightX = centerX + w;
        g.drawImage(left[d], centerX - piece, top, piece, piece, ctx.panel());
        if (w > 0) {
            g.drawImage(center[d], centerX, top, rightX, top + piece, 0, 0, 32, 32, ctx.panel());
        }
        g.drawImage(right[d], rightX, top, piece, piece, ctx.panel());

        int insideLeft = centerX - GamePanel.px(LEFT_CAP_INSIDE);
        int insideRight = rightX + GamePanel.px(RIGHT_CAP_INSIDE);
        if (state == State.TEXT) {
            drawLines(g, ctx, lines(page), insideLeft, insideRight, top, INTERIOR_TOP, TEXT_AREA_HEIGHT);
            drawHint(g, ctx, insideRight, top);
        } else if (state == State.PREVIEW && w == 0) {
            drawLines(g, ctx, new String[] {"E"}, insideLeft, insideRight, top, INTERIOR_TOP, INTERIOR_HEIGHT);
        }
    }

    // Draws the "E for next" hint right-aligned in the bubble's bottom-right corner,
    // snapped to whole sprite pixels like the message text.
    private void drawHint(Graphics g, GameContext ctx, int insideRight, int top) {
        Graphics2D g2 = (Graphics2D) g;
        double s = GamePanel.drawScale;
        Font f = sizedFont(ctx, HINT_SIZE);
        Rectangle2D ink = f.createGlyphVector(g2.getFontRenderContext(), HINT).getVisualBounds();
        double x = insideRight - HINT_MARGIN * s - ink.getMaxX();
        double y = top + HINT_INK_BOTTOM * s - ink.getMaxY();
        int px = insideRight - (int) Math.round(Math.ceil((insideRight - x) / s) * s);
        int py = top + (int) Math.round(Math.floor((y - top) / s) * s);

        Font prevFont = g.getFont();
        Color prevColor = g.getColor();
        g.setFont(f);
        g.setColor(HINT_COLOR);
        g.drawString(HINT, px, py);
        g.setFont(prevFont);
        g.setColor(prevColor);
    }

    // Draws `ls` centered in the bubble body whose inside spans insideLeft..insideRight
    // (screen px) and whose sprite top is at `top`, within the `areaHeight` sprite rows
    // starting at row `areaTop`. Centering uses each line's visible
    // pixels (not the font's ascent/descent, which include empty space): every line is
    // centered horizontally, and the block of lines vertically. Positions snap to whole
    // sprite pixels so the text lines up with the bubble's pixel grid.
    private void drawLines(Graphics g, GameContext ctx, String[] ls, int insideLeft, int insideRight, int top,
            int areaTop, int areaHeight) {
        Graphics2D g2 = (Graphics2D) g;
        double s = GamePanel.drawScale;
        Font f = font(ctx, ls.length);
        FontRenderContext frc = g2.getFontRenderContext();
        int lineH = f.getSize();

        // Ink bounds of each line relative to its own baseline, and of the whole block
        // relative to the first line's baseline.
        Rectangle2D[] ink = new Rectangle2D[ls.length];
        double inkTop = Double.POSITIVE_INFINITY;
        double inkBottom = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < ls.length; i++) {
            ink[i] = f.createGlyphVector(frc, ls[i]).getVisualBounds();
            if (!ink[i].isEmpty()) {
                inkTop = Math.min(inkTop, i * lineH + ink[i].getY());
                inkBottom = Math.max(inkBottom, i * lineH + ink[i].getMaxY());
            }
        }
        if (inkTop > inkBottom) {
            return; // nothing visible (blank message)
        }
        double midY = top + (areaTop + areaHeight / 2.0) * s;
        double midX = (insideLeft + insideRight) / 2.0;
        double firstBaseline = midY - (inkTop + inkBottom) / 2;

        Font prevFont = g.getFont();
        Color prevColor = g.getColor();
        g.setFont(f);
        g.setColor(Color.BLACK);
        for (int i = 0; i < ls.length; i++) {
            if (ink[i].isEmpty()) {
                continue;
            }
            double x = midX - (ink[i].getX() + ink[i].getWidth() / 2);
            double y = firstBaseline + i * lineH;
            int px = insideLeft + (int) Math.round(Math.round((x - insideLeft) / s) * s);
            int py = top + (int) Math.round(Math.round((y - top) / s) * s);
            g.drawString(ls[i], px, py);
        }
        g.setFont(prevFont);
        g.setColor(prevColor);
    }
}
