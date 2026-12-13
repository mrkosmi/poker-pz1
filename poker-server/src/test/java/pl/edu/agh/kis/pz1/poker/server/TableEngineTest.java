package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Testy jednostkowe dla {@link ServerConfig} oraz {@link TableEngine} w pamięci (bez gniazd TCP).
 */
class TableEngineTest {

    private static final class RecordingSink implements OutboundSink {
        final List<Sent> messages = new ArrayList<>();
        final List<Integer> closed = new ArrayList<>();

        @Override
        public void send(int connectionId, ProtocolMessage message) {
            messages.add(new Sent(connectionId, message));
        }

        @Override
        public void closeAfterFlush(int connectionId) {
            closed.add(connectionId);
        }

        List<ProtocolMessage> forConn(int connId) {
            return messages.stream().filter(s -> s.connId == connId).map(Sent::message).toList();
        }

        ProtocolMessage lastFor(int connId) {
            List<ProtocolMessage> list = forConn(connId);
            return list.get(list.size() - 1);
        }

        record Sent(int connId, ProtocolMessage message) {
        }
    }

    @Test
    void validatesServerConfigArguments() {
        assertThrows(IllegalArgumentException.class, () -> new ServerConfig(" ", 8080, 3, 10, 10, 1000, 5));
        assertThrows(IllegalArgumentException.class, () -> new ServerConfig("0.0.0.0", -1, 3, 10, 10, 1000, 5));
        assertThrows(IllegalArgumentException.class, () -> new ServerConfig("0.0.0.0", 70000, 3, 10, 10, 1000, 5));
    }

    @Test
    void rejectsSyntaxServerOnlyActionsImpersonationAlreadyInGameAndUnknownGame() {
        RecordingSink sink = new RecordingSink();
        TableEngine engine = new TableEngine(ServerConfig.defaults(0, 2), sink, Deck::standard);

        // Błąd składni
        engine.handleLine(1, "BAD LINE");
        assertEquals("SYNTAX_ERROR", sink.lastFor(1).getParam("CODE"));

        // Klient próbuje wysłać komunikat kierunku SERWER -> KLIENT
        engine.handleLine(1, "g1 p1 HAND CARDS=AS,KS,QS,JS,TS");
        assertEquals("UNKNOWN_ACTION", sink.lastFor(1).getParam("CODE"));

        // Nieznana gra przy JOIN oraz STATUS
        engine.handleLine(1, "g99 - JOIN NAME=Ala");
        assertEquals("GAME_NOT_FOUND", sink.lastFor(1).getParam("CODE"));
        engine.handleLine(1, "g99 p1 STATUS");
        assertEquals("GAME_NOT_FOUND", sink.lastFor(1).getParam("CODE"));

        // Zbyt małe CHIPS przy CREATE -> INSUFFICIENT_CHIPS
        engine.handleLine(1, "- - CREATE NAME=Ala CHIPS=50");
        assertEquals("INSUFFICIENT_CHIPS", sink.lastFor(1).getParam("CODE"));
        assertEquals(0, engine.activeRoomCount());

        // Poprawne utworzenie gry z domyślną liczbą graczy serwera (2)
        engine.handleLine(1, "- - CREATE NAME=Ala CHIPS=500");
        assertEquals(1, engine.activeRoomCount());
        assertEquals(MessageType.LOBBY, sink.lastFor(1).type());

        // Próba drugiego CREATE z tej samej aktywnej sesji -> ALREADY_IN_GAME
        engine.handleLine(1, "- - CREATE NAME=Ala");
        assertEquals("ALREADY_IN_GAME", sink.lastFor(1).getParam("CODE"));

        // Nieprzypisane połączenie próbuje podszyć się pod p1 -> IMPERSONATION
        engine.handleLine(2, "g1 p1 STATUS");
        assertEquals("IMPERSONATION", sink.lastFor(2).getParam("CODE"));

        // Błędny QUIT z cudzym ID -> IMPERSONATION i brak zamknięcia
        engine.handleLine(2, "g1 p1 QUIT");
        assertEquals("IMPERSONATION", sink.lastFor(2).getParam("CODE"));
        assertTrue(sink.closed.isEmpty());

        // Poprawny QUIT bez gry zamyka połączenie
        engine.handleLine(2, "- - QUIT");
        assertEquals(MessageType.OK, sink.lastFor(2).type());
        assertEquals(List.of(2), sink.closed);

        // STATUS w LOBBY ma HAND=-
        engine.handleLine(1, "g1 p1 STATUS");
        ProtocolMessage lobbyState = sink.lastFor(1);
        assertEquals(MessageType.STATE, lobbyState.type());
        assertEquals("LOBBY", lobbyState.getParam("PHASE"));
        assertEquals("-", lobbyState.getParam("HAND"));
        assertEquals("-", lobbyState.getParam("TURN"));

        // LEAVE z jednoosobowego lobby usuwa pusty pokój
        engine.handleLine(1, "g1 p1 LEAVE");
        assertEquals(MessageType.OK, sink.lastFor(1).type());
        assertEquals(0, engine.activeRoomCount());
        assertFalse(sink.closed.contains(1));
    }

    @Test
    void handlesQuitDuringActiveGameAndDisconnectWithoutBinding() {
        RecordingSink sink = new RecordingSink();
        TableEngine engine = new TableEngine(ServerConfig.defaults(0, 2), sink, Deck::standard);

        engine.handleDisconnect(999);
        engine.handleLine(1, "- - CREATE NAME=Ala");
        engine.handleLine(2, "g1 - JOIN NAME=Jan");
        engine.handleLine(1, "g1 p1 START");

        // p1 wysyła QUIT w aktywnej grze -> auto-FOLD, p2 dostaje END REASON=FOLD, p1 zamykane
        engine.handleLine(1, "g1 p1 QUIT");
        assertEquals(List.of(1), sink.closed);
        ProtocolMessage endForP2 = sink.lastFor(2);
        assertEquals(MessageType.END, endForP2.type());
        assertEquals("FOLD", endForP2.getParam("REASON"));

        // p2 nadal może sprawdzić STATUS po END, a rozłączenie sprząta pokój
        engine.handleLine(2, "g1 p2 STATUS");
        assertEquals("END", sink.lastFor(2).getParam("PHASE"));
        engine.handleDisconnect(2);
        assertEquals(0, engine.activeRoomCount());
    }
}
