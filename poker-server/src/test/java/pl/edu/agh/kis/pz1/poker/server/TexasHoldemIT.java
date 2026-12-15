package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Testy integracyjne Texas Hold'em (Fixed-Limit) przez prawdziwe gniazda TCP/NIO:
 * pełne rozdanie ({@code PRE_FLOP -> FLOP -> TURN -> RIVER -> END}) z komunikatami {@code BOARD}
 * oraz równoległe działanie stołów różnych wariantów na jednym serwerze (P7).
 */
@Timeout(10)
class TexasHoldemIT {

    @Test
    void playsFullTexasHoldemHandOverNioWithBoardBroadcastsAndRejectsDraw() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 2), Deck::standard)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port)) {

                c1.sendLine("- - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM PLAYERS=2 SMALL_BET=10 CHIPS=1000");
                assertEquals(MessageType.WELCOME, c1.expectType(MessageType.WELCOME).type());
                ProtocolMessage lobby1 = c1.expectType(MessageType.LOBBY);
                assertEquals("TEXAS_HOLDEM", lobby1.getParam("VARIANT"));
                assertEquals("240", lobby1.getParam("MIN_CHIPS"));

                c2.sendLine("g1 - JOIN NAME=Jan");
                assertEquals(MessageType.WELCOME, c2.expectType(MessageType.WELCOME).type());
                assertEquals("2/2", c1.expectType(MessageType.LOBBY).getParam("PLAYERS"));
                assertEquals("2/2", c2.expectType(MessageType.LOBBY).getParam("PLAYERS"));

                c1.sendLine("g1 p1 START");
                assertEquals("2C,3C", c1.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("4C,5C", c2.expectType(MessageType.HAND).getParam("CARDS"));

                // PRE_FLOP: p1 (SB=5) uzupełnia do BB=10, p2 (BB=10) czeka
                ProtocolMessage preFlopTurn = c1.expectTurn("p1", "PRE_FLOP");
                assertEquals("15", preFlopTurn.getParam("POT"));
                assertEquals("5", preFlopTurn.getParam("CALL"));

                // DRAW w Texas Hold'em jest odrzucane z kodem INVALID_PHASE
                c1.sendLine("g1 p1 DRAW CARDS=0");
                ProtocolMessage drawErr = c1.expectType(MessageType.ERR);
                assertEquals("INVALID_PHASE", drawErr.getParam("CODE"));

                c1.sendLine("g1 p1 CALL");
                c2.expectTurn("p2", "PRE_FLOP");
                c2.sendLine("g1 p2 CHECK");

                // FLOP: 3 karty wspólne rozgłoszone przez BOARD przed TURN
                ProtocolMessage flopBoard1 = c1.expectType(MessageType.BOARD);
                ProtocolMessage flopBoard2 = c2.expectType(MessageType.BOARD);
                assertEquals("FLOP", flopBoard1.getParam("PHASE"));
                assertEquals("6C,7C,8C", flopBoard1.getParam("CARDS"));
                assertEquals(flopBoard1, flopBoard2);
                c1.expectTurn("p1", "FLOP");

                // STATUS zawiera bieżące karty wspólne w parametrze BOARD
                c1.sendLine("g1 p1 STATUS");
                ProtocolMessage state = c1.expectType(MessageType.STATE);
                assertEquals("FLOP", state.getParam("PHASE"));
                assertEquals("6C,7C,8C", state.getParam("BOARD"));
                assertEquals("2C,3C", state.getParam("HAND"));

                c1.sendLine("g1 p1 BET");
                c2.expectTurn("p2", "FLOP");
                c2.sendLine("g1 p2 CALL");

                // TURN: 4. karta wspólna i bigBet=20
                ProtocolMessage turnBoard = c1.expectType(MessageType.BOARD);
                assertEquals("TURN", turnBoard.getParam("PHASE"));
                assertEquals("6C,7C,8C,9C", turnBoard.getParam("CARDS"));
                assertEquals("20", c1.expectTurn("p1", "TURN").getParam("STEP"));

                c1.sendLine("g1 p1 CHECK");
                c2.expectTurn("p2", "TURN");
                c2.sendLine("g1 p2 CHECK");

                // RIVER: 5. karta wspólna
                ProtocolMessage riverBoard = c1.expectType(MessageType.BOARD);
                assertEquals("RIVER", riverBoard.getParam("PHASE"));
                assertEquals("6C,7C,8C,9C,10C", riverBoard.getParam("CARDS"));
                c1.expectTurn("p1", "RIVER");

                c1.sendLine("g1 p1 BET");
                c2.expectTurn("p2", "RIVER");
                c2.sendLine("g1 p2 CALL");

                // SHOWDOWN + END (obaj dzielą poker 6C..10C z boardu -> podział puli 80 po 40)
                ProtocolMessage showdown1 = c1.expectType(MessageType.SHOWDOWN);
                assertEquals("STRAIGHT_FLUSH", showdown1.getParam("CATEGORY"));
                ProtocolMessage end1 = c1.expectType(MessageType.END);
                ProtocolMessage end2 = c2.expectType(MessageType.END);
                assertEquals("SHOWDOWN", end1.getParam("REASON"));
                assertEquals("p1:40,p2:40", end1.getParam("PAYOUTS"));
                assertEquals("p1:1000,p2:1000", end1.getParam("CHIPS"));
                assertEquals(end1, end2);
            }
        }
    }

    @Test
    void runsFiveCardDrawAndTexasHoldemTablesSimultaneouslyOnSingleServer() throws Exception {
        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 2), Deck::standard)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient d1 = new TestNioClient(port);
                 TestNioClient d2 = new TestNioClient(port);
                 TestNioClient h1 = new TestNioClient(port);
                 TestNioClient h2 = new TestNioClient(port)) {

                // Stół g1: 5-Card Draw (domyślny wariant)
                d1.sendLine("- - CREATE NAME=Draw1 PLAYERS=2 ANTE=10 SMALL_BET=10 CHIPS=500");
                assertEquals("g1", d1.expectType(MessageType.WELCOME).gameId());
                assertEquals("FIVE_CARD_DRAW", d1.expectType(MessageType.LOBBY).getParam("VARIANT"));
                d2.sendLine("g1 - JOIN NAME=Draw2");
                assertEquals("p2", d2.expectType(MessageType.WELCOME).playerId());

                // Stół g2: Texas Hold'em na tym samym serwerze
                h1.sendLine("- - CREATE NAME=Hold1 VARIANT=TEXAS_HOLDEM PLAYERS=2 SMALL_BET=10 CHIPS=500");
                assertEquals("g2", h1.expectType(MessageType.WELCOME).gameId());
                assertEquals("TEXAS_HOLDEM", h1.expectType(MessageType.LOBBY).getParam("VARIANT"));
                h2.sendLine("g2 - JOIN NAME=Hold2");
                assertEquals("p2", h2.expectType(MessageType.WELCOME).playerId());

                // Start obu stołów
                d1.sendLine("g1 p1 START");
                h1.sendLine("g2 p1 START");
                assertEquals(5, d1.expectType(MessageType.HAND).getParam("CARDS").split(",").length);
                assertEquals(5, d2.expectType(MessageType.HAND).getParam("CARDS").split(",").length);
                assertEquals(2, h1.expectType(MessageType.HAND).getParam("CARDS").split(",").length);
                assertEquals(2, h2.expectType(MessageType.HAND).getParam("CARDS").split(",").length);

                // Przeplatane ruchy na obu stołach bez wzajemnych zakłóceń
                d1.expectTurn("p1", "BET1");
                h1.expectTurn("p1", "PRE_FLOP");

                h1.sendLine("g2 p1 CALL");
                d1.sendLine("g1 p1 CHECK");
                h2.expectTurn("p2", "PRE_FLOP");
                d2.expectTurn("p2", "BET1");

                h2.sendLine("g2 p2 CHECK");
                d2.sendLine("g1 p2 CHECK");

                // g2 wchodzi w FLOP (BOARD), g1 wchodzi w DRAW
                assertEquals("FLOP", h1.expectType(MessageType.BOARD).getParam("PHASE"));
                d1.expectTurn("p1", "DRAW");

                d1.sendLine("g1 p1 DRAW CARDS=-");
                d2.expectTurn("p2", "DRAW");
                d2.sendLine("g1 p2 DRAW CARDS=-");

                // Zakończenie g2 przez FOLD na flopie i g1 przez SHOWDOWN w BET2
                h1.expectTurn("p1", "FLOP");
                h1.sendLine("g2 p1 BET");
                h2.expectTurn("p2", "FLOP");
                h2.sendLine("g2 p2 FOLD");

                d1.expectTurn("p1", "BET2");
                d1.sendLine("g1 p1 CHECK");
                d2.expectTurn("p2", "BET2");
                d2.sendLine("g1 p2 CHECK");

                ProtocolMessage holdemEnd = h1.expectType(MessageType.END);
                ProtocolMessage drawEnd = d1.expectType(MessageType.END);
                assertEquals("FOLD", holdemEnd.getParam("REASON"));
                assertEquals("p1:30", holdemEnd.getParam("PAYOUTS"));
                assertEquals("p1:510,p2:490", holdemEnd.getParam("CHIPS"));

                assertEquals("SHOWDOWN", drawEnd.getParam("REASON"));
                assertTrue(drawEnd.getParam("PAYOUTS").contains("p2:20"));
                assertEquals("p1:490,p2:510", drawEnd.getParam("CHIPS"));
            }
        }
    }
}
