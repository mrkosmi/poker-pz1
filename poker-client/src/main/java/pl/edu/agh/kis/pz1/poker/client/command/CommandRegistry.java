package pl.edu.agh.kis.pz1.poker.client.command;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Rejestr i dispatcher poleceń konsolowych klienta realizujący wzorzec Command.
 */
public final class CommandRegistry {

    private final Map<String, ClientCommand> commands = new LinkedHashMap<>();
    private final Map<String, ClientCommand> aliases = new LinkedHashMap<>();

    /**
     * Tworzy rejestr z kompletem domyślnych poleceń klienta pokera.
     *
     * @return skonfigurowany rejestr komend
     */
    public static CommandRegistry createDefault() {
        CommandRegistry registry = new CommandRegistry();
        PokerCommands.registerAll(registry);
        return registry;
    }

    /**
     * Rejestruje komendę w słowniku głównym (widoczną również na liście {@link #helpText()}).
     *
     * @param command komenda do zarejestrowania
     */
    public void register(ClientCommand command) {
        Objects.requireNonNull(command, "Komenda nie może być null");
        commands.put(command.name().toLowerCase(Locale.ROOT), command);
    }

    /**
     * Rejestruje dodatkowy skrót (alias) wskazujący na istniejącą komendę (np. {@code "?" -> "help"}).
     *
     * @param alias skrót komendy
     * @param command docelowa komenda
     */
    public void registerAlias(String alias, ClientCommand command) {
        Objects.requireNonNull(alias, "Alias nie może być null");
        Objects.requireNonNull(command, "Komenda nie może być null");
        aliases.put(alias.toLowerCase(Locale.ROOT), command);
    }

    /**
     * Parsuje pojedynczy wiersz z konsoli, wyszukuje odpowiedni obiekt {@link ClientCommand} i wykonuje go.
     * Puste wiersze są ignorowane.
     *
     * @param line wiersz wpisany przez użytkownika
     * @param context kontekst sesji i połączenia
     * @throws IOException w przypadku błędu wysyłki sieciowej
     * @throws IllegalArgumentException gdy nazwa komendy lub jej argumenty są niepoprawne
     */
    public void executeLine(String line, ClientContext context) throws IOException {
        if (line == null) {
            return;
        }
        String trimmed = line.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        int ws = findFirstWhitespace(trimmed);
        String name = (ws < 0 ? trimmed : trimmed.substring(0, ws)).toLowerCase(Locale.ROOT);
        String rawArgs = ws < 0 ? "" : trimmed.substring(ws + 1).stripLeading();

        ClientCommand command = commands.getOrDefault(name, aliases.get(name));
        if (command == null) {
            throw new IllegalArgumentException(
                    "Nieznana komenda '" + name + "'. Wpisz 'help', aby zobaczyć listę poleceń.");
        }
        command.execute(rawArgs, context);
    }

    /**
     * Generuje sformatowaną listę pomocy na podstawie metadanych wszystkich zarejestrowanych komend.
     *
     * @return tekst pomocy
     */
    public String helpText() {
        StringBuilder sb = new StringBuilder("Dostępne komendy:");
        for (ClientCommand cmd : commands.values()) {
            sb.append('\n').append(String.format("  %-55s - %s", cmd.usage(), cmd.description()));
        }
        return sb.toString();
    }

    private static int findFirstWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }
}
