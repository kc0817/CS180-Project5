package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;
import javax.swing.JButton;

/**
 * A text button drawn as a fixed plank from assets/misc/buttons.png instead of the
 * look-and-feel. The plank is one region of the sheet drawn at {@link #SCALE}x, and that
 * scaled size is the button's size; it never stretches. Every state (normal, hover,
 * pressed) shows the same image. The label is drawn in LABEL_COLOR on top, centered across, and
 * at {@link #labelCenterY} down (the middle by default).
 */
public class SpriteButton extends JButton {
    public static final String SHEET_PATH = "assets/misc/buttons.png";
    // Sheet pixels to screen pixels, matching the 3x apples on the level buttons.
    public static final int SCALE = 3;
    // The Home/Restart plank (top row of the sheet) and the level-button plank (second and
    // third rows; the bottom 16 px of that 64x64 area are empty and left out).
    public static final Rectangle HUD_PLANK = new Rectangle(0, 0, 64, 32);
    public static final Rectangle LEVEL_PLANK = new Rectangle(0, 32, 64, 48);
    // The title screen's sign behind "Hungry Hungry Deer" (fourth and fifth rows; the bottom
    // 16 px of that 64 px band are empty and left out).
    public static final Rectangle TITLE_SIGN = new Rectangle(0, 96, 256, 48);
    // Label color: a light tan that reads on the brown wood.
    public static final Color LABEL_COLOR = new Color(0xDCA67D);
    // Room left between the label and the plank's edge, in sheet pixels (border included).
    private static final int LABEL_PAD = 3;

    private static BufferedImage sheet;

    private final Rectangle src;

    public SpriteButton(String text, Rectangle src) {
        super(text);
        loadSheet();
        this.src = src;
        Dimension size = new Dimension(src.width * SCALE, src.height * SCALE);
        setPreferredSize(size);
        setMinimumSize(size);
        setMaximumSize(size);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setOpaque(false);
        setFocusable(false);
        setForeground(LABEL_COLOR);
    }

    private static synchronized void loadSheet() {
        if (sheet != null) {
            return;
        }
        try {
            sheet = ImageIO.read(new File(SHEET_PATH));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read button sheet: " + SHEET_PATH, e);
        }
    }

    /**
     * The largest size, in steps of 8 (so the pixel font stays crisp), at which every one
     * of {@code labels} fits inside {@code plank} at {@link #SCALE}x with LABEL_PAD to
     * spare on each side. Never below 8.
     */
    public static Font fitFont(Font base, Rectangle plank, String... labels) {
        return fitFont(base, plank, Integer.MAX_VALUE, labels);
    }

    // As fitFont above, but never larger than maxSize.
    public static Font fitFont(Font base, Rectangle plank, int maxSize, String... labels) {
        int maxW = (plank.width - 2 * LABEL_PAD) * SCALE;
        int maxH = (plank.height - 2 * LABEL_PAD) * SCALE;
        FontRenderContext frc = new FontRenderContext(null, false, false);
        for (int size = Math.min(maxH, maxSize) / 8 * 8; size > 8; size -= 8) {
            Font f = base.deriveFont((float) size);
            boolean fits = true;
            for (String label : labels) {
                Rectangle2D b = f.createGlyphVector(frc, label).getVisualBounds();
                if (b.getWidth() > maxW || b.getHeight() > maxH) {
                    fits = false;
                    break;
                }
            }
            if (fits) {
                return f;
            }
        }
        return base.deriveFont(8f);
    }

    // Where the label's vertical center sits, in px from the button's top.
    protected int labelCenterY() {
        return getHeight() / 2;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            drawPlank(g2, src, 0, 0);
            drawLabel(g2, getText(), getFont(), getForeground(), getWidth() / 2, labelCenterY());
        } finally {
            g2.dispose();
        }
    }

    /**
     * Draws plank {@code src} of the sheet at {@link #SCALE}x with its top-left at (x, y).
     * Also used for HUD elements that aren't buttons (the status labels).
     */
    public static void drawPlank(Graphics2D g, Rectangle src, int x, int y) {
        loadSheet();
        Object prev = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(sheet, x, y, x + src.width * SCALE, y + src.height * SCALE,
                src.x, src.y, src.x + src.width, src.y + src.height, null);
        if (prev != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, prev);
        }
    }

    /**
     * Draws {@code text} centered on (centerX, centerY), using its visible glyph bounds
     * (pixel fonts often carry extra ascent/descent that would throw plain FontMetrics
     * centering off). Returns its visible width in px.
     */
    public static int drawLabel(Graphics2D g, String text, Font font, Color color,
                                int centerX, int centerY) {
        Rectangle2D b = labelBounds(g, text, font);
        double tx = centerX - b.getWidth() / 2 - b.getX();
        double ty = centerY - b.getHeight() / 2 - b.getY();
        Font prevFont = g.getFont();
        Color prevColor = g.getColor();
        g.setFont(font);
        g.setColor(color);
        g.drawGlyphVector(font.createGlyphVector(g.getFontRenderContext(), text),
                Math.round(tx), Math.round(ty));
        g.setFont(prevFont);
        g.setColor(prevColor);
        return (int) Math.round(b.getWidth());
    }

    // The visible glyph bounds of `text` in `font`, relative to its baseline origin.
    public static Rectangle2D labelBounds(Graphics2D g, String text, Font font) {
        return font.createGlyphVector(g.getFontRenderContext(), text).getVisualBounds();
    }
}
