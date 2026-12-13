package pl.edu.agh.kis.pz1.poker.client;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import pl.edu.agh.kis.pz1.poker.client.command.ClientContext;
import pl.edu.agh.kis.pz1.poker.client.command.CommandRegistry;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Punkt wejścia konsolowego klienta pokera.
 *
 * <p>Odbiór zdarzeń z serwera działa w wątku czytającym {@link NioPokerClient}, natomiast odczyt
 * wejścia z konsoli ({@code System.in}) działa w pomocniczym wątku {@code daemon} i deleguje każde
 * polecenie do {@link CommandRegistry} (wzorzec Command).
 */
public final class PokerClientMain {

    private static final String DEFAULT_HOST = "127.0.0.1";
    private static final int DEFAULT_PORT = 8080;

    private PokerClientMain() {
    }

    /**
     * Uruchamia klienta konsolowego łączącego się ze wskazanym serwerem.
     *
     * @param args opcjonalne flagi {@code --host <adres>} oraz {@code --port <numer>}
     */
    public static void main(String[] args) {
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;

        try {
            for (int i = 0; i < args.length; i++) {
                String flag = args[i];
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Brak wartości dla parametru: " + flag);
                }
                String value = args[++i];
                switch (flag) {
                    case "--host" -> host = value;
                    case "--port" -> port = Integer.parseInt(value);
                    default -> throw new IllegalArgumentException("Nieznany parametr: " + flag);
                }
            }
        } catch (RuntimeException ex) {
            System.err.println("Błędne parametry: " + ex.getMessage());
            System.err.println("Użycie: java -jar poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar "
                    + "[--host 127.0.0.1] [--port 8080]");
            return;
        }

        ClientSession session = new ClientSession();
        CommandRegistry registry = CommandRegistry.createDefault();

        try (NioPokerClient client = new NioPokerClient(
                host,
                port,
                line -> onServerLine(line, session),
                () -> System.out.println("[INFO] Rozłączono z serwerem."))) {

            client.connect();
            System.out.println("Połączono z serwerem pokera " + host + ":" + port);
            System.out.println(registry.helpText());

            ClientContext context = createConsoleContext(client, session);
            Thread inputThread = new Thread(() -> readConsoleLoop(client, registry, context), "poker-client-stdin");
            inputThread.setDaemon(true);
            inputThread.start();

            client.awaitClose();
        } catch (IOException ex) {
            System.err.println("Błąd połączenia z serwerem " + host + ":" + port + " — " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static void onServerLine(String rawLine, ClientSession session) {
        try {
            ProtocolMessage msg = ProtocolCodec.parse(rawLine);
            session.updateFromServer(msg);
            System.out.println(ServerEventFormatter.format(msg, session));
        } catch (ProtocolException ex) {
            System.out.println("[SERWER] " + rawLine);
        }
    }

    private static ClientContext createConsoleContext(NioPokerClient client, ClientSession session) {
        return new ClientContext() {
            @Override
            public ClientSession session() {
                return session;
            }

            @Override
            public void send(ProtocolMessage message) throws IOException {
                client.sendLine(ProtocolCodec.encode(message));
            }

            @Override
            public void sendRaw(String rawLine) throws IOException {
                client.sendLine(rawLine);
            }

            @Override
            public void print(String text) {
                System.out.println(text);
            }
        };
    }

    private static void readConsoleLoop(NioPokerClient client, CommandRegistry registry, ClientContext context) {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        try {
            while (client.isOpen()) {
                String line = reader.readLine();
                if (line == null) {
                    client.close();
                    return;
                }
                try {
                    registry.executeLine(line, context);
                } catch (IllegalArgumentException | ProtocolException ex) {
                    System.out.println("[LOKALNY BŁĄD] " + ex.getMessage());
                } catch (IOException ex) {
                    System.out.println("[BŁĄD SIECI] " + ex.getMessage());
                    client.close();
                    return;
                }
            }
        } catch (IOException ignored) {
            client.close();
        }
    }
}
