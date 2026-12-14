package pl.edu.agh.kis.pz1.poker.client.gui.theme;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Paleta kolorów, typografia i ustawienia wysokiej jakości renderingu Java2D
 * w stylu nowoczesnego kasyna (ciemny obsydian, szampańskie złoto i szmaragdowe sukno).
 */
public final class PokerTheme {

    public static final Color BG_DEEP = new Color(8, 12, 20);
    public static final Color BG_ELEVATED = new Color(15, 22, 36);
    public static final Color BG_CARD_PANEL = new Color(18, 26, 42, 232);
    public static final Color BG_GLASS = new Color(14, 20, 33, 215);
    public static final Color BG_INPUT = new Color(11, 17, 29);

    public static final Color BORDER_SUBTLE = new Color(255, 255, 255, 28);
    public static final Color BORDER_GOLD_SOFT = new Color(212, 175, 55, 95);
    public static final Color BORDER_GOLD_BRIGHT = new Color(243, 213, 118, 220);

    public static final Color GOLD = new Color(224, 184, 72);
    public static final Color GOLD_LIGHT = new Color(250, 226, 145);
    public static final Color GOLD_DARK = new Color(152, 114, 24);

    public static final Color FELT_CENTER = new Color(20, 102, 68);
    public static final Color FELT_MID = new Color(13, 72, 48);
    public static final Color FELT_EDGE = new Color(7, 42, 28);

    public static final Color RAIL_OUTER = new Color(34, 21, 16);
    public static final Color RAIL_HIGHLIGHT = new Color(76, 48, 36);
    public static final Color RAIL_INNER = new Color(20, 12, 9);

    public static final Color TEXT_PRIMARY = new Color(244, 247, 252);
    public static final Color TEXT_SECONDARY = new Color(158, 172, 194);
    public static final Color TEXT_MUTED = new Color(108, 122, 144);

    public static final Color EMERALD = new Color(16, 185, 129);
    public static final Color EMERALD_DARK = new Color(6, 122, 86);
    public static final Color CRIMSON = new Color(225, 45, 72);
    public static final Color CRIMSON_DARK = new Color(150, 22, 45);
    public static final Color SAPPHIRE = new Color(56, 132, 244);
    public static final Color SAPPHIRE_DARK = new Color(31, 82, 174);
    public static final Color CYAN_GLOW = new Color(56, 217, 245);
    public static final Color AMBER = new Color(245, 158, 11);

    public static final Color CARD_RED = new Color(204, 28, 44);
    public static final Color CARD_BLACK = new Color(20, 24, 34);

    public static final Color[] SEAT_AVATAR_COLORS = {
            new Color(59, 130, 246),
            new Color(168, 85, 247),
            new Color(236, 72, 153),
            new Color(20, 184, 166)
    };

    private static final String UI_FONT_FAMILY = resolveFontFamily(
            "SF Pro Display", "Segoe UI", "Inter", "Helvetica Neue", Font.SANS_SERIF);
    private static final String MONO_FONT_FAMILY = resolveFontFamily(
            "SF Mono", "JetBrains Mono", "Consolas", "Menlo", Font.MONOSPACED);

    private PokerTheme() {
    }

    /**
     * Zwraca font interfejsu użytkownika o zadanym stylu i rozmiarze.
     *
     * @param style styl fontu ({@link Font#PLAIN}, {@link Font#BOLD})
     * @param size rozmiar w punktach
     * @return obiekt {@link Font}
     */
    public static Font uiFont(int style, float size) {
        return new Font(UI_FONT_FAMILY, style, Math.round(size)).deriveFont(size);
    }

    /**
     * Zwraca font o stałej szerokości znaków (do liczb, sald i logów protokołu).
     *
     * @param style styl fontu
     * @param size rozmiar w punktach
     * @return obiekt {@link Font}
     */
    public static Font monoFont(int style, float size) {
        return new Font(MONO_FONT_FAMILY, style, Math.round(size)).deriveFont(size);
    }

    /**
     * Włącza najwyższą jakość wygładzania krawędzi, tekstu i skalowania w {@link Graphics2D}.
     *
     * @param g2 kontekst graficzny
     */
    public static void applyHighQualityHints(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    }

    private static String resolveFontFamily(String... candidates) {
        try {
            Set<String> available = Arrays.stream(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
                    .collect(Collectors.toSet());
            for (String candidate : candidates) {
                if (available.contains(candidate)) {
                    return candidate;
                }
            }
        } catch (RuntimeException ignored) {
            // Środowisko headless lub brak dostępu do listy fontów
        }
        return candidates[candidates.length - 1];
    }
}
