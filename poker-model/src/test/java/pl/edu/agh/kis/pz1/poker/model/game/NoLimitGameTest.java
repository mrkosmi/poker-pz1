package pl.edu.agh.kis.pz1.poker.model.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Testy jednostkowe dla trybu {@link BettingLimit#NO_LIMIT}: dowolne stawki, brak limitu podbić,
 * {@code all-in}, automatyczny runout, pule boczne ({@link SidePotCalculator}) oraz ortogonalność
 * względem obu wariantów ({@link PokerVariant#TEXAS_HOLDEM} i {@link PokerVariant#FIVE_CARD_DRAW}).
 */
class NoLimitGameTest {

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

    private static ErrorCode assertPokerError(Runnable action) {
        return assertThrows(PokerException.class, action::run).getErrorCode();
    }

    @Test
    void distributesMainAndSidePotsAccuratelyInThreePlayerNoLimitHoldem() {
        // p1 (50 żetonów): AS, KS -> Poker królewski (wygrywa pulę główną 150)
        // p2 (200 żetonów): QD, QC -> Ful dam na waletach (wygrywa pulę boczną 300)
        // p3 (500 żetonów): 2C, 3D -> Jedna para waletów (przegrywa obie pule, zachowuje 300)
        Deck deck = riggedDeck(
                "AS", "KS",
                "QD", "QC",
                "2C", "3D",
                "QS", "JS", "10S", "JH", "JC");

        GameConfig config = GameConfig.noLimitHoldem(3, 10, 500);
        assertEquals(BettingLimit.NO_LIMIT, config.bettingLimit());
        assertEquals(10, config.minRequiredChips());

        PokerGame game = PokerGameFactory.create(config, deck);
        game.addPlayer("p1", "Ala", 50);
        game.addPlayer("p2", "Jan", 200);
        game.addPlayer("p3", "Ola", 500);
        game.start("p1");

        assertEquals(GamePhase.PRE_FLOP, game.getPhase());
        assertEquals(BettingRules.UNLIMITED_RAISES, game.getRemainingRaises());
        assertEquals("p3", game.getCurrentTurnPlayerId());

        // p3 (UTG) podbija do 200; p1 (SB) sprawdza skróconym all-in (45, łącznie 50); p2 (BB) wchodzi all-in (190, łącznie 200)
        game.raise("p3", 200);
        assertEquals(45, game.getCallAmount("p1"));
        game.call("p1");
        assertTrue(game.getPlayer("p1").isAllIn());
        assertEquals(190, game.getCallAmount("p2"));
        game.call("p2");
        assertEquals(200, game.getPlayer("p2").getTotalCommitted());

        // Tylko 1 gracz (p3) ma jeszcze żetony -> automatyczny runout FLOP -> TURN -> RIVER -> SHOWDOWN
        assertEquals(GamePhase.END, game.getPhase());
        assertEquals(5, game.getCommunityCards().size());
        assertEquals(0, game.getPot());

        HandResult res = game.getResult();
        assertEquals(HandResult.EndReason.SHOWDOWN, res.reason());
        assertEquals(HandCategory.ROYAL_FLUSH, res.evaluatedHands().get("p1").category());
        assertEquals(HandCategory.FULL_HOUSE, res.evaluatedHands().get("p2").category());
        assertEquals(Map.of("p1", 150, "p2", 300), res.payouts());

        assertEquals(150, game.getPlayer("p1").getChips());
        assertEquals(300, game.getPlayer("p2").getChips());
        assertEquals(300, game.getPlayer("p3").getChips());
        assertEquals(750, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void handlesFoldedDeadMoneyUncalledOverbetAndSplitSidePot() {
        // p1 (50): AS, AH -> kareta asów na boardzie AC,AD,9C,9D,2S (najlepsza)
        // p2 (500): KS, 7C -> dwie pary A+9 z K (remis w side pocie z p3)
        // p3 (200): KD, 6C -> dwie pary A+9 z K (remis w side pocie z p2)
        // p4 (500): 4H, 3H -> pasuje po włożeniu 30
        Deck deck = riggedDeck(
                "AS", "AH",
                "KS", "7C",
                "KD", "6C",
                "4H", "3H",
                "AC", "AD", "9C", "9D", "2S");

        PokerGame game = PokerGameFactory.create(GameConfig.noLimitHoldem(4, 10, 500), deck);
        game.addPlayer("p1", "Ala", 50);
        game.addPlayer("p2", "Jan", 500);
        game.addPlayer("p3", "Ola", 200);
        game.addPlayer("p4", "Ewa", 500);
        game.start("p1");

        // PRE_FLOP (zaczyna p3): p3 podbija do 30, p4 sprawdza 30, p1 all-in za 50, p2 sprawdza 50, p3 sprawdza 50, p4 FOLD
        game.raise("p3", 30);
        game.call("p4");
        game.raise("p1", 50);
        game.call("p2");
        game.call("p3");
        game.fold("p4");

        // p2 (450) i p3 (150) wciąż mają żetony -> normalna licytacja na FLOP
        assertEquals(GamePhase.FLOP, game.getPhase());
        assertEquals("p2", game.getCurrentTurnPlayerId());

        // p2 stawia 250 (więcej niż 150 żetonów p3), p3 sprawdza skróconym all-in za 150 -> nadwyżka 100 wraca do p2!
        game.bet("p2", 250);
        assertEquals(150, game.getCallAmount("p3"));
        game.call("p3");

        assertEquals(GamePhase.END, game.getPhase());
        // Main pot: 30(p4) + 50*3 = 180 -> p1 (+180)
        // Side pot: 150*2 = 300 -> remis p2 i p3 (+150 każdy)
        // Niesprawdzona nadwyżka p2: 100 -> zwrot p2 (+100, łącznie p2: 250)
        assertEquals(Map.of("p1", 180, "p2", 250, "p3", 150), game.getResult().payouts());
        assertEquals(180, game.getPlayer("p1").getChips());
        assertEquals(450, game.getPlayer("p2").getChips());
        assertEquals(150, game.getPlayer("p3").getChips());
        assertEquals(470, game.getPlayer("p4").getChips());
        assertEquals(1250, game.getPlayers().stream().mapToInt(Player::getChips).sum());
    }

    @Test
    void supportsNoLimitFiveCardDrawWithDrawPhaseAfterAllInAndSkipsBet2() {
        Deck deck = riggedDeck(
                "AS", "KS", "QS", "JS", "2C", // p1
                "9H", "9D", "9C", "4S", "3D", // p2
                "10S");                        // karta dobrana przez p1 -> Royal Flush!

        GameConfig config = GameConfig.noLimitDraw(2, 10, 10, 100);
        PokerGame game = PokerGameFactory.create(config, deck);
        game.addPlayer("p1", "Ala", 60);
        game.addPlayer("p2", "Jan", 100);
        game.start("p1");

        assertEquals(GamePhase.BET1, game.getPhase());
        // p1 wchodzi all-in (50 pozostałych po ante 10), p2 sprawdza 50
        game.bet("p1", 50);
        assertTrue(game.getPlayer("p1").isAllIn());
        game.call("p2");

        // Faza DRAW nadal się odbywa mimo all-in!
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        game.draw("p1", List.of(4));
        assertEquals("p2", game.getCurrentTurnPlayerId());
        game.draw("p2", List.of());

        // BET2 jest automatycznie pomijane (tylko p2 ma żetony), od razu SHOWDOWN
        assertEquals(GamePhase.END, game.getPhase());
        assertEquals(HandCategory.ROYAL_FLUSH, game.getResult().evaluatedHands().get("p1").category());
        assertEquals(Map.of("p1", 120), game.getResult().payouts());
        assertEquals(120, game.getPlayer("p1").getChips());
        assertEquals(40, game.getPlayer("p2").getChips());
    }

    @Test
    void enforcesNoLimitBettingRulesUnlimitedRaisesShortAllInAndFixedLimitGuards() {
        assertEquals(BettingLimit.NO_LIMIT, BettingLimit.fromToken("no_limit"));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> BettingLimit.fromToken(" ")));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> BettingLimit.fromToken("POT_LIMIT")));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(
                () -> new GameConfig(PokerVariant.TEXAS_HOLDEM, null, 2, 0, 10, 500, 0)));

        // Fixed-Limit odrzuca jawną kwotę w bet/raise
        PokerGame fixed = PokerGameFactory.create(GameConfig.texasHoldem(2, 10, 500), Deck.standard());
        fixed.addPlayer("p1", "Ala");
        fixed.addPlayer("p2", "Jan");
        fixed.start("p1");
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> fixed.raise("p1", 30)));
        fixed.call("p1");
        fixed.check("p2");
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> fixed.bet("p1", 20)));

        // No-Limit: ponad 3 podbicia w jednej rundzie, walidacja min-bet/min-raise, brak żetonów i short all-in
        PokerGame nl = PokerGameFactory.create(GameConfig.noLimitHoldem(2, 10, 1000), Deck.standard());
        nl.addPlayer("p1", "Ala", 1000);
        nl.addPlayer("p2", "Jan", 1000);
        nl.start("p1");

        // Walidacja raise: <= currentBet, poniżej minRaise (20), ponad stack
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> nl.raise("p1", 10)));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> nl.raise("p1", 15)));
        assertEquals(ErrorCode.INSUFFICIENT_CHIPS, assertPokerError(() -> nl.raise("p1", 1500)));

        // 5 kolejnych podbić w PRE_FLOP (w Fixed-Limit limit to 3!)
        nl.raise("p1");       // min-raise -> 20 (step=10)
        nl.raise("p2", 40);   // +20 -> 40 (step=20)
        assertEquals(20, nl.getRoundBetStep());
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> nl.raise("p1", 50))); // min to 60!
        nl.raise("p1", 80);   // +40 -> 80 (step=40)
        nl.raise("p2", 160);  // +80 -> 160
        nl.raise("p1", 320);  // 5. podbicie w tej samej rundzie!
        assertEquals(5, nl.getRaisesInRound());
        assertEquals(BettingRules.UNLIMITED_RAISES, nl.getRemainingRaises());
        nl.call("p2");

        // Na FLOP: walidacja bet (<=0, poniżej minBet=10, ponad stack) oraz domyślny min-bet bez argumentu
        assertEquals(GamePhase.FLOP, nl.getPhase());
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> nl.bet("p1", 0)));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> nl.bet("p1", 5)));
        assertEquals(ErrorCode.INSUFFICIENT_CHIPS, assertPokerError(() -> nl.bet("p1", 900)));
        nl.bet("p1"); // min-bet = 10
        assertEquals(10, nl.getCurrentBet());
        nl.fold("p2");
        assertEquals(GamePhase.END, nl.getPhase());
        assertFalse(nl.getPlayer("p1").isAllIn());
    }
}
