package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.JPanel;
import javax.swing.Timer;
import pl.edu.agh.kis.pz1.poker.client.gui.model.GuiGameState;
import pl.edu.agh.kis.pz1.poker.client.gui.model.PlayerView;
import pl.edu.agh.kis.pz1.poker.client.gui.model.PokerLabels;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Główna scena stołu pokerowego renderowana w 60 FPS za pomocą Java2D:
 * owalne szmaragdowe sukno ze skórzaną bandą i złotym rantem, miejsca przeciwników,
 * stos żetonów puli, animowane karty gracza z interaktywnym zaznaczaniem w fazie wymiany,
 * podgląd siły układu na żywo oraz pływające powiadomienia toast.
 */
public final class PokerTableCanvas extends JPanel {

    private final GuiGameState state;
    private final IntConsumer onHeroCardClicked;

    private final List<Rectangle> heroCardBounds = new ArrayList<>();
    private final double[] cardHoverLift = new double[5];
    private final double[] cardSelectLift = new double[5];
    private int hoveredCardIndex = -1;
    private double dealProgress = 1.0;
    private double pulsePhase = 0.0;

    private String toastMessage;
    private boolean toastError;
    private long toastExpireAtMs;

    private final Timer animationTimer;

    /**
     * Tworzy animowaną planszę stołu powiązaną ze stanem gry.
     *
     * @param state centralny model stanu GUI
     * @param onHeroCardClicked callback wywoływany po kliknięciu karty gracza (indeks {@code 0..4})
     */
    public PokerTableCanvas(GuiGameState state, IntConsumer onHeroCardClicked) {
        this.state = state;
        this.onHeroCardClicked = onHeroCardClicked;
        setOpaque(true);
        setBackground(PokerTheme.BG_DEEP);

        MouseAdapter mouseAdapter = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                updateHoveredCard(e.getPoint());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoveredCardIndex = -1;
                setCursor(Cursor.getDefaultCursor());
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int idx = findCardIndexAt(e.getPoint());
                if (idx >= 0) {
                    onHeroCardClicked.accept(idx);
                }
            }
        };
        addMouseMotionListener(mouseAdapter);
        addMouseListener(mouseAdapter);

        this.animationTimer = new Timer(16, e -> tickAnimations());
        this.animationTimer.start();
    }

    /**
     * Uruchamia płynną animację wejścia kart (rozdanie lub po wymianie).
     */
    public void triggerDealAnimation() {
        this.dealProgress = 0.0;
    }

    /**
     * Wyświetla pływające powiadomienie toast w górnej części stołu.
     *
     * @param message treść powiadomienia
     * @param isError {@code true} dla stylu błędu (karmazynowy), {@code false} dla informacyjnego (złoty)
     * @param durationMs czas wyświetlania w milisekundach
     */
    public void showToast(String message, boolean isError, long durationMs) {
        this.toastMessage = message;
        this.toastError = isError;
        this.toastExpireAtMs = System.currentTimeMillis() + durationMs;
        repaint();
    }

    /**
     * Zatrzymuje zegar animacji przy zamykaniu okna.
     */
    public void stopAnimations() {
        animationTimer.stop();
    }

    private void tickAnimations() {
        pulsePhase += 0.075;
        if (dealProgress < 1.0) {
            dealProgress = Math.min(1.0, dealProgress + 0.065);
        }
        for (int i = 0; i < 5; i++) {
            double targetHover = (i == hoveredCardIndex && state.getPhase() == GamePhase.DRAW && state.isMyTurn())
                    ? 10.0 : 0.0;
            cardHoverLift[i] += (targetHover - cardHoverLift[i]) * 0.28;

            double targetSelect = state.getSelectedDrawIndices().contains(i) ? 24.0 : 0.0;
            cardSelectLift[i] += (targetSelect - cardSelectLift[i]) * 0.28;
        }
        repaint();
    }

    private void updateHoveredCard(Point pt) {
        int idx = findCardIndexAt(pt);
        hoveredCardIndex = idx;
        boolean interactive = idx >= 0 && state.getPhase() == GamePhase.DRAW && state.isMyTurn();
        setCursor(interactive ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
    }

    private int findCardIndexAt(Point pt) {
        // Iteracja od końca, aby kliknięcie w nakładającą się kartę trafiało w wierzchnią
        for (int i = heroCardBounds.size() - 1; i >= 0; i--) {
            if (heroCardBounds.get(i).contains(pt)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        PokerTheme.applyHighQualityHints(g2);

        int w = getWidth();
        int h = getHeight();

        drawRoomBackdrop(g2, w, h);

        // Geometria owalnego stołu
        double tableW = Math.min(w * 0.78, 920);
        double tableH = Math.min(h * 0.62, 470);
        double cx = w * 0.5;
        double cy = h * 0.45;
        double tx = cx - tableW * 0.5;
        double ty = cy - tableH * 0.5;

        drawPokerTable(g2, tx, ty, tableW, tableH, cx, cy);
        drawCenterOverlay(g2, cx, cy, tableW, tableH);
        drawOpponentSeats(g2, cx, cy, tableW, tableH);
        drawHeroArea(g2, cx, cy, tableW, tableH, h);
        drawToastIfVisible(g2, w);

        g2.dispose();
    }

    private void drawRoomBackdrop(Graphics2D g2, int w, int h) {
        float radius = Math.max(w, h) * 0.75f;
        RadialGradientPaint bg = new RadialGradientPaint(
                new Point2D.Double(w * 0.5, h * 0.42),
                Math.max(10f, radius),
                new float[]{0.0f, 0.55f, 1.0f},
                new Color[]{new Color(18, 30, 46), new Color(10, 15, 25), new Color(5, 8, 14)});
        g2.setPaint(bg);
        g2.fillRect(0, 0, w, h);
    }

    private void drawPokerTable(
            Graphics2D g2,
            double tx,
            double ty,
            double tableW,
            double tableH,
            double cx,
            double cy) {
        double arc = tableH;

        // Miękki rozproszony cień stołu
        for (int i = 4; i >= 1; i--) {
            double pad = i * 6.0;
            g2.setColor(new Color(0, 0, 0, 26));
            g2.fill(new RoundRectangle2D.Double(
                    tx - pad, ty - pad + 14, tableW + pad * 2, tableH + pad * 2, arc + pad, arc + pad));
        }

        // Skórzana banda zewnętrzna (gradient ciemnego mahoniu)
        RoundRectangle2D outerRail = new RoundRectangle2D.Double(tx, ty, tableW, tableH, arc, arc);
        g2.setPaint(new GradientPaint(
                (float) cx, (float) ty, PokerTheme.RAIL_HIGHLIGHT,
                (float) cx, (float) (ty + tableH), PokerTheme.RAIL_INNER));
        g2.fill(outerRail);

        // Ciemny pas skóry
        double railThickness = 20;
        RoundRectangle2D midRail = new RoundRectangle2D.Double(
                tx + 4, ty + 4, tableW - 8, tableH - 8, arc - 8, arc - 8);
        g2.setPaint(new GradientPaint(
                (float) cx, (float) ty, PokerTheme.RAIL_OUTER,
                (float) cx, (float) (ty + tableH), PokerTheme.RAIL_INNER));
        g2.fill(midRail);

        // Złoty metaliczny pierścień wokół sukna
        RoundRectangle2D goldRing = new RoundRectangle2D.Double(
                tx + railThickness - 2, ty + railThickness - 2,
                tableW - (railThickness - 2) * 2, tableH - (railThickness - 2) * 2,
                arc - railThickness * 2, arc - railThickness * 2);
        g2.setPaint(new GradientPaint(
                (float) tx, (float) ty, PokerTheme.GOLD_LIGHT,
                (float) (tx + tableW), (float) (ty + tableH), PokerTheme.GOLD_DARK));
        g2.setStroke(new BasicStroke(2.6f));
        g2.draw(goldRing);

        // Szmaragdowe sukno z radialnym reflektorem
        RoundRectangle2D felt = new RoundRectangle2D.Double(
                tx + railThickness, ty + railThickness,
                tableW - railThickness * 2, tableH - railThickness * 2,
                arc - railThickness * 2, arc - railThickness * 2);
        RadialGradientPaint feltPaint = new RadialGradientPaint(
                new Point2D.Double(cx, cy - tableH * 0.08),
                (float) (tableW * 0.56),
                new float[]{0.0f, 0.65f, 1.0f},
                new Color[]{PokerTheme.FELT_CENTER, PokerTheme.FELT_MID, PokerTheme.FELT_EDGE});
        g2.setPaint(feltPaint);
        g2.fill(felt);

        // Wewnętrzna delikatna złota linia licytacji
        double betPad = railThickness + 24;
        RoundRectangle2D betLine = new RoundRectangle2D.Double(
                tx + betPad, ty + betPad,
                tableW - betPad * 2, tableH - betPad * 2,
                Math.max(40, arc - betPad * 2), Math.max(40, arc - betPad * 2));
        g2.setColor(new Color(224, 184, 72, 46));
        g2.setStroke(new BasicStroke(1.2f));
        g2.draw(betLine);
    }

    private void drawCenterOverlay(Graphics2D g2, double cx, double cy, double tableW, double tableH) {
        GamePhase phase = state.getPhase();
        if (phase == null) {
            return;
        }
        if (phase == GamePhase.LOBBY) {
            drawLobbyMedallion(g2, cx, cy);
            return;
        }
        if (phase == GamePhase.END) {
            drawEndBanner(g2, cx, cy);
            return;
        }

        // Aktywna gra: stos żetonów puli + karty wspólne (Hold'em) + licznik puli + informacje o rundzie
        List<Card> board = state.getCommunityCards();
        boolean hasBoard = !board.isEmpty();
        double potCenterY = hasBoard ? cy - 58 : cy - 12;
        PlayingCardRenderer.drawChipStack(g2, cx, potCenterY, state.getPot());

        // Pigułka PULA
        String potText = "PULA  " + state.getPot();
        g2.setFont(PokerTheme.monoFont(Font.BOLD, 17f));
        FontMetrics pfm = g2.getFontMetrics();
        double pillW = Math.max(150, pfm.stringWidth(potText) + 38);
        double pillH = 34;
        double pillY = hasBoard ? cy - 42 : cy + 8;
        RoundRectangle2D potPill = new RoundRectangle2D.Double(cx - pillW * 0.5, pillY, pillW, pillH, 17, 17);
        g2.setColor(new Color(9, 15, 24, 215));
        g2.fill(potPill);
        g2.setColor(PokerTheme.GOLD);
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(potPill);

        g2.setColor(PokerTheme.GOLD_LIGHT);
        g2.drawString(potText, (float) (cx - pfm.stringWidth(potText) * 0.5), (float) (pillY + 22));

        // Karty wspólne (Texas Hold'em: FLOP / TURN / RIVER)
        if (hasBoard) {
            double cw = 54;
            double ch = 76;
            double gap = 8;
            double totalBoardW = board.size() * cw + (board.size() - 1) * gap;
            double startX = cx - totalBoardW * 0.5;
            double boardY = cy + 2;
            for (int i = 0; i < board.size(); i++) {
                PlayingCardRenderer.drawCardFace(
                        g2, board.get(i), startX + i * (cw + gap), boardY, cw, ch, false, false);
            }
        }

        // Pasek szczegółów rundy (Zakład, Krok, Podbicia)
        double detailsY = hasBoard ? cy + 98 : cy + 62;
        if (GuiGameState.isBettingPhase(phase)) {
            String raisesInfo = state.getRaisesLeft() < 0
                    ? "No-Limit (bez limitu)"
                    : "Podbicia: " + state.getRaisesLeft() + "/3";
            String details = "Zakład: " + state.getCurrentBet()
                    + "   •   Min. krok: " + state.getBetStep()
                    + "   •   " + raisesInfo;
            g2.setFont(PokerTheme.uiFont(Font.PLAIN, 12f));
            FontMetrics dfm = g2.getFontMetrics();
            g2.setColor(new Color(220, 236, 228, 200));
            g2.drawString(details, (float) (cx - dfm.stringWidth(details) * 0.5), (float) detailsY);
        } else if (phase == GamePhase.DRAW) {
            String drawInfo = "FAZA WYMIANY KART  •  Limit wymiany: " + state.getMaxDraw();
            g2.setFont(PokerTheme.uiFont(Font.BOLD, 12f));
            FontMetrics dfm = g2.getFontMetrics();
            g2.setColor(PokerTheme.CYAN_GLOW);
            g2.drawString(drawInfo, (float) (cx - dfm.stringWidth(drawInfo) * 0.5), (float) detailsY);
        }
    }

    private void drawLobbyMedallion(Graphics2D g2, double cx, double cy) {
        double boxW = 350;
        double boxH = 128;
        RoundRectangle2D box = new RoundRectangle2D.Double(cx - boxW * 0.5, cy - boxH * 0.5, boxW, boxH, 18, 18);
        g2.setColor(new Color(10, 17, 28, 220));
        g2.fill(box);
        g2.setColor(PokerTheme.BORDER_GOLD_SOFT);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(box);

        g2.setFont(PokerTheme.uiFont(Font.BOLD, 17f));
        g2.setColor(PokerTheme.GOLD_LIGHT);
        String title = "STÓŁ " + (state.getGameId() != null ? state.getGameId().toUpperCase() : "-")
                + "  •  " + PokerLabels.variant(state.getVariant()).toUpperCase()
                + " (" + PokerLabels.bettingLimit(state.getBettingLimit()).toUpperCase() + ")";
        FontMetrics tfm = g2.getFontMetrics();
        g2.drawString(title, (float) (cx - tfm.stringWidth(title) * 0.5), (float) (cy - 26));

        g2.setFont(PokerTheme.monoFont(Font.PLAIN, 12f));
        g2.setColor(PokerTheme.TEXT_SECONDARY);
        String betPart = state.getBettingLimit() == BettingLimit.NO_LIMIT
                ? "Min bet: " + state.getSmallBet()
                : "Bet: " + state.getSmallBet() + "/" + state.getBigBet();
        String stakes = state.getVariant() == PokerVariant.TEXAS_HOLDEM
                ? "Blinds: " + Math.max(1, state.getSmallBet() / 2) + "/" + state.getSmallBet()
                        + "  |  " + betPart
                        + "  |  Min: " + state.getMinChips()
                : "Ante: " + state.getAnte()
                        + "  |  " + betPart
                        + "  |  Min: " + state.getMinChips()
                        + "  |  Draw: " + state.getMaxDraw();
        FontMetrics sfm = g2.getFontMetrics();
        g2.drawString(stakes, (float) (cx - sfm.stringWidth(stakes) * 0.5), (float) (cy + 2));

        String statusMsg;
        Color statusColor;
        if (state.canStartGame()) {
            statusMsg = "Komplet graczy! Kliknij ROZPOCZNIJ ROZDANIE na dole.";
            statusColor = PokerTheme.EMERALD;
        } else if (state.getPlayers().size() < state.getExpectedPlayers()) {
            int missing = state.getExpectedPlayers() - state.getPlayers().size();
            statusMsg = "Oczekiwanie na graczy (brakuje " + missing + ") — udostępnij ID: " + state.getGameId();
            statusColor = PokerTheme.TEXT_PRIMARY;
        } else {
            statusMsg = "Oczekiwanie aż inicjator (" + state.displayName(state.getInitiatorId()) + ") rozpocznie grę...";
            statusColor = PokerTheme.GOLD_LIGHT;
        }
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 12f));
        g2.setColor(statusColor);
        FontMetrics mfm = g2.getFontMetrics();
        g2.drawString(statusMsg, (float) (cx - mfm.stringWidth(statusMsg) * 0.5), (float) (cy + 34));
    }

    private void drawEndBanner(Graphics2D g2, double cx, double cy) {
        double boxW = 390;
        double boxH = 122;
        RoundRectangle2D box = new RoundRectangle2D.Double(cx - boxW * 0.5, cy - boxH * 0.5, boxW, boxH, 18, 18);
        g2.setColor(new Color(12, 18, 30, 236));
        g2.fill(box);
        g2.setColor(PokerTheme.GOLD);
        g2.setStroke(new BasicStroke(2.0f));
        g2.draw(box);

        String title = "FOLD".equals(state.getEndReason()) ? "WYGRANA PRZEZ PAS" : "SHOWDOWN — KONIEC ROZDANIA";
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 15f));
        g2.setColor(PokerTheme.GOLD_LIGHT);
        FontMetrics tfm = g2.getFontMetrics();
        g2.drawString(title, (float) (cx - tfm.stringWidth(title) * 0.5), (float) (cy - 28));

        StringBuilder winners = new StringBuilder();
        for (PlayerView pv : state.getPlayers()) {
            if (pv.payout() > 0) {
                if (!winners.isEmpty()) {
                    winners.append("   •   ");
                }
                winners.append(pv.name()).append(" +").append(pv.payout());
                if (pv.revealedCategory() != null) {
                    winners.append(" (").append(PokerLabels.handCategory(pv.revealedCategory())).append(")");
                }
            }
        }
        String winText = winners.isEmpty() ? "Rozdanie zakończone" : winners.toString();
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 16f));
        g2.setColor(PokerTheme.EMERALD);
        FontMetrics wfm = g2.getFontMetrics();
        g2.drawString(winText, (float) (cx - wfm.stringWidth(winText) * 0.5), (float) (cy + 8));

        String hint = "Możesz utworzyć nowy stół lub dołączyć do kolejnej gry z paska poniżej.";
        g2.setFont(PokerTheme.uiFont(Font.PLAIN, 12f));
        g2.setColor(PokerTheme.TEXT_SECONDARY);
        FontMetrics hfm = g2.getFontMetrics();
        g2.drawString(hint, (float) (cx - hfm.stringWidth(hint) * 0.5), (float) (cy + 38));
    }

    private void drawOpponentSeats(Graphics2D g2, double cx, double cy, double tableW, double tableH) {
        List<PlayerView> opponents = state.getOpponentsClockwise();
        if (opponents.isEmpty()) {
            return;
        }
        List<Point2D.Double> positions = computeOpponentPositions(opponents.size(), cx, cy, tableW, tableH);
        for (int i = 0; i < opponents.size(); i++) {
            PlayerView opp = opponents.get(i);
            Point2D.Double pos = positions.get(i);
            drawOpponentPod(g2, opp, pos.x, pos.y, i);
        }
    }

    private List<Point2D.Double> computeOpponentPositions(
            int count, double cx, double cy, double tableW, double tableH) {
        double topY = cy - tableH * 0.50 - 6;
        double sideY = cy - 10;
        double leftX = cx - tableW * 0.48;
        double rightX = cx + tableW * 0.48;

        return switch (count) {
            case 1 -> List.of(new Point2D.Double(cx, topY));
            case 2 -> List.of(
                    new Point2D.Double(cx - tableW * 0.27, topY + 12),
                    new Point2D.Double(cx + tableW * 0.27, topY + 12));
            default -> List.of(
                    new Point2D.Double(leftX, sideY),
                    new Point2D.Double(cx, topY),
                    new Point2D.Double(rightX, sideY));
        };
    }

    private void drawOpponentPod(Graphics2D g2, PlayerView player, double x, double y, int colorIdx) {
        boolean isTurn = player.id().equals(state.getCurrentTurnPlayerId());
        boolean isWinner = player.payout() > 0;
        boolean inPlay = state.getPhase() != null && state.getPhase() != GamePhase.LOBBY;

        // Karty przeciwnika nad kapsułą gracza (rewersy lub odkryte w SHOWDOWN)
        if (inPlay) {
            if (!player.revealedCards().isEmpty()) {
                double cw = 46;
                double ch = 66;
                double overlap = 26;
                double totalW = cw + overlap * (player.revealedCards().size() - 1);
                double startX = x - totalW * 0.5;
                double cardY = y - 62;
                for (int i = 0; i < player.revealedCards().size(); i++) {
                    PlayingCardRenderer.drawCardFace(
                            g2, player.revealedCards().get(i), startX + i * overlap, cardY, cw, ch, false, false);
                }
            } else if (!player.folded()) {
                int cardCount = state.getVariant() == PokerVariant.TEXAS_HOLDEM ? 2 : 5;
                double cw = 36;
                double ch = 52;
                double overlap = 14;
                double totalW = cw + overlap * (cardCount - 1);
                double startX = x - totalW * 0.5;
                double cardY = y - 48;
                for (int i = 0; i < cardCount; i++) {
                    PlayingCardRenderer.drawCardBack(g2, startX + i * overlap, cardY, cw, ch);
                }
            }
        }

        double podW = 192;
        double podH = 62;
        double px = x - podW * 0.5;
        double py = y - podH * 0.5 + 16;
        RoundRectangle2D pod = new RoundRectangle2D.Double(px, py, podW, podH, 16, 16);

        // Pulsacja złotej obwódki dla aktywnej tury
        if (isTurn) {
            float alpha = (float) (0.45 + 0.45 * Math.sin(pulsePhase));
            g2.setColor(new Color(243, 213, 118, Math.round(alpha * 170)));
            g2.setStroke(new BasicStroke(5.5f));
            g2.draw(new RoundRectangle2D.Double(px - 2, py - 2, podW + 4, podH + 4, 18, 18));
        }

        // Tło kapsuły
        g2.setColor(player.folded() ? new Color(18, 22, 32, 175) : PokerTheme.BG_CARD_PANEL);
        g2.fill(pod);

        Color borderColor = isWinner
                ? PokerTheme.EMERALD
                : (isTurn ? PokerTheme.GOLD_LIGHT : PokerTheme.BORDER_SUBTLE);
        g2.setColor(borderColor);
        g2.setStroke(new BasicStroke(isTurn || isWinner ? 2.0f : 1.1f));
        g2.draw(pod);

        // Okrągły awatar z monogramem
        double avSize = 38;
        double avX = px + 12;
        double avY = py + (podH - avSize) * 0.5;
        Color avColor = player.folded()
                ? new Color(70, 78, 92)
                : PokerTheme.SEAT_AVATAR_COLORS[colorIdx % PokerTheme.SEAT_AVATAR_COLORS.length];
        g2.setColor(avColor);
        g2.fill(new Ellipse2D.Double(avX, avY, avSize, avSize));

        String initial = player.name().substring(0, 1).toUpperCase();
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 16f));
        g2.setColor(Color.WHITE);
        FontMetrics ifm = g2.getFontMetrics();
        g2.drawString(initial,
                (float) (avX + (avSize - ifm.stringWidth(initial)) * 0.5),
                (float) (avY + (avSize + ifm.getAscent()) * 0.5 - 2));

        // Imię + ID
        double textX = avX + avSize + 10;
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 13.5f));
        g2.setColor(player.folded() ? PokerTheme.TEXT_MUTED : PokerTheme.TEXT_PRIMARY);
        String nameLabel = truncate(player.name(), 12) + " (" + player.id() + ")";
        g2.drawString(nameLabel, (float) textX, (float) (py + 25));

        // Żetony
        g2.setFont(PokerTheme.monoFont(Font.BOLD, 13f));
        g2.setColor(player.folded() ? PokerTheme.TEXT_MUTED : PokerTheme.GOLD_LIGHT);
        g2.drawString("◈ " + player.chips(), (float) textX, (float) (py + 46));

        // Odznaka akcji / statusu poniżej kapsuły
        String badge = null;
        Color badgeBg = new Color(24, 34, 52, 235);
        Color badgeFg = PokerTheme.TEXT_PRIMARY;

        if (isWinner) {
            badge = "★ WYGRANA +" + player.payout();
            badgeBg = new Color(8, 98, 68, 240);
            badgeFg = Color.WHITE;
        } else if (player.revealedCategory() != null) {
            badge = PokerLabels.handCategory(player.revealedCategory()).toUpperCase();
            badgeBg = new Color(36, 48, 72, 235);
            badgeFg = PokerTheme.GOLD_LIGHT;
        } else if (player.folded()) {
            badge = "PAS";
            badgeBg = new Color(115, 22, 38, 225);
            badgeFg = new Color(255, 200, 210);
        } else if (inPlay && player.chips() == 0) {
            badge = "ALL-IN";
            badgeBg = new Color(156, 78, 12, 235);
            badgeFg = PokerTheme.GOLD_LIGHT;
        } else if (player.lastAction() != null) {
            badge = player.lastAction();
            badgeBg = new Color(28, 42, 66, 235);
            badgeFg = PokerTheme.GOLD_LIGHT;
        } else if (player.id().equals(state.getInitiatorId()) && state.getPhase() == GamePhase.LOBBY) {
            badge = "INICJATOR";
            badgeBg = new Color(68, 52, 16, 235);
            badgeFg = PokerTheme.GOLD_LIGHT;
        }

        if (badge != null) {
            drawMiniPill(g2, x, py + podH + 12, badge, badgeBg, badgeFg);
        }
    }

    private void drawHeroArea(
            Graphics2D g2, double cx, double cy, double tableW, double tableH, int panelHeight) {
        heroCardBounds.clear();
        PlayerView me = state.getMyPlayer();
        if (me == null) {
            return;
        }

        List<Card> hand = state.getMyHand();
        double baseHeroY = Math.min(panelHeight - 44, cy + tableH * 0.50 + 52);

        // Karty lokalnego gracza (duże, lekko rozłożone w wachlarz)
        if (!hand.isEmpty()) {
            double cardW = Math.max(82, Math.min(104, tableW * 0.115));
            double cardH = cardW * 1.42;
            double spacing = cardW * 0.98;
            double totalW = cardW + spacing * (hand.size() - 1);
            double startX = cx - totalW * 0.5;
            double cardBaseY = baseHeroY - cardH - 36;

            for (int i = 0; i < hand.size(); i++) {
                double ease = 1.0 - Math.pow(1.0 - dealProgress, 3);
                double slideY = (1.0 - ease) * 45.0;
                double lift = cardHoverLift[i] + cardSelectLift[i];
                double x = startX + i * spacing;
                double y = cardBaseY - lift + slideY;

                // Delikatny wachlarz wyśrodkowany względem liczby kart w ręce
                double mid = (hand.size() - 1) * 0.5;
                double angleDeg = (i - mid) * 2.4;
                double fanArch = Math.abs(i - mid) * 4.5;
                y += fanArch;

                boolean selected = state.getSelectedDrawIndices().contains(i);
                boolean hovered = (i == hoveredCardIndex && state.getPhase() == GamePhase.DRAW && state.isMyTurn());

                AffineTransform old = g2.getTransform();
                g2.rotate(Math.toRadians(angleDeg), x + cardW * 0.5, y + cardH * 0.5);
                PlayingCardRenderer.drawCardFace(g2, hand.get(i), x, y, cardW, cardH, selected, hovered);
                g2.setTransform(old);

                heroCardBounds.add(new Rectangle((int) x, (int) y, (int) cardW, (int) cardH));
            }
        }

        // Dolna kapsuła lokalnego gracza (imię, żetony, siła układu na żywo)
        boolean isMyTurn = state.isMyTurn();
        double barW = 430;
        double barH = 48;
        double bx = cx - barW * 0.5;
        double by = baseHeroY - 22;
        RoundRectangle2D bar = new RoundRectangle2D.Double(bx, by, barW, barH, 16, 16);

        if (isMyTurn) {
            float alpha = (float) (0.45 + 0.45 * Math.sin(pulsePhase));
            g2.setColor(new Color(243, 213, 118, Math.round(alpha * 185)));
            g2.setStroke(new BasicStroke(5.0f));
            g2.draw(new RoundRectangle2D.Double(bx - 2, by - 2, barW + 4, barH + 4, 18, 18));
        }

        g2.setColor(PokerTheme.BG_CARD_PANEL);
        g2.fill(bar);
        g2.setColor(isMyTurn ? PokerTheme.GOLD_LIGHT : PokerTheme.BORDER_GOLD_SOFT);
        g2.setStroke(new BasicStroke(isMyTurn ? 2.0f : 1.2f));
        g2.draw(bar);

        // Lewa strona: Imię + ID
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 14f));
        g2.setColor(PokerTheme.TEXT_PRIMARY);
        String heroLabel = me.name() + " (" + me.id() + ")";
        g2.drawString(heroLabel, (float) (bx + 18), (float) (by + 22));

        g2.setFont(PokerTheme.monoFont(Font.BOLD, 13f));
        g2.setColor(PokerTheme.GOLD_LIGHT);
        g2.drawString("◈ " + me.chips() + " żetonów", (float) (bx + 18), (float) (by + 40));

        // Prawa strona: Ocena układu na żywo lub status tury/pasu
        HandValue hv = state.getMyHandValue();
        String rightBadge;
        Color badgeBg;
        Color badgeFg;
        if (me.payout() > 0) {
            rightBadge = "★ WYGRANA +" + me.payout();
            badgeBg = new Color(10, 115, 80, 235);
            badgeFg = Color.WHITE;
        } else if (me.folded()) {
            rightBadge = "SPASOWANO";
            badgeBg = new Color(130, 24, 44, 225);
            badgeFg = new Color(255, 208, 215);
        } else if (hv != null) {
            rightBadge = "★ " + PokerLabels.handCategory(hv.category()).toUpperCase();
            badgeBg = new Color(56, 44, 16, 235);
            badgeFg = PokerTheme.GOLD_LIGHT;
        } else if (isMyTurn) {
            rightBadge = "TWOJA TURA";
            badgeBg = new Color(14, 116, 82, 235);
            badgeFg = Color.WHITE;
        } else {
            rightBadge = state.isInitiator() ? "INICJATOR" : "PRZY STOLE";
            badgeBg = new Color(28, 38, 58, 225);
            badgeFg = PokerTheme.TEXT_SECONDARY;
        }

        g2.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        FontMetrics rfm = g2.getFontMetrics();
        double pillW = rfm.stringWidth(rightBadge) + 24;
        double pillH = 26;
        double pillX = bx + barW - pillW - 14;
        double pillY = by + (barH - pillH) * 0.5;
        RoundRectangle2D pill = new RoundRectangle2D.Double(pillX, pillY, pillW, pillH, 13, 13);
        g2.setColor(badgeBg);
        g2.fill(pill);
        g2.setColor(new Color(255, 255, 255, 45));
        g2.setStroke(new BasicStroke(1.0f));
        g2.draw(pill);
        g2.setColor(badgeFg);
        g2.drawString(rightBadge,
                (float) (pillX + (pillW - rfm.stringWidth(rightBadge)) * 0.5),
                (float) (pillY + (pillH + rfm.getAscent()) * 0.5 - 2));
    }

    private void drawMiniPill(
            Graphics2D g2, double cx, double cy, String text, Color bg, Color fg) {
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 10.5f));
        FontMetrics fm = g2.getFontMetrics();
        double pw = fm.stringWidth(text) + 18;
        double ph = 20;
        RoundRectangle2D pill = new RoundRectangle2D.Double(cx - pw * 0.5, cy - ph * 0.5, pw, ph, 10, 10);
        g2.setColor(bg);
        g2.fill(pill);
        g2.setColor(new Color(255, 255, 255, 40));
        g2.setStroke(new BasicStroke(0.9f));
        g2.draw(pill);
        g2.setColor(fg);
        g2.drawString(text,
                (float) (cx - fm.stringWidth(text) * 0.5),
                (float) (cy + fm.getAscent() * 0.36));
    }

    private void drawToastIfVisible(Graphics2D g2, int w) {
        if (toastMessage == null || System.currentTimeMillis() > toastExpireAtMs) {
            return;
        }
        g2.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
        FontMetrics fm = g2.getFontMetrics();
        double pw = Math.min(w - 40, fm.stringWidth(toastMessage) + 42);
        double ph = 38;
        double px = (w - pw) * 0.5;
        double py = 16;

        RoundRectangle2D toast = new RoundRectangle2D.Double(px, py, pw, ph, 19, 19);
        g2.setColor(toastError ? new Color(138, 18, 38, 240) : new Color(18, 32, 52, 240));
        g2.fill(toast);
        g2.setColor(toastError ? new Color(252, 129, 145) : PokerTheme.GOLD);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(toast);

        g2.setColor(Color.WHITE);
        g2.drawString(toastMessage,
                (float) (px + (pw - fm.stringWidth(toastMessage)) * 0.5),
                (float) (py + (ph + fm.getAscent()) * 0.5 - 2));
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
