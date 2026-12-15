package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import lombok.Getter;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Wspólna klasa bazowa silników gier w pokera (wzorzec Template Method).
 *
 * <p>Implementuje całą wspólną mechanikę niezależną od wariantu: zarządzanie {@code LOBBY},
 * walidację i obsługę stałej licytacji Fixed-Limit ({@code CHECK}, {@code BET}, {@code CALL},
 * {@code RAISE}, {@code FOLD}), obsługę rozłączeń oraz rozliczenie puli przy zakończeniu pasem
 * i na wyłożeniu kart ({@code SHOWDOWN} wraz z podziałem reszty żetonów). Konkretne warianty
 * dostarczają jedynie metod-haków opisujących rozdanie, przejścia faz i ocenę ręki.
 */
public abstract class AbstractPokerGame implements PokerGame {

    @Getter
    protected final GameConfig config;
    protected final Deck deck;
    protected final List<Player> players = new ArrayList<>();

    @Getter
    protected String initiatorId;
    @Getter
    protected GamePhase phase = GamePhase.LOBBY;
    protected int currentTurnIndex = -1;
    @Getter
    protected int currentBet;
    @Getter
    protected int raisesInRound;
    @Getter
    protected int pot;
    @Getter
    protected HandResult result;

    /**
     * Inicjalizuje grę, weryfikując zgodność wariantu konfiguracji oraz minimalny rozmiar talii.
     *
     * @param config konfiguracja stołu
     * @param deck autorytatywna talia używana w rozdaniu
     */
    protected AbstractPokerGame(GameConfig config, Deck deck) {
        this.config = Objects.requireNonNull(config, "Konfiguracja gry nie może być null");
        this.deck = Objects.requireNonNull(deck, "Talia nie może być null");
        if (config.variant() != getVariant()) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Niezgodny wariant konfiguracji: oczekiwano " + getVariant() + ", podano " + config.variant());
        }
        int minDeckSize = requiredDeckSize(config);
        if (deck.remaining() < minDeckSize) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Talia musi zawierać co najmniej " + minDeckSize
                            + " kart dla tej konfiguracji, dostępne: " + deck.remaining());
        }
    }

    @Override
    public Player addPlayer(String playerId, String name) {
        return addPlayer(playerId, name, config.startingChips());
    }

    @Override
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

    @Override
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
        onHandStart();
    }

    @Override
    public void check(String playerId) {
        Player player = requireBettingTurn(playerId);
        if (currentBet > player.getCurrentRoundBet()) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Nie można wykonać CHECK przy aktywnym zakładzie " + currentBet);
        }
        player.markActed();
        advanceAfterBettingAction();
    }

    @Override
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

    @Override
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

    @Override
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

    @Override
    public void fold(String playerId) {
        Player player = requireBettingTurn(playerId);
        player.markFolded();
        if (countActivePlayers() == 1) {
            finishByFold();
            return;
        }
        advanceAfterBettingAction();
    }

    @Override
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
            if (isBettingPhase(phase)) {
                advanceAfterBettingAction();
            } else {
                onNonBettingTurnLeft();
            }
        }
    }

    @Override
    public String getCurrentTurnPlayerId() {
        if (currentTurnIndex < 0) {
            return null;
        }
        return players.get(currentTurnIndex).getId();
    }

    @Override
    public int getCallAmount(String playerId) {
        Player player = requirePlayer(playerId);
        return Math.max(0, currentBet - player.getCurrentRoundBet());
    }

    @Override
    public int getRoundBetStep() {
        return isBettingPhase(phase) ? betStepForPhase(phase) : 0;
    }

    @Override
    public int getRemainingRaises() {
        return isBettingPhase(phase) ? GameConfig.MAX_RAISES_PER_ROUND - raisesInRound : 0;
    }

    @Override
    public List<Player> getPlayers() {
        return List.copyOf(players);
    }

    @Override
    public Player getPlayer(String playerId) {
        return requirePlayer(playerId);
    }

    @Override
    public int getRemainingDeckSize() {
        return deck.remaining();
    }

    /**
     * Minimalna liczba kart w talii wymagana do przeprowadzenia pełnego rozdania w tym wariancie.
     *
     * @param config konfiguracja gry
     * @return minimalna liczba kart
     */
    protected abstract int requiredDeckSize(GameConfig config);

    /**
     * Wykonuje start rozdania właściwy dla wariantu: pobiera stawki przymusowe (ante lub blindy),
     * rozdaje karty początkowe i ustawia pierwszą fazę wraz z turą startową.
     */
    protected abstract void onHandStart();

    /**
     * Wywoływane po zamknięciu rundy licytacji, gdy w grze pozostało co najmniej 2 aktywnych graczy.
     * Odpowiada za przejście do kolejnej fazy lub wywołanie {@link #finishByShowdown()}.
     */
    protected abstract void onBettingRoundFinished();

    /**
     * Określa, czy dana faza jest fazą licytacji w tym wariancie.
     *
     * @param phase sprawdzana faza
     * @return {@code true}, gdy w fazie dozwolone są akcje {@code CHECK}/{@code BET}/{@code CALL}/{@code RAISE}/{@code FOLD}
     */
    protected abstract boolean isBettingPhase(GamePhase phase);

    /**
     * Zwraca stały krok licytacji dla wskazanej fazy licytacyjnej.
     *
     * @param phase aktywna faza licytacji
     * @return krok zakładu ({@code smallBet} lub {@code bigBet})
     */
    protected abstract int betStepForPhase(GamePhase phase);

    /**
     * Oblicza finalną wartość układu gracza na potrzeby wyłożenia kart ({@code SHOWDOWN}).
     *
     * @param player niepasujący gracz
     * @return obliczona {@link HandValue}
     */
    protected abstract HandValue evaluatePlayerHand(Player player);

    /**
     * Hak dla wariantów posiadających fazę niebędącą licytacją (np. {@link GamePhase#DRAW}),
     * wywoływany przy rozłączeniu gracza w trakcie jego tury w tej fazie.
     */
    protected void onNonBettingTurnLeft() {
        // Domyślnie brak faz niebędących licytacją
    }

    protected final void enterPhase(GamePhase nextPhase) {
        phase = nextPhase;
        currentBet = 0;
        raisesInRound = 0;
        for (Player player : players) {
            player.resetForNewPhase();
        }
        currentTurnIndex = findNextPlayerIndex(-1, p -> !p.isFolded());
    }

    protected final Player requirePlayer(String playerId) {
        Player player = findPlayer(playerId);
        if (player == null) {
            throw new PokerException(ErrorCode.PLAYER_NOT_FOUND, "Nieznany gracz: " + playerId);
        }
        return player;
    }

    protected final boolean isPlayersTurn(Player player) {
        return currentTurnIndex >= 0 && players.get(currentTurnIndex) == player;
    }

    protected final int findNextPlayerIndex(int fromSeat, Predicate<Player> predicate) {
        int size = players.size();
        for (int offset = 1; offset <= size; offset++) {
            int idx = (fromSeat + offset) % size;
            if (predicate.test(players.get(idx))) {
                return idx;
            }
        }
        return -1;
    }

    protected final void finishByShowdown() {
        Map<String, HandValue> evaluated = new LinkedHashMap<>();
        Map<String, List<Card>> revealed = new LinkedHashMap<>();
        HandValue bestValue = null;
        List<Player> winners = new ArrayList<>();

        for (Player player : players) {
            if (!player.isFolded()) {
                HandValue value = evaluatePlayerHand(player);
                evaluated.put(player.getId(), value);
                revealed.put(player.getId(), player.getHand());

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

    private Player requireBettingTurn(String playerId) {
        Player player = requirePlayer(playerId);
        if (!isBettingPhase(phase)) {
            throw new PokerException(ErrorCode.INVALID_PHASE,
                    "Akcja licytacji niedozwolona w fazie " + phase);
        }
        if (!isPlayersTurn(player)) {
            throw new PokerException(ErrorCode.OUT_OF_TURN, "Ruch poza turą gracza " + playerId);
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

    private void resetOtherActivePlayersActed(Player actingPlayer) {
        for (Player other : players) {
            if (other != actingPlayer && !other.isFolded()) {
                other.resetActed();
            }
        }
    }

    private void advanceAfterBettingAction() {
        int nextIndex = findNextPlayerIndex(currentTurnIndex, this::needsBettingAction);
        if (nextIndex == -1) {
            onBettingRoundFinished();
            return;
        }
        currentTurnIndex = nextIndex;
    }

    private boolean needsBettingAction(Player player) {
        return !player.isFolded() && (!player.isActedInPhase() || player.getCurrentRoundBet() < currentBet);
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
}
