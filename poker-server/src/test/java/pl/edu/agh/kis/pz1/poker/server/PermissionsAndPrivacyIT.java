package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Test integracyjny dla P-T6: uprawnienia, odrzucanie podszywania się pod innego gracza
 * oraz ścisła prywatność kart przed {@code SHOWDOWN} (w tym brak ujawniania kart gracza po {@code FOLD}).
 */
@Timeout(10)
class PermissionsAndPrivacyIT {

    @Test
    void rejectsImpersonationAndNeverLeaksOtherPlayersCards() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 3), Deck::standard)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port);
                 TestNioClient c3 = new TestNioClient(port);
                 TestNioClient intruder = new TestNioClient(port)) {

                c1.sendLine("- - CREATE NAME=Ala");
                assertEquals("p1", c1.expectType(MessageType.WELCOME).getParam("PLAYER"));
                c1.expectType(MessageType.LOBBY);

                c2.sendLine("g1 - JOIN NAME=Jan");
                assertEquals("p2", c2.expectType(MessageType.WELCOME).getParam("PLAYER"));
                c1.expectType(MessageType.LOBBY);
                c2.expectType(MessageType.LOBBY);

                c3.sendLine("g1 - JOIN NAME=Ola");
                assertEquals("p3", c3.expectType(MessageType.WELCOME).getParam("PLAYER"));
                c1.expectType(MessageType.LOBBY);
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);

                c1.sendLine("g1 p1 START");
                assertEquals(MessageType.OK, c1.expectType(MessageType.OK).type());

                // Każdy gracz dostaje WYŁĄCZNIE własne prywatne HAND
                ProtocolMessage h1 = c1.expectType(MessageType.HAND);
                ProtocolMessage h2 = c2.expectType(MessageType.HAND);
                ProtocolMessage h3 = c3.expectType(MessageType.HAND);
                assertEquals("p1", h1.playerId());
                assertEquals("p2", h2.playerId());
                assertEquals("p3", h3.playerId());
                String cards1 = h1.getParam("CARDS");
                String cards2 = h2.getParam("CARDS");
                String cards3 = h3.getParam("CARDS");
                assertNotEquals(cards1, cards2);
                assertNotEquals(cards2, cards3);

                c1.expectType(MessageType.TURN);
                c2.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                // Podszycie: p2 próbuje zagrać jako p1 -> IMPERSONATION bez zmiany tury
                c2.sendLine("g1 p1 BET");
                ProtocolMessage impErr = c2.expectType(MessageType.ERR);
                assertEquals("IMPERSONATION", impErr.getParam("CODE"));

                // Podszycie z zewnątrz (klient bez sesji próbuje FOLD za p1) -> IMPERSONATION
                intruder.sendLine("g1 p1 FOLD");
                assertEquals("IMPERSONATION", intruder.expectType(MessageType.ERR).getParam("CODE"));

                // STATUS ujawnia wyłącznie własne karty odbiorcy, nigdy cudze; tura nadal u p1
                c2.sendLine("g1 p2 STATUS");
                ProtocolMessage state2 = c2.expectType(MessageType.STATE);
                assertEquals("p1", state2.getParam("TURN"));
                assertEquals("BET1", state2.getParam("PHASE"));
                assertEquals(cards2, state2.getParam("HAND"));
                assertFalse(state2.toString().contains(cards1));
                assertFalse(state2.toString().contains(cards3));

                // p1 CHECK, p2 FOLD, p3 CHECK -> p2 nie może zostać ujawniony na SHOWDOWN
                c1.sendLine("g1 p1 CHECK");
                c1.expectType(MessageType.TURN);
                c2.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                c2.sendLine("g1 p2 FOLD");
                c1.expectType(MessageType.TURN);
                c2.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                c3.sendLine("g1 p3 CHECK");
                c1.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                c1.sendLine("g1 p1 DRAW CARDS=-");
                c1.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);
                c3.sendLine("g1 p3 DRAW CARDS=-");
                c1.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                c1.sendLine("g1 p1 CHECK");
                c3.expectType(MessageType.TURN);
                c3.sendLine("g1 p3 CHECK");

                List<String> showdownPlayers = new ArrayList<>();
                while (true) {
                    ProtocolMessage msg = c1.nextMessage();
                    if (msg.type() == MessageType.SHOWDOWN) {
                        showdownPlayers.add(msg.getParam("PLAYER"));
                    }
                    if (msg.type() == MessageType.END) {
                        assertEquals("SHOWDOWN", msg.getParam("REASON"));
                        break;
                    }
                }
                assertEquals(List.of("p1", "p3"), showdownPlayers);
                assertFalse(showdownPlayers.contains("p2"));
                assertTrue(c2.expectType(MessageType.END).getParam("REASON").equals("SHOWDOWN"));
            }
        }
    }
}
