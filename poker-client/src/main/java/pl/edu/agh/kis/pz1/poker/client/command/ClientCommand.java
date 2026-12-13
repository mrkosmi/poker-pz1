package pl.edu.agh.kis.pz1.poker.client.command;

import java.io.IOException;

/**
 * Interfejs wzorca Command dla poleceń konsolowych klienta pokera.
 */
public interface ClientCommand {

    /**
     * Zwraca słowo kluczowe wywołujące komendę w konsoli (małymi literami, np. {@code "bet"}).
     *
     * @return nazwa komendy
     */
    String name();

    /**
     * Zwraca składnię wywołania prezentowaną w pomocy (np. {@code "join <gameId> <imie> [chips]"}).
     *
     * @return wzorzec składni komendy
     */
    String usage();

    /**
     * Zwraca krótki opis działania komendy do listy {@code help}.
     *
     * @return opis komendy
     */
    String description();

    /**
     * Wykonuje komendę dla podanego ciągu argumentów.
     *
     * @param rawArgs tekst argumentów po nazwie komendy (pusty ciąg, gdy brak argumentów)
     * @param context kontekst sesji, wysyłki sieciowej i wyjścia konsoli
     * @throws IOException w przypadku błędu zapisu do kanału sieciowego
     * @throws IllegalArgumentException gdy argumenty lub stan sesji są nieprawidłowe
     */
    void execute(String rawArgs, ClientContext context) throws IOException;
}
