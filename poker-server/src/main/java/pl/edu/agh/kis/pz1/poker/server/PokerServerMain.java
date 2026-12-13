package pl.edu.agh.kis.pz1.poker.server;

import java.io.IOException;

/**
 * Punkt wejścia konsolowego serwera pokera.
 * Obsługuje parametry uruchomienia: {@code --host}, {@code --port}, {@code --players},
 * {@code --ante}, {@code --small-bet}, {@code --chips}, {@code --max-draw}.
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
                    + "[--host 0.0.0.0] [--port 8080] [--players 3] "
                    + "[--ante 10] [--small-bet 10] [--chips 1000] [--max-draw 5]");
            return;
        }

        NioPokerServer server = new NioPokerServer(config);
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "poker-server-shutdown"));
        try {
            server.start();
            System.out.println("Serwer pokera nasłuchuje na " + config.host() + ":" + server.getBoundPort()
                    + " (domyślna liczba graczy: " + config.defaultPlayers()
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
        int players = ServerConfig.DEFAULT_PLAYERS;
        int ante = ServerConfig.DEFAULT_ANTE;
        int smallBet = ServerConfig.DEFAULT_SMALL_BET;
        int chips = ServerConfig.DEFAULT_CHIPS;
        int maxDraw = ServerConfig.DEFAULT_MAX_DRAW;

        for (int i = 0; i < args.length; i++) {
            String flag = args[i];
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("Brak wartości dla parametru: " + flag);
            }
            String value = args[++i];
            switch (flag) {
                case "--host" -> host = value;
                case "--port" -> port = Integer.parseInt(value);
                case "--players" -> players = Integer.parseInt(value);
                case "--ante" -> ante = Integer.parseInt(value);
                case "--small-bet" -> smallBet = Integer.parseInt(value);
                case "--chips" -> chips = Integer.parseInt(value);
                case "--max-draw" -> maxDraw = Integer.parseInt(value);
                default -> throw new IllegalArgumentException("Nieznany parametr: " + flag);
            }
        }
        return new ServerConfig(host, port, players, ante, smallBet, chips, maxDraw);
    }
}
