package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Niezmienna konfiguracja pojedynczej gry w pokera łącząca ortogonalnie wariant gry
 * ({@link PokerVariant}) oraz strukturę limitów licytacji ({@link BettingLimit}).
 *
 * <ul>
 *   <li>{@link BettingLimit#FIXED_LIMIT}: stały krok ({@code smallBet}/{@code bigBet}), limit 3 podbić
 *       w rundzie, minimalne żetony {@code ante + 12 * smallBet} (5-Card Draw) lub
 *       {@code ante + 24 * smallBet} (Texas Hold'em).</li>
 *   <li>{@link BettingLimit#NO_LIMIT}: brak limitu podbić i górnego limitu zakładów, obsługa {@code all-in}
 *       i pul bocznych, minimalne żetony {@code ante + smallBet}.</li>
 * </ul>
 *
 * @param variant wariant pokera ({@link PokerVariant#FIVE_CARD_DRAW} lub {@link PokerVariant#TEXAS_HOLDEM})
 * @param bettingLimit struktura limitów ({@link BettingLimit#FIXED_LIMIT} lub {@link BettingLimit#NO_LIMIT})
 * @param expectedPlayers docelowa liczba graczy (od 2 do 4)
 * @param ante stawka ante ({@code > 0} dla 5-Card Draw, {@code >= 0} dla Texas Hold'em — domyślnie {@code 0})
 * @param smallBet stawka bazowa: mały krok Fixed-Limit / minimalny zakład i Big Blind w Texas Hold'em ({@code > 0})
 * @param startingChips domyślna liczba żetonów startowych gracza ({@code >= minRequiredChips()})
 * @param maxDraw limit wymienianych kart ({@code 1..5} dla 5-Card Draw, {@code 0} dla Texas Hold'em)
 */
public record GameConfig(
        PokerVariant variant,
        BettingLimit bettingLimit,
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
     * Waliduje spójność parametrów konfiguracji względem wybranego wariantu gry i struktury limitów.
     */
    public GameConfig {
        if (variant == null) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Wariant gry nie może być null");
        }
        if (bettingLimit == null) {
            throw new PokerException(ErrorCode.INVALID_CONFIG, "Struktura limitów nie może być null");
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
        int minRequired = BettingRules.forLimit(bettingLimit).minRequiredChips(variant, ante, smallBet);
        if (startingChips < minRequired) {
            throw new PokerException(ErrorCode.INVALID_CONFIG,
                    "Domyślne żetony startowe muszą wynosić co najmniej " + minRequired
                            + ", podano: " + startingChips);
        }
    }

    /**
     * Konstruktor pomocniczy z domyślnym trybem {@link BettingLimit#FIXED_LIMIT}.
     *
     * @param variant wariant pokera
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante
     * @param smallBet mały krok zakładu / Big Blind
     * @param startingChips domyślne żetony startowe
     * @param maxDraw limit wymiany kart
     */
    public GameConfig(
            PokerVariant variant,
            int expectedPlayers,
            int ante,
            int smallBet,
            int startingChips,
            int maxDraw) {
        this(variant, BettingLimit.FIXED_LIMIT, expectedPlayers, ante, smallBet, startingChips, maxDraw);
    }

    /**
     * Konstruktor pomocniczy zachowujący kompatybilność dla wariantu 5-Card Draw Fixed-Limit.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param smallBet krok zakładu w {@code BET1} ({@code > 0})
     * @param startingChips domyślne żetony startowe
     * @param maxDraw limit wymiany kart ({@code 1..5})
     */
    public GameConfig(int expectedPlayers, int ante, int smallBet, int startingChips, int maxDraw) {
        this(PokerVariant.FIVE_CARD_DRAW, BettingLimit.FIXED_LIMIT,
                expectedPlayers, ante, smallBet, startingChips, maxDraw);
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
     * Zwraca minimalną liczbę żetonów wymaganą od gracza na wejściu do gry zgodnie ze strukturą limitów.
     *
     * @return minimalna wymagana liczba żetonów
     */
    public int minRequiredChips() {
        return BettingRules.forLimit(bettingLimit).minRequiredChips(variant, ante, smallBet);
    }

    /**
     * Tworzy konfigurację 5-Card Draw Fixed-Limit ze standardowym limitem wymiany 5 kart.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param smallBet krok zakładu w {@code BET1} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja 5-Card Draw Fixed-Limit
     */
    public static GameConfig standard(int expectedPlayers, int ante, int smallBet, int startingChips) {
        return new GameConfig(PokerVariant.FIVE_CARD_DRAW, BettingLimit.FIXED_LIMIT,
                expectedPlayers, ante, smallBet, startingChips, HAND_SIZE);
    }

    /**
     * Tworzy konfigurację 5-Card Draw Fixed-Limit ze standardowym limitem wymiany 5 kart oraz {@code smallBet = ante}.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante oraz {@code smallBet} ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= minRequiredChips()})
     * @return gotowa konfiguracja 5-Card Draw Fixed-Limit
     */
    public static GameConfig standard(int expectedPlayers, int ante, int startingChips) {
        return new GameConfig(PokerVariant.FIVE_CARD_DRAW, BettingLimit.FIXED_LIMIT,
                expectedPlayers, ante, ante, startingChips, HAND_SIZE);
    }

    /**
     * Tworzy konfigurację Texas Hold'em Fixed-Limit ze stawkami SB/BB (bez ante i bez wymiany kart).
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param smallBet mały krok zakładu i wysokość Big Blinda ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= 24 * smallBet})
     * @return gotowa konfiguracja Texas Hold'em Fixed-Limit
     */
    public static GameConfig texasHoldem(int expectedPlayers, int smallBet, int startingChips) {
        return new GameConfig(PokerVariant.TEXAS_HOLDEM, BettingLimit.FIXED_LIMIT,
                expectedPlayers, 0, smallBet, startingChips, 0);
    }

    /**
     * Tworzy konfigurację Texas Hold'em No-Limit ze stawkami SB/BB i pełną obsługą {@code all-in}.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param bigBlind minimalny zakład i wysokość Big Blinda ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= bigBlind})
     * @return gotowa konfiguracja Texas Hold'em No-Limit
     */
    public static GameConfig noLimitHoldem(int expectedPlayers, int bigBlind, int startingChips) {
        return new GameConfig(PokerVariant.TEXAS_HOLDEM, BettingLimit.NO_LIMIT,
                expectedPlayers, 0, bigBlind, startingChips, 0);
    }

    /**
     * Tworzy konfigurację 5-Card Draw No-Limit ze standardowym limitem wymiany 5 kart.
     *
     * @param expectedPlayers liczba graczy (2..4)
     * @param ante stawka ante ({@code > 0})
     * @param minBet minimalny zakład otwierający ({@code > 0})
     * @param startingChips domyślne żetony startowe ({@code >= ante + minBet})
     * @return gotowa konfiguracja 5-Card Draw No-Limit
     */
    public static GameConfig noLimitDraw(int expectedPlayers, int ante, int minBet, int startingChips) {
        return new GameConfig(PokerVariant.FIVE_CARD_DRAW, BettingLimit.NO_LIMIT,
                expectedPlayers, ante, minBet, startingChips, HAND_SIZE);
    }
}
