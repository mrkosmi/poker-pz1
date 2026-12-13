package pl.edu.agh.kis.pz1.poker.server;

import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Minimalny interfejs wyjściowy oddzielający logikę stołów ({@link TableEngine})
 * od warstwy transportowej {@code java.nio} ({@link NioPokerServer}).
 */
public interface OutboundSink {

    /**
     * Kolejkuje komunikat protokołu do wysłania pod wskazane połączenie klienta.
     *
     * @param connectionId identyfikator połączenia przydzielony przez serwer
     * @param message komunikat protokołu do wysłania
     */
    void send(int connectionId, ProtocolMessage message);

    /**
     * Zleca zamknięcie połączenia natychmiast po opróżnieniu jego kolejki wyjściowej.
     *
     * @param connectionId identyfikator połączenia do zamknięcia
     */
    void closeAfterFlush(int connectionId);
}
