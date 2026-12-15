package pl.edu.agh.kis.pz1.poker.client.gui.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.KeyboardFocusManager;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
import pl.edu.agh.kis.pz1.poker.client.gui.model.ActivityEntry;
import pl.edu.agh.kis.pz1.poker.client.gui.model.GuiGameState;
import pl.edu.agh.kis.pz1.poker.client.gui.model.PokerLabels;
import pl.edu.agh.kis.pz1.poker.client.gui.net.GuiPokerNetworkClient;
import pl.edu.agh.kis.pz1.poker.client.gui.sound.CasinoSoundEngine;
import pl.edu.agh.kis.pz1.poker.client.gui.theme.PokerTheme;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Główne okno graficznego klienta pokera zarządzające przełączaniem między ekranem startowym
 * ({@link LobbyLauncherPanel}) a pełnym stołem pokerowym ({@link PokerTableCanvas}), paskiem
 * akcji kontekstowych, panelem historii oraz komunikacją NIO.
 */
public final class PokerGuiFrame extends JFrame {

    private static final String VIEW_LAUNCHER = "LAUNCHER";
    private static final String VIEW_TABLE = "TABLE";

    private final GuiGameState state = new GuiGameState();
    private final CasinoSoundEngine sound = new CasinoSoundEngine();

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel rootPanel = new JPanel(cardLayout);

    private final LobbyLauncherPanel launcherPanel;
    private final PokerTableCanvas tableCanvas;
    private final ActivitySidebarPanel sidebarPanel;

    private final JLabel tableIdBadge = new JLabel("STÓŁ -");
    private final JLabel phaseBadge = new JLabel("POCZEKALNIA");
    private final JLabel stakesBadge = new JLabel("");
    private final LuxuryButton soundToggleButton;
    private final JPanel actionDock = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 10));

    private final String serverHost;
    private final int serverPort;
    private GuiPokerNetworkClient networkClient;
    private boolean sidebarVisible = true;

    /**
     * Tworzy główne okno aplikacji klienta GUI.
     *
     * @param initialHost adres serwera
     * @param initialPort port serwera
     */
    public PokerGuiFrame(String initialHost, int initialPort) {
        super("KosmiPoker — 5-Card Draw & Texas Hold'em (NIO GUI)");
        this.serverHost = initialHost;
        this.serverPort = initialPort;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1040, 720));
        setSize(new Dimension(1320, 840));
        setLocationRelativeTo(null);
        getContentPane().setBackground(PokerTheme.BG_DEEP);

        this.launcherPanel = new LobbyLauncherPanel(createLauncherListener());
        this.tableCanvas = new PokerTableCanvas(state, this::onHeroCardClicked);
        this.sidebarPanel = new ActivitySidebarPanel(this::sendRawCommand);
        this.soundToggleButton = new LuxuryButton("Dźwięk: WŁ", LuxuryButton.Variant.GHOST);

        JPanel tableScreen = buildTableScreen();
        rootPanel.add(launcherPanel, VIEW_LAUNCHER);
        rootPanel.add(tableScreen, VIEW_TABLE);
        add(rootPanel);

        installKeyboardShortcuts();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdownGracefully();
            }
        });

        cardLayout.show(rootPanel, VIEW_LAUNCHER);
        connectAsync(true, this::requestLobbiesQuietly);
    }

    private JPanel buildTableScreen() {
        JPanel screen = new JPanel(new BorderLayout());
        screen.setBackground(PokerTheme.BG_DEEP);

        // Górny pasek narzędziowy
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(PokerTheme.BG_ELEVATED);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, PokerTheme.BORDER_SUBTLE),
                new EmptyBorder(8, 16, 8, 16)));

        JPanel leftGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        leftGroup.setOpaque(false);

        tableIdBadge.setFont(PokerTheme.monoFont(Font.BOLD, 13.5f));
        tableIdBadge.setForeground(PokerTheme.GOLD_LIGHT);

        LuxuryButton copyIdBtn = new LuxuryButton("Kopiuj ID", LuxuryButton.Variant.GHOST);
        copyIdBtn.setPreferredSize(new Dimension(88, 30));
        copyIdBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        copyIdBtn.addActionListener(e -> copyGameIdToClipboard());

        phaseBadge.setFont(PokerTheme.uiFont(Font.BOLD, 12f));
        phaseBadge.setForeground(PokerTheme.EMERALD);

        stakesBadge.setFont(PokerTheme.monoFont(Font.PLAIN, 12f));
        stakesBadge.setForeground(PokerTheme.TEXT_SECONDARY);

        leftGroup.add(tableIdBadge);
        leftGroup.add(copyIdBtn);
        leftGroup.add(separatorDot());
        leftGroup.add(phaseBadge);
        leftGroup.add(separatorDot());
        leftGroup.add(stakesBadge);

        JPanel rightGroup = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightGroup.setOpaque(false);

        soundToggleButton.setPreferredSize(new Dimension(102, 30));
        soundToggleButton.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        soundToggleButton.addActionListener(e -> toggleSound());

        LuxuryButton statusBtn = new LuxuryButton("Odśwież", LuxuryButton.Variant.GHOST);
        statusBtn.setPreferredSize(new Dimension(84, 30));
        statusBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        statusBtn.addActionListener(e -> sendTableAction(MessageType.STATUS));

        LuxuryButton logBtn = new LuxuryButton("Dziennik", LuxuryButton.Variant.GHOST);
        logBtn.setPreferredSize(new Dimension(86, 30));
        logBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        logBtn.addActionListener(e -> {
            sidebarVisible = !sidebarVisible;
            sidebarPanel.setVisible(sidebarVisible);
            revalidate();
        });

        LuxuryButton leaveBtn = new LuxuryButton("Opuść stół", LuxuryButton.Variant.CRIMSON);
        leaveBtn.setPreferredSize(new Dimension(100, 30));
        leaveBtn.setFont(PokerTheme.uiFont(Font.BOLD, 11.5f));
        leaveBtn.addActionListener(e -> leaveCurrentTable());

        rightGroup.add(soundToggleButton);
        rightGroup.add(statusBtn);
        rightGroup.add(logBtn);
        rightGroup.add(leaveBtn);

        topBar.add(leftGroup, BorderLayout.WEST);
        topBar.add(rightGroup, BorderLayout.EAST);

        // Dolny pasek akcji kontekstowych
        actionDock.setBackground(PokerTheme.BG_ELEVATED);
        actionDock.setPreferredSize(new Dimension(0, 74));
        actionDock.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, PokerTheme.BORDER_GOLD_SOFT));

        screen.add(topBar, BorderLayout.NORTH);
        screen.add(tableCanvas, BorderLayout.CENTER);
        screen.add(sidebarPanel, BorderLayout.EAST);
        screen.add(actionDock, BorderLayout.SOUTH);
        return screen;
    }

    private LobbyLauncherPanel.Listener createLauncherListener() {
        return new LobbyLauncherPanel.Listener() {
            @Override
            public void onRefreshLobbies() {
                ensureConnectedAndRun(PokerGuiFrame.this::requestLobbiesQuietly);
            }

            @Override
            public void onCreateTable(
                    PokerVariant variant,
                    BettingLimit limit,
                    String name,
                    int players,
                    int ante,
                    int smallBet,
                    int chips,
                    int maxDraw) {
                ensureConnectedAndRun(() -> {
                    try {
                        networkClient.sendCreate(variant, limit, name, players, ante, smallBet, chips, maxDraw);
                        logOutgoing("CREATE " + variant + " " + limit + " " + name + " (" + players + " graczy)");
                    } catch (IOException ex) {
                        handleNetworkFailure("Nie udało się utworzyć stołu: " + ex.getMessage());
                    }
                });
            }

            @Override
            public void onJoinTable(String gameId, String name, Integer chips) {
                ensureConnectedAndRun(() -> {
                    try {
                        networkClient.sendJoin(gameId, name, chips);
                        logOutgoing("JOIN " + gameId + " jako " + name);
                    } catch (IOException ex) {
                        handleNetworkFailure("Nie udało się dołączyć do stołu: " + ex.getMessage());
                    }
                });
            }
        };
    }

    private void ensureConnectedAndRun(Runnable afterConnect) {
        if (networkClient != null && networkClient.isOpen()) {
            afterConnect.run();
            return;
        }
        connectAsync(false, afterConnect);
    }

    private void connectAsync(boolean silentOnFailure, Runnable onSuccess) {
        if (!silentOnFailure) {
            launcherPanel.showFeedback("Łączenie z serwerem...", false);
        }
        SwingWorker<GuiPokerNetworkClient, Void> worker = new SwingWorker<>() {
            @Override
            protected GuiPokerNetworkClient doInBackground() throws Exception {
                GuiPokerNetworkClient client = new GuiPokerNetworkClient(
                        serverHost,
                        serverPort,
                        line -> SwingUtilities.invokeLater(() -> handleServerLine(line)),
                        () -> SwingUtilities.invokeLater(() -> handleServerDisconnected()));
                client.connect();
                return client;
            }

            @Override
            protected void done() {
                try {
                    networkClient = get();
                    launcherPanel.clearFeedback();
                    launcherPanel.setConnectionState(true);
                    sidebarPanel.addEntry(state.appendActivity(
                            ActivityEntry.Category.INFO, "POŁĄCZONO", "Serwer " + serverHost + ":" + serverPort));
                    if (onSuccess != null) {
                        onSuccess.run();
                    }
                } catch (Exception ex) {
                    launcherPanel.setConnectionState(false);
                    if (!silentOnFailure) {
                        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                        launcherPanel.showFeedback("Błąd połączenia: " + cause.getMessage(), true);
                        sound.playErrorTone();
                    }
                }
            }
        };
        worker.execute();
    }

    private void requestLobbiesQuietly() {
        if (networkClient == null || !networkClient.isOpen() || state.isInTable()) {
            return;
        }
        try {
            networkClient.sendListGames();
        } catch (IOException ignored) {
            // Błąd odświeżania w tle obsłuży callback rozłączenia
        }
    }

    private void disconnectFromServer() {
        GuiPokerNetworkClient client = networkClient;
        networkClient = null;
        if (client != null) {
            try {
                if (client.isOpen()) {
                    client.sendMessage(ProtocolMessage.of(state.getGameId(), state.getMyPlayerId(), MessageType.QUIT));
                }
            } catch (IOException ignored) {
                // Zamknięcie gniazda i tak wyczyści stan
            }
            client.close();
        }
        state.resetTable();
        state.clearOpenLobbies();
        launcherPanel.setConnectionState(false);
        cardLayout.show(rootPanel, VIEW_LAUNCHER);
    }

    private void handleServerDisconnected() {
        networkClient = null;
        boolean wasInTable = state.isInTable();
        state.resetTable();
        state.clearOpenLobbies();
        launcherPanel.setConnectionState(false);
        cardLayout.show(rootPanel, VIEW_LAUNCHER);
        if (wasInTable) {
            launcherPanel.showFeedback("Połączenie z serwerem zostało zakończone.", true);
        }
    }

    private void handleServerLine(String rawLine) {
        ProtocolMessage msg;
        try {
            msg = ProtocolCodec.parse(rawLine);
        } catch (ProtocolException ex) {
            sidebarPanel.addEntry(state.appendActivity(ActivityEntry.Category.INFO, "SERWER", rawLine));
            return;
        }

        GuiGameState.StateUpdate update = state.apply(msg);
        if (update.activity() != null) {
            sidebarPanel.addEntry(update.activity());
        }

        if (update.lobbiesUpdated()) {
            launcherPanel.setOpenLobbies(state.getOpenLobbies());
            return;
        }

        if (msg.type() == MessageType.WELCOME) {
            cardLayout.show(rootPanel, VIEW_TABLE);
            tableCanvas.showToast("Dołączono do stołu " + state.getGameId() + " jako " + state.getMyPlayerId(),
                    false, 3000);
        }

        if (update.leftTable()) {
            cardLayout.show(rootPanel, VIEW_LAUNCHER);
            launcherPanel.showFeedback("Opuszczono stół. Możesz utworzyć nowy lub dołączyć do innego.", false);
            requestLobbiesQuietly();
            return;
        }

        if (update.handUpdated()) {
            tableCanvas.triggerDealAnimation();
            sound.playCardFlick();
        }
        if (update.moveOccurred()) {
            sound.playChipClink();
        }
        if (update.becameMyTurn()) {
            sound.playTurnChime();
        }
        if (update.gameEnded()) {
            sound.playWinFanfare();
        }
        if (update.errorCode() != null) {
            String desc = PokerLabels.errorDescription(update.errorCode());
            sound.playErrorTone();
            if (state.isInTable()) {
                tableCanvas.showToast(desc + " (" + update.errorCode() + ")", true, 4200);
            } else {
                launcherPanel.showFeedback(desc + " (" + update.errorCode() + ")", true);
            }
        }

        refreshTableChrome();
    }

    private void refreshTableChrome() {
        tableIdBadge.setText("STÓŁ " + (state.getGameId() != null ? state.getGameId().toUpperCase() : "-")
                + " • " + PokerLabels.variant(state.getVariant())
                + " (" + PokerLabels.bettingLimit(state.getBettingLimit()) + ")");
        phaseBadge.setText(PokerLabels.phase(state.getPhase()));
        String betLabel = state.getBettingLimit() == BettingLimit.NO_LIMIT
                ? "No-Limit (min " + state.getSmallBet() + ")"
                : "Bet " + state.getSmallBet() + "/" + state.getBigBet();
        stakesBadge.setText(state.getVariant() == PokerVariant.TEXAS_HOLDEM
                ? "Blinds " + Math.max(1, state.getSmallBet() / 2) + "/" + state.getSmallBet() + "  •  " + betLabel
                : "Ante " + state.getAnte() + "  •  " + betLabel);
        rebuildActionDock();
        tableCanvas.repaint();
    }

    private void rebuildActionDock() {
        actionDock.removeAll();
        GamePhase phase = state.getPhase();

        if (phase == GamePhase.LOBBY) {
            if (state.canStartGame()) {
                LuxuryButton startBtn = new LuxuryButton("ROZPOCZNIJ ROZDANIE", LuxuryButton.Variant.GOLD);
                startBtn.setPreferredSize(new Dimension(240, 48));
                startBtn.addActionListener(e -> sendTableAction(MessageType.START));
                actionDock.add(startBtn);
            } else {
                String msg = state.getPlayers().size() < state.getExpectedPlayers()
                        ? "Oczekiwanie na graczy (" + state.getPlayers().size() + "/" + state.getExpectedPlayers() + ")..."
                        : "Oczekiwanie aż inicjator rozpocznie rozdanie...";
                actionDock.add(dockStatusLabel(msg, PokerTheme.TEXT_SECONDARY));
            }
            LuxuryButton copyBtn = new LuxuryButton("Kopiuj ID stołu", state.getGameId(), LuxuryButton.Variant.GLASS);
            copyBtn.setPreferredSize(new Dimension(150, 48));
            copyBtn.addActionListener(e -> copyGameIdToClipboard());
            actionDock.add(copyBtn);
        } else if (phase == GamePhase.END) {
            LuxuryButton backBtn = new LuxuryButton("NOWA GRA / LOBBY", LuxuryButton.Variant.GOLD);
            backBtn.setPreferredSize(new Dimension(220, 48));
            backBtn.addActionListener(e -> leaveCurrentTable());
            actionDock.add(backBtn);
        } else if (state.isBettingTurn()) {
            LuxuryButton foldBtn = new LuxuryButton("PAS", "[F]", LuxuryButton.Variant.CRIMSON);
            foldBtn.setPreferredSize(new Dimension(126, 48));
            foldBtn.addActionListener(e -> sendTableAction(MessageType.FOLD));
            actionDock.add(foldBtn);

            if (state.canCheck()) {
                LuxuryButton checkBtn = new LuxuryButton("CZEKAJ", "[C]", LuxuryButton.Variant.SAPPHIRE);
                checkBtn.setPreferredSize(new Dimension(142, 48));
                checkBtn.addActionListener(e -> sendTableAction(MessageType.CHECK));
                actionDock.add(checkBtn);
            } else if (state.canCall()) {
                LuxuryButton callBtn = new LuxuryButton(
                        "SPRAWDŹ", "+" + state.getCallAmount() + " [C]", LuxuryButton.Variant.EMERALD);
                callBtn.setPreferredSize(new Dimension(156, 48));
                callBtn.addActionListener(e -> sendTableAction(MessageType.CALL));
                actionDock.add(callBtn);
            }

            if (state.getBettingLimit() == BettingLimit.NO_LIMIT && (state.canBet() || state.canRaise())) {
                int minAmt = state.getNoLimitMinAmount();
                int maxAmt = state.getNoLimitMaxAmount();
                MessageType actionType = state.canBet() ? MessageType.BET : MessageType.RAISE;
                String actionLabel = state.canBet() ? "POSTAW" : "PODBIJ DO";

                JTextField amountField = new JTextField(String.valueOf(minAmt), 5);
                amountField.setFont(PokerTheme.monoFont(Font.BOLD, 14f));
                amountField.setForeground(PokerTheme.GOLD_LIGHT);
                amountField.setCaretColor(PokerTheme.GOLD_LIGHT);
                amountField.setBackground(PokerTheme.BG_INPUT);
                amountField.setHorizontalAlignment(JTextField.CENTER);
                amountField.setPreferredSize(new Dimension(84, 44));
                amountField.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(PokerTheme.BORDER_GOLD_SOFT, 1, true),
                        new EmptyBorder(4, 6, 4, 6)));
                actionDock.add(amountField);

                LuxuryButton wagerBtn = new LuxuryButton(actionLabel, "min " + minAmt, LuxuryButton.Variant.GOLD);
                wagerBtn.setPreferredSize(new Dimension(148, 48));
                wagerBtn.addActionListener(e -> submitNoLimitWager(actionType, amountField.getText()));
                actionDock.add(wagerBtn);

                LuxuryButton allInBtn = new LuxuryButton("ALL-IN", String.valueOf(maxAmt), LuxuryButton.Variant.CRIMSON);
                allInBtn.setPreferredSize(new Dimension(126, 48));
                allInBtn.addActionListener(e -> sendTableBetWithAmount(actionType, maxAmt));
                actionDock.add(allInBtn);
            } else if (state.canBet()) {
                LuxuryButton betBtn = new LuxuryButton(
                        "POSTAW", "+" + state.getBetStep() + " [B]", LuxuryButton.Variant.GOLD);
                betBtn.setPreferredSize(new Dimension(156, 48));
                betBtn.addActionListener(e -> sendTableAction(MessageType.BET));
                actionDock.add(betBtn);
            } else if (state.canRaise()) {
                LuxuryButton raiseBtn = new LuxuryButton(
                        "PODBIJ",
                        "+" + state.getBetStep() + " (" + state.getRaisesLeft() + " zost.)",
                        LuxuryButton.Variant.GOLD);
                raiseBtn.setPreferredSize(new Dimension(176, 48));
                raiseBtn.addActionListener(e -> sendTableAction(MessageType.RAISE));
                actionDock.add(raiseBtn);
            }
        } else if (phase == GamePhase.DRAW && state.isMyTurn()) {
            int count = state.getSelectedDrawIndices().size();

            LuxuryButton standPatBtn = new LuxuryButton("ZACHOWAJ WSZYSTKIE", "0 kart", LuxuryButton.Variant.GLASS);
            standPatBtn.setPreferredSize(new Dimension(196, 48));
            standPatBtn.addActionListener(e -> sendDrawAction(List.of()));
            actionDock.add(standPatBtn);

            String drawTitle = count == 0 ? "WYMIEŃ WYBRANE" : "WYMIEŃ (" + count + ")";
            LuxuryButton drawBtn = new LuxuryButton(
                    drawTitle, "Limit: " + state.getMaxDraw() + " [Enter]", LuxuryButton.Variant.GOLD);
            drawBtn.setPreferredSize(new Dimension(196, 48));
            drawBtn.setEnabled(count > 0);
            drawBtn.addActionListener(e -> sendDrawAction(state.getSelectedDrawIndicesSorted()));
            actionDock.add(drawBtn);

            if (count > 0) {
                LuxuryButton clearBtn = new LuxuryButton("Wyczyść wybór", LuxuryButton.Variant.GHOST);
                clearBtn.setPreferredSize(new Dimension(126, 48));
                clearBtn.addActionListener(e -> {
                    state.clearDrawSelection();
                    rebuildActionDock();
                    tableCanvas.repaint();
                });
                actionDock.add(clearBtn);
            }
        } else if (phase != null) {
            String activePlayer = state.displayName(state.getCurrentTurnPlayerId());
            actionDock.add(dockStatusLabel(
                    "Oczekiwanie na ruch gracza: " + activePlayer + "  •  " + PokerLabels.phase(phase),
                    PokerTheme.GOLD_LIGHT));
        }

        actionDock.revalidate();
        actionDock.repaint();
    }

    private void onHeroCardClicked(int cardIndex) {
        if (state.toggleDrawSelection(cardIndex)) {
            sound.playCardFlick();
            rebuildActionDock();
            tableCanvas.repaint();
        }
    }

    private void submitNoLimitWager(MessageType type, String rawAmount) {
        try {
            int amount = Integer.parseInt(rawAmount.trim());
            sendTableBetWithAmount(type, amount);
        } catch (NumberFormatException ex) {
            sound.playErrorTone();
            tableCanvas.showToast("Podaj poprawną liczbę całkowitą jako kwotę zakładu.", true, 3000);
        }
    }

    private void sendTableBetWithAmount(MessageType type, int amount) {
        if (networkClient == null || !networkClient.isOpen() || !state.isInTable()) {
            return;
        }
        try {
            networkClient.sendBetWithAmount(state.getGameId(), state.getMyPlayerId(), type, amount);
            logOutgoing(type.name() + " " + amount);
        } catch (IOException ex) {
            handleNetworkFailure("Błąd wysyłania akcji " + type.name() + ": " + ex.getMessage());
        }
    }

    private void sendTableAction(MessageType type) {
        if (networkClient == null || !networkClient.isOpen() || !state.isInTable()) {
            return;
        }
        try {
            networkClient.sendAction(state.getGameId(), state.getMyPlayerId(), type);
            logOutgoing(type.name());
        } catch (IOException ex) {
            handleNetworkFailure("Błąd wysyłania akcji " + type.name() + ": " + ex.getMessage());
        }
    }

    private void sendDrawAction(List<Integer> indices) {
        if (networkClient == null || !networkClient.isOpen() || !state.isInTable()) {
            return;
        }
        try {
            networkClient.sendDraw(state.getGameId(), state.getMyPlayerId(), indices);
            logOutgoing("DRAW " + (indices.isEmpty() ? "-" : indices.toString()));
        } catch (IOException ex) {
            handleNetworkFailure("Błąd wysyłania wymiany kart: " + ex.getMessage());
        }
    }

    private void sendRawCommand(String rawLine) {
        if (networkClient == null || !networkClient.isOpen()) {
            tableCanvas.showToast("Brak aktywnego połączenia z serwerem.", true, 3000);
            return;
        }
        try {
            networkClient.sendRawLine(rawLine);
            logOutgoing("RAW: " + rawLine);
        } catch (IOException ex) {
            handleNetworkFailure("Błąd wysyłania ramki RAW: " + ex.getMessage());
        }
    }

    private void leaveCurrentTable() {
        if (state.getPhase() == GamePhase.END) {
            // Po zakończeniu rozdania można od razu wrócić do launchera na tym samym połączeniu
            if (networkClient != null && networkClient.isOpen() && state.isInTable()) {
                try {
                    networkClient.sendAction(state.getGameId(), state.getMyPlayerId(), MessageType.LEAVE);
                } catch (IOException ignored) {
                    // Fallback poniżej
                }
            }
            state.resetTable();
            cardLayout.show(rootPanel, VIEW_LAUNCHER);
            requestLobbiesQuietly();
            return;
        }
        sendTableAction(MessageType.LEAVE);
    }

    private void copyGameIdToClipboard() {
        String id = state.getGameId();
        if (id == null) {
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(id), null);
        tableCanvas.showToast("Skopiowano ID stołu: " + id, false, 2400);
    }

    private void toggleSound() {
        boolean next = !sound.isEnabled();
        sound.setEnabled(next);
        soundToggleButton.setText(next ? "Dźwięk: WŁ" : "Dźwięk: WYŁ");
    }

    private void logOutgoing(String text) {
        sidebarPanel.addEntry(state.appendActivity(ActivityEntry.Category.OUTGOING, "WYSŁANO", text));
    }

    private void handleNetworkFailure(String message) {
        sound.playErrorTone();
        if (state.isInTable()) {
            tableCanvas.showToast(message, true, 4000);
        } else {
            launcherPanel.showFeedback(message, true);
        }
    }

    private void installKeyboardShortcuts() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(e -> {
            if (e.getID() != KeyEvent.KEY_PRESSED || !state.isInTable()) {
                return false;
            }
            if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof JTextField
                    || sidebarPanel.isRawInputFocused()) {
                return false;
            }
            if (state.getPhase() == GamePhase.DRAW && state.isMyTurn()) {
                int code = e.getKeyCode();
                if (code >= KeyEvent.VK_1 && code <= KeyEvent.VK_5) {
                    onHeroCardClicked(code - KeyEvent.VK_1);
                    return true;
                }
                if (code == KeyEvent.VK_ENTER) {
                    sendDrawAction(state.getSelectedDrawIndicesSorted());
                    return true;
                }
            } else if (state.isBettingTurn()) {
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_F -> {
                        sendTableAction(MessageType.FOLD);
                        return true;
                    }
                    case KeyEvent.VK_C -> {
                        if (state.canCheck()) {
                            sendTableAction(MessageType.CHECK);
                            return true;
                        }
                        if (state.canCall()) {
                            sendTableAction(MessageType.CALL);
                            return true;
                        }
                    }
                    case KeyEvent.VK_B -> {
                        if (state.canBet()) {
                            sendTableAction(MessageType.BET);
                            return true;
                        }
                    }
                    case KeyEvent.VK_R -> {
                        if (state.canRaise()) {
                            sendTableAction(MessageType.RAISE);
                            return true;
                        }
                    }
                    default -> {
                        // Pozostałe klawisze nieobsługiwane
                    }
                }
            }
            return false;
        });
    }

    private void shutdownGracefully() {
        tableCanvas.stopAnimations();
        disconnectFromServer();
    }

    private static JLabel separatorDot() {
        JLabel dot = new JLabel("•");
        dot.setForeground(PokerTheme.TEXT_MUTED);
        return dot;
    }

    private static JLabel dockStatusLabel(String text, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(PokerTheme.uiFont(Font.BOLD, 14f));
        label.setForeground(color);
        label.setBorder(new EmptyBorder(12, 8, 12, 8));
        return label;
    }
}
