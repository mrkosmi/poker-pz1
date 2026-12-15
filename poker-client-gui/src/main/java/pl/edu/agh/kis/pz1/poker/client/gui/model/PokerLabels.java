package pl.edu.agh.kis.pz1.poker.client.gui.model;

import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Polskie etykiety i czytelne opisy faz gry, układów pokerowych, akcji oraz kodów błędów protokołu.
 */
public final class PokerLabels {

    private PokerLabels() {
    }

    /**
     * Zwraca polską nazwę kategorii układu pokerowego.
     *
     * @param category kategoria układu
     * @return czytelna nazwa po polsku
     */
    public static String handCategory(HandCategory category) {
        if (category == null) {
            return "";
        }
        return switch (category) {
            case ROYAL_FLUSH -> "Poker królewski";
            case STRAIGHT_FLUSH -> "Poker";
            case FOUR_OF_A_KIND -> "Kareta";
            case FULL_HOUSE -> "Ful";
            case FLUSH -> "Kolor";
            case STRAIGHT -> "Strit";
            case THREE_OF_A_KIND -> "Trójka";
            case TWO_PAIR -> "Dwie pary";
            case ONE_PAIR -> "Para";
            case HIGH_CARD -> "Wysoka karta";
        };
    }

    /**
     * Zwraca polską nazwę fazy gry.
     *
     * @param phase faza gry
     * @return czytelna nazwa fazy
     */
    public static String phase(GamePhase phase) {
        if (phase == null) {
            return "OCZEKIWANIE";
        }
        return switch (phase) {
            case LOBBY -> "POCZEKALNIA";
            case BET1 -> "LICYTACJA I";
            case DRAW -> "WYMIANA KART";
            case BET2 -> "LICYTACJA II";
            case PRE_FLOP -> "PRE-FLOP";
            case FLOP -> "FLOP";
            case TURN -> "TURN";
            case RIVER -> "RIVER";
            case END -> "KONIEC ROZDANIA";
        };
    }

    /**
     * Zwraca czytelną nazwę wariantu pokera.
     *
     * @param variant wariant pokera
     * @return przyjazna nazwa wariantu
     */
    public static String variant(PokerVariant variant) {
        if (variant == null) {
            return "5-Card Draw";
        }
        return switch (variant) {
            case FIVE_CARD_DRAW -> "5-Card Draw";
            case TEXAS_HOLDEM -> "Texas Hold'em";
        };
    }

    /**
     * Zwraca czytelną nazwę struktury limitów licytacji.
     *
     * @param limit struktura limitów
     * @return przyjazna nazwa struktury limitów
     */
    public static String bettingLimit(BettingLimit limit) {
        if (limit == null) {
            return "Fixed-Limit";
        }
        return switch (limit) {
            case FIXED_LIMIT -> "Fixed-Limit";
            case NO_LIMIT -> "No-Limit";
        };
    }

    /**
     * Zwraca czytelną etykietę wykonanej akcji przy stole.
     *
     * @param action nazwa akcji z protokołu (np. {@code BET}, {@code CALL})
     * @return polska etykieta akcji
     */
    public static String action(String action) {
        if (action == null) {
            return "";
        }
        return switch (action) {
            case "CHECK" -> "CZEKA";
            case "BET" -> "STAWIA";
            case "CALL" -> "SPRAWDZA";
            case "RAISE" -> "PODBIJA";
            case "FOLD" -> "PAS";
            case "LEAVE" -> "OPUŚCIŁ";
            default -> action;
        };
    }

    /**
     * Tłumaczy kod błędu z ramki {@code ERR CODE=...} na zrozumiały komunikat dla gracza.
     *
     * @param code kod błędu z serwera
     * @return przyjazny opis błędu
     */
    public static String errorDescription(String code) {
        if (code == null) {
            return "Nieznany błąd serwera.";
        }
        return switch (code) {
            case "GAME_NOT_FOUND" -> "Nie znaleziono stołu o podanym ID.";
            case "GAME_FULL" -> "Ten stół jest już pełny.";
            case "INVALID_PHASE" -> "Ta akcja jest niedozwolona w obecnej fazie gry.";
            case "OUT_OF_TURN" -> "To nie jest Twoja tura.";
            case "INVALID_MOVE" -> "Niedozwolony ruch w aktualnej sytuacji licytacji.";
            case "INSUFFICIENT_CHIPS" -> "Zbyt mało żetonów względem minimum stołu.";
            case "ILLEGAL_DRAW" -> "Nieprawidłowy wybór kart do wymiany.";
            case "UNAUTHORIZED" -> "Tylko inicjator stołu może wykonać tę akcję.";
            case "NOT_ENOUGH_PLAYERS" -> "Za mało graczy przy stole, aby rozpocząć rozdanie.";
            case "ALREADY_IN_GAME" -> "Jesteś już przypisany do aktywnego stołu.";
            case "IMPERSONATION" -> "Niezgodność tożsamości sesji (IMPERSONATION).";
            case "INVALID_CONFIG" -> "Nieprawidłowe parametry konfiguracji stołu.";
            case "INVALID_PARAM_VALUE" -> "Nieprawidłowa wartość parametru (sprawdź imię lub liczby).";
            case "SYNTAX_ERROR" -> "Błąd składni komunikatu protokołu.";
            case "FRAME_TOO_LARGE" -> "Przekroczono maksymalny rozmiar ramki protokołu.";
            default -> "Błąd serwera: " + code;
        };
    }
}
