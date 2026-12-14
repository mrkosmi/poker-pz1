package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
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
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;
import pl.edu.agh.kis.pz1.poker.model.card.Suit;

/**
 * Ekran startowy (Launcher) umożliwiający połączenie z serwerem TCP oraz utworzenie nowego stołu
 * ({@code CREATE}) lub dołączenie do istniejącej gry ({@code JOIN}).
 */
public final class LobbyLauncherPanel extends JPanel {

    /**
     * Callbacki akcji uruchamianych z ekranu startowego.
     */
    public interface Listener {
        /**
         * Żądanie połączenia lub rozłączenia z serwerem.
         *
         * @param host adres serwera
         * @param port port TCP
         */
        void onToggleConnect(String host, int port);

        /**
         * Żądanie utworzenia nowego stołu.
         *
         * @param host adres serwera
         * @param port port TCP
         * @param name imię gracza
         * @param players liczba graczy ({@code 2..4})
         * @param ante wartość ante
         * @param smallBet mały zakład
         * @param chips początkowe żetony
         * @param maxDraw limit wymienianych kart ({@code 1..5})
         */
        void onCreateTable(
                String host, int port, String name, int players, int ante, int smallBet, int chips, int maxDraw);

        /**
         * Żądanie dołączenia do istniejącego stołu.
         *
         * @param host adres serwera
         * @param port port TCP
         * @param gameId identyfikator gry
         * @param name imię gracza
         * @param chips opcjonalna liczba żetonów lub {@code null}
         */
        void onJoinTable(String host, int port, String gameId, String name, Integer chips);
    }

    private final Listener listener;

    private final JTextField hostField;
    private final JTextField portField;
    private final JLabel connectionStatusLabel;
    private final LuxuryButton connectButton;

    private final JTextField createNameField;
    private final JComboBox<Integer> playersCombo;
    private final JTextField anteField;
    private final JTextField smallBetField;
    private final JTextField createChipsField;
    private final JComboBox<Integer> maxDrawCombo;
    private final JLabel stakesPreviewLabel;

    private final JTextField joinGameIdField;
    private final JTextField joinNameField;
    private final JTextField joinChipsField;

    private final JLabel feedbackLabel;

    /**
     * Tworzy ekran startowy z domyślnie wypełnionym adresem serwera.
     *
     * @param initialHost domyślny host serwera
     * @param initialPort domyślny port serwera
     * @param listener odbiorca akcji użytkownika
     */
    public LobbyLauncherPanel(String initialHost, int initialPort, Listener listener) {
        this.listener = listener;
        setLayout(new GridBagLayout());
        setOpaque(true);

        JPanel rootCard = createGlassCard(24, new Insets(28, 32, 26, 32));
        rootCard.setLayout(new BoxLayout(rootCard, BoxLayout.Y_AXIS));
        rootCard.setPreferredSize(new Dimension(840, 620));

        // Nagłówek kasyna
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setAlignmentX(LEFT_ALIGNMENT);

        JPanel titleStack = new JPanel();
        titleStack.setOpaque(false);
        titleStack.setLayout(new BoxLayout(titleStack, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("ROYAL FLUSH  •  5-CARD DRAW");
        title.setFont(PokerTheme.uiFont(Font.BOLD, 24f));
        title.setForeground(PokerTheme.GOLD_LIGHT);

        JLabel subtitle = new JLabel("Sieciowy poker Fixed-Limit (Java NIO)  •  Wybierz stół lub otwórz nowy");
        subtitle.setFont(PokerTheme.uiFont(Font.PLAIN, 13f));
        subtitle.setForeground(PokerTheme.TEXT_SECONDARY);

        titleStack.add(title);
        titleStack.add(Box.createVerticalStrut(4));
        titleStack.add(subtitle);
        header.add(titleStack, BorderLayout.WEST);

        // Pasek połączenia z serwerem
        JPanel connBar = createGlassCard(14, new Insets(10, 14, 10, 14));
        connBar.setLayout(new FlowLayout(FlowLayout.LEFT, 10, 0));
        connBar.setAlignmentX(LEFT_ALIGNMENT);
        connBar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));

        hostField = styledField(initialHost, 14);
        portField = styledField(String.valueOf(initialPort), 6);
        connectButton = new LuxuryButton("Połącz", LuxuryButton.Variant.GLASS);
        connectButton.setPreferredSize(new Dimension(112, 34));
        connectionStatusLabel = new JLabel("● Rozłączono");
        connectionStatusLabel.setFont(PokerTheme.uiFont(Font.BOLD, 12.5f));
        connectionStatusLabel.setForeground(PokerTheme.TEXT_MUTED);

        connBar.add(fieldLabel("Serwer:"));
        connBar.add(hostField);
        connBar.add(fieldLabel("Port:"));
        connBar.add(portField);
        connBar.add(connectButton);
        connBar.add(Box.createHorizontalStrut(8));
        connBar.add(connectionStatusLabel);

        connectButton.addActionListener(e -> {
            clearFeedback();
            Integer port = parsePositiveInt(portField.getText(), "Port musi być liczbą całkowitą > 0.");
            if (port != null) {
                listener.onToggleConnect(hostField.getText().trim(), port);
            }
        });

        // Dwie kolumny: Utwórz stół | Dołącz do stołu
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
        createNameField = styledField("Gracz1", 14);
        playersCombo = styledCombo(new Integer[]{2, 3, 4}, 3);
        anteField = styledField("10", 8);
        smallBetField = styledField("10", 8);
        createChipsField = styledField("1000", 8);
        maxDrawCombo = styledCombo(new Integer[]{1, 2, 3, 4, 5}, 5);
        stakesPreviewLabel = new JLabel("Big Bet: 20  •  Min. żetonów: 130");
        stakesPreviewLabel.setFont(PokerTheme.monoFont(Font.PLAIN, 11.5f));
        stakesPreviewLabel.setForeground(PokerTheme.GOLD);

        addFormRow(createForm, 0, "Twoje imię", createNameField);
        addFormRow(createForm, 1, "Liczba graczy", playersCombo);
        addFormRow(createForm, 2, "Ante", anteField);
        addFormRow(createForm, 3, "Small Bet", smallBetField);
        addFormRow(createForm, 4, "Żetony startowe", createChipsField);
        addFormRow(createForm, 5, "Limit wymiany", maxDrawCombo);

        GridBagConstraints prevGbc = new GridBagConstraints();
        prevGbc.gridx = 0;
        prevGbc.gridy = 6;
        prevGbc.gridwidth = 2;
        prevGbc.anchor = GridBagConstraints.WEST;
        prevGbc.insets = new Insets(8, 2, 0, 2);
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

        // --- Prawa karta: JOIN ---
        JPanel joinCard = createGlassCard(16, new Insets(18, 20, 18, 20));
        joinCard.setLayout(new BorderLayout(0, 12));

        JLabel joinHeader = new JLabel("DOŁĄCZ DO STOŁU");
        joinHeader.setFont(PokerTheme.uiFont(Font.BOLD, 15f));
        joinHeader.setForeground(PokerTheme.EMERALD);
        joinCard.add(joinHeader, BorderLayout.NORTH);

        JPanel joinForm = new JPanel(new GridBagLayout());
        joinForm.setOpaque(false);
        joinGameIdField = styledField("g1", 14);
        joinNameField = styledField("Gracz2", 14);
        joinChipsField = styledField("", 14);
        joinChipsField.setToolTipText("Pozostaw puste, aby użyć domyślnej puli żetonów stołu");

        addFormRow(joinForm, 0, "ID stołu (np. g1)", joinGameIdField);
        addFormRow(joinForm, 1, "Twoje imię", joinNameField);
        addFormRow(joinForm, 2, "Żetony (opcj.)", joinChipsField);

        JLabel joinHint = new JLabel("<html><body style='width:240px;color:#9EACC2;font-size:11px;'>"
                + "Wpisz identyfikator stołu otrzymany od inicjatora (np. <b>g1</b>). "
                + "Jeśli nie jesteś jeszcze połączony, klient połączy się automatycznie."
                + "</body></html>");
        GridBagConstraints hintGbc = new GridBagConstraints();
        hintGbc.gridx = 0;
        hintGbc.gridy = 3;
        hintGbc.gridwidth = 2;
        hintGbc.anchor = GridBagConstraints.NORTHWEST;
        hintGbc.weighty = 1.0;
        hintGbc.insets = new Insets(14, 2, 0, 2);
        joinForm.add(joinHint, hintGbc);

        joinCard.add(joinForm, BorderLayout.CENTER);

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
        rootCard.add(Box.createVerticalStrut(16));
        rootCard.add(connBar);
        rootCard.add(Box.createVerticalStrut(18));
        rootCard.add(columns);
        rootCard.add(Box.createVerticalStrut(14));
        rootCard.add(feedbackLabel);

        add(rootCard);
    }

    /**
     * Aktualizuje wskaźnik stanu połączenia z serwerem.
     *
     * @param connected {@code true}, gdy klient jest połączony
     * @param endpoint opis adresu serwera (np. {@code 127.0.0.1:8080})
     */
    public void setConnectionState(boolean connected, String endpoint) {
        if (connected) {
            connectionStatusLabel.setText("● Połączono (" + endpoint + ")");
            connectionStatusLabel.setForeground(PokerTheme.EMERALD);
            connectButton.setText("Rozłącz");
            hostField.setEnabled(false);
            portField.setEnabled(false);
        } else {
            connectionStatusLabel.setText("● Rozłączono");
            connectionStatusLabel.setForeground(PokerTheme.TEXT_MUTED);
            connectButton.setText("Połącz");
            hostField.setEnabled(true);
            portField.setEnabled(true);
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

    private void submitCreate() {
        clearFeedback();
        Integer port = parsePositiveInt(portField.getText(), "Port musi być liczbą całkowitą > 0.");
        String name = validateName(createNameField.getText());
        Integer ante = parsePositiveInt(anteField.getText(), "Ante musi być liczbą całkowitą > 0.");
        Integer smallBet = parsePositiveInt(smallBetField.getText(), "Small Bet musi być liczbą całkowitą > 0.");
        Integer chips = parsePositiveInt(createChipsField.getText(), "Żetony muszą być liczbą całkowitą > 0.");
        if (port == null || name == null || ante == null || smallBet == null || chips == null) {
            return;
        }
        int players = (Integer) playersCombo.getSelectedItem();
        int maxDraw = (Integer) maxDrawCombo.getSelectedItem();
        listener.onCreateTable(hostField.getText().trim(), port, name, players, ante, smallBet, chips, maxDraw);
    }

    private void submitJoin() {
        clearFeedback();
        Integer port = parsePositiveInt(portField.getText(), "Port musi być liczbą całkowitą > 0.");
        String gameId = joinGameIdField.getText().trim();
        if (gameId.isEmpty() || gameId.contains(" ")) {
            showFeedback("Podaj poprawne ID stołu (np. g1).", true);
            return;
        }
        String name = validateName(joinNameField.getText());
        if (port == null || name == null) {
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
        listener.onJoinTable(hostField.getText().trim(), port, gameId, name, chips);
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

    private void updateStakesPreview() {
        try {
            int ante = Integer.parseInt(anteField.getText().trim());
            int small = Integer.parseInt(smallBetField.getText().trim());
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

        // Dekoracyjne subtelne symbole karciane w tle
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
        lGbc.insets = new Insets(5, 2, 5, 12);
        form.add(fieldLabel(label), lGbc);

        GridBagConstraints fGbc = new GridBagConstraints();
        fGbc.gridx = 1;
        fGbc.gridy = row;
        fGbc.fill = GridBagConstraints.HORIZONTAL;
        fGbc.weightx = 1.0;
        fGbc.insets = new Insets(5, 0, 5, 2);
        form.add(field, fGbc);
    }
}
