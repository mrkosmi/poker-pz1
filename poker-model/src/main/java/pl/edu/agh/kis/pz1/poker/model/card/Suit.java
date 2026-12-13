package pl.edu.agh.kis.pz1.poker.model.card;

import lombok.Getter;

/**
 * Kolor karty w standardowej talii 52 kart.
 * Pole {@code order} definiuje wyłącznie techniczny porządek sortowania talii
 * i nie ma wpływu na ocenę układów pokerowych.
 */
@Getter
public enum Suit {
    CLUBS("C", 1),
    DIAMONDS("D", 2),
    HEARTS("H", 3),
    SPADES("S", 4);

    private final String code;
    private final int order;

    Suit(String code, int order) {
        this.code = code;
        this.order = order;
    }

    /**
     * Zwraca kolor odpowiadający jednoznakowemu kodowi ({@code C}, {@code D}, {@code H}, {@code S}).
     *
     * @param code kod koloru
     * @return dopasowany kolor
     * @throws IllegalArgumentException gdy kod jest pusty lub nieznany
     */
    public static Suit fromCode(String code) {
        if (code == null || code.length() != 1) {
            throw new IllegalArgumentException("Nieprawidłowy kod koloru: " + code);
        }
        for (Suit suit : values()) {
            if (suit.code.equals(code)) {
                return suit;
            }
        }
        throw new IllegalArgumentException("Nieznany kod koloru: " + code);
    }
}
