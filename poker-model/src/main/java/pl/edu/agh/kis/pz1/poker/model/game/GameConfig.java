package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Niezmienna konfiguracja pojedynczej gry w pokera w wariancie Fixed-Limit.
 *
 * <p>Obsługuje oba warianty z {@link PokerVariant}:
 * <ul>
 *   <li>{@link PokerVariant#FIVE_CARD_DRAW}: obowiązkowe {@code ante > 0}, limit wymiany {@code maxDraw}
 *       w zakresie {@code 1..5}, dwie rundy licytacji ({@code smallBet}, {@code bigBet}) i minimum
 *       żetonów {@code ante + 12 * smallBet}.</li>
 *   <li>{@link PokerVariant#TEXAS_HOLDEM}: blindy {@link #smallBlind()} i {@link #bigBlind()},
 *       {@code maxDraw == 0}, cztery rundy licytacji ({@code smallBet} w {@code PRE_FLOP}/{@code FLOP},
 *       {@code bigBet} w {@code TURN}/{@code RIVER}) i minimum żetonów {@code ante + 24 * smallBet}.</li>
 * </ul>
 *
 * @param variant wariant pokera ({@link PokerVariant#FIVE_CARD_DRAW} lub {@link PokerVariant#TEXAS_HOLDEM})
 * @param expectedPlayers docelowa liczba graczy (od 2 do 4)
 * @param ante stawka ante ({@code > 0} dla 5-Card Draw, {@code >= 0} dla Texas Hold'em — domyślnie {@code 0})
 * @param smallBet mały krok zakładu Fixed-Limit ({@code > 0}; {@code bigBet = 2 * smallBet})
 * @param startingChips domyślna liczba żetonów startowych gracza ({@code >= minRequiredChips()})
 * @param maxDraw limit wymienianych kart ({@code 1..5} dla 5-Card Draw, {@code 0} dla Texas Hold'em)
 */
public record GameConfig(
        PokerVariant variant,
        int expectedPlayers,
        int ante,
        int smallBet,
        int startingChips,
        int maxDraw) {

    public static final int MIN_PLAYERS = 2;
    public static final int MAX_PLAYERS = 4;
    public static final int HAND_SIZE = 5;
    public static final int HOLDEM_HOLE_CARDS = 2;
    public static final int HOLDEM_BOARD_SIZE = 5;
    public static final int MAX_RAISES_PER_ROUND = 3;
    public static final int MAX_BETS_PER_ROUND = 1 + MAX_RAISES_PER_ROUND;

    /**
     * Waliduje spójność parametrów konfiguracji względem wybranego wariantu gry.
     */
    public GameConfig {
        if (variant == null) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Wariant gry nie może być null");
        }
        if (expectedPlayers < MIN_PLAYERS || expectedPlayers > MAX_PLAYERS) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Liczba graczy musi mieścić się w zakresie 2..4, podano: " + expectedPlayers);
        }
        if (smallBet <= 0) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Stawka smallBet musi być dodatnia, podano: " + smallBet);
        }
        if (variant == PokerVariant.FIVE_CARD_DRAW) {
            if (ante <= 0) {
                throw new PokerException(ErrorCode.INVALID_CONFIG,
                        "Ante dla 5-Card Draw musi być dodatnie, podano: " + ante);
            }
            if (maxDraw < 1 || maxDraw > HAND_SIZE) {
                throw new PokerException(ErrorCode.INVALID_CONFIG,
                        "Limit wymiany kart musi mieścić się w zakresie 1..5, podano: " + maxDraw);
            }
        } else {
            if (ante < 0) {
                throw new PokerException(ErrorCode.INVALID_CONFIG,
                        "Ante nie może być ujemne, podano: " + ante);
            }
            if (maxDraw != 0) {
                throw new PokerException(ErrorCode.INVALID_CONFIG,
                        "Wariant Texas Hold'em nie obsługuje wymiany kart (oczekiwano maxDraw=0), podano: " + maxDraw);
            }
        }
        int minRequired = computeMinRequiredChips(variant, ante, smallBet);
        if (startingChips < minRequired) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Domyślne żetony startowe muszą wynosić co najmniej " + minRequired
                            + ", podano: " + startingChips);
        }
    }

    /**
     * Konstruktor pomocniczy zachowujący kompatybilność dla wariantu 5-Card Draw.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param smallBet krok zakładu w {@code BET1} ({@code > 0})
     * @param startingChips domyślne żetony startowe
     * @param maxDraw limit wymiany kart ({@code 1..5})
     */
    public GameConfig(int expectedPlayers, int ante, int smallBet, int startingChips, int maxDraw) {
        this(PokerVariant.FIVE_CARD_DRAW, expectedPlayers, ante, smallBet, startingChips, maxDraw);
    }

    /**
     * Zwraca duży krok zakładu Fixed-Limit (dwukrotność {@code smallBet}).
     *
     * @return stawka {@code bigBet}
     */
    public int bigBet() {
        return 2 * smallBet;
    }

    /**
     * Zwraca wysokość Small Blinda dla Texas Hold'em ({@code max(1, smallBet / 2)}) lub {@code 0} dla 5-Card Draw.
     *
     * @return wartość Small Blind
     */
    public int smallBlind() {
        return variant == PokerVariant.TEXAS_HOLDEM ? Math.max(1, smallBet / 2) : 0;
    }

    /**
     * Zwraca wysokość Big Blinda dla Texas Hold'em ({@code smallBet}) lub {@code 0} dla 5-Card Draw.
     *
     * @return wartość Big Blind
     */
    public int bigBlind() {
        return variant == PokerVariant.TEXAS_HOLDEM ? smallBet : 0;
    }

    /**
     * Zwraca minimalną liczbę żetonów wymaganą od gracza na wejściu do gry, równą maksymalnemu
     * możliwemu kosztowi całego rozdania w wariancie Fixed-Limit.
     *
     * @return minimalna wymagana liczba żetonów
     */
    public int minRequiredChips() {
        return computeMinRequiredChips(variant, ante, smallBet);
    }

    /**
     * Tworzy konfigurację 5-Card Draw Fixed-Limit ze standardowym limitem wymiany 5 kart.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param smallBet krok zakładu w {@code BET1} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja 5-Card Draw
     */
    public static GameConfig standard(int expectedPlayers, int ante, int smallBet, int startingChips) {
        return new GameConfig(PokerVariant.FIVE_CARD_DRAW, expectedPlayers, ante, smallBet, startingChips, HAND_SIZE);
    }

    /**
     * Tworzy konfigurację 5-Card Draw Fixed-Limit ze standardowym limitem wymiany 5 kart oraz {@code smallBet = ante}.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante oraz {@code smallBet} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja 5-Card Draw
     */
    public static GameConfig standard(int expectedPlayers, int ante, int startingChips) {
        return new GameConfig(PokerVariant.FIVE_CARD_DRAW, expectedPlayers, ante, ante, startingChips, HAND_SIZE);
    }

    /**
     * Tworzy konfigurację Texas Hold'em Fixed-Limit ze stawkami SB/BB (bez ante i bez wymiany kart).
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param smallBet mały krok zakładu i wysokość Big Blinda ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= 24 * smallBet})
     * @return gotowa konfiguracja Texas Hold'em
     */
    public static GameConfig texasHoldem(int expectedPlayers, int smallBet, int startingChips) {
        return new GameConfig(PokerVariant.TEXAS_HOLDEM, expectedPlayers, 0, smallBet, startingChips, 0);
    }

    private static int computeMinRequiredChips(PokerVariant variant, int ante, int smallBet) {
        int bigBet = 2 * smallBet;
        if (variant == PokerVariant.TEXAS_HOLDEM) {
            return ante + 2 * MAX_BETS_PER_ROUND * (smallBet + bigBet);
        }
        return ante + MAX_BETS_PER_ROUND * (smallBet + bigBet);
    }
}
