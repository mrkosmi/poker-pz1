package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Test integracyjny dla P-T8: dwie pełne gry kolejno — najpierw dla 3 graczy (z domyślnego
 * parametru startowego serwera), następnie dla 4 graczy (zmiana przez {@code CREATE PLAYERS=4})
 * w tym samym procesie serwera bez restartu i bez przecieku stanu.
 */
@Timeout(10)
class SequentialGamesIT {

    @Test
    void runsThreePlayerGameThenFourPlayerGameWithoutServerRestart() throws Exception {
        // Parametr startowy serwera: domyślnie 3 graczy
        ServerConfig cfg = ServerConfig.defaults(0, 3);
        try (NioPokerServer server = new NioPokerServer(cfg)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port);
                 TestNioClient c3 = new TestNioClient(port);
                 TestNioClient c4 = new TestNioClient(port)) {

                // === GRA 1: 3 graczy (bez parametru PLAYERS — używa domyślnej wartości serwera 3) ===
                c1.sendLine("- - CREATE NAME=Ala");
                assertEquals("g1", c1.expectType(MessageType.WELCOME).getParam("GAME"));
                assertEquals("1/3", c1.expectType(MessageType.LOBBY).getParam("PLAYERS"));

                c2.sendLine("g1 - JOIN NAME=Jan");
                assertEquals("p2", c2.expectType(MessageType.WELCOME).getParam("PLAYER"));
                c1.expectType(MessageType.LOBBY);
                c2.expectType(MessageType.LOBBY);

                c3.sendLine("g1 - JOIN NAME=Ola");
                assertEquals("p3", c3.expectType(MessageType.WELCOME).getParam("PLAYER"));
                assertEquals("3/3", c1.expectType(MessageType.LOBBY).getParam("PLAYERS"));
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);

                c1.sendLine("g1 p1 START");
                c1.expectType(MessageType.TURN);
                c2.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);

                // Szybkie zakończenie g1 przez BET + FOLD + FOLD
                c1.sendLine("g1 p1 BET");
                c2.expectType(MessageType.TURN);
                c2.sendLine("g1 p2 FOLD");
                c3.expectType(MessageType.TURN);
                c3.sendLine("g1 p3 FOLD");

                ProtocolMessage end1 = c1.expectType(MessageType.END);
                assertEquals("FOLD", end1.getParam("REASON"));
                assertEquals("p1:40", end1.getParam("PAYOUTS"));
                assertEquals("p1:1020,p2:990,p3:990", end1.getParam("CHIPS"));
                c2.expectType(MessageType.END);
                c3.expectType(MessageType.END);

                // STATUS po END nadal raportuje zakończenie
                c1.sendLine("g1 p1 STATUS");
                assertEquals("END", c1.expectType(MessageType.STATE).getParam("PHASE"));

                // === GRA 2: 4 graczy bez restartu serwera (zmiana przez PLAYERS=4 na tych samych połączeniach + c4) ===
                c1.sendLine("- - CREATE NAME=Ala PLAYERS=4");
                ProtocolMessage w2 = c1.expectType(MessageType.WELCOME);
                assertEquals("g2", w2.getParam("GAME"));
                assertEquals("p1", w2.getParam("PLAYER"));
                assertEquals("1000", w2.getParam("CHIPS")); // brak przecieku salda 1020 z g1!
                assertEquals("1/4", c1.expectType(MessageType.LOBBY).getParam("PLAYERS"));

                c2.sendLine("g2 - JOIN NAME=Jan");
                c2.expectType(MessageType.WELCOME);
                c1.expectType(MessageType.LOBBY);
                c2.expectType(MessageType.LOBBY);

                c3.sendLine("g2 - JOIN NAME=Ola");
                c3.expectType(MessageType.WELCOME);
                c1.expectType(MessageType.LOBBY);
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);

                c4.sendLine("g2 - JOIN NAME=Ewa");
                assertEquals("p4", c4.expectType(MessageType.WELCOME).getParam("PLAYER"));
                assertEquals("4/4", c1.expectType(MessageType.LOBBY).getParam("PLAYERS"));
                c2.expectType(MessageType.LOBBY);
                c3.expectType(MessageType.LOBBY);
                c4.expectType(MessageType.LOBBY);

                c1.sendLine("g2 p1 START");
                c1.expectType(MessageType.TURN);
                c2.expectType(MessageType.TURN);
                c3.expectType(MessageType.TURN);
                c4.expectType(MessageType.TURN);

                // Pełny przebieg 4-osobowy przez BET1 -> DRAW -> BET2 -> SHOWDOWN
                c1.sendLine("g2 p1 CHECK");
                c2.expectTurn("p2", "BET1");
                c2.sendLine("g2 p2 CHECK");
                c3.expectTurn("p3", "BET1");
                c3.sendLine("g2 p3 CHECK");
                c4.expectTurn("p4", "BET1");
                c4.sendLine("g2 p4 CHECK");

                c1.expectTurn("p1", "DRAW");
                c1.sendLine("g2 p1 DRAW CARDS=0");
                c2.expectTurn("p2", "DRAW");
                c2.sendLine("g2 p2 DRAW CARDS=-");
                c3.expectTurn("p3", "DRAW");
                c3.sendLine("g2 p3 DRAW CARDS=0,1");
                c4.expectTurn("p4", "DRAW");
                c4.sendLine("g2 p4 DRAW CARDS=-");

                c1.expectTurn("p1", "BET2");
                c1.sendLine("g2 p1 CHECK");
                c2.expectTurn("p2", "BET2");
                c2.sendLine("g2 p2 CHECK");
                c3.expectTurn("p3", "BET2");
                c3.sendLine("g2 p3 CHECK");
                c4.expectTurn("p4", "BET2");
                c4.sendLine("g2 p4 CHECK");

                ProtocolMessage end2 = c1.expectType(MessageType.END);
                assertEquals("SHOWDOWN", end2.getParam("REASON"));
                assertEquals(end2, c4.expectType(MessageType.END));
                // Suma żetonów 4 graczy = 4000
                int totalChips = 0;
                for (String entry : end2.getParam("CHIPS").split(",")) {
                    totalChips += Integer.parseInt(entry.split(":")[1]);
                }
                assertEquals(4000, totalChips);
            }
        }
    }
}
