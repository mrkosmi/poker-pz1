package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Test integracyjny dla P-T9: nagłe rozłączenie gracza w {@code LOBBY} oraz w trakcie jego tury
 * nie zawiesza serwera, realizuje politykę automatycznego {@code FOLD}, sprząta zasoby i pozwala
 * uruchomić kolejną grę.
 */
@Timeout(10)
class DisconnectAndCleanupIT {

    @Test
    void disconnectInLobbyTransfersInitiatorAndDisconnectMidTurnAutoFolds() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 3))) {
            server.start();
            int port = server.getBoundPort();

            // 1. Rozłączenie inicjatora w LOBBY -> rola przechodzi na p2, gra toczy się dalej
            TestNioClient c1 = new TestNioClient(port);
            try (TestNioClient c2 = new TestNioClient(port);
                 TestNioClient c3 = new TestNioClient(port);
                 TestNioClient c4 = new TestNioClient(port)) {

                c1.sendLine("- - CREATE NAME=Ala");
                c1.expectType(MessageType.LOBBY);
                c2.sendLine("g1 - JOIN NAME=Jan");
                c2.expectType(MessageType.LOBBY);

                // Nagłe zerwanie połączenia c1 w LOBBY
                c1.close();
                ProtocolMessage lobbyAfterDrop = c2.expectType(MessageType.LOBBY);
                assertEquals("p2", lobbyAfterDrop.getParam("INITIATOR"));
                assertEquals("1/3", lobbyAfterDrop.getParam("PLAYERS"));

                // Dołączają c3 i c4 -> nowy inicjator p2 uruchamia grę
                c3.sendLine("g1 - JOIN NAME=Ola");
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);
                c4.sendLine("g1 - JOIN NAME=Ewa");
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);
                c4.expectType(MessageType.LOBBY);

                c2.sendLine("g1 p2 START");
                ProtocolMessage firstTurn = c2.expectType(MessageType.TURN);
                assertEquals("p2", firstTurn.getParam("PLAYER"));
                c3.expectType(MessageType.TURN);
                c4.expectType(MessageType.TURN);

                // 2. Nagłe zerwanie połączenia c2 w jego turze podczas BET1 -> auto-FOLD, tura na p3
                c2.close();
                ProtocolMessage leaveMove = c3.expectType(MessageType.MOVE);
                assertEquals("p2", leaveMove.getParam("PLAYER"));
                assertEquals("LEAVE", leaveMove.getParam("ACTION"));

                ProtocolMessage nextTurn = c3.expectType(MessageType.TURN);
                assertEquals("p3", nextTurn.getParam("PLAYER"));
                c4.expectType(MessageType.TURN);

                // 3. p3 pasuje -> zostaje sam p4, wygrywa pulę bez zawieszenia serwera
                c3.sendLine("g1 p3 FOLD");
                ProtocolMessage end = c4.expectType(MessageType.END);
                assertEquals("FOLD", end.getParam("REASON"));
                assertEquals("p4:30", end.getParam("PAYOUTS"));

                // 4. Serwer działa dalej i przyjmuje nową grę
                c3.sendLine("- - CREATE NAME=Ola PLAYERS=2");
                assertEquals("g2", c3.expectType(MessageType.WELCOME).getParam("GAME"));
            } finally {
                c1.close();
            }
        }
    }
}
