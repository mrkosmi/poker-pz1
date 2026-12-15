package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Obsługiwane warianty gry w pokera tworzone polimorficznie przez {@link PokerGameFactory}.
 */
public enum PokerVariant {
    /** Poker pięciokartowy dobierany (5 kart własnych, runda wymiany {@code DRAW}, 2 rundy licytacji). */
    FIVE_CARD_DRAW,
    /** Texas Hold'em (2 karty własne, 5 kart wspólnych: Flop/Turn/River, 4 rundy licytacji, blindy SB/BB). */
    TEXAS_HOLDEM;

    /**
     * Parsuje nazwę wariantu przekazaną w konfiguracji lub protokole.
     *
     * @param token nazwa wariantu (np. {@code "FIVE_CARD_DRAW"} lub {@code "TEXAS_HOLDEM"})
     * @return dopasowany wariant
     * @throws PokerException z kodem {@link ErrorCode#INVALID_CONFIG}, gdy nazwa jest nieznana
     */
    public static PokerVariant fromToken(String token) {
        if (token == null || token.isBlank()) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Nazwa wariantu gry nie może być pusta");
        }
        try {
            return PokerVariant.valueOf(token);
        } catch (IllegalArgumentException ex) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Nieznany wariant gry: " + token);
        }
    }
}
