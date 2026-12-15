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
 * Testy jednostkowe wariantu {@link TexasHoldemGame} (Fixed-Limit z SB/BB, Flop/Turn/River,
 * oceną najlepszej piątki z 7 kart, brakiem {@code DRAW}, remisami i rozłączeniami).
 */
class TexasHoldemGameTest {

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

    private static ErrorCode assertPokerError(Runnable action) {
        PokerException ex = assertThrows(PokerException.class, action::run);
        return ex.getErrorCode();
    }

    @Test
    void fullHeadsUpHoldemHandWithBlindsBigBlindOptionBoardAndShowdown() {
        // p1: AH, KH (kolor z kierów na stole); p2: AS, AD (para asów)
        Deck deck = fixedDeck(
                "AH", "KH",               // p1 (SB)
                "AS", "AD",               // p2 (BB)
                "QH", "JH", "2C",         // FLOP
                "10H",                    // TURN (daje p1 Royal Flush!)
                "3D"                      // RIVER
        );
        GameConfig config = GameConfig.texasHoldem(2, 10, 1000);
        assertEquals(PokerVariant.TEXAS_HOLDEM, config.variant());
        assertEquals(5, config.smallBlind());
        assertEquals(10, config.bigBlind());
        assertEquals(20, config.bigBet());
        assertEquals(240, config.minRequiredChips());

        PokerGame game = PokerGameFactory.create(config, deck);
        assertEquals(PokerVariant.TEXAS_HOLDEM, game.getVariant());
        assertTrue(game.getCommunityCards().isEmpty());
        assertTrue(game.getDiscardPile().isEmpty());

        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.start("p1");

        // PRE_FLOP (2 osoby): p1=SB(5), p2=BB(10), zaczyna p1 (2 % 2 == 0)
        assertEquals(GamePhase.PRE_FLOP, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(15, game.getPot());
        assertEquals(10, game.getCurrentBet());
        assertEquals(5, game.getCallAmount("p1"));
        assertEquals(0, game.getCallAmount("p2"));
        assertEquals(10, game.getRoundBetStep());
        assertEquals(2, game.getPlayer("p1").getHand().size());
        assertEquals(2, game.getPlayer("p2").getHand().size());
        assertTrue(game.getCommunityCards().isEmpty());

        // DRAW jest niedozwolone w Hold'em
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.draw("p1", List.of())));
        // BET jest niedozwolone przy aktywnym BB
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.bet("p1")));

        // p1 wyrównuje BB (+5), a p2 (BB) ma jeszcze opcję CHECK/RAISE
        game.call("p1");
        assertEquals(GamePhase.PRE_FLOP, game.getPhase());
        assertEquals("p2", game.getCurrentTurnPlayerId());
        game.raise("p2"); // podbija do 20
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(10, game.getCallAmount("p1"));
        game.call("p1");

        // FLOP (3 karty, smallBet=10, zaczyna p1)
        assertEquals(GamePhase.FLOP, game.getPhase());
        assertEquals(3, game.getCommunityCards().size());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(40, game.getPot());
        assertEquals(10, game.getRoundBetStep());

        game.bet("p1");
        game.call("p2");

        // TURN (4 karty, bigBet=20)
        assertEquals(GamePhase.TURN, game.getPhase());
        assertEquals(4, game.getCommunityCards().size());
        assertEquals(20, game.getRoundBetStep());
        assertEquals(60, game.getPot());

        game.check("p1");
        game.bet("p2");
        game.call("p1");

        // RIVER (5 kart, bigBet=20)
        assertEquals(GamePhase.RIVER, game.getPhase());
        assertEquals(5, game.getCommunityCards().size());
        assertEquals(100, game.getPot());

        game.check("p1");
        game.check("p2");

        assertEquals(GamePhase.END, game.getPhase());
        assertNull(game.getCurrentTurnPlayerId());
        assertEquals(0, game.getPot());

        HandResult result = game.getResult();
        assertNotNull(result);
        assertEquals(HandResult.EndReason.SHOWDOWN, result.reason());
        assertEquals(HandCategory.ROYAL_FLUSH, result.evaluatedHands().get("p1").category());
        assertEquals(HandCategory.ONE_PAIR, result.evaluatedHands().get("p2").category());
        assertEquals(2, result.revealedHands().get("p1").size());
        assertEquals(100, result.payouts().get("p1"));
        assertFalse(result.payouts().containsKey("p2"));
        assertEquals(1050, game.getPlayer("p1").getChips());
        assertEquals(950, game.getPlayer("p2").getChips());
        assertEquals(2000, game.getPlayer("p1").getChips() + game.getPlayer("p2").getChips());
    }

    @Test
    void threePlayerPreFlopOrderBigBlindCheckBoardPlayTieAndDisconnect() {
        // Stół daje strita 5-6-7-8-9, wszyscy grają ze stołu -> remis z podziałem reszty
        Deck deck = fixedDeck(
                "2C", "3D",   // p1 (SB)
                "2S", "3H",   // p2 (BB)
                "2D", "4C",   // p3 (UTG)
                "5C", "6D", "7H", "8S", "9C"
        );
        PokerGame game = PokerGameFactory.create(GameConfig.texasHoldem(3, 10, 500), deck);
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.start("p1");

        // Dla 3 graczy PRE_FLOP otwiera p3 (indeks 2 % 3 == 2)
        assertEquals("p3", game.getCurrentTurnPlayerId());
        game.call("p3"); // +10
        assertEquals("p1", game.getCurrentTurnPlayerId());
        game.fold("p1"); // p1 traci SB (5) -> pula = 5 + 10 + 10 = 25 (nieparzysta!)
        assertEquals("p2", game.getCurrentTurnPlayerId());
        game.check("p2"); // BB option CHECK

        // FLOP -> zaczyna pierwszy aktywny gracz od miejsca 0, czyli p2
        assertEquals(GamePhase.FLOP, game.getPhase());
        assertEquals("p2", game.getCurrentTurnPlayerId());
        game.check("p2");
        game.check("p3");

        assertEquals(GamePhase.TURN, game.getPhase());
        game.check("p2");
        game.check("p3");

        assertEquals(GamePhase.RIVER, game.getPhase());
        game.check("p2");
        game.check("p3");

        assertEquals(GamePhase.END, game.getPhase());
        HandResult res = game.getResult();
        assertEquals(13, res.payouts().get("p2")); // pierwszy w kolejności miejsc dostaje odd-chip
        assertEquals(12, res.payouts().get("p3"));
        assertEquals(1500, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void foldAndDisconnectInPreFlopFinishImmediatelyWithoutDealingBoard() {
        PokerGame game = PokerGameFactory.create(GameConfig.texasHoldem(3, 10, 500));
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.addPlayer("p3", "Ola");
        game.start("p1");

        // p3 rozłącza się w swojej turze PRE_FLOP -> tura na p1
        game.leaveOrDisconnect("p3");
        assertEquals("p1", game.getCurrentTurnPlayerId());

        // p1 pasuje -> p2 wygrywa blindy (15) bez wykładania flopa i bez SHOWDOWN
        game.fold("p1");
        assertEquals(GamePhase.END, game.getPhase());
        assertTrue(game.getCommunityCards().isEmpty());
        assertEquals(HandResult.EndReason.FOLD, game.getResult().reason());
        assertTrue(game.getResult().revealedHands().isEmpty());
        assertEquals(15, game.getResult().payouts().get("p2"));
        assertEquals(1500, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void validatesHoldemConfigVariantTokensAndMismatchedConstructor() {
        assertEquals(PokerVariant.FIVE_CARD_DRAW, PokerVariant.fromToken("FIVE_CARD_DRAW"));
        assertEquals(PokerVariant.TEXAS_HOLDEM, PokerVariant.fromToken("TEXAS_HOLDEM"));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> PokerVariant.fromToken(null)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> PokerVariant.fromToken("OMAHA")));

        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> new GameConfig(null, 2, 0, 10, 500, 0)));
        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> new GameConfig(PokerVariant.TEXAS_HOLDEM, 2, -1, 10, 500, 0)));
        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> new GameConfig(PokerVariant.TEXAS_HOLDEM, 2, 0, 10, 500, 3)));
        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> GameConfig.texasHoldem(2, 10, 239)));

        // Niezgodny wariant w bezpośrednim konstruktorze
        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> new TexasHoldemGame(GameConfig.standard(2, 10, 200), Deck.standard())));
        // Opcjonalne ante > 0 w Hold'em również działa spójnie
        PokerGame withAnte = PokerGameFactory.create(
                new GameConfig(PokerVariant.TEXAS_HOLDEM, 2, 5, 10, 500, 0), Deck.standard());
        withAnte.addPlayer("p1", "Ala");
        withAnte.addPlayer("p2", "Jan");
        withAnte.start("p1");
        assertEquals(25, withAnte.getPot()); // 2*5 ante + 5 SB + 10 BB
    }
}
