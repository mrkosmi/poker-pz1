package pl.edu.agh.kis.pz1.poker.model.card;

import lombok.Getter;

/**
 * Ranga karty w standardowej talii 52 kart (od dwójki do asa, bez jokerów).
 * Wartość liczbowa {@code value} jest przypisana jawnie i nie zależy od {@link #ordinal()}.
 */
@Getter
public enum Rank {
    TWO(2, "2"),
    THREE(3, "3"),
    FOUR(4, "4"),
    FIVE(5, "5"),
    SIX(6, "6"),
    SEVEN(7, "7"),
    EIGHT(8, "8"),
    NINE(9, "9"),
    TEN(10, "10"),
    JACK(11, "J"),
    QUEEN(12, "Q"),
    KING(13, "K"),
    ACE(14, "A");

    private final int value;
    private final String code;

    Rank(int value, String code) {
        this.value = value;
        this.code = code;
    }

    /**
     * Zwraca rangę odpowiadającą jednoznakowemu kodowi ({@code 2..9}, {@code T}, {@code J}, {@code Q}, {@code K}, {@code A}).
     *
     * @param code kod rangi
     * @return dopasowana ranga
     * @throws IllegalArgumentException gdy kod jest pusty lub nieznany
     */
    public static Rank fromCode(String code) {
        if (code == null || code.length() > 2) {
            throw new IllegalArgumentException("Nieprawidłowy kod rangi: " + code);
        }
        for (Rank rank : values()) {
            if (rank.code.equals(code)) {
                return rank;
            }
        }
        throw new IllegalArgumentException("Nieznany kod rangi: " + code);
    }
}
