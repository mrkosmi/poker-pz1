package pl.edu.agh.kis.pz1.poker.client.command;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import pl.edu.agh.kis.pz1.poker.client.ClientSession;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Zestaw konkretnych implementacji {@link ClientCommand} dla konsolowego klienta pokera.
 */
public final class PokerCommands {

    private static final String[] DRAW_OPTIONAL_KEYS = {"PLAYERS", "ANTE", "SMALL_BET", "CHIPS", "MAX_DRAW"};
    private static final String[] HOLDEM_OPTIONAL_KEYS = {"PLAYERS", "SMALL_BET", "CHIPS"};

    private PokerCommands() {
    }

    /**
     * Rejestruje wszystkie standardowe komendy gry, sesji i diagnostyki w podanym rejestrze.
     *
     * @param registry docelowy rejestr komend
     */
    public static void registerAll(CommandRegistry registry) {
        registry.register(new CreateCommand(
                "create",
                "create <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]",
                "utwórz nowy stół (domyślny wariant serwera) i dołącz jako inicjator",
                null,
                DRAW_OPTIONAL_KEYS));
        registry.register(new CreateCommand(
                "create-draw",
                "create-draw <imie> [gracze] [ante] [smallBet] [chips] [maxDraw]",
                "utwórz stół 5-Card Draw i dołącz jako inicjator",
                "FIVE_CARD_DRAW",
                DRAW_OPTIONAL_KEYS));
        registry.register(new CreateCommand(
                "create-holdem",
                "create-holdem <imie> [gracze] [smallBet] [chips]",
                "utwórz stół Texas Hold'em i dołącz jako inicjator",
                "TEXAS_HOLDEM",
                HOLDEM_OPTIONAL_KEYS));
        registry.register(new ListCommand());
        registry.register(new JoinCommand());
        registry.register(new SimpleActionCommand("start", "rozpocznij rozdanie (inicjator)", MessageType.START));
        registry.register(new SimpleActionCommand("check", "czekaj w licytacji", MessageType.CHECK));
        registry.register(new SimpleActionCommand("bet", "otwórz zakład (stały krok rundy)", MessageType.BET));
        registry.register(new SimpleActionCommand("call", "wyrównaj aktualny zakład", MessageType.CALL));
        registry.register(new SimpleActionCommand("raise", "podbij zakład o stały krok rundy", MessageType.RAISE));
        registry.register(new SimpleActionCommand("fold", "spasuj bieżące rozdanie", MessageType.FOLD));
        registry.register(new DrawCommand());
        registry.register(new SimpleActionCommand("status", "pokaż stan stołu i własną rękę", MessageType.STATUS));
        registry.register(new SimpleActionCommand("leave", "opuść bieżący stół", MessageType.LEAVE));
        registry.register(new QuitCommand());
        registry.register(new RawCommand());

        ClientCommand help = new HelpCommand(registry);
        registry.register(help);
        registry.registerAlias("?", help);
    }

    private static void requireNoArgs(String name, String rawArgs) {
        if (!rawArgs.isEmpty()) {
            throw new IllegalArgumentException("Komenda '" + name + "' nie przyjmuje argumentów");
        }
    }

    /**
     * Parametryzowana komenda dla wszystkich bezargumentowych akcji wykonywanych wewnątrz gry.
     */
    private record SimpleActionCommand(String name, String description, MessageType type) implements ClientCommand {

        @Override
        public String usage() {
            return name;
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            requireNoArgs(name, rawArgs);
            ClientSession session = context.session();
            session.requireJoined();
            context.send(ProtocolMessage.of(session.getGameId(), session.getPlayerId(), type));
        }
    }

    private record CreateCommand(
            String name,
            String usage,
            String description,
            String fixedVariant,
            String[] optionalKeys) implements ClientCommand {

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            if (rawArgs.isEmpty()) {
                throw new IllegalArgumentException("Użycie: " + usage);
            }
            String[] tokens = rawArgs.split("\\s+");
            if (tokens.length > optionalKeys.length + 1) {
                throw new IllegalArgumentException("Użycie: " + usage);
            }
            Map<String, String> params = new LinkedHashMap<>();
            params.put("NAME", tokens[0]);
            if (fixedVariant != null) {
                params.put("VARIANT", fixedVariant);
            }
            for (int i = 1; i < tokens.length; i++) {
                params.put(optionalKeys[i - 1], tokens[i]);
            }
            context.send(new ProtocolMessage(null, null, MessageType.CREATE, params));
        }
    }

    private static final class ListCommand implements ClientCommand {

        @Override
        public String name() {
            return "list";
        }

        @Override
        public String usage() {
            return "list";
        }

        @Override
        public String description() {
            return "wyświetl otwarte stoły w fazie LOBBY";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            requireNoArgs(name(), rawArgs);
            context.send(ProtocolMessage.of(null, null, MessageType.LIST));
        }
    }

    private static final class JoinCommand implements ClientCommand {

        @Override
        public String name() {
            return "join";
        }

        @Override
        public String usage() {
            return "join <gameId> <imie> [chips]";
        }

        @Override
        public String description() {
            return "dołącz do istniejącej gry w LOBBY";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            if (rawArgs.isEmpty()) {
                throw new IllegalArgumentException("Użycie: " + usage());
            }
            String[] tokens = rawArgs.split("\\s+");
            if (tokens.length < 2 || tokens.length > 3) {
                throw new IllegalArgumentException("Użycie: " + usage());
            }
            Map<String, String> params = new LinkedHashMap<>();
            params.put("NAME", tokens[1]);
            if (tokens.length == 3) {
                params.put("CHIPS", tokens[2]);
            }
            context.send(new ProtocolMessage(tokens[0], null, MessageType.JOIN, params));
        }
    }

    private static final class DrawCommand implements ClientCommand {

        @Override
        public String name() {
            return "draw";
        }

        @Override
        public String usage() {
            return "draw <0,2 | ->";
        }

        @Override
        public String description() {
            return "wymień karty o podanych indeksach 0..4 (lub '-' = brak)";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            if (rawArgs.isEmpty()) {
                throw new IllegalArgumentException("Użycie: " + usage());
            }
            ClientSession session = context.session();
            session.requireJoined();
            String cards = String.join(",", rawArgs.split("\\s+"));
            context.send(new ProtocolMessage(session.getGameId(), session.getPlayerId(),
                    MessageType.DRAW, Map.of("CARDS", cards)));
        }
    }

    private static final class QuitCommand implements ClientCommand {

        @Override
        public String name() {
            return "quit";
        }

        @Override
        public String usage() {
            return "quit";
        }

        @Override
        public String description() {
            return "zakończ sesję i zamknij klienta";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            requireNoArgs(name(), rawArgs);
            ClientSession session = context.session();
            context.send(ProtocolMessage.of(session.getGameId(), session.getPlayerId(), MessageType.QUIT));
        }
    }

    private static final class RawCommand implements ClientCommand {

        @Override
        public String name() {
            return "raw";
        }

        @Override
        public String usage() {
            return "raw <pełna linia protokołu>";
        }

        @Override
        public String description() {
            return "wyślij surową ramkę bez walidacji lokalnej";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) throws IOException {
            if (rawArgs.isEmpty()) {
                throw new IllegalArgumentException("Użycie: " + usage());
            }
            context.sendRaw(rawArgs);
        }
    }

    private record HelpCommand(CommandRegistry registry) implements ClientCommand {

        @Override
        public String name() {
            return "help";
        }

        @Override
        public String usage() {
            return "help";
        }

        @Override
        public String description() {
            return "wyświetl listę dostępnych poleceń";
        }

        @Override
        public void execute(String rawArgs, ClientContext context) {
            requireNoArgs(name(), rawArgs);
            context.print(registry.helpText());
        }
    }
}
