package pl.edu.agh.kis.pz1.poker.model.card;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/**
 * Talia kart zapewniająca unikatowość kart oraz kontrolowane dobieranie z wierzchu.
 *
 * <p>Kontrakt tasowania ({@link #shuffled(Random)}): operacja zwraca <strong>nową</strong> instancję
 * {@link Deck} z przetasowaną kolejnością pozostałych kart i <strong>nie modyfikuje</strong> talii źródłowej.
 * Dobieranie ({@link #draw()}, {@link #draw(int)}) usuwa pobrane karty z puli dostępnych kart tej instancji.
 */
public final class Deck {

    private final Deque<Card> cards;

    private Deck(List<Card> orderedCards) {
        this.cards = new ArrayDeque<>(orderedCards);
    }

    /**
     * Tworzy pełną, uporządkowaną standardową talię 52 unikatowych kart bez jokerów.
     *
     * @return nowa pełna talia 52 kart
     */
    public static Deck standard() {
        List<Card> full = new ArrayList<>(Rank.values().length * Suit.values().length);
        for (Suit suit : Suit.values()) {
            for (Rank rank : Rank.values()) {
                full.add(new Card(rank, suit));
            }
        }
        return new Deck(full);
    }

    /**
     * Tworzy talię o kontrolowanej kolejności kart (przeznaczoną m.in. do deterministycznych testów).
     * Kopiuje przekazaną listę i odrzuca duplikaty oraz elementy {@code null}.
     *
     * @param orderedCards uporządkowana lista unikatowych kart (pierwszy element jest na wierzchu talii)
     * @return nowa talia zawierająca dokładnie podane karty
     * @throws IllegalArgumentException gdy lista jest {@code null}, zawiera {@code null} lub duplikaty
     */
    public static Deck of(List<Card> orderedCards) {
        if (orderedCards == null) {
            throw new IllegalArgumentException("Lista kart nie może być null");
        }
        Set<Card> seen = new HashSet<>(orderedCards.size());
        List<Card> copy = new ArrayList<>(orderedCards.size());
        for (Card card : orderedCards) {
            if (card == null) {
                throw new IllegalArgumentException("Talia nie może zawierać elementu null");
            }
            if (!seen.add(card)) {
                throw new IllegalArgumentException("Zdublowana karta w talii: " + card);
            }
            copy.add(card);
        }
        return new Deck(copy);
    }

    /**
     * Zwraca nową talię z losowo przetasowanymi pozostałymi kartami, bez modyfikacji bieżącej instancji.
     *
     * @param random generator liczb losowych (w produkcji np. {@code SecureRandom}, w testach {@code Random} z ziarnem)
     * @return nowa przetasowana talia o tym samym zbiorze kart
     */
    public Deck shuffled(Random random) {
        Objects.requireNonNull(random, "Generator liczb losowych nie może być null");
        List<Card> copy = new ArrayList<>(cards);
        Collections.shuffle(copy, random);
        return new Deck(copy);
    }

    /**
     * Pobiera i usuwa jedną kartę z wierzchu talii.
     *
     * @return pobrana karta
     * @throws IllegalStateException gdy talia jest pusta
     */
    public Card draw() {
        Card top = cards.pollFirst();
        if (top == null) {
            throw new IllegalStateException("Brak kart w talii");
        }
        return top;
    }

    /**
     * Atomowo pobiera i usuwa zadaną liczbę kart z wierzchu talii.
     * Jeśli w talii jest za mało kart, stan talii pozostaje niezmieniony.
     *
     * @param count liczba kart do pobrania ({@code >= 0})
     * @return niemodyfikowalna lista pobranych kart w kolejności dobierania
     * @throws IllegalArgumentException gdy {@code count < 0}
     * @throws IllegalStateException gdy w talii jest mniej niż {@code count} kart
     */
    public List<Card> draw(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("Liczba dobieranych kart nie może być ujemna: " + count);
        }
        if (count > cards.size()) {
            throw new IllegalStateException(
                    "Za mało kart w talii: żądano " + count + ", dostępne " + cards.size());
        }
        List<Card> drawn = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            drawn.add(cards.removeFirst());
        }
        return List.copyOf(drawn);
    }

    /**
     * Zwraca liczbę kart pozostałych w talii.
     *
     * @return liczba dostępnych kart
     */
    public int remaining() {
        return cards.size();
    }

    /**
     * Informuje, czy w talii nie ma już żadnych kart.
     *
     * @return {@code true}, gdy talia jest pusta
     */
    public boolean isEmpty() {
        return cards.isEmpty();
    }

    /**
     * Zwraca niemodyfikowalną migawkę aktualnej kolejności pozostałych kart (do weryfikacji niezmienników).
     *
     * @return niemodyfikowalna lista kart pozostałych w talii
     */
    public List<Card> cardsView() {
        return List.copyOf(cards);
    }
}
