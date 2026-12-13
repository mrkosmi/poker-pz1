package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Niezmienna konfiguracja pojedynczej gry 5-Card Draw w wariancie Fixed-Limit.
 *
 * <p>W fazie {@link GamePhase#BET1} obowiązuje krok zakładu {@code smallBet}, a w fazie
 * {@link GamePhase#BET2} podwójny krok {@link #bigBet()} ({@code 2 * smallBet}). W każdej rundzie
 * licytacji dozwolone jest maksymalnie 1 otwarcie ({@code BET}) i {@value #MAX_RAISES_PER_ROUND}
 * przebicia ({@code RAISE}). Każdy gracz musi dysponować co najmniej {@link #minRequiredChips()}
 * żetonami, co pokrywa maksymalny koszt całego rozdania i eliminuje potrzebę obsługi all-in
 * oraz pul bocznych.
 *
 * @param expectedPlayers docelowa liczba graczy (od 2 do 4)
 * @param ante obowiązkowa stawka wejściowa pobierana na starcie rozdania ({@code > 0})
 * @param smallBet stały krok zakładu w fazie {@code BET1} ({@code > 0}; w {@code BET2} obowiązuje {@code 2 * smallBet})
 * @param startingChips domyślna liczba żetonów startowych gracza ({@code >= minRequiredChips()})
 * @param maxDraw maksymalna liczba wymienianych kart w fazie {@code DRAW} (od 1 do 5; standardowo 5)
 */
public record GameConfig(
        int expectedPlayers,
        int ante,
        int smallBet,
        int startingChips,
        int maxDraw) {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;
    public static final int HAND_SIZE = 5;
    public static final int MAX_RAISES_PER_ROUND = 3;
    public static final int MAX_BETS_PER_ROUND = 1 + MAX_RAISES_PER_ROUND;

    /**
     * Waliduje parametry konfiguracji gry Fixed-Limit.
     */
    public GameConfig {
        if (expectedPlayers < MIN_PLAYERS || expectedPlayers > MAX_PLAYERS) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Liczba graczy musi mieścić się w zakresie 2..4, podano: " + expectedPlayers);
        }
        if (ante <= 0) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Ante musi być dodatnie, podano: " + ante);
        }
        if (smallBet <= 0) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Stawka smallBet musi być dodatnia, podano: " + smallBet);
        }
        if (maxDraw < 1 || maxDraw > HAND_SIZE) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Limit wymiany kart musi mieścić się w zakresie 1..5, podano: " + maxDraw);
        }
        int minRequired = ante + MAX_BETS_PER_ROUND * (smallBet + 2 * smallBet);
        if (startingChips < minRequired) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Domyślne żetony startowe muszą wynosić co najmniej " + minRequired
                            + ", podano: " + startingChips);
        }
    }

    /**
     * Zwraca stały krok zakładu w fazie {@link GamePhase#BET2} (dwukrotność {@code smallBet}).
     *
     * @return stawka {@code bigBet}
     */
    public int bigBet() {
        return 2 * smallBet;
    }

    /**
     * Zwraca minimalną liczbę żetonów wymaganą od gracza na wejściu do gry, równą maksymalnemu
     * możliwemu kosztowi całego rozdania: {@code ante + 4 * smallBet + 4 * bigBet}.
     *
     * @return minimalna wymagana liczba żetonów
     */
    public int minRequiredChips() {
        return ante + MAX_BETS_PER_ROUND * (smallBet + bigBet());
    }

    /**
     * Tworzy konfigurację Fixed-Limit ze standardowym limitem wymiany 5 kart i jawnie podanym {@code smallBet}.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param smallBet krok zakładu w {@code BET1} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja gry
     */
    public static GameConfig standard(int expectedPlayers, int ante, int smallBet, int startingChips) {
        return new GameConfig(expectedPlayers, ante, smallBet, startingChips, HAND_SIZE);
    }

    /**
     * Tworzy konfigurację Fixed-Limit ze standardowym limitem wymiany 5 kart oraz {@code smallBet = ante}.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante oraz {@code smallBet} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja gry
     */
    public static GameConfig standard(int expectedPlayers, int ante, int startingChips) {
        return new GameConfig(expectedPlayers, ante, ante, startingChips, HAND_SIZE);
    }
}
