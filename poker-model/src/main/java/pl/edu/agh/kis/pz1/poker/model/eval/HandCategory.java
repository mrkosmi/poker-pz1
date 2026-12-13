package pl.edu.agh.kis.pz1.poker.model.eval;

import lombok.Getter;

/**
 * Dziesięć standardowych kategorii pięciokartowych układów pokerowych
 * uporządkowanych rosnąco według siły ({@code strength}).
 */
@Getter
public enum HandCategory {
    HIGH_CARD(1),
    ONE_PAIR(2),
    TWO_PAIR(3),
    THREE_OF_A_KIND(4),
    STRAIGHT(5),
    FLUSH(6),
    FULL_HOUSE(7),
    FOUR_OF_A_KIND(8),
    STRAIGHT_FLUSH(9),
    ROYAL_FLUSH(10);

    private final int strength;

    HandCategory(int strength) {
        this.strength = strength;
    }
}
