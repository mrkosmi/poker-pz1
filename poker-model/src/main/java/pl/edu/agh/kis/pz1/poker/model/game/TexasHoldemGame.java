package pl.edu.agh.kis.pz1.poker.model.game;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandEvaluator;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;

/**
 * Implementacja wariantu Texas Hold'em (Fixed-Limit):
 * {@code LOBBY -> PRE_FLOP -> FLOP -> TURN -> RIVER -> END}, 2 karty własne, 5 kart wspólnych
 * (Flop 3 + Turn 1 + River 1), blindy Small Blind / Big Blind oraz wybór najlepszej piątki z 7 kart.
 */
public final class TexasHoldemGame extends AbstractPokerGame {

    private static final int FLOP_CARDS = 3;

    private final List<Card> communityCards = new ArrayList<>(GameConfig.HOLDEM_BOARD_SIZE);

    /**
     * Tworzy nową grę Texas Hold'em ze standardową, losowo potasowaną talią.
     *
     * @param config konfiguracja wariantu {@link PokerVariant#TEXAS_HOLDEM}
     */
    public TexasHoldemGame(GameConfig config) {
        this(config, Deck.standard().shuffled(new SecureRandom()));
    }

    /**
     * Tworzy nową grę Texas Hold'em z kontrolowaną talią.
     *
     * @param config konfiguracja wariantu {@link PokerVariant#TEXAS_HOLDEM}
     * @param deck autorytatywna talia
     */
    public TexasHoldemGame(GameConfig config, Deck deck) {
        super(config, deck);
    }

    @Override
    public PokerVariant getVariant() {
        return PokerVariant.TEXAS_HOLDEM;
    }

    @Override
    public List<Card> getCommunityCards() {
        return List.copyOf(communityCards);
    }

    @Override
    protected int requiredDeckSize(GameConfig config) {
        return config.expectedPlayers() * GameConfig.HOLDEM_HOLE_CARDS + GameConfig.HOLDEM_BOARD_SIZE;
    }

    @Override
    protected void onHandStart() {
        for (Player player : players) {
            if (config.ante() > 0) {
                player.payAnte(config.ante());
                pot += config.ante();
            }
            player.setInitialHand(deck.draw(GameConfig.HOLDEM_HOLE_CARDS));
            player.resetForNewPhase();
        }

        int smallBlind = config.smallBlind();
        int bigBlind = config.bigBlind();
        players.get(0).betChips(smallBlind);
        players.get(1).betChips(bigBlind);
        pot += smallBlind + bigBlind;

        phase = GamePhase.PRE_FLOP;
        currentBet = bigBlind;
        raisesInRound = 0;
        minRaiseIncrement = bettingRules.initialRoundMinBet(config.smallBet(), betStepForPhase(GamePhase.PRE_FLOP));
        // 2 graczy (heads-up): zaczyna SB (indeks 0); 3-4 graczy: zaczyna gracz po BB (indeks 2)
        startBettingTurnFrom(2 % players.size());
    }

    @Override
    protected void onBettingRoundFinished() {
        switch (phase) {
            case PRE_FLOP -> {
                communityCards.addAll(deck.draw(FLOP_CARDS));
                enterPhase(GamePhase.FLOP);
            }
            case FLOP -> {
                communityCards.add(deck.draw());
                enterPhase(GamePhase.TURN);
            }
            case TURN -> {
                communityCards.add(deck.draw());
                enterPhase(GamePhase.RIVER);
            }
            case RIVER -> finishByShowdown();
            default -> throw new IllegalStateException("Nieoczekiwana faza przy zamknięciu licytacji: " + phase);
        }
    }

    @Override
    protected boolean isBettingPhase(GamePhase phase) {
        return phase == GamePhase.PRE_FLOP
                || phase == GamePhase.FLOP
                || phase == GamePhase.TURN
                || phase == GamePhase.RIVER;
    }

    @Override
    protected int betStepForPhase(GamePhase phase) {
        return (phase == GamePhase.PRE_FLOP || phase == GamePhase.FLOP)
                ? config.smallBet()
                : config.bigBet();
    }

    @Override
    protected HandValue evaluatePlayerHand(Player player) {
        List<Card> sevenCards = new ArrayList<>(GameConfig.HOLDEM_HOLE_CARDS + communityCards.size());
        sevenCards.addAll(player.getHand());
        sevenCards.addAll(communityCards);
        return HandEvaluator.evaluateBestFive(sevenCards);
    }
}
