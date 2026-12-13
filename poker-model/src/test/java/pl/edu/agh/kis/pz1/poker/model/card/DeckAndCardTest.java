package pl.edu.agh.kis.pz1.poker.model.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Testy jednostkowe dla P-T1 oraz kontraktów obiektów z Laboratorium 2
 * ({@link Rank}, {@link Suit}, {@link Card}, {@link Deck}).
 */
class DeckAndCardTest {

    @Test
    void standardDeckHas52UniqueRankSuitPairs() {
        Deck deck = Deck.standard();

        assertEquals(52, deck.remaining());
        assertFalse(deck.isEmpty());

        Set<Card> unique = new HashSet<>(deck.cardsView());
        assertEquals(52, unique.size());
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                assertTrue(unique.contains(new Card(rank, suit)));
            }
        }
    }

    @Test
    void cardEqualsAndHashCodeContract() {
        Card first = new Card(Rank.ACE, Suit.SPADES);
        Card second = new Card(Rank.ACE, Suit.SPADES);
        Card differentRank = new Card(Rank.KING, Suit.SPADES);
        Card differentSuit = new Card(Rank.ACE, Suit.HEARTS);

        assertEquals(first, first);
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, differentRank);
        assertNotEquals(first, differentSuit);
        assertNotEquals(first, null);
        assertNotEquals(first, "AS");

        Set<Card> set = new HashSet<>();
        set.add(first);
        set.add(second);
        assertEquals(1, set.size());
    }

    @Test
    void cardCompareToIsConsistentAntisymmetricAndTransitive() {
        Card a = new Card(Rank.SEVEN, Suit.CLUBS);
        Card b = new Card(Rank.SEVEN, Suit.SPADES);
        Card c = new Card(Rank.ACE, Suit.CLUBS);
        Card aCopy = new Card(Rank.SEVEN, Suit.CLUBS);

        assertEquals(0, a.compareTo(aCopy));
        assertTrue(a.compareTo(b) < 0);
        assertTrue(b.compareTo(a) > 0);
        assertEquals(-Integer.signum(a.compareTo(b)), Integer.signum(b.compareTo(a)));

        assertTrue(b.compareTo(c) < 0);
        assertTrue(a.compareTo(c) < 0);
        assertThrows(NullPointerException.class, () -> a.compareTo(null));
    }

    @Test
    void cardParseAndToCodeRoundTrip() {
        for (Card card : Deck.standard().cardsView()) {
            assertEquals(card, Card.parse(card.toCode()));
            assertEquals(card.getRank().name() + "-" + card.getSuit().name(), card.toString());
        }
        assertEquals("TWO-CLUBS", new Card(Rank.TWO, Suit.CLUBS).toString());
        assertEquals("KING-SPADES", new Card(Rank.KING, Suit.SPADES).toString());

        assertThrows(IllegalArgumentException.class, () -> Card.parse(null));
        assertThrows(IllegalArgumentException.class, () -> Card.parse("A"));
        assertThrows(IllegalArgumentException.class, () -> Card.parse("100S"));
        assertThrows(IllegalArgumentException.class, () -> Card.parse("XS"));
        assertThrows(IllegalArgumentException.class, () -> Card.parse("AX"));
        assertThrows(IllegalArgumentException.class, () -> Rank.fromCode(null));
        assertThrows(IllegalArgumentException.class, () -> Rank.fromCode("100"));
        assertThrows(IllegalArgumentException.class, () -> Suit.fromCode(null));
        assertThrows(IllegalArgumentException.class, () -> Suit.fromCode("SS"));
    }

    @Test
    void shuffleReturnsNewDeckPreservingSetAndNotMutatingOriginal() {
        Deck original = Deck.standard();
        List<Card> originalOrder = original.cardsView();

        Deck shuffled1 = original.shuffled(new Random(42L));
        Deck shuffled2 = original.shuffled(new Random(42L));

        assertEquals(originalOrder, original.cardsView());
        assertEquals(52, shuffled1.remaining());
        assertEquals(new HashSet<>(originalOrder), new HashSet<>(shuffled1.cardsView()));
        assertEquals(shuffled1.cardsView(), shuffled2.cardsView());
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void dealingFiveCardsPerPlayerHasNoDuplicatesAcrossHandsAndRemainingDeck(int players) {
        Deck deck = Deck.standard().shuffled(new Random(123L));
        List<List<Card>> hands = new ArrayList<>();
        Set<Card> allDealt = new HashSet<>();

        for (int p = 0; p < players; p++) {
            List<Card> hand = deck.draw(5);
            assertEquals(5, hand.size());
            hands.add(hand);
            for (Card card : hand) {
                assertTrue(allDealt.add(card), "Duplikat karty między rękami: " + card);
            }
        }

        assertEquals(players, hands.size());
        assertEquals(52 - players * 5, deck.remaining());

        Set<Card> combined = new HashSet<>(allDealt);
        combined.addAll(deck.cardsView());
        assertEquals(52, combined.size());
    }

    @Test
    void controlledDeckAndDrawEdgeCases() {
        Card c1 = Card.parse("AS");
        Card c2 = Card.parse("KH");
        List<Card> source = new ArrayList<>(List.of(c1, c2));
        Deck deck = Deck.of(source);
        source.clear();

        assertEquals(2, deck.remaining());
        assertEquals(c1, deck.draw());
        assertThrows(IllegalStateException.class, () -> deck.draw(2));
        assertEquals(1, deck.remaining());
        assertEquals(List.of(), deck.draw(0));
        assertEquals(c2, deck.draw());
        assertTrue(deck.isEmpty());
        assertThrows(IllegalStateException.class, deck::draw);
        assertThrows(IllegalArgumentException.class, () -> deck.draw(-1));
    }

    @Test
    void deckOfRejectsInvalidInputs() {
        List<Card> withNull = new ArrayList<>();
        withNull.add(Card.parse("AS"));
        withNull.add(null);

        assertThrows(IllegalArgumentException.class, () -> Deck.of(null));
        assertThrows(IllegalArgumentException.class, () -> Deck.of(withNull));
        assertThrows(IllegalArgumentException.class,
                () -> Deck.of(List.of(Card.parse("AS"), Card.parse("AS"))));
    }
}
