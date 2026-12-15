package pl.edu.agh.kis.pz1.poker.server;

import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GameConfig;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Konfiguracja startowa serwera pokera ustalająca adres nasłuchu oraz domyślne parametry nowych gier.
 *
 * @param host adres bindowania gniazda (np. {@code "0.0.0.0"} lub {@code "127.0.0.1"})
 * @param port numer portu TCP ({@code 0} oznacza losowy wolny port dla testów)
 * @param defaultVariant domyślny wariant gry dla polecenia {@code CREATE} bez parametru {@code VARIANT}
 * @param defaultLimit domyślna struktura limitów ({@link BettingLimit#FIXED_LIMIT} lub {@link BettingLimit#NO_LIMIT})
 * @param defaultPlayers domyślna liczba graczy na grę ({@code 2..4})
 * @param defaultAnte domyślna stawka ante
 * @param defaultSmallBet domyślny krok zakładu / Big Blind
 * @param defaultChips domyślna liczba żetonów startowych gracza
 * @param defaultMaxDraw domyślny limit wymienianych kart ({@code 1..5} dla 5-Card Draw, {@code 0} dla Texas Hold'em)
 */
public record ServerConfig(
        String host,
        int port,
        PokerVariant defaultVariant,
        BettingLimit defaultLimit,
        int defaultPlayers,
        int defaultAnte,
        int defaultSmallBet,
        int defaultChips,
        int defaultMaxDraw) {

    public static final String DEFAULT_HOST = "0.0.0.0";
    public static final int DEFAULT_PORT = 8080;
    public static final PokerVariant DEFAULT_VARIANT = PokerVariant.FIVE_CARD_DRAW;
    public static final BettingLimit DEFAULT_LIMIT = BettingLimit.FIXED_LIMIT;
    public static final int DEFAULT_PLAYERS = 3;
    public static final int DEFAULT_ANTE = 10;
    public static final int DEFAULT_SMALL_BET = 10;
    public static final int DEFAULT_CHIPS = 1000;
    public static final int DEFAULT_MAX_DRAW = GameConfig.HAND_SIZE;

    /**
     * Waliduje parametry sieciowe oraz spójność domyślnej konfiguracji gry.
     */
    public ServerConfig {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Host serwera nie może być pusty");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port musi mieścić się w zakresie 0..65535, podano: " + port);
        }
        if (defaultVariant == null) {
            throw new IllegalArgumentException("Domyślny wariant gry nie może być null");
        }
        if (defaultLimit == null) {
            throw new IllegalArgumentException("Domyślna struktura limitów nie może być null");
        }
        new GameConfig(
                defaultVariant, defaultLimit, defaultPlayers, defaultAnte, defaultSmallBet, defaultChips, defaultMaxDraw);
    }

    /**
     * Tworzy konfigurację serwera z domyślną strukturą limitów {@link BettingLimit#FIXED_LIMIT}.
     *
     * @param host adres bindowania gniazda
     * @param port numer portu TCP
     * @param defaultVariant domyślny wariant gry
     * @param defaultPlayers domyślna liczba graczy na grę ({@code 2..4})
     * @param defaultAnte domyślna stawka ante
     * @param defaultSmallBet domyślny krok zakładu
     * @param defaultChips domyślna liczba żetonów startowych
     * @param defaultMaxDraw domyślny limit wymienianych kart
     */
    public ServerConfig(
            String host,
            int port,
            PokerVariant defaultVariant,
            int defaultPlayers,
            int defaultAnte,
            int defaultSmallBet,
            int defaultChips,
            int defaultMaxDraw) {
        this(host, port, defaultVariant, DEFAULT_LIMIT,
                defaultPlayers, defaultAnte, defaultSmallBet, defaultChips, defaultMaxDraw);
    }

    /**
     * Tworzy konfigurację serwera z domyślnym wariantem {@link PokerVariant#FIVE_CARD_DRAW}
     * i limitem {@link BettingLimit#FIXED_LIMIT}.
     *
     * @param host adres bindowania gniazda
     * @param port numer portu TCP
     * @param defaultPlayers domyślna liczba graczy na grę ({@code 2..4})
     * @param defaultAnte domyślna stawka ante
     * @param defaultSmallBet domyślny krok zakładu
     * @param defaultChips domyślna liczba żetonów startowych
     * @param defaultMaxDraw domyślny limit wymienianych kart
     */
    public ServerConfig(
            String host,
            int port,
            int defaultPlayers,
            int defaultAnte,
            int defaultSmallBet,
            int defaultChips,
            int defaultMaxDraw) {
        this(host, port, DEFAULT_VARIANT, DEFAULT_LIMIT,
                defaultPlayers, defaultAnte, defaultSmallBet, defaultChips, defaultMaxDraw);
    }

    /**
     * Tworzy domyślną konfigurację serwera z zadanym portem i domyślną liczbą graczy.
     *
     * @param port numer portu ({@code 0} dla wolnego portu w testach)
     * @param defaultPlayers domyślna liczba graczy na grę ({@code 2..4})
     * @return gotowa konfiguracja serwera
     */
    public static ServerConfig defaults(int port, int defaultPlayers) {
        return new ServerConfig(
                DEFAULT_HOST, port, DEFAULT_VARIANT, DEFAULT_LIMIT, defaultPlayers,
                DEFAULT_ANTE, DEFAULT_SMALL_BET, DEFAULT_CHIPS, DEFAULT_MAX_DRAW);
    }
}
