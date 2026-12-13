package pl.edu.agh.kis.pz1.poker.model.exception;

import java.util.Objects;
import lombok.Getter;

/**
 * Wyjątek domenowy sygnalizujący naruszenie reguł gry (np. ruch poza turą, zła faza, niedozwolona wymiana).
 * Oddziela kontrolowane błędy reguł od błędów składni protokołu oraz nieoczekiwanych błędów programistycznych.
 */
@Getter
public class PokerException extends RuntimeException {

    /**
     * Kody błędów domenowych zwracane przez silnik gry i mapowane bezpośrednio na błędy protokołu.
     */
    public enum ErrorCode {
        INVALID_CONFIG,
        INVALID_PHASE,
        OUT_OF_TURN,
        INVALID_MOVE,
        INSUFFICIENT_CHIPS,
        ILLEGAL_DRAW,
        UNAUTHORIZED,
        GAME_FULL,
        NOT_ENOUGH_PLAYERS,
        PLAYER_NOT_FOUND,
        DUPLICATE_PLAYER
    }

    private final ErrorCode errorCode;

    /**
     * Tworzy wyjątek domenowy z jednoznacznym kodem błędu i opisem przyczyny.
     *
     * @param errorCode kod błędu domenowego (nie może być {@code null})
     * @param message czytelny komunikat błędu
     */
    public PokerException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "Kod błędu nie może być null");
    }
}
