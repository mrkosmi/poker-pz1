package pl.edu.agh.kis.pz1.poker.model.game;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandEvaluator;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Implementacja wariantu 5-Card Draw (Fixed-Limit):
 * {@code LOBBY -> BET1 -> DRAW -> BET2 -> END}, 5 kart własnych, ante i jednorazowa wymiana kart.
 */
public final class FiveCardDrawGame extends AbstractPokerGame {

    private final List<Card> discardPile = new ArrayList<>();

    /**
     * Tworzy nową grę 5-Card Draw ze standardową, losowo potasowaną talią.
     *
     * @param config konfiguracja wariantu {@link PokerVariant#FIVE_CARD_DRAW}
     */
    public FiveCardDrawGame(GameConfig config) {
        this(config, Deck.standard().shuffled(new SecureRandom()));
    }

    /**
     * Tworzy nową grę 5-Card Draw z kontrolowaną talią.
     *
     * @param config konfiguracja wariantu {@link PokerVariant#FIVE_CARD_DRAW}
     * @param deck autorytatywna talia
     */
    public FiveCardDrawGame(GameConfig config, Deck deck) {
        super(config, deck);
    }

    @Override
    public PokerVariant getVariant() {
        return PokerVariant.FIVE_CARD_DRAW;
    }

    @Override
    public List<Card> getDiscardPile() {
        return List.copyOf(discardPile);
    }

    @Override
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

    @Override
    protected int requiredDeckSize(GameConfig config) {
        return config.expectedPlayers() * (GameConfig.HAND_SIZE + config.maxDraw());
    }

    @Override
    protected void onHandStart() {
        for (Player player : players) {
            player.payAnte(config.ante());
            pot += config.ante();
            player.setInitialHand(deck.draw(GameConfig.HAND_SIZE));
        }
        enterPhase(GamePhase.BET1);
    }

    @Override
    protected void onBettingRoundFinished() {
        if (phase == GamePhase.BET1) {
            enterPhase(GamePhase.DRAW);
        } else {
            finishByShowdown();
        }
    }

    @Override
    protected boolean isBettingPhase(GamePhase phase) {
        return phase == GamePhase.BET1 || phase == GamePhase.BET2;
    }

    @Override
    protected int betStepForPhase(GamePhase phase) {
        return phase == GamePhase.BET1 ? config.smallBet() : config.bigBet();
    }

    @Override
    protected HandValue evaluatePlayerHand(Player player) {
        return HandEvaluator.evaluate(player.getHand());
    }

    @Override
    protected void onNonBettingTurnLeft() {
        advanceAfterDraw();
    }

    private void advanceAfterDraw() {
        int nextIndex = findNextPlayerIndex(currentTurnIndex, p -> !p.isFolded() && !p.isActedInPhase());
        if (nextIndex == -1) {
            enterPhase(GamePhase.BET2);
            return;
        }
        currentTurnIndex = nextIndex;
    }
}
