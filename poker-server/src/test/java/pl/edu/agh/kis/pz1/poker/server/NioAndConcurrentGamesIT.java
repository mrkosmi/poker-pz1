package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Testy integracyjne dla P-T10 (rozszerzenia P6 i P7):
 * <ul>
 *   <li>P6 ({@code java.nio}): rzeczywiste przesyłanie podzielonych ramek (w tym przecięty znak UTF-8),
 *       wielu linii sklejonych w jednym zapisie oraz izolowane odrzucenie za długiej ramki.</li>
 *   <li>P7 (wiele gier jednocześnie): równoczesny przeplatany postęp dwóch stołów ({@code g1} i {@code g2})
 *       oraz izolacja błędu i rozłączenia w {@code g1} względem niezakłóconej gry {@code g2}.</li>
 * </ul>
 */
@Timeout(10)
class NioAndConcurrentGamesIT {

    @Test
    void handlesFragmentedUtf8CoalescedLinesAndOversizedFrameOverRealTcp() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 2))) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port);
                 TestNioClient badClient = new TestNioClient(port)) {

                // Połówki linii ze znakiem 2-bajtowym UTF-8 ('Ł' = 0xC5 0x81) przeciętym między dwa write()
                byte[] fullCreate = "- - CREATE NAME=ŁukaszŻółć PLAYERS=2\n".getBytes(StandardCharsets.UTF_8);
                int splitAt = "- - CREATE NAME=".getBytes(StandardCharsets.UTF_8).length + 1; // środek znaku 'Ł'
                byte[] part1 = new byte[splitAt];
                byte[] part2 = new byte[fullCreate.length - splitAt];
                System.arraycopy(fullCreate, 0, part1, 0, splitAt);
                System.arraycopy(fullCreate, splitAt, part2, 0, part2.length);

                c1.sendRawBytes(part1);
                Thread.sleep(20);
                c1.sendRawBytes(part2);

                assertEquals("g1", c1.expectType(MessageType.WELCOME).getParam("GAME"));
                ProtocolMessage lobby = c1.expectType(MessageType.LOBBY);
                assertTrue(lobby.getParam("MEMBERS").contains("p1:ŁukaszŻółć:"));

                // Dwie komendy sklejone w jednym zapisie TCP (JOIN + STATUS)
                c2.sendRawBytes("g1 - JOIN NAME=Jan\ng1 p2 STATUS\n".getBytes(StandardCharsets.UTF_8));
                assertEquals("p2", c2.expectType(MessageType.WELCOME).getParam("PLAYER"));
                ProtocolMessage state = c2.expectType(MessageType.STATE);
                assertEquals("LOBBY", state.getParam("PHASE"));

                // Przekroczenie limitu ramki (4096 B) -> FRAME_TOO_LARGE i zamknięcie tylko badClient
                byte[] oversized = new byte[4105];
                java.util.Arrays.fill(oversized, (byte) 'A');
                oversized[oversized.length - 1] = '\n';
                badClient.sendRawBytes(oversized);
                assertEquals("FRAME_TOO_LARGE", badClient.expectType(MessageType.ERR).getParam("CODE"));
                assertTrue(badClient.awaitEof(Duration.ofSeconds(2)));

                // Poprawni klienci działają dalej bez zakłóceń
                c1.sendLine("g1 p1 START");
                assertEquals("BET1", c1.expectType(MessageType.TURN).getParam("PHASE"));
            }
        }
    }

    @Test
    void runsTwoConcurrentGamesWithInterleavedProgressAndFaultIsolation() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 2))) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient g1p1 = new TestNioClient(port);
                 TestNioClient g1p2 = new TestNioClient(port);
                 TestNioClient g1p3 = new TestNioClient(port);
                 TestNioClient g2p1 = new TestNioClient(port);
                 TestNioClient g2p2 = new TestNioClient(port)) {

                // Uruchomienie g1 (3 osoby) oraz g2 (2 osoby) jednocześnie w tym samym serwerze
                g1p1.sendLine("- - CREATE NAME=Ala PLAYERS=3");
                assertEquals("g1", g1p1.expectType(MessageType.WELCOME).getParam("GAME"));
                g1p2.sendLine("g1 - JOIN NAME=Jan");
                g1p2.expectType(MessageType.WELCOME);
                g1p3.sendLine("g1 - JOIN NAME=Ola");
                g1p3.expectType(MessageType.WELCOME);

                g2p1.sendLine("- - CREATE NAME=Ewa PLAYERS=2");
                assertEquals("g2", g2p1.expectType(MessageType.WELCOME).getParam("GAME"));
                g2p2.sendLine("g2 - JOIN NAME=Marek");
                g2p2.expectType(MessageType.WELCOME);
                assertEquals(2, server.getTableEngine().activeRoomCount());

                g1p1.sendLine("g1 p1 START");
                assertEquals("BET1", g1p1.expectType(MessageType.TURN).getParam("PHASE"));
                g1p2.expectType(MessageType.TURN);
                g1p3.expectType(MessageType.TURN);

                g2p1.sendLine("g2 p1 START");
                assertEquals("BET1", g2p1.expectType(MessageType.TURN).getParam("PHASE"));
                g2p2.expectType(MessageType.TURN);

                // Krok 1 (przeplot): ruch w g1 i zatrzymanie g1 w połowie BET1
                g1p1.sendLine("g1 p1 BET");
                g1p2.expectTurn("p2", "BET1");

                // Krok 2 (przeplot): w trakcie pauzy g1, stół g2 przechodzi całe BET1 i DRAW
                g2p1.sendLine("g2 p1 BET");
                g2p2.expectTurn("p2", "BET1");
                g2p2.sendLine("g2 p2 CALL");
                g2p1.expectTurn("p1", "DRAW");
                g2p2.expectTurn("p1", "DRAW");
                g2p1.sendLine("g2 p1 DRAW CARDS=-");
                g2p2.expectTurn("p2", "DRAW");
                g2p2.sendLine("g2 p2 DRAW CARDS=0");
                g2p1.expectTurn("p1", "BET2");
                g2p2.expectTurn("p1", "BET2");

                // Krok 3 (powrót do g1): g1 robi dalszy postęp, a potem wywołujemy błąd i nagłe rozłączenie w g1
                g1p2.sendLine("g1 p2 CALL");
                g1p3.expectTurn("p3", "BET1");

                // Błędy (zła składnia + podszycie + ruch poza turą) i nagłe zamknięcie gniazda w g1
                g1p1.sendLine("TOTALLY INVALID");
                assertEquals("SYNTAX_ERROR", g1p1.expectType(MessageType.ERR).getParam("CODE"));
                g1p1.sendLine("g2 p1 FOLD");
                assertEquals("IMPERSONATION", g1p1.expectType(MessageType.ERR).getParam("CODE"));
                g1p3.close(); // rozłączenie gracza mającego turę w g1
                assertEquals("LEAVE", g1p1.expectType(MessageType.MOVE).getParam("ACTION"));

                // Krok 4 (izolacja): stół g2 nadal w BET2 i kończy się czystym SHOWDOWN z zachowaniem żetonów
                g2p1.sendLine("g2 p1 STATUS");
                ProtocolMessage g2State = g2p1.expectType(MessageType.STATE);
                assertEquals("BET2", g2State.getParam("PHASE"));
                assertEquals("p1", g2State.getParam("TURN"));
                assertEquals("40", g2State.getParam("POT"));

                g2p1.sendLine("g2 p1 CHECK");
                g2p2.expectType(MessageType.TURN);
                g2p2.sendLine("g2 p2 CHECK");

                ProtocolMessage g2End = g2p1.expectType(MessageType.END);
                assertEquals("SHOWDOWN", g2End.getParam("REASON"));
                assertEquals(g2End, g2p2.expectType(MessageType.END));
            }
        }
    }
}
