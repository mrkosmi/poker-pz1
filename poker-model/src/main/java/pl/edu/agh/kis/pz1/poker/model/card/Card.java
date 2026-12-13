package pl.edu.agh.kis.pz1.poker.model.card;

import java.util.Objects;
import lombok.Getter;

/**
 * Niezmienna reprezentacja pojedynczej karty do gry (para {@link Rank} i {@link Suit}).
 *
 * <p>Kontrakt {@link #compareTo(Card)} definiuje pełny porządek techniczny zgodny z {@link #equals(Object)}:
 * najpierw według {@code Rank.getValue()}, a przy równej randze według {@code Suit.getOrder()}.
 * Porządek ten służy wyłącznie do sortowania talii i kolekcji kart — kolor nigdy nie rozstrzyga
 * remisów układów pokerowych (za to odpowiada osobny {@code HandEvaluator}).
 */
@Getter
public final class Card implements Comparable<Card> {

    private final Rank rank;
    private final Suit suit;

    /**
     * Tworzy niezmienną kartę o zadanej randze i kolorze.
     *
     * @param rank ranga karty (nie może być {@code null})
     * @param suit kolor karty (nie może być {@code null})
     */
    public Card(Rank rank, Suit suit) {
        this.rank = Objects.requireNonNull(rank, "Ranga karty nie może być null");
        this.suit = Objects.requireNonNull(suit, "Kolor karty nie może być null");
    }

    /**
     * Parsuje dwuznakowy kod karty, np. {@code "AS"}, {@code "TD"}, {@code "7H"}.
     *
     * @param code dwuznakowy kod (ranga + kolor)
     * @return karta odpowiadająca kodowi
     * @throws IllegalArgumentException gdy format lub symbole są nieprawidłowe
     */
    public static Card parse(String code) {
        if (code == null || code.length() > 3) {
            throw new IllegalArgumentException("Nieprawidłowy kod karty: " + code);
        }
        Rank parsedRank = Rank.fromCode(code.substring(0, code.length()-1));
        Suit parsedSuit = Suit.fromCode(code.substring(code.length()-1));
        return new Card(parsedRank, parsedSuit);
    }

    /**
     * Zwraca dwuznakowy kod karty używany w protokole i logach, np. {@code "AS"}.
     *
     * @return dwuznakowy kod karty
     */
    public String toCode() {
        return rank.getCode() + suit.getCode();
    }

    @Override
    public int compareTo(Card other) {
        Objects.requireNonNull(other, "Porównywana karta nie może być null");
        int rankCmp = Integer.compare(this.rank.getValue(), other.rank.getValue());
        if (rankCmp != 0) {
            return rankCmp;
        }
        return Integer.compare(this.suit.getOrder(), other.suit.getOrder());
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof Card other)) {
            return false;
        }
        return this.rank == other.rank && this.suit == other.suit;
    }

    @Override
    public int hashCode() {
        return Objects.hash(rank, suit);
    }

    @Override
    public String toString() {
        return rank.name() + "-" + suit.name();
    }
}
