package pl.edu.agh.kis.pz1.poker.server;

import java.io.IOException;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Punkt wejścia konsolowego serwera pokera.
 * Obsługuje parametry uruchomienia: {@code --host}, {@code --port}, {@code --variant}, {@code --limit},
 * {@code --players}, {@code --ante}, {@code --small-bet}, {@code --chips}, {@code --max-draw}.
 */
public final class PokerServerMain {

    private PokerServerMain() {
    }

    /**
     * Uruchamia serwer NIO z parametrami przekazanymi w linii poleceń.
     *
     * @param args argumenty uruchomienia
     */
    public static void main(String[] args) {
        ServerConfig config;
        try {
            config = parseArgs(args);
        } catch (RuntimeException ex) {
            System.err.println("Błędne parametry uruchomienia: " + ex.getMessage());
            System.err.println("Użycie: java -jar poker-server-...jar "
                    + "[--host 0.0.0.0] [--port 8080] [--variant FIVE_CARD_DRAW|TEXAS_HOLDEM] "
                    + "[--limit FIXED_LIMIT|NO_LIMIT] [--players 3] "
                    + "[--ante 10] [--small-bet 10] [--chips 1000] [--max-draw 5]");
            return;
        }

        NioPokerServer server = new NioPokerServer(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "poker-server-shutdown"));
        try {
            server.start();
            System.out.println("Serwer pokera nasłuchuje na " + config.host() + ":" + server.getBoundPort()
                    + " (wariant: " + config.defaultVariant()
                    + ", limit: " + config.defaultLimit()
                    + ", domyślna liczba graczy: " + config.defaultPlayers()
                    + ", ante: " + config.defaultAnte()
                    + ", smallBet: " + config.defaultSmallBet()
                    + ", chips: " + config.defaultChips() + ")");
            server.awaitShutdown();
        } catch (IOException ex) {
            System.err.println("Nie udało się uruchomić serwera: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            server.close();
        }
    }

    private static ServerConfig parseArgs(String[] args) {
        String host = ServerConfig.DEFAULT_HOST;
        int port = ServerConfig.DEFAULT_PORT;
        PokerVariant variant = ServerConfig.DEFAULT_VARIANT;
        BettingLimit limit = ServerConfig.DEFAULT_LIMIT;
        int players = ServerConfig.DEFAULT_PLAYERS;
        Integer ante = null;
        int smallBet = ServerConfig.DEFAULT_SMALL_BET;
        int chips = ServerConfig.DEFAULT_CHIPS;
        Integer maxDraw = null;

        for (int i = 0; i < args.length; i++) {
            String flag = args[i];
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("Brak wartości dla parametru: " + flag);
            }
            String value = args[++i];
            switch (flag) {
                case "--host" -> host = value;
                case "--port" -> port = Integer.parseInt(value);
                case "--variant" -> variant = PokerVariant.fromToken(value);
                case "--limit" -> limit = BettingLimit.fromToken(value);
                case "--players" -> players = Integer.parseInt(value);
                case "--ante" -> ante = Integer.parseInt(value);
                case "--small-bet" -> smallBet = Integer.parseInt(value);
                case "--chips" -> chips = Integer.parseInt(value);
                case "--max-draw" -> maxDraw = Integer.parseInt(value);
                default -> throw new IllegalArgumentException("Nieznany parametr: " + flag);
            }
        }
        int resolvedAnte = ante != null ? ante : (variant == PokerVariant.TEXAS_HOLDEM ? 0 : ServerConfig.DEFAULT_ANTE);
        int resolvedMaxDraw = maxDraw != null ? maxDraw
                : (variant == PokerVariant.TEXAS_HOLDEM ? 0 : ServerConfig.DEFAULT_MAX_DRAW);
        return new ServerConfig(host, port, variant, limit, players, resolvedAnte, smallBet, chips, resolvedMaxDraw);
    }
}
