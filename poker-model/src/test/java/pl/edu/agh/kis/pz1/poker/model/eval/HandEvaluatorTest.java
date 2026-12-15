package pl.edu.agh.kis.pz1.poker.model.eval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Rank;

/**
 * Testy jednostkowe dla P-T2 ({@link HandEvaluator}, {@link HandCategory}, {@link HandValue}).
 */
class HandEvaluatorTest {

    private static List<Card> hand(String... codes) {
        return Arrays.stream(codes).map(Card::parse).toList();
    }

    @Test
    void recognizesAllTenCategoriesInStrictStrengthOrder() {
        List<HandValue> ordered = List.of(
                HandEvaluator.evaluate(hand("2C", "5D", "8H", "JS", "KD")),
                HandEvaluator.evaluate(hand("9C", "9D", "2H", "6S", "KD")),
                HandEvaluator.evaluate(hand("4C", "4D", "JH", "JS", "3D")),
                HandEvaluator.evaluate(hand("7C", "7D", "7H", "2S", "AD")),
                HandEvaluator.evaluate(hand("5C", "6D", "7H", "8S", "9D")),
                HandEvaluator.evaluate(hand("2H", "5H", "8H", "JH", "AH")),
                HandEvaluator.evaluate(hand("QC", "QD", "QH", "3S", "3D")),
                HandEvaluator.evaluate(hand("10C", "10D", "10H", "10S", "2D")),
                HandEvaluator.evaluate(hand("5S", "6S", "7S", "8S", "9S")),
                HandEvaluator.evaluate(hand("10H", "JH", "QH", "KH", "AH"))
        );

        HandCategory[] expectedCategories = HandCategory.values();
        assertEquals(expectedCategories.length, ordered.size());

        for (int i = 0; i < ordered.size(); i++) {
            assertEquals(expectedCategories[i], ordered.get(i).category());
            for (int j = i + 1; j < ordered.size(); j++) {
                assertTrue(ordered.get(i).compareTo(ordered.get(j)) < 0);
                assertTrue(ordered.get(j).compareTo(ordered.get(i)) > 0);
            }
        }
    }

    @Test
    void comparesKickersWithinSameCategoryIndependentOfInputOrder() {
        HandValue pairAcesHighKicker = HandEvaluator.evaluate(hand("KD", "AC", "7H", "AS", "3D"));
        HandValue pairAcesLowKicker = HandEvaluator.evaluate(hand("QD", "AH", "AD", "7C", "3S"));
        assertTrue(pairAcesHighKicker.compareTo(pairAcesLowKicker) > 0);

        HandValue twoPairBetterSecond = HandEvaluator.evaluate(hand("KC", "KD", "8H", "8S", "2C"));
        HandValue twoPairWorseSecond = HandEvaluator.evaluate(hand("KH", "KS", "7C", "7D", "AC"));
        HandValue twoPairBetterKicker = HandEvaluator.evaluate(hand("KH", "KS", "8C", "8D", "5H"));
        assertTrue(twoPairBetterSecond.compareTo(twoPairWorseSecond) > 0);
        assertTrue(twoPairBetterKicker.compareTo(twoPairBetterSecond) > 0);

        HandValue fullHouseTripsDominate = HandEvaluator.evaluate(hand("4C", "4D", "4H", "2S", "2D"));
        HandValue fullHouseHigherPair = HandEvaluator.evaluate(hand("3C", "3D", "3H", "AS", "AD"));
        assertTrue(fullHouseTripsDominate.compareTo(fullHouseHigherPair) > 0);

        HandValue flushHigherFifth = HandEvaluator.evaluate(hand("AH", "KH", "9H", "6H", "4H"));
        HandValue flushLowerFifth = HandEvaluator.evaluate(hand("AS", "KS", "9S", "6S", "3S"));
        assertTrue(flushHigherFifth.compareTo(flushLowerFifth) > 0);

        HandValue quadsHigherKicker = HandEvaluator.evaluate(hand("8C", "8D", "8H", "8S", "AC"));
        HandValue quadsLowerKicker = HandEvaluator.evaluate(hand("8C", "8D", "8H", "8S", "KC"));
        assertTrue(quadsHigherKicker.compareTo(quadsLowerKicker) > 0);

        List<Card> shuffledInput = new ArrayList<>(hand("KD", "AC", "7H", "AS", "3D"));
        Collections.reverse(shuffledInput);
        assertEquals(0, pairAcesHighKicker.compareTo(HandEvaluator.evaluate(shuffledInput)));
        assertEquals(pairAcesHighKicker, HandEvaluator.evaluate(shuffledInput));
    }

    @Test
    void handlesAceHighAceLowWheelAndRejectsWrapAroundStraights() {
        HandValue aceHighStraight = HandEvaluator.evaluate(hand("10C", "JD", "QH", "KS", "AD"));
        HandValue sixHighStraight = HandEvaluator.evaluate(hand("2C", "3D", "4H", "5S", "6D"));
        HandValue wheelStraight = HandEvaluator.evaluate(hand("AC", "2D", "3H", "4S", "5D"));
        HandValue wheelStraightFlush = HandEvaluator.evaluate(hand("AD", "2D", "3D", "4D", "5D"));
        HandValue sixHighStraightFlush = HandEvaluator.evaluate(hand("2S", "3S", "4S", "5S", "6S"));

        assertEquals(HandCategory.STRAIGHT, aceHighStraight.category());
        assertEquals(List.of(Rank.ACE), aceHighStraight.tieBreakers());
        assertEquals(HandCategory.STRAIGHT, wheelStraight.category());
        assertEquals(List.of(Rank.FIVE), wheelStraight.tieBreakers());
        assertTrue(aceHighStraight.compareTo(sixHighStraight) > 0);
        assertTrue(sixHighStraight.compareTo(wheelStraight) > 0);

        assertEquals(HandCategory.STRAIGHT_FLUSH, wheelStraightFlush.category());
        assertEquals(List.of(Rank.FIVE), wheelStraightFlush.tieBreakers());
        assertTrue(sixHighStraightFlush.compareTo(wheelStraightFlush) > 0);

        HandValue wrapAround1 = HandEvaluator.evaluate(hand("QC", "KD", "AH", "2S", "3D"));
        HandValue wrapAround2 = HandEvaluator.evaluate(hand("KC", "AD", "2H", "3S", "4D"));
        assertEquals(HandCategory.HIGH_CARD, wrapAround1.category());
        assertEquals(HandCategory.HIGH_CARD, wrapAround2.category());
    }

    @Test
    void tiesAreNeverBrokenBySuit() {
        HandValue spadesFlush = HandEvaluator.evaluate(hand("AS", "10S", "7S", "4S", "2S"));
        HandValue heartsFlush = HandEvaluator.evaluate(hand("AH", "10H", "7H", "4H", "2H"));
        assertEquals(0, spadesFlush.compareTo(heartsFlush));

        HandValue royalClubs = HandEvaluator.evaluate(hand("10C", "JC", "QC", "KC", "AC"));
        HandValue royalSpades = HandEvaluator.evaluate(hand("10S", "JS", "QS", "KS", "AS"));
        assertEquals(0, royalClubs.compareTo(royalSpades));

        HandValue pairA = HandEvaluator.evaluate(hand("JC", "JD", "AH", "9S", "2C"));
        HandValue pairB = HandEvaluator.evaluate(hand("JH", "JS", "AD", "9C", "2S"));
        assertEquals(0, pairA.compareTo(pairB));
    }

    @Test
    void rejectsInvalidHands() {
        List<Card> withNull = new ArrayList<>(hand("AS", "KH", "QD", "JC"));
        withNull.add(null);

        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(null));
        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(hand("AS", "KH", "QD", "JC")));
        assertThrows(IllegalArgumentException.class,
                () -> HandEvaluator.evaluate(hand("AS", "KH", "QD", "JC", "TS", "9H")));
        assertThrows(IllegalArgumentException.class, () -> HandEvaluator.evaluate(withNull));
        assertThrows(IllegalArgumentException.class,
                () -> HandEvaluator.evaluate(hand("AS", "AS", "QD", "JC", "10S")));
    }

    @Test
    void evaluateBestFiveSelectsStrongestFiveFromSevenCards() {
        // 2 własne (AH, KH) + 5 wspólnych (QH, JH, 10H, 2C, 2D) -> Royal Flush zamiast pary dwójek
        HandValue royal = HandEvaluator.evaluateBestFive(
                hand("AH", "KH", "QH", "JH", "10H", "2C", "2D"));
        assertEquals(HandCategory.ROYAL_FLUSH, royal.category());

        // 1 własna (AS) + 4 wspólne (2D, 3H, 4S, 5C, KC, KD) -> strit A-2-3-4-5 bije parę króli
        HandValue wheel = HandEvaluator.evaluateBestFive(
                hand("AS", "7C", "2D", "3H", "4S", "5C", "KD"));
        assertEquals(HandCategory.STRAIGHT, wheel.category());
        assertEquals(List.of(Rank.FIVE), wheel.tieBreakers());

        // 0 własnych ("gra ze stołu"): obie ręce dzielą ten sam strit na stole -> remis
        List<Card> board = hand("5C", "6D", "7H", "8S", "9C");
        List<Card> p1 = new ArrayList<>(hand("2C", "3D"));
        p1.addAll(board);
        List<Card> p2 = new ArrayList<>(hand("2S", "4H"));
        p2.addAll(board);
        assertEquals(0, HandEvaluator.evaluateBestFive(p1).compareTo(HandEvaluator.evaluateBestFive(p2)));

        // Delegacja dla dokładnie 5 kart i walidacja rozmiaru 5..7
        assertEquals(HandCategory.ONE_PAIR,
                HandEvaluator.evaluateBestFive(hand("AC", "AD", "5H", "7S", "9C")).category());
        assertThrows(IllegalArgumentException.class,
                () -> HandEvaluator.evaluateBestFive(hand("AS", "KH", "QD", "JC")));
        assertThrows(IllegalArgumentException.class,
                () -> HandEvaluator.evaluateBestFive(hand("2C", "3C", "4C", "5C", "6C", "7C", "8C", "9C")));
    }
}
