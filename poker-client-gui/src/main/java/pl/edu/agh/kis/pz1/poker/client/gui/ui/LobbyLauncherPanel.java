package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RadialGradientPaint;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import pl.edu.agh.kis.pz1.poker.client.gui.model.LobbySummary;
import pl.edu.agh.kis.pz1.poker.client.gui.model.PokerLabels;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;
import pl.edu.agh.kis.pz1.poker.model.card.Suit;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Ekran startowy (Launcher) umożliwiający połączenie z serwerem TCP, przeglądanie listy otwartych
 * stołów ({@code LIST}/{@code GAMES}) oraz utworzenie nowego stołu ({@code CREATE}) lub dołączenie
 * do istniejącej gry ({@code JOIN}).
 */
public final class LobbyLauncherPanel extends JPanel {

    /**
     * Callbacki akcji uruchamianych z ekranu startowego.
     */
    public interface Listener {
        /**
         * Żądanie odświeżenia listy otwartych stołów ({@code LIST}).
         */
        void onRefreshLobbies();

        /**
         * Żądanie utworzenia nowego stołu.
         *
         * @param variant wybrany wariant pokera
         * @param limit wybrana struktura limitów licytacji
         * @param name imię gracza
         * @param players liczba graczy ({@code 2..4})
         * @param ante wartość ante
         * @param smallBet mały zakład / Big Blind
         * @param chips początkowe żetony
         * @param maxDraw limit wymienianych kart ({@code 1..5} dla 5-Card Draw, {@code 0} dla Hold'em)
         */
        void onCreateTable(
                PokerVariant variant,
                BettingLimit limit,
                String name,
                int players,
                int ante,
                int smallBet,
                int chips,
                int maxDraw);

        /**
         * Żądanie dołączenia do istniejącego stołu.
         *
         * @param gameId identyfikator gry
         * @param name imię gracza
         * @param chips opcjonalna liczba żetonów lub {@code null}
         */
        void onJoinTable(String gameId, String name, Integer chips);
    }

    private static final String LOBBIES_LIST_CARD = "LIST";
    private static final String LOBBIES_EMPTY_CARD = "EMPTY";

    private final Listener listener;

    private final JLabel connectionStatusLabel;

    private final JComboBox<PokerVariant> variantCombo;
    private final JComboBox<BettingLimit> limitCombo;
    private final JTextField createNameField;
    private final JComboBox<Integer> playersCombo;
    private final JTextField anteField;
    private final JTextField smallBetField;
    private final JTextField createChipsField;
    private final JComboBox<Integer> maxDrawCombo;
    private final JLabel stakesPreviewLabel;

    private final DefaultListModel<LobbySummary> lobbiesModel = new DefaultListModel<>();
    private final JList<LobbySummary> lobbiesList;
    private final CardLayout lobbiesCardLayout = new CardLayout();
    private final JPanel lobbiesContentPanel = new JPanel(lobbiesCardLayout);
    private final JLabel lobbiesCountLabel;
    private final JLabel lobbiesEmptyLabel;

    private final JTextField joinGameIdField;
    private final JTextField joinNameField;
    private final JTextField joinChipsField;

    private final JLabel feedbackLabel;
    private boolean connected;

    /**
     * Tworzy ekran startowy połączony z domyślnym serwerem gry.
     *
     * @param listener odbiorca akcji użytkownika
     */
    public LobbyLauncherPanel(Listener listener) {
        this.listener = listener;
        setLayout(new GridBagLayout());
        setOpaque(true);

        JPanel rootCard = createGlassCard(24, new Insets(26, 30, 22, 30));
        rootCard.setLayout(new BoxLayout(rootCard, BoxLayout.Y_AXIS));
        rootCard.setPreferredSize(new Dimension(940, 610));

        // Nagłówek kasyna + dyskretny status połączenia
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setAlignmentX(LEFT_ALIGNMENT);

        JPanel titleStack = new JPanel();
        titleStack.setOpaque(false);
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("KOSMIPOKER  •  5-CARD DRAW & TEXAS HOLD'EM");
        title.setFont(PokerTheme.uiFont(Font.BOLD, 24f));
        title.setForeground(PokerTheme.GOLD_LIGHT);

        JLabel subtitle = new JLabel("Sieciowy poker Fixed-Limit & No-Limit (Java NIO)  •  Wybierz otwarty stół lub otwórz nowy");
        subtitle.setFont(PokerTheme.uiFont(Font.PLAIN, 13f));
        subtitle.setForeground(PokerTheme.TEXT_SECONDARY);

        titleStack.add(title);
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(subtitle);

        connectionStatusLabel = new JLabel("● Łączenie...");
        connectionStatusLabel.setFont(PokerTheme.uiFont(Font.BOLD, 12.5f));
        connectionStatusLabel.setForeground(PokerTheme.TEXT_MUTED);
        connectionStatusLabel.setVerticalAlignment(SwingConstants.TOP);

        header.add(titleStack, BorderLayout.WEST);
        header.add(connectionStatusLabel, BorderLayout.EAST);

        // Dwie kolumny: Utwórz stół | Dostępne stoły + Dołącz
        JPanel columns = new JPanel(new GridLayout(1, 2, 20, 0));
        columns.setOpaque(false);
        columns.setAlignmentX(LEFT_ALIGNMENT);

        // --- Lewa karta: CREATE ---
        JPanel createCard = createGlassCard(16, new Insets(18, 20, 18, 20));
        createCard.setLayout(new BorderLayout(0, 12));

        JLabel createHeader = new JLabel("NOWY STÓŁ");
        createHeader.setFont(PokerTheme.uiFont(Font.BOLD, 15f));
        createHeader.setForeground(PokerTheme.GOLD_LIGHT);
        createCard.add(createHeader, BorderLayout.NORTH);

        JPanel createForm = new JPanel(new GridBagLayout());
        createForm.setOpaque(false);
        variantCombo = new JComboBox<>(PokerVariant.values());
        variantCombo.setSelectedItem(PokerVariant.FIVE_CARD_DRAW);
        variantCombo.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
        variantCombo.setBackground(PokerTheme.BG_INPUT);
        variantCombo.setForeground(PokerTheme.TEXT_PRIMARY);
        variantCombo.setRenderer((list, value, index, isSelected, cellHasFocus) -> {
            JLabel lbl = new JLabel(PokerLabels.variant(value));
            lbl.setOpaque(true);
            lbl.setBorder(new EmptyBorder(4, 8, 4, 8));
            lbl.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
            lbl.setBackground(isSelected ? PokerTheme.BG_CARD_PANEL : PokerTheme.BG_INPUT);
            lbl.setForeground(PokerTheme.TEXT_PRIMARY);
            return lbl;
        });

        limitCombo = new JComboBox<>(BettingLimit.values());
        limitCombo.setSelectedItem(BettingLimit.FIXED_LIMIT);
        limitCombo.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
        limitCombo.setBackground(PokerTheme.BG_INPUT);
        limitCombo.setForeground(PokerTheme.TEXT_PRIMARY);
        limitCombo.setRenderer((list, value, index, isSelected, cellHasFocus) -> {
            JLabel lbl = new JLabel(PokerLabels.bettingLimit(value));
            lbl.setOpaque(true);
            lbl.setBorder(new EmptyBorder(4, 8, 4, 8));
            lbl.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
            lbl.setBackground(isSelected ? PokerTheme.BG_CARD_PANEL : PokerTheme.BG_INPUT);
            lbl.setForeground(PokerTheme.TEXT_PRIMARY);
            return lbl;
        });

        createNameField = styledField("Gracz1", 14);
        playersCombo = styledCombo(new Integer[]{2, 3, 4}, 3);
        anteField = styledField("10", 8);
        smallBetField = styledField("10", 8);
        createChipsField = styledField("1000", 8);
        maxDrawCombo = styledCombo(new Integer[]{1, 2, 3, 4, 5}, 5);
        stakesPreviewLabel = new JLabel("Big Bet: 20  •  Min. żetonów: 130");
        stakesPreviewLabel.setFont(PokerTheme.monoFont(Font.PLAIN, 11.5f));
        stakesPreviewLabel.setForeground(PokerTheme.GOLD);

        variantCombo.addActionListener(e -> onVariantChanged());
        limitCombo.addActionListener(e -> updateStakesPreview());

        addFormRow(createForm, 0, "Wariant gry", variantCombo);
        addFormRow(createForm, 1, "Struktura zakładów", limitCombo);
        addFormRow(createForm, 2, "Twoje imię", createNameField);
        addFormRow(createForm, 3, "Liczba graczy", playersCombo);
        addFormRow(createForm, 4, "Ante", anteField);
        addFormRow(createForm, 5, "Small Bet / BB", smallBetField);
        addFormRow(createForm, 6, "Żetony startowe", createChipsField);
        addFormRow(createForm, 7, "Limit wymiany", maxDrawCombo);

        GridBagConstraints prevGbc = new GridBagConstraints();
        prevGbc.gridx = 0;
        prevGbc.gridy = 8;
        prevGbc.gridwidth = 2;
        prevGbc.anchor = GridBagConstraints.NORTHWEST;
        prevGbc.weighty = 1.0;
        prevGbc.insets = new Insets(10, 2, 0, 2);
        createForm.add(stakesPreviewLabel, prevGbc);

        DocumentListener previewUpdater = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                updateStakesPreview();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                updateStakesPreview();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                updateStakesPreview();
            }
        };
        anteField.getDocument().addDocumentListener(previewUpdater);
        smallBetField.getDocument().addDocumentListener(previewUpdater);

        createCard.add(createForm, BorderLayout.CENTER);

        LuxuryButton createBtn = new LuxuryButton("UTWÓRZ STÓŁ", LuxuryButton.Variant.GOLD);
        createBtn.setPreferredSize(new Dimension(200, 44));
        createBtn.addActionListener(e -> submitCreate());
        createCard.add(createBtn, BorderLayout.SOUTH);

        // --- Prawa karta: DOSTĘPNE STOŁY + JOIN ---
        JPanel joinCard = createGlassCard(16, new Insets(18, 20, 18, 20));
        joinCard.setLayout(new BorderLayout(0, 10));

        // Nagłówek dostępnych stołów + przycisk Odśwież
        JPanel joinTopHeader = new JPanel(new BorderLayout());
        joinTopHeader.setOpaque(false);

        JPanel titleWithCount = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleWithCount.setOpaque(false);
        JLabel joinHeader = new JLabel("DOSTĘPNE STOŁY");
        joinHeader.setFont(PokerTheme.uiFont(Font.BOLD, 15f));
        joinHeader.setForeground(PokerTheme.EMERALD);

        lobbiesCountLabel = new JLabel("(0)");
        lobbiesCountLabel.setFont(PokerTheme.monoFont(Font.BOLD, 12.5f));
        lobbiesCountLabel.setForeground(PokerTheme.TEXT_MUTED);
        titleWithCount.add(joinHeader);
        titleWithCount.add(lobbiesCountLabel);

        LuxuryButton refreshBtn = new LuxuryButton("↻ Odśwież", LuxuryButton.Variant.GHOST);
        refreshBtn.setPreferredSize(new Dimension(92, 28));
        refreshBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        refreshBtn.addActionListener(e -> requestLobbiesRefresh());

        joinTopHeader.add(titleWithCount, BorderLayout.WEST);
        joinTopHeader.add(refreshBtn, BorderLayout.EAST);
        joinCard.add(joinTopHeader, BorderLayout.NORTH);

        // Środek prawej karty: Lista otwartych stołów + kompaktowy formularz JOIN
        JPanel rightCenter = new JPanel(new BorderLayout(0, 10));
        rightCenter.setOpaque(false);

        joinGameIdField = styledField("", 14);
        joinGameIdField.setToolTipText("Kliknij stół powyżej lub wpisz ID ręcznie (np. g1)");
        joinNameField = styledField("Gracz2", 14);
        joinChipsField = styledField("", 14);
        joinChipsField.setToolTipText("Pozostaw puste, aby użyć domyślnej puli żetonów stołu");

        lobbiesList = new JList<>(lobbiesModel);
        lobbiesList.setBackground(PokerTheme.BG_INPUT);
        lobbiesList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        lobbiesList.setCellRenderer(new LobbyCellRenderer());
        lobbiesList.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        lobbiesList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                LobbySummary selected = lobbiesList.getSelectedValue();
                if (selected != null) {
                    joinGameIdField.setText(selected.gameId());
                }
            }
        });
        lobbiesList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    LobbySummary selected = lobbiesList.getSelectedValue();
                    if (selected != null) {
                        joinGameIdField.setText(selected.gameId());
                        submitJoin();
                    }
                }
            }
        });

        JScrollPane lobbiesScroll = new JScrollPane(lobbiesList);
        lobbiesScroll.setBorder(BorderFactory.createLineBorder(new Color(42, 56, 80), 1));
        lobbiesScroll.getViewport().setBackground(PokerTheme.BG_INPUT);
        lobbiesScroll.getVerticalScrollBar().setUnitIncrement(14);

        JPanel emptyBox = new JPanel(new GridBagLayout());
        emptyBox.setBackground(PokerTheme.BG_INPUT);
        emptyBox.setBorder(BorderFactory.createLineBorder(new Color(42, 56, 80), 1));
        lobbiesEmptyLabel = new JLabel(
                "<html><center>Połącz się z serwerem,<br>aby zobaczyć otwarte stoły.</center></html>",
                SwingConstants.CENTER);
        lobbiesEmptyLabel.setFont(PokerTheme.uiFont(Font.PLAIN, 12.5f));
        lobbiesEmptyLabel.setForeground(PokerTheme.TEXT_MUTED);
        emptyBox.add(lobbiesEmptyLabel);

        lobbiesContentPanel.setOpaque(false);
        lobbiesContentPanel.setPreferredSize(new Dimension(0, 178));
        lobbiesContentPanel.add(lobbiesScroll, LOBBIES_LIST_CARD);
        lobbiesContentPanel.add(emptyBox, LOBBIES_EMPTY_CARD);
        lobbiesCardLayout.show(lobbiesContentPanel, LOBBIES_EMPTY_CARD);

        JPanel joinForm = new JPanel(new GridBagLayout());
        joinForm.setOpaque(false);

        addFormRow(joinForm, 0, "ID stołu", joinGameIdField);
        addFormRow(joinForm, 1, "Twoje imię", joinNameField);
        addFormRow(joinForm, 2, "Żetony (opcj.)", joinChipsField);

        rightCenter.add(lobbiesContentPanel, BorderLayout.CENTER);
        rightCenter.add(joinForm, BorderLayout.SOUTH);
        joinCard.add(rightCenter, BorderLayout.CENTER);

        LuxuryButton joinBtn = new LuxuryButton("DOŁĄCZ DO STOŁU", LuxuryButton.Variant.EMERALD);
        joinBtn.setPreferredSize(new Dimension(200, 44));
        joinBtn.addActionListener(e -> submitJoin());
        joinCard.add(joinBtn, BorderLayout.SOUTH);

        columns.add(createCard);
        columns.add(joinCard);

        // Dolny pasek komunikatów o błędach/informacjach
        feedbackLabel = new JLabel(" ", SwingConstants.CENTER);
        feedbackLabel.setFont(PokerTheme.uiFont(Font.BOLD, 12.5f));
        feedbackLabel.setForeground(PokerTheme.CRIMSON);
        feedbackLabel.setAlignmentX(LEFT_ALIGNMENT);

        rootCard.add(header);
        rootCard.add(Box.createVerticalStrut(20));
        rootCard.add(columns);
        rootCard.add(Box.createVerticalStrut(12));
        rootCard.add(feedbackLabel);

        add(rootCard);
    }

    /**
     * Aktualizuje wskaźnik stanu połączenia z serwerem.
     *
     * @param connected {@code true}, gdy klient jest połączony
     */
    public void setConnectionState(boolean connected) {
        this.connected = connected;
        if (connected) {
            connectionStatusLabel.setText("● Online");
            connectionStatusLabel.setForeground(PokerTheme.EMERALD);
            updateEmptyStateText();
        } else {
            connectionStatusLabel.setText("● Rozłączono");
            connectionStatusLabel.setForeground(PokerTheme.TEXT_MUTED);
            setOpenLobbies(List.of());
        }
    }

    /**
     * Aktualizuje wyświetlaną listę otwartych stołów otrzymaną z serwera ({@code GAMES}).
     *
     * @param lobbies lista otwartych stołów
     */
    public void setOpenLobbies(List<LobbySummary> lobbies) {
        String previouslySelectedId = lobbiesList.getSelectedValue() != null
                ? lobbiesList.getSelectedValue().gameId()
                : null;

        lobbiesModel.clear();
        int restoreIdx = -1;
        for (int i = 0; i < lobbies.size(); i++) {
            LobbySummary summary = lobbies.get(i);
            lobbiesModel.addElement(summary);
            if (summary.gameId().equals(previouslySelectedId)) {
                restoreIdx = i;
            }
        }

        lobbiesCountLabel.setText("(" + lobbies.size() + ")");
        lobbiesCountLabel.setForeground(lobbies.isEmpty() ? PokerTheme.TEXT_MUTED : PokerTheme.GOLD_LIGHT);

        if (lobbies.isEmpty()) {
            updateEmptyStateText();
            lobbiesCardLayout.show(lobbiesContentPanel, LOBBIES_EMPTY_CARD);
        } else {
            lobbiesCardLayout.show(lobbiesContentPanel, LOBBIES_LIST_CARD);
            if (restoreIdx >= 0) {
                lobbiesList.setSelectedIndex(restoreIdx);
            } else if (joinGameIdField.getText().trim().isEmpty()) {
                joinGameIdField.setText(lobbies.getFirst().gameId());
            }
        }
    }

    /**
     * Wyświetla komunikat walidacji lub błędu połączenia pod formularzami.
     *
     * @param message treść komunikatu
     * @param isError {@code true} dla błędu, {@code false} dla informacji
     */
    public void showFeedback(String message, boolean isError) {
        feedbackLabel.setText(message);
        feedbackLabel.setForeground(isError ? new Color(252, 129, 145) : PokerTheme.GOLD_LIGHT);
    }

    /**
     * Czyści komunikat zwrotny.
     */
    public void clearFeedback() {
        feedbackLabel.setText(" ");
    }

    private void updateEmptyStateText() {
        if (connected) {
            lobbiesEmptyLabel.setText(
                    "<html><center>Brak otwartych stołów w fazie LOBBY.<br>"
                            + "Utwórz nowy stół po lewej lub kliknij <b>Odśwież</b>.</center></html>");
        } else {
            lobbiesEmptyLabel.setText(
                    "<html><center>Brak połączenia z serwerem.<br>"
                            + "Kliknij <b>Odśwież</b>, aby połączyć ponownie.</center></html>");
        }
    }

    private void requestLobbiesRefresh() {
        clearFeedback();
        listener.onRefreshLobbies();
    }

    private void onVariantChanged() {
        PokerVariant selected = (PokerVariant) variantCombo.getSelectedItem();
        boolean holdem = selected == PokerVariant.TEXAS_HOLDEM;
        anteField.setText(holdem ? "0" : "10");
        maxDrawCombo.setEnabled(!holdem);
        updateStakesPreview();
    }

    private void submitCreate() {
        clearFeedback();
        PokerVariant variant = (PokerVariant) variantCombo.getSelectedItem();
        BettingLimit limit = (BettingLimit) limitCombo.getSelectedItem();
        boolean holdem = variant == PokerVariant.TEXAS_HOLDEM;
        String name = validateName(createNameField.getText());
        Integer ante = holdem
                ? parseNonNegativeInt(anteField.getText(), "Ante musi być liczbą całkowitą >= 0.")
                : parsePositiveInt(anteField.getText(), "Ante musi być liczbą całkowitą > 0.");
        Integer smallBet = parsePositiveInt(smallBetField.getText(), "Small Bet musi być liczbą całkowitą > 0.");
        Integer chips = parsePositiveInt(createChipsField.getText(), "Żetony muszą być liczbą całkowitą > 0.");
        if (name == null || ante == null || smallBet == null || chips == null) {
            return;
        }
        int players = (Integer) playersCombo.getSelectedItem();
        int maxDraw = holdem ? 0 : (Integer) maxDrawCombo.getSelectedItem();
        listener.onCreateTable(variant, limit, name, players, ante, smallBet, chips, maxDraw);
    }

    private void submitJoin() {
        clearFeedback();
        String gameId = joinGameIdField.getText().trim();
        if (gameId.isEmpty() || gameId.contains(" ")) {
            showFeedback("Wybierz stół z listy lub podaj poprawne ID (np. g1).", true);
            return;
        }
        String name = validateName(joinNameField.getText());
        if (name == null) {
            return;
        }
        Integer chips = null;
        String chipsRaw = joinChipsField.getText().trim();
        if (!chipsRaw.isEmpty()) {
            chips = parsePositiveInt(chipsRaw, "Żetony muszą być liczbą całkowitą > 0.");
            if (chips == null) {
                return;
            }
        }
        listener.onJoinTable(gameId, name, chips);
    }

    private String validateName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            showFeedback("Podaj swoje imię gracza.", true);
            return null;
        }
        if (name.chars().anyMatch(c -> Character.isWhitespace(c) || c == ':' || c == ',' || c == '=')) {
            showFeedback("Imię nie może zawierać spacji ani znaków : , =", true);
            return null;
        }
        return name;
    }

    private Integer parsePositiveInt(String raw, String errorMsg) {
        try {
            int val = Integer.parseInt(raw.trim());
            if (val <= 0) {
                showFeedback(errorMsg, true);
                return null;
            }
            return val;
        } catch (NumberFormatException ex) {
            showFeedback(errorMsg, true);
            return null;
        }
    }

    private Integer parseNonNegativeInt(String raw, String errorMsg) {
        try {
            int val = Integer.parseInt(raw.trim());
            if (val < 0) {
                showFeedback(errorMsg, true);
                return null;
            }
            return val;
        } catch (NumberFormatException ex) {
            showFeedback(errorMsg, true);
            return null;
        }
    }

    private void updateStakesPreview() {
        try {
            PokerVariant variant = (PokerVariant) variantCombo.getSelectedItem();
            BettingLimit limit = (BettingLimit) limitCombo.getSelectedItem();
            int ante = Integer.parseInt(anteField.getText().trim());
            int small = Integer.parseInt(smallBetField.getText().trim());
            if (limit == BettingLimit.NO_LIMIT && small > 0 && (variant == PokerVariant.TEXAS_HOLDEM ? ante >= 0 : ante > 0)) {
                int minChips = ante + small;
                String prefix = variant == PokerVariant.TEXAS_HOLDEM
                        ? "SB/BB: " + Math.max(1, small / 2) + "/" + small
                        : "Min bet: " + small;
                stakesPreviewLabel.setText(prefix + "  •  No-Limit  •  Min: " + minChips);
                return;
            }
            if (variant == PokerVariant.TEXAS_HOLDEM && ante >= 0 && small > 0) {
                int sb = Math.max(1, small / 2);
                int big = small * 2;
                int minChips = ante + 24 * small;
                stakesPreviewLabel.setText("SB/BB: " + sb + "/" + small + "  •  Big: " + big + "  •  Min: " + minChips);
                return;
            }
            if (ante > 0 && small > 0) {
                int big = small * 2;
                int minChips = ante + 12 * small;
                stakesPreviewLabel.setText("Big Bet: " + big + "  •  Min. żetonów: " + minChips);
                return;
            }
        } catch (NumberFormatException ignored) {
            // Ignorowane w trakcie wpisywania
        }
        stakesPreviewLabel.setText("Big Bet: -  •  Min. żetonów: -");
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        PokerTheme.applyHighQualityHints(g2);

        int w = getWidth();
        int h = getHeight();
        RadialGradientPaint bg = new RadialGradientPaint(
                new Point2D.Double(w * 0.5, h * 0.35),
                Math.max(10f, Math.max(w, h) * 0.72f),
                new float[]{0.0f, 0.5f, 1.0f},
                new Color[]{new Color(14, 52, 38), new Color(10, 17, 29), PokerTheme.BG_DEEP});
        g2.setPaint(bg);
        g2.fillRect(0, 0, w, h);

        PlayingCardRenderer.drawSuit(g2, Suit.SPADES, w * 0.10, h * 0.22, 120, new Color(255, 255, 255, 7));
        PlayingCardRenderer.drawSuit(g2, Suit.DIAMONDS, w * 0.90, h * 0.25, 130, new Color(224, 184, 72, 9));
        PlayingCardRenderer.drawSuit(g2, Suit.HEARTS, w * 0.14, h * 0.80, 110, new Color(225, 45, 72, 8));
        PlayingCardRenderer.drawSuit(g2, Suit.CLUBS, w * 0.86, h * 0.78, 120, new Color(255, 255, 255, 7));

        g2.dispose();
    }

    private static JPanel createGlassCard(int arc, Insets padding) {
        JPanel panel = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                PokerTheme.applyHighQualityHints(g2);
                RoundRectangle2D rr = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, arc, arc);
                g2.setColor(PokerTheme.BG_GLASS);
                g2.fill(rr);
                g2.setColor(PokerTheme.BORDER_GOLD_SOFT);
                g2.setStroke(new BasicStroke(1.1f));
                g2.draw(rr);
                g2.dispose();
            }
        };
        panel.setOpaque(false);
        panel.setBorder(new EmptyBorder(padding));
        return panel;
    }

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(PokerTheme.uiFont(Font.PLAIN, 12.5f));
        label.setForeground(PokerTheme.TEXT_SECONDARY);
        return label;
    }

    private static JTextField styledField(String value, int cols) {
        JTextField tf = new JTextField(value, cols);
        tf.setFont(PokerTheme.uiFont(Font.PLAIN, 13f));
        tf.setForeground(PokerTheme.TEXT_PRIMARY);
        tf.setCaretColor(PokerTheme.GOLD_LIGHT);
        tf.setBackground(PokerTheme.BG_INPUT);
        tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(255, 255, 255, 36), 1, true),
                new EmptyBorder(6, 10, 6, 10)));
        return tf;
    }

    private static JComboBox<Integer> styledCombo(Integer[] items, Integer selected) {
        JComboBox<Integer> combo = new JComboBox<>(items);
        combo.setSelectedItem(selected);
        combo.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
        combo.setBackground(PokerTheme.BG_INPUT);
        combo.setForeground(PokerTheme.TEXT_PRIMARY);
        return combo;
    }

    private static void addFormRow(JPanel form, int row, String label, JComponent field) {
        GridBagConstraints lGbc = new GridBagConstraints();
        lGbc.gridx = 0;
        lGbc.gridy = row;
        lGbc.anchor = GridBagConstraints.WEST;
        lGbc.insets = new Insets(4, 2, 4, 12);
        form.add(fieldLabel(label), lGbc);

        GridBagConstraints fGbc = new GridBagConstraints();
        fGbc.gridx = 1;
        fGbc.gridy = row;
        fGbc.fill = GridBagConstraints.HORIZONTAL;
        fGbc.weightx = 1.0;
        fGbc.insets = new Insets(4, 0, 4, 2);
        form.add(field, fGbc);
    }

    private static final class LobbyCellRenderer extends JPanel implements ListCellRenderer<LobbySummary> {

        private LobbySummary item;
        private boolean selected;

        LobbyCellRenderer() {
            setOpaque(false);
            setPreferredSize(new Dimension(0, 56));
        }

        @Override
        public Component getListCellRendererComponent(
                JList<? extends LobbySummary> list,
                LobbySummary value,
                int index,
                boolean isSelected,
                boolean cellHasFocus) {
            this.item = value;
            this.selected = isSelected;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (item == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            PokerTheme.applyHighQualityHints(g2);

            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D card = new RoundRectangle2D.Double(5, 3, w - 10, h - 6, 10, 10);
            g2.setColor(selected ? new Color(18, 56, 46, 240) : new Color(18, 27, 44, 225));
            g2.fill(card);
            g2.setColor(selected ? PokerTheme.EMERALD : new Color(56, 72, 100));
            g2.setStroke(new BasicStroke(selected ? 1.4f : 1.0f));
            g2.draw(card);

            // Lewy górny wiersz: ID stołu + Inicjator
            String idText = item.gameId().toUpperCase();
            g2.setFont(PokerTheme.monoFont(Font.BOLD, 11.5f));
            var idFm = g2.getFontMetrics();
            int pillW = idFm.stringWidth(idText) + 14;
            int pillH = 20;
            RoundRectangle2D idPill = new RoundRectangle2D.Double(14, 9, pillW, pillH, 8, 8);
            g2.setColor(new Color(62, 48, 16, 230));
            g2.fill(idPill);
            g2.setColor(PokerTheme.GOLD);
            g2.setStroke(new BasicStroke(0.9f));
            g2.draw(idPill);
            g2.setColor(PokerTheme.GOLD_LIGHT);
            g2.drawString(idText, 14 + 7, 9 + (pillH + idFm.getAscent()) / 2 - 2);

            g2.setFont(PokerTheme.uiFont(Font.BOLD, 13f));
            g2.setColor(PokerTheme.TEXT_PRIMARY);
            g2.drawString(item.initiatorName(), 14 + pillW + 9, 24);

            // Prawy górny wiersz: liczba graczy
            String playersText = item.currentPlayers() + "/" + item.maxPlayers() + " graczy";
            g2.setFont(PokerTheme.monoFont(Font.BOLD, 11.5f));
            var pFm = g2.getFontMetrics();
            g2.setColor(PokerTheme.EMERALD);
            g2.drawString(playersText, w - 16 - pFm.stringWidth(playersText), 24);

            // Dolny wiersz: stawki
            String details = "Ante " + item.ante()
                    + "  •  Bet " + item.smallBet() + "/" + item.bigBet()
                    + "  •  Min " + item.minChips()
                    + "  •  Draw " + item.maxDraw();
            g2.setFont(PokerTheme.monoFont(Font.PLAIN, 11f));
            g2.setColor(PokerTheme.TEXT_SECONDARY);
            g2.drawString(details, 15, 44);

            g2.dispose();
        }
    }
}
