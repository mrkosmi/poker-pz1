package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.Objects;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Fabryka tworząca właściwą implementację {@link PokerGame} na podstawie {@link GameConfig#variant()}.
 */
public final class PokerGameFactory {

    private PokerGameFactory() {
    }

    /**
     * Tworzy grę właściwego wariantu ze standardową, losowo potasowaną talią.
     *
     * @param config konfiguracja stołu z określonym wariantem
     * @return nowa instancja {@link PokerGame}
     */
    public static PokerGame create(GameConfig config) {
        Objects.requireNonNull(config, "Konfiguracja gry nie może być null");
        return switch (config.variant()) {
            case FIVE_CARD_DRAW -> new FiveCardDrawGame(config);
            case TEXAS_HOLDEM -> new TexasHoldemGame(config);
        };
    }

    /**
     * Tworzy grę właściwego wariantu z kontrolowaną talią (np. pod deterministyczne testy).
     *
     * @param config konfiguracja stołu z określonym wariantem
     * @param deck autorytatywna talia
     * @return nowa instancja {@link PokerGame}
     */
    public static PokerGame create(GameConfig config, Deck deck) {
        Objects.requireNonNull(config, "Konfiguracja gry nie może być null");
        return switch (config.variant()) {
            case FIVE_CARD_DRAW -> new FiveCardDrawGame(config, deck);
            case TEXAS_HOLDEM -> new TexasHoldemGame(config, deck);
        };
    }
}
