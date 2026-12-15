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
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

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
        assertThrows(IllegalArgumentException.class,
                () -> new ServerConfig("0.0.0.0", 8080, null, 3, 10, 10, 1000, 5));
        assertThrows(IllegalArgumentException.class,
                () -> new ServerConfig("0.0.0.0", 8080, PokerVariant.FIVE_CARD_DRAW, null, 3, 10, 10, 1000, 5));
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
        assertEquals("FIVE_CARD_DRAW", sink.lastFor(1).getParam("VARIANT"));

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

        // STATUS w LOBBY ma HAND=- oraz BOARD=-
        engine.handleLine(1, "g1 p1 STATUS");
        ProtocolMessage lobbyState = sink.lastFor(1);
        assertEquals(MessageType.STATE, lobbyState.type());
        assertEquals("LOBBY", lobbyState.getParam("PHASE"));
        assertEquals("-", lobbyState.getParam("HAND"));
        assertEquals("-", lobbyState.getParam("BOARD"));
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

    @Test
    void listsOnlyOpenLobbiesWithFreeSeatsAndBasicMetadata() {
        RecordingSink sink = new RecordingSink();
        TableEngine engine = new TableEngine(ServerConfig.defaults(0, 3), sink, Deck::standard);

        // Brak gier -> LOBBIES=-
        engine.handleLine(99, "- - LIST");
        ProtocolMessage empty = sink.lastFor(99);
        assertEquals(MessageType.GAMES, empty.type());
        assertEquals("-", empty.getParam("LOBBIES"));

        // g1: 1/3 (otwarte), g2: 2/2 (pełne, wykluczone z otwartych), g3: 1/4 (otwarte)
        engine.handleLine(1, "- - CREATE NAME=Ala PLAYERS=3 ANTE=10 SMALL_BET=10 CHIPS=500 MAX_DRAW=5");
        engine.handleLine(2, "- - CREATE NAME=Jan PLAYERS=2 ANTE=20 SMALL_BET=20 CHIPS=600 MAX_DRAW=3");
        engine.handleLine(3, "g2 - JOIN NAME=Ola");
        engine.handleLine(4, "- - CREATE NAME=Ewa PLAYERS=4 ANTE=15 SMALL_BET=25 CHIPS=1000 MAX_DRAW=4");

        engine.handleLine(99, "- - LIST");
        ProtocolMessage listMsg = sink.lastFor(99);
        assertEquals(MessageType.GAMES, listMsg.type());
        assertEquals("g1:Ala:1/3:10:10:130:5,g3:Ewa:1/4:15:25:315:4", listMsg.getParam("LOBBIES"));

        // Po rozpoczęciu g2 nadal nie pojawia się na liście, a po dołączeniu do g1 aktualizuje się licznik graczy
        engine.handleLine(2, "g2 p1 START");
        engine.handleLine(5, "g1 - JOIN NAME=Kamil");
        engine.handleLine(99, "- - LIST");
        assertEquals("g1:Ala:2/3:10:10:130:5,g3:Ewa:1/4:15:25:315:4", sink.lastFor(99).getParam("LOBBIES"));
    }

    @Test
    void pushesOpenLobbiesAutomaticallyToWatchersAndUnsubscribesOnJoinOrDisconnect() {
        RecordingSink sink = new RecordingSink();
        TableEngine engine = new TableEngine(ServerConfig.defaults(0, 2), sink, Deck::standard);

        // Połączenie 50 subskrybuje aktualizacje lobby przez LIST
        engine.handleLine(50, "- - LIST");
        assertEquals(1, sink.forConn(50).size());
        assertEquals("-", sink.lastFor(50).getParam("LOBBIES"));

        // Utworzenie g1 automatycznie wypycha aktualizację GAMES do watcher'a 50 (bez kolejnego LIST!)
        engine.handleLine(1, "- - CREATE NAME=Ala PLAYERS=2 ANTE=10 SMALL_BET=10 CHIPS=500 MAX_DRAW=5");
        assertEquals(2, sink.forConn(50).size());
        assertEquals("g1:Ala:1/2:10:10:130:5", sink.lastFor(50).getParam("LOBBIES"));

        // Dołączenie gracza 2 zapełnia g1 (2/2) -> g1 znika z otwartych stołów, push LOBBIES=-
        engine.handleLine(2, "g1 - JOIN NAME=Jan");
        assertEquals(3, sink.forConn(50).size());
        assertEquals("-", sink.lastFor(50).getParam("LOBBIES"));

        // Rozpoczęcie już pełnej gry g1 nie zmienia listy otwartych stołów -> zero nadmiarowych ramek
        engine.handleLine(1, "g1 p1 START");
        assertEquals(3, sink.forConn(50).size());

        // Watcher 50 sam tworzy stół g2 -> zostaje wypisany z subskrypcji i nie dostaje pushy po cudzym CREATE
        engine.handleLine(50, "- - CREATE NAME=Kasia PLAYERS=3");
        int countAfterOwnCreate = sink.forConn(50).size();
        engine.handleLine(3, "- - CREATE NAME=Tomek PLAYERS=3");
        assertEquals(countAfterOwnCreate, sink.forConn(50).size());

        // Watcher 60 dostaje push po opuszczeniu lobby (LEAVE), a po rozłączeniu nie dostaje już nic
        engine.handleLine(60, "- - LIST");
        assertTrue(sink.lastFor(60).getParam("LOBBIES").contains("g3:Tomek:1/3"));
        engine.handleLine(3, "g3 p1 LEAVE");
        assertFalse(sink.lastFor(60).getParam("LOBBIES").contains("g3"));

        int countBeforeDisconnect = sink.forConn(60).size();
        engine.handleDisconnect(60);
        engine.handleLine(4, "- - CREATE NAME=Marek PLAYERS=2");
        assertEquals(countBeforeDisconnect, sink.forConn(60).size());
    }

    @Test
    void createsTexasHoldemTableAndSupportsExplicitVariantOverrideOnHoldemServer() {
        RecordingSink sink = new RecordingSink();
        ServerConfig holdemDefault = new ServerConfig(
                "0.0.0.0", 0, PokerVariant.TEXAS_HOLDEM, 2, 0, 10, 1000, 0);
        TableEngine engine = new TableEngine(holdemDefault, sink, Deck::standard);

        // Domyślny CREATE na serwerze Hold'em tworzy stół TEXAS_HOLDEM (ante=0, maxDraw=0)
        engine.handleLine(1, "- - CREATE NAME=Ala");
        assertEquals("TEXAS_HOLDEM", sink.lastFor(1).getParam("VARIANT"));
        assertEquals("0", sink.lastFor(1).getParam("ANTE"));
        assertEquals("0", sink.lastFor(1).getParam("MAX_DRAW"));
        assertEquals("240", sink.lastFor(1).getParam("MIN_CHIPS"));

        engine.handleLine(2, "g1 - JOIN NAME=Jan");
        engine.handleLine(1, "g1 p1 START");
        // DRAW jest zabronione w Texas Hold'em
        engine.handleLine(1, "g1 p1 DRAW CARDS=0");
        assertEquals("INVALID_PHASE", sink.lastFor(1).getParam("CODE"));

        // Równocześnie inny klient może utworzyć stół FIVE_CARD_DRAW na tym samym serwerze
        engine.handleLine(3, "- - CREATE NAME=Ola VARIANT=FIVE_CARD_DRAW PLAYERS=2");
        assertEquals("FIVE_CARD_DRAW", sink.lastFor(3).getParam("VARIANT"));
        assertEquals("FIXED_LIMIT", sink.lastFor(3).getParam("LIMIT"));
        assertEquals("10", sink.lastFor(3).getParam("ANTE"));
        assertEquals("5", sink.lastFor(3).getParam("MAX_DRAW"));

        // Stół No-Limit pozwala na małe stacki (MIN_CHIPS=10) i dowolne kwoty w BET/RAISE
        engine.handleLine(4, "- - CREATE NAME=Ewa VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=2 SMALL_BET=10 CHIPS=50");
        assertEquals("NO_LIMIT", sink.lastFor(4).getParam("LIMIT"));
        assertEquals("10", sink.lastFor(4).getParam("MIN_CHIPS"));
    }
}
