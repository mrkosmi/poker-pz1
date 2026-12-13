package pl.edu.agh.kis.pz1.poker.model.game;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Getter;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandEvaluator;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Autorytatywny silnik pojedynczego rozdania 5-Card Draw w wariancie Fixed-Limit.
 *
 * <p>Każda operacja modyfikująca najpierw w pełni waliduje stan, fazę, turę i parametry, a dopiero
 * potem atomowo zmienia stan gry. Odrzucony ruch nigdy nie zmienia kart, talii, puli, fazy ani tury.
 * Dzięki wymogowi minimalnej puli żetonów gracza ({@link GameConfig#minRequiredChips()}) w rozdaniu
 * nie występują all-in ani pule boczne, a kroki licytacji ({@code BET}, {@code RAISE}) są wyliczane
 * autorytatywnie na podstawie bieżącej fazy ({@code smallBet} w {@code BET1}, {@code bigBet} w {@code BET2}).
 */
public final class PokerGame {

    @Getter
    private final GameConfig config;
    private final Deck deck;
    private final List<Card> discardPile = new ArrayList<>();
    private final List<Player> players = new ArrayList<>();

    @Getter
    private String initiatorId;
    @Getter
    private GamePhase phase = GamePhase.LOBBY;
    private int currentTurnIndex = -1;
    @Getter
    private int currentBet;
    @Getter
    private int raisesInRound;
    @Getter
    private int pot;
    @Getter
    private HandResult result;

    /**
     * Tworzy nową grę w fazie {@link GamePhase#LOBBY} ze standardową, losowo potasowaną talią.
     *
     * @param config konfiguracja gry
     */
    public PokerGame(GameConfig config) {
        this(config, Deck.standard().shuffled(new SecureRandom()));
    }

    /**
     * Tworzy nową grę z podaną talią (umożliwia deterministyczne testy na kontrolowanej kolejności kart).
     *
     * @param config konfiguracja gry
     * @param deck autorytatywna talia używana w rozdaniu
     * @throws PokerException z kodem {@link ErrorCode#INVALID_CONFIG}, gdy talia ma za mało kart na pełne rozdanie
     */
    public PokerGame(GameConfig config, Deck deck) {
        this.config = Objects.requireNonNull(config, "Konfiguracja gry nie może być null");
        this.deck = Objects.requireNonNull(deck, "Talia nie może być null");
        int minDeckSize = config.expectedPlayers() * (GameConfig.HAND_SIZE + config.maxDraw());
        if (deck.remaining() < minDeckSize) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Talia musi zawierać co najmniej " + minDeckSize
                            + " kart dla tej konfiguracji, dostępne: " + deck.remaining());
        }
    }

    /**
     * Dodaje gracza do gry w fazie {@link GamePhase#LOBBY} z domyślną liczbą żetonów z konfiguracji.
     *
     * @param playerId unikalny identyfikator gracza
     * @param name nazwa wyświetlana gracza
     * @return utworzony obiekt gracza
     */
    public Player addPlayer(String playerId, String name) {
        return addPlayer(playerId, name, config.startingChips());
    }

    /**
     * Dodaje gracza do gry w fazie {@link GamePhase#LOBBY} z zadeklarowaną liczbą żetonów startowych.
     *
     * @param playerId unikalny identyfikator gracza
     * @param name nazwa wyświetlana gracza
     * @param declaredChips zadeklarowana liczba żetonów ({@code >= config.minRequiredChips()})
     * @return utworzony obiekt gracza
     */
    public Player addPlayer(String playerId, String name, int declaredChips) {
        if (phase != GamePhase.LOBBY) {
            throw new PokerException(ErrorCode.INVALID_PHASE, "Dołączanie jest możliwe wyłącznie w fazie LOBBY");
        }
        if (players.size() >= config.expectedPlayers()) {
            throw new PokerException(ErrorCode.GAME_FULL, "Gra jest już pełna");
        }
        if (playerId == null || playerId.isBlank() || name == null || name.isBlank()) {
            throw new PokerException(ErrorCode.INVALID_MOVE, "Identyfikator i nazwa gracza nie mogą być puste");
        }
        if (declaredChips < config.minRequiredChips()) {
            throw new PokerException(ErrorCode.INSUFFICIENT_CHIPS,
                    "Gracz musi zadeklarować co najmniej " + config.minRequiredChips()
                            + " żetonów (maksymalny koszt rozdania), podano: " + declaredChips);
        }
        if (findPlayer(playerId) != null) {
            throw new PokerException(ErrorCode.DUPLICATE_PLAYER, "Gracz już znajduje się w grze: " + playerId);
        }

        Player player = new Player(playerId, name, declaredChips);
        players.add(player);
        if (initiatorId == null) {
            initiatorId = playerId;
        }
        return player;
    }

    /**
     * Rozpoczyna rozdanie: pobiera ante od wszystkich graczy, rozdaje po 5 kart i przechodzi do {@link GamePhase#BET1}.
     *
     * @param requesterId identyfikator gracza wywołującego start (musi być inicjatorem pokoju)
     */
    public void start(String requesterId) {
        if (phase != GamePhase.LOBBY) {
            throw new PokerException(ErrorCode.INVALID_PHASE, "Grę można uruchomić wyłącznie z fazy LOBBY");
        }
        if (!Objects.equals(initiatorId, requesterId)) {
            throw new PokerException(ErrorCode.UNAUTHORIZED, "Tylko inicjator gry może wykonać START");
        }
        if (players.size() != config.expectedPlayers()) {
            throw new PokerException(ErrorCode.NOT_ENOUGH_PLAYERS,
                    "Wymagana liczba graczy: " + config.expectedPlayers() + ", obecna: " + players.size());
        }

        pot = 0;
        for (Player player : players) {
            player.payAnte(config.ante());
            pot += config.ante();
            player.setInitialHand(deck.draw(GameConfig.HAND_SIZE));
        }
        enterPhase(GamePhase.BET1);
    }

    /**
     * Wykonuje czekanie ({@code CHECK}) w fazie licytacji, gdy nikt jeszcze nie otworzył zakładu
     * lub gracz wyrównał aktualną stawkę.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    public void check(String playerId) {
        Player player = requireBettingTurn(playerId);
        if (currentBet > player.getCurrentRoundBet()) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Nie można wykonać CHECK przy aktywnym zakładzie " + currentBet);
        }
        player.markActed();
        advanceAfterBettingAction();
    }

    /**
     * Otwiera licytację stałym zakładem bieżącej rundy ({@code smallBet} w {@code BET1},
     * {@code bigBet} w {@code BET2}).
     *
     * @param playerId identyfikator aktywnego gracza
     */
    public void bet(String playerId) {
        Player player = requireBettingTurn(playerId);
        if (currentBet > 0) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Zakład już istnieje (" + currentBet + ") — użyj CALL lub RAISE");
        }

        int step = getRoundBetStep();
        player.betChips(step);
        pot += step;
        currentBet = step;
        resetOtherActivePlayersActed(player);
        player.markActed();
        advanceAfterBettingAction();
    }

    /**
     * Wyrównuje aktualną stawkę ({@code CALL}) w bieżącej rundzie licytacji.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    public void call(String playerId) {
        Player player = requireBettingTurn(playerId);
        int toCall = currentBet - player.getCurrentRoundBet();
        if (toCall <= 0) {
            throw new PokerException(ErrorCode.INVALID_MOVE, "Brak kwoty do wyrównania — użyj CHECK");
        }

        player.betChips(toCall);
        pot += toCall;
        player.markActed();
        advanceAfterBettingAction();
    }

    /**
     * Podbija stawkę o stały krok bieżącej rundy ({@code smallBet} w {@code BET1}, {@code bigBet}
     * w {@code BET2}), o ile nie osiągnięto limitu {@value GameConfig#MAX_RAISES_PER_ROUND} podbić.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    public void raise(String playerId) {
        Player player = requireBettingTurn(playerId);
        if (currentBet == 0) {
            throw new PokerException(ErrorCode.INVALID_MOVE, "Brak aktywnego zakładu — użyj BET");
        }
        if (raisesInRound >= GameConfig.MAX_RAISES_PER_ROUND) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Osiągnięto limit " + GameConfig.MAX_RAISES_PER_ROUND + " podbić w tej rundzie");
        }

        int targetBet = currentBet + getRoundBetStep();
        int added = targetBet - player.getCurrentRoundBet();
        player.betChips(added);
        pot += added;
        currentBet = targetBet;
        raisesInRound++;
        resetOtherActivePlayersActed(player);
        player.markActed();
        advanceAfterBettingAction();
    }

    /**
     * Pasuje bieżące rozdanie ({@code FOLD}). Gdy pozostaje jeden aktywny gracz, natychmiast
     * rozlicza pulę bez przechodzenia do {@code SHOWDOWN}.
     *
     * @param playerId identyfikator aktywnego gracza
     */
    public void fold(String playerId) {
        Player player = requireBettingTurn(playerId);
        player.markFolded();
        if (countActivePlayers() == 1) {
            finishByFold();
            return;
        }
        advanceAfterBettingAction();
    }

    /**
     * Wymienia wskazane karty z ręki w fazie {@link GamePhase#DRAW}.
     * Odrzucone karty trafiają na stos odrzuconych i nie wracają do talii w bieżącym rozdaniu.
     *
     * @param playerId identyfikator aktywnego gracza
     * @param discardIndices lista unikalnych indeksów {@code 0..4} (pusta lista oznacza brak wymiany)
     * @return liczba faktycznie wymienionych kart
     */
    public int draw(String playerId, List<Integer> discardIndices) {
        Player player = requirePlayer(playerId);
        if (phase != GamePhase.DRAW) {
            throw new PokerException(ErrorCode.INVALID_PHASE, "Wymiana kart jest możliwa wyłącznie w fazie DRAW");
        }
        if (!isPlayersTurn(player)) {
            throw new PokerException(ErrorCode.OUT_OF_TURN, "Ruch poza turą gracza " + playerId);
        }
        if (discardIndices == null) {
            throw new PokerException(ErrorCode.ILLEGAL_DRAW, "Lista indeksów wymiany nie może być null");
        }
        if (discardIndices.size() > config.maxDraw()) {
            throw new PokerException(ErrorCode.ILLEGAL_DRAW,
                    "Przekroczono limit wymiany kart: max " + config.maxDraw());
        }

        Set<Integer> seen = new HashSet<>(discardIndices.size());
        for (Integer index : discardIndices) {
            if (index == null || index < 0 || index >= GameConfig.HAND_SIZE) {
                throw new PokerException(ErrorCode.ILLEGAL_DRAW, "Indeks karty poza zakresem 0..4: " + index);
            }
            if (!seen.add(index)) {
                throw new PokerException(ErrorCode.ILLEGAL_DRAW, "Zdublowany indeks karty: " + index);
            }
        }

        List<Card> replacements = deck.draw(discardIndices.size());
        List<Card> discarded = player.replaceCards(discardIndices, replacements);
        discardPile.addAll(discarded);
        player.markActed();

        advanceAfterDraw();
        return discardIndices.size();
    }

    /**
     * Obsługuje dobrowolne opuszczenie gry lub rozłączenie sieciowe zgodnie z polityką projektu:
     * w {@code LOBBY} usuwa gracza (i w razie potrzeby przekazuje rolę inicjatora), w aktywnym
     * rozdaniu wykonuje automatyczny {@code FOLD}.
     *
     * @param playerId identyfikator gracza
     */
    public void leaveOrDisconnect(String playerId) {
        Player player = requirePlayer(playerId);
        if (phase == GamePhase.END) {
            return;
        }
        if (phase == GamePhase.LOBBY) {
            players.remove(player);
            if (Objects.equals(initiatorId, playerId)) {
                initiatorId = players.isEmpty() ? null : players.get(0).getId();
            }
            return;
        }

        boolean wasTurn = isPlayersTurn(player);
        player.markFolded();
        if (countActivePlayers() == 1) {
            finishByFold();
            return;
        }
        if (wasTurn) {
            if (phase == GamePhase.DRAW) {
                advanceAfterDraw();
            } else {
                advanceAfterBettingAction();
            }
        }
    }

    /**
     * Zwraca identyfikator gracza, który aktualnie ma turę, lub {@code null} w fazach {@code LOBBY}/{@code END}.
     *
     * @return identyfikator gracza w turze albo {@code null}
     */
    public String getCurrentTurnPlayerId() {
        if (currentTurnIndex < 0) {
            return null;
        }
        return players.get(currentTurnIndex).getId();
    }

    /**
     * Zwraca kwotę dopłaty potrzebną do wyrównania ({@code CALL}) przez gracza w bieżącej turze.
     *
     * @param playerId identyfikator gracza
     * @return kwota do wyrównania ({@code >= 0})
     */
    public int getCallAmount(String playerId) {
        Player player = requirePlayer(playerId);
        return Math.max(0, currentBet - player.getCurrentRoundBet());
    }

    /**
     * Zwraca stały krok zakładu dla aktualnej fazy licytacji ({@code smallBet} w {@code BET1},
     * {@code bigBet} w {@code BET2}, {@code 0} poza fazami licytacji).
     *
     * @return krok zakładu w bieżącej fazie
     */
    public int getRoundBetStep() {
        if (phase == GamePhase.BET1) {
            return config.smallBet();
        }
        if (phase == GamePhase.BET2) {
            return config.bigBet();
        }
        return 0;
    }

    /**
     * Zwraca liczbę pozostałych dozwolonych podbić w bieżącej rundzie licytacji.
     *
     * @return liczba podbić pozostałych do limitu ({@code 0..3}) lub {@code 0} poza licytacją
     */
    public int getRemainingRaises() {
        if (phase != GamePhase.BET1 && phase != GamePhase.BET2) {
            return 0;
        }
        return GameConfig.MAX_RAISES_PER_ROUND - raisesInRound;
    }

    /**
     * Zwraca niemodyfikowalną listę graczy w kolejności miejsc przy stole.
     *
     * @return lista graczy
     */
    public List<Player> getPlayers() {
        return List.copyOf(players);
    }

    /**
     * Zwraca gracza o podanym identyfikatorze lub rzuca {@link PokerException}.
     *
     * @param playerId identyfikator gracza
     * @return obiekt gracza
     */
    public Player getPlayer(String playerId) {
        return requirePlayer(playerId);
    }

    /**
     * Zwraca niemodyfikowalną migawkę stosu kart odrzuconych podczas wymiany.
     *
     * @return odrzucone karty
     */
    public List<Card> getDiscardPile() {
        return List.copyOf(discardPile);
    }

    /**
     * Zwraca liczbę kart pozostałych w autorytatywnej talii gry.
     *
     * @return liczba kart w talii
     */
    public int getRemainingDeckSize() {
        return deck.remaining();
    }

    private Player requireBettingTurn(String playerId) {
        Player player = requirePlayer(playerId);
        if (phase != GamePhase.BET1 && phase != GamePhase.BET2) {
            throw new PokerException(ErrorCode.INVALID_PHASE,
                    "Akcja licytacji niedozwolona w fazie " + phase);
        }
        if (!isPlayersTurn(player)) {
            throw new PokerException(ErrorCode.OUT_OF_TURN, "Ruch poza turą gracza " + playerId);
        }
        return player;
    }

    private Player requirePlayer(String playerId) {
        Player player = findPlayer(playerId);
        if (player == null) {
            throw new PokerException(ErrorCode.PLAYER_NOT_FOUND, "Nieznany gracz: " + playerId);
        }
        return player;
    }

    private Player findPlayer(String playerId) {
        for (Player player : players) {
            if (player.getId().equals(playerId)) {
                return player;
            }
        }
        return null;
    }

    private boolean isPlayersTurn(Player player) {
        return currentTurnIndex >= 0 && players.get(currentTurnIndex) == player;
    }

    private void resetOtherActivePlayersActed(Player actingPlayer) {
        for (Player other : players) {
            if (other != actingPlayer && !other.isFolded()) {
                other.resetActed();
            }
        }
    }

    private void enterPhase(GamePhase nextPhase) {
        phase = nextPhase;
        currentBet = 0;
        raisesInRound = 0;
        for (Player player : players) {
            player.resetForNewPhase();
        }
        currentTurnIndex = findNextPlayerIndex(-1, p -> !p.isFolded());
    }

    private void advanceAfterBettingAction() {
        int nextIndex = findNextPlayerIndex(currentTurnIndex, this::needsBettingAction);
        if (nextIndex == -1) {
            if (phase == GamePhase.BET1) {
                enterPhase(GamePhase.DRAW);
            } else {
                finishByShowdown();
            }
            return;
        }
        currentTurnIndex = nextIndex;
    }

    private void advanceAfterDraw() {
        int nextIndex = findNextPlayerIndex(currentTurnIndex, p -> !p.isFolded() && !p.isActedInPhase());
        if (nextIndex == -1) {
            enterPhase(GamePhase.BET2);
            return;
        }
        currentTurnIndex = nextIndex;
    }

    private boolean needsBettingAction(Player player) {
        return !player.isFolded() && (!player.isActedInPhase() || player.getCurrentRoundBet() < currentBet);
    }

    private int findNextPlayerIndex(int fromSeat, Predicate<Player> predicate) {
        int size = players.size();
        for (int offset = 1; offset <= size; offset++) {
            int idx = (fromSeat + offset) % size;
            if (predicate.test(players.get(idx))) {
                return idx;
            }
        }
        return -1;
    }

    private int countActivePlayers() {
        int count = 0;
        for (Player player : players) {
            if (!player.isFolded()) {
                count++;
            }
        }
        return count;
    }

    private void finishByFold() {
        Player winner = players.stream()
                .filter(p -> !p.isFolded())
                .findFirst()
                .orElseThrow();

        int awarded = pot;
        winner.addWinnings(awarded);
        pot = 0;
        phase = GamePhase.END;
        currentTurnIndex = -1;
        result = new HandResult(
                HandResult.EndReason.FOLD,
                Map.of(),
                Map.of(),
                Map.of(winner.getId(), awarded));
    }

    private void finishByShowdown() {
        Map<String, HandValue> evaluated = new LinkedHashMap<>();
        Map<String, List<Card>> revealed = new LinkedHashMap<>();
        HandValue bestValue = null;
        List<Player> winners = new ArrayList<>();

        for (Player player : players) {
            if (!player.isFolded()) {
                List<Card> hand = player.getHand();
                HandValue value = HandEvaluator.evaluate(hand);
                evaluated.put(player.getId(), value);
                revealed.put(player.getId(), hand);

                if (bestValue == null || value.compareTo(bestValue) > 0) {
                    bestValue = value;
                    winners.clear();
                    winners.add(player);
                } else if (value.compareTo(bestValue) == 0) {
                    winners.add(player);
                }
            }
        }

        int share = pot / winners.size();
        int remainder = pot % winners.size();
        Map<String, Integer> payouts = new LinkedHashMap<>();
        for (int i = 0; i < winners.size(); i++) {
            int award = share + (i < remainder ? 1 : 0);
            Player winner = winners.get(i);
            winner.addWinnings(award);
            payouts.put(winner.getId(), award);
        }

        pot = 0;
        phase = GamePhase.END;
        currentTurnIndex = -1;
        result = new HandResult(HandResult.EndReason.SHOWDOWN, evaluated, revealed, payouts);
    }
}
