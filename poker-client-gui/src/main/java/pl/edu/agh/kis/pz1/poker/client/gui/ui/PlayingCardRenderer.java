package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Rank;
import pl.edu.agh.kis.pz1.poker.model.card.Suit;

/**
 * Wektorowy renderer kart do gry oraz stosów żetonów kasynowych w Java2D.
 * Wszystkie symbole kolorów (pik, kier, karo, trefl) rysowane są jako czyste ścieżki {@link Path2D},
 * zapewniając idealną ostrość w dowolnej rozdzielczości i na ekranach HiDPI/Retina.
 */
public final class PlayingCardRenderer {

    private PlayingCardRenderer() {
    }

    /**
     * Rysuje kartę awersem (odkrytą) w zadanym prostokącie.
     *
     * @param g2 kontekst graficzny
     * @param card karta do narysowania
     * @param x współrzędna X lewego górnego rogu
     * @param y współrzędna Y lewego górnego rogu
     * @param w szerokość karty
     * @param h wysokość karty
     * @param selected czy karta jest zaznaczona do wymiany
     * @param hovered czy kursor znajduje się nad kartą
     */
    public static void drawCardFace(
            Graphics2D g2,
            Card card,
            double x,
            double y,
            double w,
            double h,
            boolean selected,
            boolean hovered) {
        double arc = Math.max(8, w * 0.12);
        RoundRectangle2D body = new RoundRectangle2D.Double(x, y, w, h, arc, arc);

        // Miękki cień pod kartą
        g2.setColor(new Color(0, 0, 0, selected ? 135 : 95));
        g2.fill(new RoundRectangle2D.Double(x + 3, y + (selected ? 10 : 6), w, h, arc, arc));

        // Poświata dla karty zaznaczonej do wymiany lub podświetlonej
        if (selected) {
            g2.setColor(new Color(56, 217, 245, 70));
            g2.setStroke(new BasicStroke(7f));
            g2.draw(new RoundRectangle2D.Double(x - 1, y - 1, w + 2, h + 2, arc + 2, arc + 2));
        } else if (hovered) {
            g2.setColor(new Color(243, 213, 118, 55));
            g2.setStroke(new BasicStroke(4f));
            g2.draw(new RoundRectangle2D.Double(x - 1, y - 1, w + 2, h + 2, arc + 2, arc + 2));
        }

        // Papier karty z delikatnym perłowym gradientem
        GradientPaint cardGrad = new GradientPaint(
                (float) x, (float) y, new Color(255, 255, 255),
                (float) x, (float) (y + h), new Color(238, 241, 247));
        g2.setPaint(cardGrad);
        g2.fill(body);

        // Subtelna ramka wewnętrzna
        g2.setStroke(new BasicStroke(selected ? 2.2f : 1.1f));
        g2.setColor(selected ? PokerTheme.CYAN_GLOW : new Color(196, 204, 218));
        g2.draw(body);

        Color ink = isRed(card.getSuit()) ? PokerTheme.CARD_RED : PokerTheme.CARD_BLACK;
        String rankLabel = rankDisplay(card.getRank());

        // Lewy górny indeks (ranga + mały symbol koloru)
        float cornerFontSize = (float) Math.max(11, w * 0.23);
        Font rankFont = PokerTheme.uiFont(Font.BOLD, cornerFontSize);
        g2.setFont(rankFont);
        g2.setColor(ink);
        FontMetrics fm = g2.getFontMetrics();
        double padX = w * 0.11;
        double padY = h * 0.08 + fm.getAscent();
        g2.drawString(rankLabel, (float) (x + padX), (float) (y + padY));

        double smallSuitSize = w * 0.15;
        double rankCenterX = x + padX + fm.stringWidth(rankLabel) * 0.5;
        drawSuit(g2, card.getSuit(), rankCenterX, y + padY + smallSuitSize * 0.85, smallSuitSize, ink);

        // Prawy dolny odwrócony indeks
        AffineTransform saved = g2.getTransform();
        g2.rotate(Math.PI, x + w * 0.5, y + h * 0.5);
        g2.setFont(rankFont);
        g2.setColor(ink);
        g2.drawString(rankLabel, (float) (x + padX), (float) (y + padY));
        drawSuit(g2, card.getSuit(), rankCenterX, y + padY + smallSuitSize * 0.85, smallSuitSize, ink);
        g2.setTransform(saved);

        // Centralny emblemat (medalion figury lub duży symbol koloru)
        double centerX = x + w * 0.5;
        double centerY = y + h * 0.52;
        if (isCourtOrAce(card.getRank())) {
            double frameW = w * 0.56;
            double frameH = h * 0.50;
            RoundRectangle2D inner = new RoundRectangle2D.Double(
                    centerX - frameW * 0.5, centerY - frameH * 0.5, frameW, frameH, 6, 6);
            g2.setColor(new Color(212, 175, 55, 28));
            g2.fill(inner);
            g2.setColor(new Color(212, 175, 55, 130));
            g2.setStroke(new BasicStroke(1.0f));
            g2.draw(inner);

            drawSuit(g2, card.getSuit(), centerX, centerY, w * 0.36, ink);
            if (card.getRank() != Rank.ACE) {
                Font courtFont = PokerTheme.uiFont(Font.BOLD, (float) (w * 0.16));
                g2.setFont(courtFont);
                g2.setColor(new Color(255, 255, 255, 225));
                FontMetrics cfm = g2.getFontMetrics();
                String letter = rankLabel;
                g2.drawString(letter,
                        (float) (centerX - cfm.stringWidth(letter) * 0.5),
                        (float) (centerY + cfm.getAscent() * 0.35));
            }
        } else {
            drawSuit(g2, card.getSuit(), centerX, centerY, w * 0.34, ink);
        }

        // Etykieta "WYMIEŃ" na górze karty zaznaczonej w fazie DRAW
        if (selected) {
            double pillW = Math.min(w * 0.86, 76);
            double pillH = 20;
            double pillX = x + (w - pillW) * 0.5;
            double pillY = y - pillH * 0.55;
            RoundRectangle2D pill = new RoundRectangle2D.Double(pillX, pillY, pillW, pillH, 10, 10);
            g2.setColor(new Color(10, 28, 44, 240));
            g2.fill(pill);
            g2.setColor(PokerTheme.CYAN_GLOW);
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(pill);

            g2.setFont(PokerTheme.uiFont(Font.BOLD, 10f));
            FontMetrics pfm = g2.getFontMetrics();
            String tag = "WYMIEŃ";
            g2.drawString(tag,
                    (float) (pillX + (pillW - pfm.stringWidth(tag)) * 0.5),
                    (float) (pillY + (pillH + pfm.getAscent()) * 0.5 - 1.5));
        }
    }

    /**
     * Rysuje rewers karty (ozdobny wzór kasynowy ze złotym obramowaniem).
     *
     * @param g2 kontekst graficzny
     * @param x współrzędna X
     * @param y współrzędna Y
     * @param w szerokość karty
     * @param h wysokość karty
     */
    public static void drawCardBack(Graphics2D g2, double x, double y, double w, double h) {
        double arc = Math.max(6, w * 0.12);
        RoundRectangle2D body = new RoundRectangle2D.Double(x, y, w, h, arc, arc);

        g2.setColor(new Color(0, 0, 0, 85));
        g2.fill(new RoundRectangle2D.Double(x + 2, y + 4, w, h, arc, arc));

        // Biała obwódka zewnętrzna
        g2.setColor(new Color(242, 244, 248));
        g2.fill(body);

        // Wewnętrzne burgundowo-granatowe tło
        double inset = Math.max(3, w * 0.065);
        RoundRectangle2D inner = new RoundRectangle2D.Double(
                x + inset, y + inset, w - inset * 2, h - inset * 2, arc * 0.7, arc * 0.7);
        GradientPaint backGrad = new GradientPaint(
                (float) x, (float) y, new Color(116, 18, 36),
                (float) (x + w), (float) (y + h), new Color(62, 10, 22));
        g2.setPaint(backGrad);
        g2.fill(inner);

        // Złota krata rombowa wewnątrz rewersu
        Shape oldClip = g2.getClip();
        g2.clip(inner);
        g2.setColor(new Color(224, 184, 72, 55));
        g2.setStroke(new BasicStroke(0.9f));
        double step = Math.max(6, w * 0.16);
        for (double d = -h; d < w + h; d += step) {
            g2.drawLine((int) (x + d), (int) y, (int) (x + d + h), (int) (y + h));
            g2.drawLine((int) (x + d), (int) (y + h), (int) (x + d + h), (int) y);
        }
        g2.setClip(oldClip);

        // Złota ramka i centralny romb
        g2.setColor(PokerTheme.GOLD);
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(inner);

        double cx = x + w * 0.5;
        double cy = y + h * 0.5;
        double r = w * 0.16;
        Path2D diamond = new Path2D.Double();
        diamond.moveTo(cx, cy - r * 1.2);
        diamond.lineTo(cx + r, cy);
        diamond.lineTo(cx, cy + r * 1.2);
        diamond.lineTo(cx - r, cy);
        diamond.closePath();
        g2.setColor(new Color(224, 184, 72, 190));
        g2.fill(diamond);
    }

    /**
     * Rysuje 3D stos żetonów kasynowych reprezentujący pulę na środku stołu.
     *
     * @param g2 kontekst graficzny
     * @param cx środek stosu X
     * @param cy podstawa stosu Y
     * @param amount wartość puli (determinuje liczbę żetonów w stosie)
     */
    public static void drawChipStack(Graphics2D g2, double cx, double cy, int amount) {
        if (amount <= 0) {
            return;
        }
        int chips = Math.max(2, Math.min(9, 2 + amount / 30));
        Color[] palette = {
                new Color(205, 38, 58),
                new Color(28, 128, 88),
                new Color(38, 96, 196),
                new Color(212, 168, 52)
        };
        double chipW = 30;
        double chipH = 11;

        for (int i = 0; i < chips; i++) {
            double y = cy - i * 3.8;
            Color main = palette[(i / 2) % palette.length];
            Color dark = main.darker();

            // Cień podstawy
            if (i == 0) {
                g2.setColor(new Color(0, 0, 0, 100));
                g2.fill(new Ellipse2D.Double(cx - chipW * 0.55, y + 3, chipW * 1.1, chipH * 1.05));
            }
            // Krawędź boczna żetonu
            g2.setColor(dark);
            g2.fill(new Ellipse2D.Double(cx - chipW * 0.5, y + 2.6, chipW, chipH));
            // Górna powierzchnia żetonu
            g2.setColor(main);
            g2.fill(new Ellipse2D.Double(cx - chipW * 0.5, y, chipW, chipH));
            // Białe znaczniki na obwodzie
            g2.setColor(new Color(255, 255, 255, 210));
            g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f,
                    new float[]{3.5f, 4.5f}, 0f));
            g2.draw(new Ellipse2D.Double(cx - chipW * 0.44, y + 1.0, chipW * 0.88, chipH - 2.0));
            // Wewnętrzne złote kółko
            g2.setStroke(new BasicStroke(0.9f));
            g2.setColor(new Color(255, 240, 180, 170));
            g2.draw(new Ellipse2D.Double(cx - chipW * 0.26, y + 2.4, chipW * 0.52, chipH - 4.8));
        }
    }

    /**
     * Rysuje pojedynczy wektorowy symbol koloru wyśrodkowany w {@code (cx, cy)}.
     *
     * @param g2 kontekst graficzny
     * @param suit kolor karty
     * @param cx środek X
     * @param cy środek Y
     * @param size przybliżona wysokość symbolu
     * @param color kolor wypełnienia
     */
    public static void drawSuit(Graphics2D g2, Suit suit, double cx, double cy, double size, Color color) {
        g2.setColor(color);
        double r = size * 0.5;
        Path2D path = new Path2D.Double();

        switch (suit) {
            case DIAMONDS -> {
                path.moveTo(cx, cy - r);
                path.lineTo(cx + r * 0.78, cy);
                path.lineTo(cx, cy + r);
                path.lineTo(cx - r * 0.78, cy);
                path.closePath();
                g2.fill(path);
            }
            case HEARTS -> {
                path.moveTo(cx, cy + r * 0.95);
                path.curveTo(cx - r * 1.15, cy + r * 0.15, cx - r * 1.15, cy - r * 0.95, cx, cy - r * 0.30);
                path.curveTo(cx + r * 1.15, cy - r * 0.95, cx + r * 1.15, cy + r * 0.15, cx, cy + r * 0.95);
                path.closePath();
                g2.fill(path);
            }
            case SPADES -> {
                path.moveTo(cx, cy - r * 0.98);
                path.curveTo(cx + r * 1.15, cy - r * 0.05, cx + r * 1.05, cy + r * 0.65, cx + r * 0.18, cy + r * 0.45);
                path.lineTo(cx + r * 0.34, cy + r * 0.95);
                path.lineTo(cx - r * 0.34, cy + r * 0.95);
                path.lineTo(cx - r * 0.18, cy + r * 0.45);
                path.curveTo(cx - r * 1.05, cy + r * 0.65, cx - r * 1.15, cy - r * 0.05, cx, cy - r * 0.98);
                path.closePath();
                g2.fill(path);
            }
            case CLUBS -> {
                double lobe = r * 0.44;
                g2.fill(new Ellipse2D.Double(cx - lobe, cy - r * 0.92, lobe * 2, lobe * 2));
                g2.fill(new Ellipse2D.Double(cx - r * 0.92, cy - lobe * 0.55, lobe * 2, lobe * 2));
                g2.fill(new Ellipse2D.Double(cx + r * 0.92 - lobe * 2, cy - lobe * 0.55, lobe * 2, lobe * 2));
                path.moveTo(cx, cy - r * 0.1);
                path.lineTo(cx + r * 0.34, cy + r * 0.95);
                path.lineTo(cx - r * 0.34, cy + r * 0.95);
                path.closePath();
                g2.fill(path);
            }
        }
    }

    private static boolean isRed(Suit suit) {
        return suit == Suit.HEARTS || suit == Suit.DIAMONDS;
    }

    private static boolean isCourtOrAce(Rank rank) {
        return rank == Rank.ACE || rank == Rank.KING || rank == Rank.QUEEN || rank == Rank.JACK;
    }

    private static String rankDisplay(Rank rank) {
        return rank == Rank.TEN ? "10" : rank.getCode();
    }
}
