package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Struktura limitów licytacji ortogonalna względem wariantu gry ({@link PokerVariant}).
 */
public enum BettingLimit {
    /**
     * Licytacja ze stałym krokiem ({@code smallBet}/{@code bigBet}) i limitem 3 podbić w rundzie.
     */
    FIXED_LIMIT,
    /**
     * Licytacja bez górnego limitu stawek i liczby podbić, z obsługą {@code all-in} i pul bocznych.
     */
    NO_LIMIT;

    /**
     * Parsuje nazwę struktury limitów z tokenu tekstowego protokołu lub parametru CLI.
     *
     * @param token nazwa limitu (np. {@code "FIXED_LIMIT"} lub {@code "NO_LIMIT"})
     * @return dopasowana wartość {@link BettingLimit}
     * @throws PokerException z kodem {@link ErrorCode#INVALID_CONFIG}, gdy token jest nieznany
     */
    public static BettingLimit fromToken(String token) {
        if (token == null || token.isBlank()) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Struktura limitów nie może być pusta");
        }
        try {
            return BettingLimit.valueOf(token.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Nieznana struktura limitów: " + token);
        }
    }
}
