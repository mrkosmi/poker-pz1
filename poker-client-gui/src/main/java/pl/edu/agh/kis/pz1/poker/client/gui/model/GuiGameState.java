package pl.edu.agh.kis.pz1.poker.client.gui.model;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;
import pl.edu.agh.kis.pz1.poker.model.eval.HandEvaluator;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Centralny model stanu klienta GUI aktualizowany deterministycznie na podstawie komunikatów
 * protokołu serwera. Nie posiada zależności od Swinga, dzięki czemu może być w pełni testowany
 * jednostkowo.
 */
public final class GuiGameState {

    private static final int MAX_ACTIVITY_ENTRIES = 200;

    /**
     * Podsumowanie efektu zastosowania pojedynczego komunikatu z serwera, pozwalające warstwie UI
     * uruchomić odpowiednie animacje, dźwięki i powiadomienia.
     *
     * @param handUpdated czy zaktualizowano prywatną rękę gracza (animacja rozdania/wymiany)
     * @param becameMyTurn czy tura właśnie przeszła na lokalnego gracza
     * @param moveOccurred czy wykonano ruch licytacji
     * @param gameEnded czy rozdanie właśnie się zakończyło
     * @param leftTable czy lokalny gracz opuścił stół ({@code OK ACTION=LEAVE/QUIT})
     * @param errorCode kod błędu z ramki {@code ERR} lub {@code null}
     * @param lobbiesUpdated czy zaktualizowano listę otwartych stołów ({@code GAMES})
     * @param activity nowy wpis historii zdarzeń lub {@code null}
     */
    public record StateUpdate(
            boolean handUpdated,
            boolean becameMyTurn,
            boolean moveOccurred,
            boolean gameEnded,
            boolean leftTable,
            String errorCode,
            boolean lobbiesUpdated,
            ActivityEntry activity) {

        static StateUpdate plain(ActivityEntry activity) {
            return new StateUpdate(false, false, false, false, false, null, false, activity);
        }
    }

    private String gameId;
    private String myPlayerId;
    private PokerVariant variant = PokerVariant.FIVE_CARD_DRAW;
    private BettingLimit bettingLimit = BettingLimit.FIXED_LIMIT;
    private GamePhase phase;
    private int expectedPlayers = 3;
    private String initiatorId;
    private int ante = 10;
    private int smallBet = 10;
    private int bigBet = 20;
    private int minChips = 130;
    private int maxDraw = 5;

    private String currentTurnPlayerId;
    private int pot;
    private int currentBet;
    private int callAmount;
    private int betStep;
    private int raisesLeft;
    private String endReason;

    private final Map<String, PlayerView> players = new LinkedHashMap<>();
    private final List<Card> myHand = new ArrayList<>();
    private final List<Card> communityCards = new ArrayList<>();
    private HandValue myHandValue;
    private final Set<Integer> selectedDrawIndices = new LinkedHashSet<>();
    private final List<ActivityEntry> activityLog = new ArrayList<>();
    private final List<LobbySummary> openLobbies = new ArrayList<>();

    /**
     * Tworzy pusty stan klienta przed dołączeniem do stołu.
     */
    public GuiGameState() {
    }

    /**
     * Stosuje zdekodowaną wiadomość z serwera do stanu stołu.
     *
     * @param msg wiadomość protokołu od serwera
     * @return opis zdarzeń wymagających reakcji UI
     */
    public StateUpdate apply(ProtocolMessage msg) {
        return switch (msg.type()) {
            case WELCOME -> handleWelcome(msg);
            case LOBBY -> handleLobby(msg);
            case GAMES -> handleGames(msg);
            case HAND -> handleHand(msg);
            case BOARD -> handleBoard(msg);
            case TURN -> handleTurn(msg);
            case MOVE -> handleMove(msg);
            case DRAW_DONE -> handleDrawDone(msg);
            case STATE -> handleState(msg);
            case SHOWDOWN -> handleShowdown(msg);
            case END -> handleEnd(msg);
            case OK -> handleOk(msg);
            case ERR -> handleErr(msg);
            default -> StateUpdate.plain(null);
        };
    }

    /**
     * Czyści stan stołu (np. po opuszczeniu gry lub rozłączeniu), zachowując historię zdarzeń.
     */
    public void resetTable() {
        this.gameId = null;
        this.myPlayerId = null;
        this.variant = PokerVariant.FIVE_CARD_DRAW;
        this.bettingLimit = BettingLimit.FIXED_LIMIT;
        this.phase = null;
        this.initiatorId = null;
        this.currentTurnPlayerId = null;
        this.pot = 0;
        this.currentBet = 0;
        this.callAmount = 0;
        this.betStep = 0;
        this.raisesLeft = 0;
        this.endReason = null;
        this.players.clear();
        this.myHand.clear();
        this.communityCards.clear();
        this.myHandValue = null;
        this.selectedDrawIndices.clear();
    }

    /**
     * Przełącza zaznaczenie karty o podanym indeksie ({@code 0..4}) w fazie wymiany.
     *
     * @param cardIndex indeks karty w ręce ({@code 0..4})
     * @return {@code true}, jeśli stan zaznaczenia uległ zmianie
     */
    public boolean toggleDrawSelection(int cardIndex) {
        if (!isMyTurn() || phase != GamePhase.DRAW) {
            return false;
        }
        if (cardIndex < 0 || cardIndex >= myHand.size()) {
            return false;
        }
        if (selectedDrawIndices.contains(cardIndex)) {
            selectedDrawIndices.remove(cardIndex);
            return true;
        }
        if (selectedDrawIndices.size() >= maxDraw) {
            return false;
        }
        selectedDrawIndices.add(cardIndex);
        return true;
    }

    /**
     * Usuwa wszystkie zaznaczenia kart do wymiany.
     */
    public void clearDrawSelection() {
        selectedDrawIndices.clear();
    }

    /**
     * Dopisuje wpis lokalny (np. wysłane polecenie lub komunikat informacyjny) do historii zdarzeń.
     *
     * @param category kategoria wpisu
     * @param title krótki tytuł
     * @param message treść wpisu
     * @return utworzony wpis
     */
    public ActivityEntry appendActivity(ActivityEntry.Category category, String title, String message) {
        ActivityEntry entry = new ActivityEntry(LocalTime.now(), category, title, message);
        activityLog.add(entry);
        if (activityLog.size() > MAX_ACTIVITY_ENTRIES) {
            activityLog.removeFirst();
        }
        return entry;
    }

    /**
     * Zwraca czytelną nazwę gracza ({@code Imię}) lub identyfikator, gdy imię nie jest znane.
     *
     * @param playerId identyfikator gracza
     * @return czytelna nazwa gracza
     */
    public String displayName(String playerId) {
        if (playerId == null || ProtocolCodec.ABSENT_TOKEN.equals(playerId)) {
            return "-";
        }
        PlayerView pv = players.get(playerId);
        return pv != null ? pv.name() : playerId;
    }

    /**
     * Zwraca, czy klient jest aktualnie przypisany do stołu.
     *
     * @return {@code true}, gdy {@code gameId} i {@code myPlayerId} są ustawione
     */
    public boolean isInTable() {
        return gameId != null && myPlayerId != null;
    }

    /**
     * Zwraca, czy aktualnie trwa tura lokalnego gracza.
     *
     * @return {@code true}, gdy {@code myPlayerId} pokrywa się z {@code currentTurnPlayerId}
     */
    public boolean isMyTurn() {
        return myPlayerId != null && myPlayerId.equals(currentTurnPlayerId);
    }

    /**
     * Zwraca, czy lokalny gracz jest inicjatorem stołu.
     *
     * @return {@code true}, gdy lokalny gracz jest inicjatorem
     */
    public boolean isInitiator() {
        return myPlayerId != null && myPlayerId.equals(initiatorId);
    }

    /**
     * Zwraca, czy w fazie {@code LOBBY} można już rozpocząć rozdanie.
     *
     * @return {@code true}, gdy lokalny gracz jest inicjatorem i osiągnięto wymaganą liczbę graczy
     */
    public boolean canStartGame() {
        return phase == GamePhase.LOBBY && isInitiator() && players.size() >= expectedPlayers;
    }

    /**
     * Zwraca, czy lokalny gracz może wykonać {@code CHECK}.
     *
     * @return {@code true} w fazie licytacji, w swojej turze, gdy {@code callAmount == 0}
     */
    public boolean canCheck() {
        return isBettingTurn() && callAmount == 0;
    }

    /**
     * Zwraca, czy lokalny gracz może wykonać {@code CALL}.
     *
     * @return {@code true} w fazie licytacji, w swojej turze, gdy {@code callAmount > 0}
     */
    public boolean canCall() {
        return isBettingTurn() && callAmount > 0;
    }

    /**
     * Zwraca, czy lokalny gracz może wykonać {@code BET}.
     *
     * @return {@code true} w fazie licytacji, w swojej turze, gdy {@code currentBet == 0}
     */
    public boolean canBet() {
        return isBettingTurn() && currentBet == 0;
    }

    /**
     * Zwraca, czy lokalny gracz może wykonać {@code RAISE}.
     *
     * @return {@code true} w fazie licytacji, w swojej turze, gdy istnieje zakład i wolne podbicie / żetony
     */
    public boolean canRaise() {
        if (!isBettingTurn() || currentBet <= 0 || raisesLeft == 0) {
            return false;
        }
        if (bettingLimit == BettingLimit.NO_LIMIT) {
            PlayerView me = getMyPlayer();
            return me != null && me.chips() > callAmount;
        }
        return true;
    }

    /**
     * Zwraca minimalną poprawną kwotę dla {@code BET} lub minimalny docelowy zakład dla {@code RAISE} w No-Limit.
     *
     * @return minimalna kwota (ograniczona maksymalnym możliwym zakładem gracza)
     */
    public int getNoLimitMinAmount() {
        int max = getNoLimitMaxAmount();
        if (max <= 0) {
            return 0;
        }
        int min = currentBet == 0 ? betStep : currentBet + betStep;
        return Math.min(min, max);
    }

    /**
     * Zwraca maksymalną kwotę dla {@code BET} lub maksymalny docelowy zakład ({@code all-in}) dla {@code RAISE}.
     *
     * @return maksymalna kwota zakładu / podbicia w bieżącej rundzie
     */
    public int getNoLimitMaxAmount() {
        PlayerView me = getMyPlayer();
        if (me == null) {
            return 0;
        }
        if (currentBet == 0) {
            return me.chips();
        }
        return Math.max(0, currentBet - callAmount) + me.chips();
    }

    /**
     * Zwraca, czy lokalny gracz może wykonać {@code FOLD}.
     *
     * @return {@code true} w fazie licytacji w swojej turze
     */
    public boolean canFold() {
        return isBettingTurn();
    }

    /**
     * Zwraca, czy trwa faza licytacji i tura należy do lokalnego gracza.
     *
     * @return {@code true} w fazie licytacji podczas własnej tury
     */
    public boolean isBettingTurn() {
        return isMyTurn() && isBettingPhase(phase);
    }

    /**
     * Sprawdza, czy podana faza jest rundą licytacji (dla 5-Card Draw lub Texas Hold'em).
     *
     * @param p faza gry
     * @return {@code true} dla rund licytacji
     */
    public static boolean isBettingPhase(GamePhase p) {
        return p == GamePhase.BET1
                || p == GamePhase.BET2
                || p == GamePhase.PRE_FLOP
                || p == GamePhase.FLOP
                || p == GamePhase.TURN
                || p == GamePhase.RIVER;
    }

    /**
     * Zwraca posortowaną listę indeksów kart zaznaczonych do wymiany.
     *
     * @return niemodyfikowalna posortowana lista indeksów
     */
    public List<Integer> getSelectedDrawIndicesSorted() {
        List<Integer> sorted = new ArrayList<>(selectedDrawIndices);
        Collections.sort(sorted);
        return List.copyOf(sorted);
    }

    /**
     * Zwraca widok lokalnego gracza lub {@code null}, gdy gracz nie siedzi przy stole.
     *
     * @return {@link PlayerView} lokalnego gracza albo {@code null}
     */
    public PlayerView getMyPlayer() {
        return myPlayerId == null ? null : players.get(myPlayerId);
    }

    /**
     * Zwraca listę przeciwników w kolejności miejsc przy stole, zaczynając od gracza siedzącego
     * bezpośrednio po lewej stronie lokalnego gracza (zgodnie z ruchem wskazówek zegara).
     *
     * @return lista przeciwników w kolejności zegarowej
     */
    public List<PlayerView> getOpponentsClockwise() {
        List<PlayerView> all = new ArrayList<>(players.values());
        if (all.isEmpty()) {
            return List.of();
        }
        int myIdx = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(myPlayerId)) {
                myIdx = i;
                break;
            }
        }
        if (myIdx < 0) {
            return List.copyOf(all);
        }
        List<PlayerView> opponents = new ArrayList<>(Math.max(0, all.size() - 1));
        for (int offset = 1; offset < all.size(); offset++) {
            opponents.add(all.get((myIdx + offset) % all.size()));
        }
        return List.copyOf(opponents);
    }

    /** @return identyfikator bieżącej gry lub {@code null} */
    public String getGameId() {
        return gameId;
    }

    /** @return identyfikator lokalnego gracza lub {@code null} */
    public String getMyPlayerId() {
        return myPlayerId;
    }

    /** @return wariant pokera bieżącego stołu */
    public PokerVariant getVariant() {
        return variant;
    }

    /** @return struktura limitów licytacji bieżącego stołu */
    public BettingLimit getBettingLimit() {
        return bettingLimit;
    }

    /** @return aktualna faza gry lub {@code null} */
    public GamePhase getPhase() {
        return phase;
    }

    /** @return docelowa liczba graczy przy stole */
    public int getExpectedPlayers() {
        return expectedPlayers;
    }

    /** @return identyfikator inicjatora stołu */
    public String getInitiatorId() {
        return initiatorId;
    }

    /** @return wysokość ante */
    public int getAnte() {
        return ante;
    }

    /** @return stawka małego zakładu ({@code BET1}) */
    public int getSmallBet() {
        return smallBet;
    }

    /** @return stawka dużego zakładu ({@code BET2}) */
    public int getBigBet() {
        return bigBet;
    }

    /** @return minimalna wymagana liczba żetonów przy wejściu */
    public int getMinChips() {
        return minChips;
    }

    /** @return maksymalna liczba kart do wymiany */
    public int getMaxDraw() {
        return maxDraw;
    }

    /** @return identyfikator gracza, do którego należy bieżąca tura */
    public String getCurrentTurnPlayerId() {
        return currentTurnPlayerId;
    }

    /** @return aktualna pula stołu */
    public int getPot() {
        return pot;
    }

    /** @return bieżący zakład rundy */
    public int getCurrentBet() {
        return currentBet;
    }

    /** @return kwota dopłaty ({@code CALL}) w bieżącej turze */
    public int getCallAmount() {
        return callAmount;
    }

    /** @return krok licytacji w bieżącej rundzie */
    public int getBetStep() {
        return betStep;
    }

    /** @return liczba pozostałych podbić w bieżącej rundzie */
    public int getRaisesLeft() {
        return raisesLeft;
    }

    /** @return powód zakończenia rozdania ({@code SHOWDOWN} lub {@code FOLD}) albo {@code null} */
    public String getEndReason() {
        return endReason;
    }

    /** @return niemodyfikowalna lista wszystkich graczy przy stole */
    public List<PlayerView> getPlayers() {
        return List.copyOf(players.values());
    }

    /** @return niemodyfikowalna lista kart lokalnego gracza */
    public List<Card> getMyHand() {
        return List.copyOf(myHand);
    }

    /** @return niemodyfikowalna lista kart wspólnych na stole (Texas Hold'em) */
    public List<Card> getCommunityCards() {
        return List.copyOf(communityCards);
    }

    /** @return aktualnie obliczona wartość ręki lokalnego gracza lub {@code null} */
    public HandValue getMyHandValue() {
        return myHandValue;
    }

    /** @return niemodyfikowalny zbiór indeksów kart zaznaczonych do wymiany */
    public Set<Integer> getSelectedDrawIndices() {
        return Collections.unmodifiableSet(selectedDrawIndices);
    }

    /** @return niemodyfikowalna lista wpisów historii zdarzeń */
    public List<ActivityEntry> getActivityLog() {
        return List.copyOf(activityLog);
    }

    /** @return niemodyfikowalna lista ostatnio pobranych otwartych stołów ({@code GAMES}) */
    public List<LobbySummary> getOpenLobbies() {
        return List.copyOf(openLobbies);
    }

    /**
     * Czyści zapamiętaną listę otwartych stołów (np. po rozłączeniu z serwerem).
     */
    public void clearOpenLobbies() {
        openLobbies.clear();
    }

    private StateUpdate handleWelcome(ProtocolMessage msg) {
        resetTable();
        this.gameId = msg.getParam("GAME");
        this.myPlayerId = msg.getParam("PLAYER");
        int chips = parseIntSafe(msg.getParam("CHIPS"), 0);
        this.phase = GamePhase.LOBBY;
        players.put(myPlayerId, PlayerView.active(myPlayerId, myPlayerId, chips));
        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.LOBBY,
                "DOŁĄCZONO",
                "Stół " + gameId + " • gracz " + myPlayerId + " (" + chips + " żetonów)");
        return StateUpdate.plain(entry);
    }

    private StateUpdate handleLobby(ProtocolMessage msg) {
        this.phase = GamePhase.LOBBY;
        this.variant = parseVariant(msg.getParam("VARIANT"), variant);
        this.bettingLimit = parseBettingLimit(msg.getParam("LIMIT"), bettingLimit);
        this.initiatorId = msg.getParam("INITIATOR");
        this.ante = parseIntSafe(msg.getParam("ANTE"), ante);
        this.smallBet = parseIntSafe(msg.getParam("SMALL_BET"), smallBet);
        this.bigBet = parseIntSafe(msg.getParam("BIG_BET"), bigBet);
        this.minChips = parseIntSafe(msg.getParam("MIN_CHIPS"), minChips);
        this.maxDraw = parseIntSafe(msg.getParam("MAX_DRAW"), maxDraw);

        String playersRatio = msg.getParam("PLAYERS");
        if (playersRatio != null && playersRatio.contains("/")) {
            String[] parts = playersRatio.split("/");
            if (parts.length == 2) {
                this.expectedPlayers = parseIntSafe(parts[1], expectedPlayers);
            }
        }

        players.clear();
        String members = msg.getParam("MEMBERS");
        if (members != null && !members.isBlank()) {
            for (String token : members.split(",")) {
                String[] parts = token.split(":");
                if (parts.length >= 3) {
                    String id = parts[0];
                    String name = parts[1];
                    int chips = parseIntSafe(parts[2], 0);
                    players.put(id, PlayerView.active(id, name, chips));
                }
            }
        }

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.LOBBY,
                "LOBBY",
                "Gracze " + players.size() + "/" + expectedPlayers
                        + " • inicjator: " + displayName(initiatorId));
        return StateUpdate.plain(entry);
    }

    private StateUpdate handleHand(ProtocolMessage msg) {
        List<Card> parsed = parseCards(msg.getParam("CARDS"));
        myHand.clear();
        myHand.addAll(parsed);
        recomputeMyHandValue();
        selectedDrawIndices.clear();

        String categoryText = myHandValue != null
                ? " (" + PokerLabels.handCategory(myHandValue.category()) + ")"
                : "";
        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.INFO,
                "TWOJE KARTY",
                "Otrzymano " + myHand.size() + " kart" + categoryText);
        return new StateUpdate(true, false, false, false, false, null, false, entry);
    }

    private StateUpdate handleBoard(ProtocolMessage msg) {
        this.phase = parsePhase(msg.getParam("PHASE"), phase);
        List<Card> parsed = parseCards(msg.getParam("CARDS"));
        communityCards.clear();
        communityCards.addAll(parsed);
        recomputeMyHandValue();

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.INFO,
                PokerLabels.phase(phase),
                "Karty na stole: " + msg.getParam("CARDS"));
        return new StateUpdate(true, false, false, false, false, null, false, entry);
    }

    private StateUpdate handleGames(ProtocolMessage msg) {
        openLobbies.clear();
        openLobbies.addAll(LobbySummary.parseList(msg.getParam("LOBBIES")));
        return new StateUpdate(false, false, false, false, false, null, true, null);
    }

    private StateUpdate handleTurn(ProtocolMessage msg) {
        GamePhase previousPhase = this.phase;
        String previousTurn = this.currentTurnPlayerId;

        GamePhase nextPhase = parsePhase(msg.getParam("PHASE"), phase);
        this.phase = nextPhase;
        this.currentTurnPlayerId = msg.getParam("PLAYER");
        this.pot = parseIntSafe(msg.getParam("POT"), pot);
        this.currentBet = parseIntSafe(msg.getParam("CURRENT_BET"), currentBet);
        this.callAmount = parseIntSafe(msg.getParam("CALL"), callAmount);
        this.betStep = parseIntSafe(msg.getParam("STEP"), betStep);
        this.raisesLeft = parseIntSafe(msg.getParam("RAISES_LEFT"), raisesLeft);

        if (previousPhase == GamePhase.LOBBY && nextPhase == GamePhase.BET1) {
            // Na starcie rozdania 5-Card Draw serwer pobiera ante od każdego gracza przy stole
            for (Map.Entry<String, PlayerView> e : new ArrayList<>(players.entrySet())) {
                PlayerView pv = e.getValue();
                players.put(e.getKey(), pv.withChips(Math.max(0, pv.chips() - ante)));
            }
        } else if (previousPhase == GamePhase.LOBBY && nextPhase == GamePhase.PRE_FLOP) {
            // Na starcie rozdania Texas Hold'em serwer pobiera ewentualne ante oraz Small/Big Blind
            int sb = Math.max(1, smallBet / 2);
            int bb = smallBet;
            int idx = 0;
            for (Map.Entry<String, PlayerView> e : new ArrayList<>(players.entrySet())) {
                int deduction = ante + (idx == 0 ? sb : (idx == 1 ? bb : 0));
                PlayerView pv = e.getValue();
                players.put(e.getKey(), pv.withChips(Math.max(0, pv.chips() - deduction)));
                idx++;
            }
        }
        if (previousPhase != nextPhase) {
            clearTransientActions();
            selectedDrawIndices.clear();
        }

        boolean becameMyTurn = myPlayerId != null
                && myPlayerId.equals(currentTurnPlayerId)
                && (!myPlayerId.equals(previousTurn) || previousPhase != nextPhase);

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.TURN,
                PokerLabels.phase(nextPhase),
                "Tura: " + displayName(currentTurnPlayerId) + " • pula " + pot);
        return new StateUpdate(false, becameMyTurn, false, false, false, null, false, entry);
    }

    private StateUpdate handleMove(ProtocolMessage msg) {
        String actorId = msg.getParam("PLAYER");
        String action = msg.getParam("ACTION");
        this.pot = parseIntSafe(msg.getParam("POT"), pot);
        this.currentBet = parseIntSafe(msg.getParam("CURRENT_BET"), currentBet);
        int actorChips = parseIntSafe(msg.getParam("CHIPS"), -1);

        boolean isFold = "FOLD".equals(action) || "LEAVE".equals(action);
        PlayerView existing = players.get(actorId);
        if (existing != null) {
            int updatedChips = actorChips >= 0 ? actorChips : existing.chips();
            players.put(actorId, existing.withMove(
                    updatedChips,
                    existing.folded() || isFold,
                    PokerLabels.action(action)));
        }

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.MOVE,
                "RUCH",
                displayName(actorId) + " → " + PokerLabels.action(action) + " (pula: " + pot + ")");
        return new StateUpdate(false, false, true, false, false, null, false, entry);
    }

    private StateUpdate handleDrawDone(ProtocolMessage msg) {
        String actorId = msg.getParam("PLAYER");
        int count = parseIntSafe(msg.getParam("COUNT"), 0);
        PlayerView existing = players.get(actorId);
        if (existing != null) {
            String label = count == 0 ? "BEZ WYMIANY" : "WYMIANA: " + count;
            players.put(actorId, existing.withLastAction(label));
        }

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.DRAW,
                "WYMIANA",
                displayName(actorId) + (count == 0 ? " zachował wszystkie karty" : " wymienił kart: " + count));
        return new StateUpdate(false, false, true, false, false, null, false, entry);
    }

    private StateUpdate handleState(ProtocolMessage msg) {
        this.phase = parsePhase(msg.getParam("PHASE"), phase);
        String turn = msg.getParam("TURN");
        this.currentTurnPlayerId = ProtocolCodec.ABSENT_TOKEN.equals(turn) ? null : turn;
        this.pot = parseIntSafe(msg.getParam("POT"), pot);
        this.currentBet = parseIntSafe(msg.getParam("CURRENT_BET"), currentBet);
        this.callAmount = parseIntSafe(msg.getParam("CALL"), callAmount);
        this.betStep = parseIntSafe(msg.getParam("STEP"), betStep);
        this.raisesLeft = parseIntSafe(msg.getParam("RAISES_LEFT"), raisesLeft);

        String handParam = msg.getParam("HAND");
        boolean handUpdated = false;
        if (handParam != null && !ProtocolCodec.ABSENT_TOKEN.equals(handParam)) {
            List<Card> parsed = parseCards(handParam);
            if (!parsed.equals(myHand)) {
                myHand.clear();
                myHand.addAll(parsed);
                handUpdated = true;
            }
        }
        String boardParam = msg.getParam("BOARD");
        if (boardParam != null) {
            List<Card> parsedBoard = parseCards(boardParam);
            if (!parsedBoard.equals(communityCards)) {
                communityCards.clear();
                communityCards.addAll(parsedBoard);
                handUpdated = true;
            }
        }
        recomputeMyHandValue();

        String playersCsv = msg.getParam("PLAYERS");
        if (playersCsv != null && !playersCsv.isBlank()) {
            Map<String, PlayerView> synced = new LinkedHashMap<>();
            for (String token : playersCsv.split(",")) {
                String[] parts = token.split(":");
                if (parts.length >= 4) {
                    String id = parts[0];
                    String name = parts[1];
                    int chips = parseIntSafe(parts[2], 0);
                    boolean folded = "FOLDED".equalsIgnoreCase(parts[3]);
                    PlayerView prev = players.get(id);
                    synced.put(id, new PlayerView(
                            id,
                            name,
                            chips,
                            folded,
                            prev != null ? prev.lastAction() : null,
                            prev != null ? prev.revealedCards() : List.of(),
                            prev != null ? prev.revealedCategory() : null,
                            prev != null ? prev.payout() : 0));
                }
            }
            players.clear();
            players.putAll(synced);
        }

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.INFO,
                "STATUS",
                "Zsynchronizowano stan stołu (" + PokerLabels.phase(phase) + ")");
        return new StateUpdate(handUpdated, false, false, false, false, null, false, entry);
    }

    private StateUpdate handleShowdown(ProtocolMessage msg) {
        String actorId = msg.getParam("PLAYER");
        List<Card> cards = parseCards(msg.getParam("CARDS"));
        HandCategory category = parseCategory(msg.getParam("CATEGORY"));

        PlayerView existing = players.get(actorId);
        if (existing != null) {
            players.put(actorId, existing.withShowdown(cards, category));
        }

        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.SHOWDOWN,
                "SHOWDOWN",
                displayName(actorId) + ": " + PokerLabels.handCategory(category));
        return StateUpdate.plain(entry);
    }

    private StateUpdate handleEnd(ProtocolMessage msg) {
        this.phase = GamePhase.END;
        this.currentTurnPlayerId = null;
        this.endReason = msg.getParam("REASON");
        selectedDrawIndices.clear();

        Map<String, Integer> payoutsMap = parseIdIntPairs(msg.getParam("PAYOUTS"));
        Map<String, Integer> chipsMap = parseIdIntPairs(msg.getParam("CHIPS"));

        StringBuilder winnersSummary = new StringBuilder();
        for (Map.Entry<String, PlayerView> e : new ArrayList<>(players.entrySet())) {
            String id = e.getKey();
            PlayerView pv = e.getValue();
            int finalChips = chipsMap.getOrDefault(id, pv.chips());
            int won = payoutsMap.getOrDefault(id, 0);
            players.put(id, pv.withEndResult(finalChips, won));
            if (won > 0) {
                if (!winnersSummary.isEmpty()) {
                    winnersSummary.append(", ");
                }
                winnersSummary.append(pv.name()).append(" (+").append(won).append(")");
            }
        }

        String reasonLabel = "FOLD".equals(endReason) ? "przez pas" : "showdown";
        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.END,
                "KONIEC",
                "Wygrana (" + reasonLabel + "): " + (winnersSummary.isEmpty() ? "-" : winnersSummary));
        return new StateUpdate(false, false, false, true, false, null, false, entry);
    }

    private StateUpdate handleOk(ProtocolMessage msg) {
        String action = msg.getParam("ACTION");
        if ("LEAVE".equals(action) || "QUIT".equals(action)) {
            resetTable();
            ActivityEntry entry = appendActivity(
                    ActivityEntry.Category.INFO,
                    "OPUSZCZONO",
                    "Opuszczono stół (" + action + ")");
            return new StateUpdate(false, false, false, false, true, null, false, entry);
        }
        return StateUpdate.plain(null);
    }

    private StateUpdate handleErr(ProtocolMessage msg) {
        String code = msg.getParam("CODE");
        ActivityEntry entry = appendActivity(
                ActivityEntry.Category.ERROR,
                "BŁĄD",
                PokerLabels.errorDescription(code) + " [" + code + "]");
        return new StateUpdate(false, false, false, false, false, code, false, entry);
    }

    private void clearTransientActions() {
        for (Map.Entry<String, PlayerView> e : new ArrayList<>(players.entrySet())) {
            PlayerView pv = e.getValue();
            if (!pv.folded()) {
                players.put(e.getKey(), pv.withLastAction(null));
            }
        }
    }

    private static List<Card> parseCards(String csv) {
        if (csv == null || csv.isBlank() || ProtocolCodec.ABSENT_TOKEN.equals(csv)) {
            return List.of();
        }
        String[] tokens = csv.split(",");
        List<Card> result = new ArrayList<>(tokens.length);
        for (String token : tokens) {
            if (!token.isBlank()) {
                result.add(Card.parse(token.trim()));
            }
        }
        return result;
    }

    private static Map<String, Integer> parseIdIntPairs(String csv) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (csv == null || csv.isBlank()) {
            return map;
        }
        for (String token : csv.split(",")) {
            String[] parts = token.split(":");
            if (parts.length == 2) {
                map.put(parts[0], parseIntSafe(parts[1], 0));
            }
        }
        return map;
    }

    private void recomputeMyHandValue() {
        int total = myHand.size() + communityCards.size();
        if (total < 5 || total > 7) {
            myHandValue = null;
            return;
        }
        List<Card> combined = new ArrayList<>(total);
        combined.addAll(myHand);
        combined.addAll(communityCards);
        myHandValue = HandEvaluator.evaluateBestFive(combined);
    }

    private static BettingLimit parseBettingLimit(String value, BettingLimit fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return BettingLimit.fromToken(value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static PokerVariant parseVariant(String value, PokerVariant fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return PokerVariant.fromToken(value);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static GamePhase parsePhase(String value, GamePhase fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return GamePhase.valueOf(value);
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    private static HandCategory parseCategory(String value) {
        if (value == null) {
            return null;
        }
        try {
            return HandCategory.valueOf(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static int parseIntSafe(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
