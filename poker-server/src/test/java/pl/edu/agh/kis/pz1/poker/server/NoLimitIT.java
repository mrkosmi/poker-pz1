package pl.edu.agh.kis.pz1.poker.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Testy integracyjne trybu {@code NO_LIMIT} przez prawdziwe gniazda TCP/NIO:
 * wielostronne {@code all-in} z pulami bocznymi i automatycznym runoutem {@code BOARD} w Texas Hold'em
 * oraz {@code all-in} przed fazą {@code DRAW} w 5-Card Draw z automatycznym pominięciem {@code BET2}.
 */
@Timeout(10)
class NoLimitIT {

    private static Deck riggedDeck(String... topCodes) {
        List<Card> ordered = new ArrayList<>();
        Set<Card> used = new HashSet<>();
        for (String code : topCodes) {
            Card card = Card.parse(code);
            ordered.add(card);
            used.add(card);
        }
        for (Card card : Deck.standard().cardsView()) {
            if (!used.contains(card)) {
                ordered.add(card);
            }
        }
        return Deck.of(ordered);
    }

    @Test
    void playsThreePlayerNoLimitHoldemWithSidePotsAndAllInBoardRunout() throws Exception {
        Deck deck = riggedDeck(
                "AS", "KS",
                "QD", "QC",
                "2C", "3D",
                "QS", "JS", "10S", "JH", "JC");

        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 3), () -> deck)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port);
                 TestNioClient c3 = new TestNioClient(port)) {

                c1.sendLine("- - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=3 SMALL_BET=10 CHIPS=50");
                c1.expectType(MessageType.WELCOME);
                ProtocolMessage lobby = c1.expectType(MessageType.LOBBY);
                assertEquals("TEXAS_HOLDEM", lobby.getParam("VARIANT"));
                assertEquals("NO_LIMIT", lobby.getParam("LIMIT"));
                assertEquals("10", lobby.getParam("MIN_CHIPS"));

                c2.sendLine("g1 - JOIN NAME=Jan CHIPS=200");
                c2.expectType(MessageType.WELCOME);
                c3.sendLine("g1 - JOIN NAME=Ola CHIPS=500");
                c3.expectType(MessageType.WELCOME);

                c1.sendLine("g1 p1 START");
                assertEquals("AS,KS", c1.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("QD,QC", c2.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("2C,3D", c3.expectType(MessageType.HAND).getParam("CARDS"));

                // UTG (p3) podbija do 200 (RAISES_LEFT=-1 w No-Limit)
                ProtocolMessage utgTurn = c3.expectTurn("p3", "PRE_FLOP");
                assertEquals("-1", utgTurn.getParam("RAISES_LEFT"));
                c3.sendLine("g1 p3 RAISE AMOUNT=200");

                // SB (p1) wchodzi skróconym all-in (CALL=45), BB (p2) sprawdza za cały stack (CALL=190)
                assertEquals("45", c1.expectTurn("p1", "PRE_FLOP").getParam("CALL"));
                c1.sendLine("g1 p1 CALL");
                assertEquals("190", c2.expectTurn("p2", "PRE_FLOP").getParam("CALL"));
                c2.sendLine("g1 p2 CALL");

                // Serwer rozgłasza pełny 5-kartowy BOARD (auto-runout) przed SHOWDOWN i END
                ProtocolMessage board = c1.expectType(MessageType.BOARD);
                assertEquals("RIVER", board.getParam("PHASE"));
                assertEquals("QS,JS,10S,JH,JC", board.getParam("CARDS"));

                ProtocolMessage end1 = c1.expectType(MessageType.END);
                ProtocolMessage end2 = c2.expectType(MessageType.END);
                ProtocolMessage end3 = c3.expectType(MessageType.END);
                assertEquals("SHOWDOWN", end1.getParam("REASON"));
                assertEquals("p1:150,p2:300", end1.getParam("PAYOUTS"));
                assertEquals("p1:150,p2:300,p3:300", end1.getParam("CHIPS"));
                assertEquals(end1, end2);
                assertEquals(end1, end3);
            }
        }
    }

    @Test
    void playsNoLimitFiveCardDrawWithAllInBeforeDrawAndAutoShowdownAfterDraw() throws Exception {
        Deck deck = riggedDeck(
                "AS", "KS", "QS", "JS", "2C",
                "9H", "9D", "9C", "4S", "3D",
                "10S");

        try (NioPokerServer server = new NioPokerServer(ServerConfig.defaults(0, 2), () -> deck)) {
            server.start();
            int port = server.getBoundPort();

            try (TestNioClient c1 = new TestNioClient(port);
                 TestNioClient c2 = new TestNioClient(port)) {

                c1.sendLine("- - CREATE NAME=Ala VARIANT=FIVE_CARD_DRAW LIMIT=NO_LIMIT PLAYERS=2 ANTE=10 SMALL_BET=10 CHIPS=60");
                c1.expectType(MessageType.WELCOME);
                assertEquals("NO_LIMIT", c1.expectType(MessageType.LOBBY).getParam("LIMIT"));

                c2.sendLine("g1 - JOIN NAME=Jan CHIPS=100");
                c2.expectType(MessageType.WELCOME);

                c1.sendLine("g1 p1 START");
                c1.expectTurn("p1", "BET1");
                c1.sendLine("g1 p1 BET AMOUNT=50");
                c2.expectTurn("p2", "BET1");
                c2.sendLine("g1 p2 CALL");

                // Po all-in w BET1 gra przechodzi do DRAW, a STATUS pokazuje ALL_IN dla p1
                c1.expectTurn("p1", "DRAW");
                c1.sendLine("g1 p1 STATUS");
                ProtocolMessage state = c1.expectType(MessageType.STATE);
                assertTrue(state.getParam("PLAYERS").contains("p1:Ala:0:ALL_IN"));

                c1.sendLine("g1 p1 DRAW CARDS=4");
                c2.expectTurn("p2", "DRAW");
                c2.sendLine("g1 p2 DRAW CARDS=-");

                // Po DRAW faza BET2 jest pomijana -> SHOWDOWN + END
                ProtocolMessage end1 = c1.expectType(MessageType.END);
                assertEquals("SHOWDOWN", end1.getParam("REASON"));
                assertEquals("p1:120", end1.getParam("PAYOUTS"));
                assertEquals("p1:120,p2:40", end1.getParam("CHIPS"));
            }
        }
    }
}
