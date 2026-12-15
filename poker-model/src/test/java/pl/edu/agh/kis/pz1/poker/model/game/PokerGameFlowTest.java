package pl.edu.agh.kis.pz1.poker.model.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Testy jednostkowe dla P-T3: pełny przebieg rozdania Fixed-Limit, przejścia faz, ante,
 * licytacja ({@code smallBet}/{@code bigBet}, limit 3 podbić), wymiana, zakończenie po pasach,
 * remisy, rozłączenia oraz zachowanie sumy żetonów.
 */
class PokerGameFlowTest {

    private static Deck fixedDeck(String... topCodes) {
        List<Card> ordered = new ArrayList<>();
        Set<Card> used = new HashSet<>();
        for (String code : topCodes) {
            Card card = Card.parse(code);
            ordered.add(card);
            used.add(card);
        }
        for (Card card : Deck.standard().cardsView()) {
            if (used.add(card)) {
                ordered.add(card);
            }
        }
        return Deck.of(ordered);
    }

    @Test
    void fullTwoPlayerHandWithSmallBetDrawBigBetAndShowdownConservesChips() {
        // p1 dostaje parę asów, p2 dostaje 4 karty do koloru + 2C i dobiera 9H -> kolor wygrywa
        Deck deck = fixedDeck(
                "AS", "AD", "7C", "4S", "3D",   // p1 początkowe
                "AH", "KH", "QH", "7H", "2C",   // p2 początkowe
                "KD", "9C",                     // p1 dobiera 2 karty
                "9H"                            // p2 dobiera 1 kartę (dopełnia kolor)
        );
        GameConfig config = GameConfig.standard(2, 10, 20, 1000);
        assertEquals(40, config.bigBet());
        assertEquals(250, config.minRequiredChips());

        PokerGame game = PokerGameFactory.create(config, deck);
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");

        assertEquals(GamePhase.LOBBY, game.getPhase());
        assertNull(game.getCurrentTurnPlayerId());
        assertEquals(0, game.getRoundBetStep());
        assertEquals(0, game.getRemainingRaises());

        game.start("p1");
        assertEquals(GamePhase.BET1, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(20, game.getRoundBetStep());
        assertEquals(3, game.getRemainingRaises());
        assertEquals(20, game.getPot());
        assertEquals(990, game.getPlayer("p1").getChips());
        assertEquals(990, game.getPlayer("p2").getChips());
        assertEquals(42, game.getRemainingDeckSize());

        // BET1 (smallBet=20): p1 BET (20), p2 RAISE (40), p1 CALL (+20)
        game.bet("p1");
        assertEquals("p2", game.getCurrentTurnPlayerId());
        assertEquals(20, game.getCurrentBet());
        assertEquals(20, game.getCallAmount("p2"));

        game.raise("p2");
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(40, game.getCurrentBet());
        assertEquals(1, game.getRaisesInRound());
        assertEquals(2, game.getRemainingRaises());
        assertEquals(20, game.getCallAmount("p1"));

        game.call("p1");
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(0, game.getRoundBetStep());
        assertEquals(0, game.getRemainingRaises());
        assertEquals(100, game.getPot());
        assertEquals(950, game.getPlayer("p1").getChips());
        assertEquals(950, game.getPlayer("p2").getChips());

        // DRAW: p1 wymienia indeksy 3,4 (4S, 3D -> KD, 9C); p2 wymienia indeks 4 (2C -> 9H)
        assertEquals(2, game.draw("p1", List.of(3, 4)));
        assertEquals("p2", game.getCurrentTurnPlayerId());
        assertEquals(1, game.draw("p2", List.of(4)));

        assertEquals(GamePhase.BET2, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(40, game.getRoundBetStep());
        assertEquals(3, game.getRemainingRaises());
        assertEquals(3, game.getDiscardPile().size());
        assertEquals(39, game.getRemainingDeckSize());
        assertTrue(game.getDiscardPile().containsAll(List.of(Card.parse("4S"), Card.parse("3D"), Card.parse("2C"))));

        // BET2 (bigBet=40): p1 CHECK, p2 BET (40), p1 CALL (+40)
        game.check("p1");
        assertEquals("p2", game.getCurrentTurnPlayerId());
        game.bet("p2");
        assertEquals(40, game.getCurrentBet());
        assertEquals(40, game.getCallAmount("p1"));
        game.call("p1");

        assertEquals(GamePhase.END, game.getPhase());
        assertNull(game.getCurrentTurnPlayerId());
        assertEquals(0, game.getPot());

        HandResult result = game.getResult();
        assertNotNull(result);
        assertEquals(HandResult.EndReason.SHOWDOWN, result.reason());
        assertEquals(HandCategory.ONE_PAIR, result.evaluatedHands().get("p1").category());
        assertEquals(HandCategory.FLUSH, result.evaluatedHands().get("p2").category());
        assertEquals(180, result.payouts().get("p2"));
        assertFalse(result.payouts().containsKey("p1"));
        assertEquals(910, game.getPlayer("p1").getChips());
        assertEquals(1090, game.getPlayer("p2").getChips());
        assertEquals(2000, game.getPlayer("p1").getChips() + game.getPlayer("p2").getChips());
    }

    @Test
    void fullCapRaisesInBothRoundsSpendExactlyMinRequiredChipsWithoutAllIn() {
        // ante=10, smallBet=10, bigBet=20 -> minRequiredChips = 10 + 4*10 + 4*20 = 130
        Deck deck = fixedDeck(
                "AC", "AD", "AH", "AS", "2C",   // p1: kareta
                "KC", "KD", "KH", "QC", "QD"    // p2: full
        );
        GameConfig config = GameConfig.standard(2, 10, 1000);
        assertEquals(130, config.minRequiredChips());

        PokerGame game = PokerGameFactory.create(config, deck);
        game.addPlayer("p1", "Ala", config.minRequiredChips());
        game.addPlayer("p2", "Jan", config.minRequiredChips());
        game.start("p1");

        // BET1: 1 BET + 3 RAISE (cap) -> po 40 żetonów od gracza (+10 ante = 50)
        game.bet("p1");   // 10
        game.raise("p2"); // 20 (raise 1)
        game.raise("p1"); // 30 (raise 2)
        game.raise("p2"); // 40 (raise 3 - cap)
        assertEquals(0, game.getRemainingRaises());
        PokerException capBet1 = assertThrows(PokerException.class, () -> game.raise("p1"));
        assertEquals(ErrorCode.INVALID_MOVE, capBet1.getErrorCode());
        game.call("p1");

        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals(100, game.getPot());
        assertEquals(80, game.getPlayer("p1").getChips());
        assertEquals(80, game.getPlayer("p2").getChips());

        game.draw("p1", List.of());
        game.draw("p2", List.of());
        assertEquals(GamePhase.BET2, game.getPhase());

        // BET2: 1 BET + 3 RAISE (cap) -> po 80 żetonów od gracza (wszystkie 130 wydane dokładnie do 0)
        game.bet("p1");   // 20
        game.raise("p2"); // 40 (raise 1)
        game.raise("p1"); // 60 (raise 2)
        game.raise("p2"); // 80 (raise 3 - cap)
        assertEquals(0, game.getRemainingRaises());
        PokerException capBet2 = assertThrows(PokerException.class, () -> game.raise("p1"));
        assertEquals(ErrorCode.INVALID_MOVE, capBet2.getErrorCode());
        game.call("p1");

        assertEquals(GamePhase.END, game.getPhase());
        HandResult result = game.getResult();
        assertEquals(HandResult.EndReason.SHOWDOWN, result.reason());
        assertEquals(260, result.payouts().get("p1"));
        assertEquals(260, game.getPlayer("p1").getChips());
        assertEquals(0, game.getPlayer("p2").getChips());
        assertEquals(260, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void foldingFinishesImmediatelyWithoutShowdownAndDoesNotRevealWinnerCards() {
        PokerGame game = PokerGameFactory.create(GameConfig.standard(3, 10, 500), fixedDeck());
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.start("p1");

        game.bet("p1");
        game.fold("p2");
        assertEquals(GamePhase.BET1, game.getPhase());
        assertEquals("p3", game.getCurrentTurnPlayerId());

        game.fold("p3");
        assertEquals(GamePhase.END, game.getPhase());
        assertEquals(0, game.getPot());

        HandResult result = game.getResult();
        assertEquals(HandResult.EndReason.FOLD, result.reason());
        assertTrue(result.revealedHands().isEmpty());
        assertTrue(result.evaluatedHands().isEmpty());
        assertEquals(40, result.payouts().get("p1"));
        assertEquals(520, game.getPlayer("p1").getChips());
        assertEquals(490, game.getPlayer("p2").getChips());
        assertEquals(490, game.getPlayer("p3").getChips());
        assertEquals(1500, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void splitPotWithOddChipAwardsRemainderBySeatOrderAndConservesTotalChips() {
        // p1 i p2 mają identycznego strita 9-high, p3 pasuje po ante -> pula nieparzysta (35) dzielona 18 / 17
        Deck deck = fixedDeck(
                "5C", "6D", "7H", "8S", "9C",   // p1
                "5S", "6H", "7D", "8C", "9S",   // p2
                "2C", "2D", "3H", "4S", "KC"    // p3
        );
        PokerGame game = PokerGameFactory.create(GameConfig.standard(3, 5, 10, 200), deck);
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.start("p1");

        // p1 BET (10), p2 CALL (10), p3 FOLD -> pula = 15 (ante) + 20 = 35
        game.bet("p1");
        game.call("p2");
        game.fold("p3");

        assertEquals(GamePhase.DRAW, game.getPhase());
        game.draw("p1", List.of());
        game.draw("p2", List.of());

        assertEquals(GamePhase.BET2, game.getPhase());
        game.check("p1");
        game.check("p2");

        assertEquals(GamePhase.END, game.getPhase());
        HandResult result = game.getResult();
        assertEquals(HandResult.EndReason.SHOWDOWN, result.reason());
        assertFalse(result.revealedHands().containsKey("p3"));
        assertEquals(18, result.payouts().get("p1"));
        assertEquals(17, result.payouts().get("p2"));
        assertEquals(203, game.getPlayer("p1").getChips());
        assertEquals(202, game.getPlayer("p2").getChips());
        assertEquals(195, game.getPlayer("p3").getChips());
        assertEquals(600, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void fourPlayerHandAndDisconnectPolicyInLobbyAndActiveHand() {
        PokerGame lobbyGame = PokerGameFactory.create(GameConfig.standard(3, 10, 500), fixedDeck());
        lobbyGame.addPlayer("p1", "Ala");
        lobbyGame.addPlayer("p2", "Jan");
        lobbyGame.addPlayer("p3", "Ola");
        lobbyGame.leaveOrDisconnect("p3");
        assertEquals("p1", lobbyGame.getInitiatorId());
        lobbyGame.leaveOrDisconnect("p1");
        assertEquals("p2", lobbyGame.getInitiatorId());
        assertEquals(1, lobbyGame.getPlayers().size());
        lobbyGame.leaveOrDisconnect("p2");
        assertNull(lobbyGame.getInitiatorId());
        assertTrue(lobbyGame.getPlayers().isEmpty());

        // Gra 4-osobowa z rozłączeniami w turze i poza turą (BET1 oraz DRAW)
        PokerGame game = PokerGameFactory.create(GameConfig.standard(4, 10, 500));
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.addPlayer("p4", "Ewa");
        game.start("p1");

        assertEquals(GamePhase.BET1, game.getPhase());
        game.check("p1");

        // p2 rozłącza się w swojej turze -> auto-FOLD, tura przechodzi na p3
        game.leaveOrDisconnect("p2");
        assertTrue(game.getPlayer("p2").isFolded());
        assertEquals("p3", game.getCurrentTurnPlayerId());

        // p4 rozłącza się poza swoją turą (zostają p1 i p3) -> tura nadal u p3
        game.leaveOrDisconnect("p4");
        assertTrue(game.getPlayer("p4").isFolded());
        assertEquals("p3", game.getCurrentTurnPlayerId());

        game.check("p3");
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());

        // p1 rozłącza się w swojej turze DRAW -> zostaje sam p3 -> natychmiastowe zakończenie pasem
        game.leaveOrDisconnect("p1");
        assertEquals(GamePhase.END, game.getPhase());
        assertEquals(HandResult.EndReason.FOLD, game.getResult().reason());
        assertEquals(40, game.getResult().payouts().get("p3"));
        assertEquals(530, game.getPlayer("p3").getChips());
        assertEquals(2000, game.getPlayers().stream().mapToInt(Player::getChips).sum());

        // Rozłączenie po END nie zmienia stanu
        game.leaveOrDisconnect("p3");
        assertEquals(GamePhase.END, game.getPhase());
    }

    @Test
    void disconnectOnTurnDuringDrawWithThreeActivePlayersAdvancesTurn() {
        PokerGame game = PokerGameFactory.create(GameConfig.standard(3, 10, 500), fixedDeck());
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.start("p1");
        game.check("p1");
        game.check("p2");
        game.check("p3");

        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());

        // p1 rozłącza się w turze DRAW -> zostają p2 i p3, tura przechodzi na p2
        game.leaveOrDisconnect("p1");
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p2", game.getCurrentTurnPlayerId());

        game.draw("p2", List.of());
        game.draw("p3", List.of());
        assertEquals(GamePhase.BET2, game.getPhase());
        assertEquals("p2", game.getCurrentTurnPlayerId());
    }
}
