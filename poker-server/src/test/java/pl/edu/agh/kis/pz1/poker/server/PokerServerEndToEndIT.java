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
 * Test integracyjny dla P-T7: rzeczywisty serwer {@link NioPokerServer} i dwaj klienci TCP
 * przeprowadzający pełne rozdanie od {@code CREATE} do {@code END} z weryfikacją puli i żetonów.
 */
@Timeout(10)
class PokerServerEndToEndIT {

    private static Deck controlledDeck() {
        String[] top = {
                "AS", "AD", "7C", "4S", "3D",   // p1: para asów
                "AH", "KH", "QH", "7H", "2C",   // p2: 4 do koloru + 2C
                "KD", "9C",                     // p1 dobiera 2 karty
                "9H"                            // p2 dobiera 9H -> kolor wygrywa
        };
        List<Card> ordered = new ArrayList<>();
        Set<Card> used = new HashSet<>();
        for (String code : top) {
            Card c = Card.parse(code);
            ordered.add(c);
            used.add(c);
        }
        for (Card c : Deck.standard().cardsView()) {
            if (used.add(c)) {
                ordered.add(c);
            }
        }
        return Deck.of(ordered);
    }

    @Test
    void playsCompleteTwoPlayerHandOverRealTcpNio() throws Exception {
        ServerConfig cfg = new ServerConfig("127.0.0.1", 0, 2, 10, 20, 1000, 5);
        try (NioPokerServer server = new NioPokerServer(cfg, PokerServerEndToEndIT::controlledDeck)) {
            server.start();
            int port = server.getBoundPort();
            assertTrue(port > 0);

            try (TestNioClient p1 = new TestNioClient(port);
                 TestNioClient p2 = new TestNioClient(port)) {

                p1.sendLine("- - CREATE NAME=Ala");
                assertEquals("g1", p1.expectType(MessageType.WELCOME).getParam("GAME"));
                p1.expectType(MessageType.LOBBY);

                p2.sendLine("g1 - JOIN NAME=Jan");
                assertEquals("p2", p2.expectType(MessageType.WELCOME).getParam("PLAYER"));
                p1.expectType(MessageType.LOBBY);
                p2.expectType(MessageType.LOBBY);

                p1.sendLine("g1 p1 START");
                assertEquals("AS,AD,7C,4S,3D", p1.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("AH,KH,QH,7H,2C", p2.expectType(MessageType.HAND).getParam("CARDS"));

                ProtocolMessage turn1 = p1.expectType(MessageType.TURN);
                assertEquals("BET1", turn1.getParam("PHASE"));
                assertEquals("p1", turn1.getParam("PLAYER"));
                assertEquals("20", turn1.getParam("POT"));
                p2.expectType(MessageType.TURN);

                // BET1 (smallBet=20): BET -> RAISE -> CALL (pula 100)
                p1.sendLine("g1 p1 BET");
                p1.expectType(MessageType.TURN);
                p2.expectType(MessageType.TURN);

                p2.sendLine("g1 p2 RAISE");
                p1.expectType(MessageType.TURN);
                p2.expectType(MessageType.TURN);

                p1.sendLine("g1 p1 CALL");
                assertEquals("DRAW", p1.expectType(MessageType.TURN).getParam("PHASE"));
                p2.expectType(MessageType.TURN);

                // DRAW: p1 wymienia 3,4; p2 wymienia 4 (kompletuje kolor)
                p1.sendLine("g1 p1 DRAW CARDS=3,4");
                assertEquals("AS,AD,7C,KD,9C", p1.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("2", p2.expectType(MessageType.DRAW_DONE).getParam("COUNT"));
                p1.expectType(MessageType.TURN);
                p2.expectType(MessageType.TURN);

                p2.sendLine("g1 p2 DRAW CARDS=4");
                assertEquals("AH,KH,QH,7H,9H", p2.expectType(MessageType.HAND).getParam("CARDS"));
                assertEquals("1", p1.expectType(MessageType.DRAW_DONE).getParam("COUNT"));
                assertEquals("BET2", p1.expectType(MessageType.TURN).getParam("PHASE"));
                p2.expectType(MessageType.TURN);

                // BET2 (bigBet=40): CHECK -> BET -> CALL (pula 180)
                p1.sendLine("g1 p1 CHECK");
                p2.expectType(MessageType.TURN);
                p2.sendLine("g1 p2 BET");
                p1.expectType(MessageType.TURN);
                p1.sendLine("g1 p1 CALL");

                ProtocolMessage end1 = p1.expectType(MessageType.END);
                ProtocolMessage end2 = p2.expectType(MessageType.END);
                assertEquals("SHOWDOWN", end1.getParam("REASON"));
                assertEquals("p2:180", end1.getParam("PAYOUTS"));
                assertEquals("p1:910,p2:1090", end1.getParam("CHIPS"));
                assertEquals(end1, end2);
            }
        }
    }
}
