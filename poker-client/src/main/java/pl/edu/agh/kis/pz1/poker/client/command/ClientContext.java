package pl.edu.agh.kis.pz1.poker.client.command;

import java.io.IOException;
import pl.edu.agh.kis.pz1.poker.client.ClientSession;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Kontekst wykonania komendy klienckiej oddzielający logikę komend od gniazda NIO oraz strumieni konsoli.
 */
public interface ClientContext {

    /**
     * Zwraca obiekt sesji z aktualnym {@code gameId} oraz {@code playerId}.
     *
     * @return sesja klienta
     */
    ClientSession session();

    /**
     * Koduje i wysyła zwalidowaną wiadomość protokołu do serwera.
     *
     * @param message wiadomość protokołu
     * @throws IOException przy błędzie zapisu do kanału
     */
    void send(ProtocolMessage message) throws IOException;

    /**
     * Wysyła surową linię tekstu bezpośrednio do serwera (bez lokalnej walidacji — do demonstracji błędów).
     *
     * @param rawLine surowa linia protokołu
     * @throws IOException przy błędzie zapisu do kanału
     */
    void sendRaw(String rawLine) throws IOException;

    /**
     * Wypisuje komunikat informacyjny użytkownikowi w konsoli.
     *
     * @param text tekst do wyświetlenia
     */
    void print(String text);
}
