package pl.edu.agh.kis.pz1.poker.common.protocol;

import java.util.Objects;
import lombok.Getter;

/**
 * Wyjątek warstwy protokołu i ramkowania sygnalizujący błąd składni, nieznaną akcję, błędne parametry
 * lub przekroczenie maksymalnej długości ramki — rozdzielony od błędów reguł gry z {@code poker-model}.
 */
@Getter
public class ProtocolException extends RuntimeException {

    /**
     * Kody błędów składniowych i ramkowania zwracane przez parser i dekoder.
     */
    public enum ErrorCode {
        SYNTAX_ERROR,
        UNKNOWN_ACTION,
        INVALID_ID,
        MISSING_PARAM,
        UNKNOWN_PARAM,
        DUPLICATE_PARAM,
        INVALID_PARAM_VALUE,
        FRAME_TOO_LARGE
    }

    private final ErrorCode errorCode;

    /**
     * Tworzy wyjątek protokołu z jednoznacznym kodem błędu i komunikatem diagnostycznym.
     *
     * @param errorCode kod błędu protokołu (nie może być {@code null})
     * @param message czytelny opis błędu
     */
    public ProtocolException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "Kod błędu protokołu nie może być null");
    }
}
