package pl.edu.agh.kis.pz1.poker.server;

import pl.edu.agh.kis.pz1.poker.model.game.GameConfig;

/**
 * Konfiguracja startowa serwera pokera ustalająca adres nasłuchu oraz domyślne parametry nowych gier.
 *
 * @param host adres bindowania gniazda (np. {@code "0.0.0.0"} lub {@code "127.0.0.1"})
 * @param port numer portu TCP ({@code 0} oznacza losowy wolny port dla testów)
 * @param defaultPlayers domyślna liczba graczy na grę ({@code 2..4})
 * @param defaultAnte domyślna stawka ante
 * @param defaultSmallBet domyślny krok zakładu w fazie {@code BET1}
 * @param defaultChips domyślna liczba żetonów startowych gracza
 * @param defaultMaxDraw domyślny limit wymienianych kart ({@code 1..5})
 */
public record ServerConfig(
        String host,
        int port,
        int defaultPlayers,
        int defaultAnte,
        int defaultSmallBet,
        int defaultChips,
        int defaultMaxDraw) {

    public static final String DEFAULT_HOST = "0.0.0.0";
    public static final int DEFAULT_PORT = 8080;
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
        new GameConfig(defaultPlayers, defaultAnte, defaultSmallBet, defaultChips, defaultMaxDraw);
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
                DEFAULT_HOST, port, defaultPlayers, DEFAULT_ANTE, DEFAULT_SMALL_BET, DEFAULT_CHIPS, DEFAULT_MAX_DRAW);
    }
}
