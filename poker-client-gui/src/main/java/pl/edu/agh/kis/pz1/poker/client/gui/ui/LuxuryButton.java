package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JButton;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;

/**
 * Nowoczesny, w pełni rysowany w Java2D przycisk z zaokrąglonymi rogami, gradientem,
 * obsługą stanu hover/press oraz opcjonalnym podtytułem (np. kwotą dopłaty).
 */
public final class LuxuryButton extends JButton {

    /**
     * Wariant kolorystyczny przycisku.
     */
    public enum Variant {
        GOLD,
        EMERALD,
        CRIMSON,
        SAPPHIRE,
        GLASS,
        GHOST
    }

    private Variant variant;
    private String subtitle;
    private boolean hovered;
    private boolean pressed;

    /**
     * Tworzy przycisk o zadanej etykiecie i wariancie stylistycznym.
     *
     * @param text główna etykieta przycisku
     * @param variant wariant kolorystyczny
     */
    public LuxuryButton(String text, Variant variant) {
        this(text, null, variant);
    }

    /**
     * Tworzy przycisk z główną etykietą oraz dodatkowym podtytułem (np. {@code +20}).
     *
     * @param text główna etykieta przycisku
     * @param subtitle podtytuł wyświetlany mniejszym fontem (lub {@code null})
     * @param variant wariant kolorystyczny
     */
    public LuxuryButton(String text, String subtitle, Variant variant) {
        super(text);
        this.subtitle = subtitle;
        this.variant = variant;
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setFont(PokerTheme.uiFont(Font.BOLD, 13f));
        setPreferredSize(new Dimension(132, 46));

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                hovered = true;
                repaint();
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hovered = false;
                pressed = false;
                repaint();
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (isEnabled()) {
                    pressed = true;
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                pressed = false;
                repaint();
            }
        });
    }

    /**
     * Aktualizuje podtytuł przycisku i odświeża jego wygląd.
     *
     * @param subtitle nowy podtytuł (lub {@code null})
     */
    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
        repaint();
    }

    /**
     * Zmienia wariant kolorystyczny przycisku.
     *
     * @param variant nowy wariant
     */
    public void setVariant(Variant variant) {
        this.variant = variant;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        PokerTheme.applyHighQualityHints(g2);

        int w = getWidth();
        int h = getHeight();
        double yOffset = pressed && isEnabled() ? 1.0 : 0.0;
        RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1 + yOffset, w - 2, h - 2 - yOffset, 12, 12);

        Color top;
        Color bottom;
        Color border;
        Color fg;

        if (!isEnabled()) {
            top = new Color(30, 38, 54, 140);
            bottom = new Color(22, 28, 42, 140);
            border = new Color(255, 255, 255, 20);
            fg = new Color(112, 124, 146);
        } else {
            switch (variant) {
                case GOLD -> {
                    top = hovered ? new Color(248, 214, 108) : new Color(234, 194, 78);
                    bottom = hovered ? new Color(204, 158, 40) : new Color(178, 134, 28);
                    border = PokerTheme.GOLD_LIGHT;
                    fg = new Color(20, 16, 8);
                }
                case EMERALD -> {
                    top = hovered ? new Color(26, 204, 145) : PokerTheme.EMERALD;
                    bottom = hovered ? new Color(12, 145, 102) : PokerTheme.EMERALD_DARK;
                    border = new Color(110, 231, 183, 180);
                    fg = Color.WHITE;
                }
                case CRIMSON -> {
                    top = hovered ? new Color(240, 62, 92) : PokerTheme.CRIMSON;
                    bottom = hovered ? new Color(176, 30, 56) : PokerTheme.CRIMSON_DARK;
                    border = new Color(253, 164, 175, 150);
                    fg = Color.WHITE;
                }
                case SAPPHIRE -> {
                    top = hovered ? new Color(78, 150, 255) : PokerTheme.SAPPHIRE;
                    bottom = hovered ? new Color(42, 98, 200) : PokerTheme.SAPPHIRE_DARK;
                    border = new Color(147, 197, 253, 165);
                    fg = Color.WHITE;
                }
                case GLASS -> {
                    top = hovered ? new Color(40, 52, 76, 225) : new Color(26, 36, 56, 215);
                    bottom = hovered ? new Color(28, 38, 58, 225) : new Color(18, 26, 42, 215);
                    border = hovered ? PokerTheme.BORDER_GOLD_SOFT : PokerTheme.BORDER_SUBTLE;
                    fg = PokerTheme.TEXT_PRIMARY;
                }
                case GHOST -> {
                    top = hovered ? new Color(255, 255, 255, 22) : new Color(255, 255, 255, 8);
                    bottom = top;
                    border = hovered ? PokerTheme.BORDER_GOLD_SOFT : new Color(255, 255, 255, 24);
                    fg = hovered ? PokerTheme.TEXT_PRIMARY : PokerTheme.TEXT_SECONDARY;
                }
                default -> {
                    top = PokerTheme.BG_ELEVATED;
                    bottom = PokerTheme.BG_DEEP;
                    border = PokerTheme.BORDER_SUBTLE;
                    fg = PokerTheme.TEXT_PRIMARY;
                }
            }
        }

        g2.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
        g2.fill(shape);

        // Delikatny połysk na górnej krawędzi
        if (isEnabled() && variant != Variant.GHOST) {
            g2.setColor(new Color(255, 255, 255, variant == Variant.GOLD ? 65 : 32));
            g2.fill(new RoundRectangle2D.Double(2, 2 + yOffset, w - 4, (h - 4) * 0.42, 10, 10));
        }

        g2.setStroke(new BasicStroke(1.2f));
        g2.setColor(border);
        g2.draw(shape);

        g2.setColor(fg);
        String label = getText() == null ? "" : getText();
        if (subtitle != null && !subtitle.isBlank()) {
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int labelW = fm.stringWidth(label);
            g2.drawString(label, (w - labelW) / 2, (int) (h * 0.46 + yOffset));

            g2.setFont(PokerTheme.monoFont(Font.BOLD, 11f));
            g2.setColor(isEnabled()
                    ? new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 215)
                    : fg);
            FontMetrics sfm = g2.getFontMetrics();
            int subW = sfm.stringWidth(subtitle);
            g2.drawString(subtitle, (w - subW) / 2, (int) (h * 0.78 + yOffset));
        } else {
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            int labelW = fm.stringWidth(label);
            int labelY = (h - fm.getHeight()) / 2 + fm.getAscent() + (int) yOffset;
            g2.drawString(label, (w - labelW) / 2, labelY);
        }

        g2.dispose();
    }
}
