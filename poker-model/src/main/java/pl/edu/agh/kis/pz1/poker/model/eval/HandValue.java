package pl.edu.agh.kis.pz1.poker.model.eval;

import java.util.List;
import java.util.Objects;
import pl.edu.agh.kis.pz1.poker.model.card.Rank;

/**
 * Niezmienna wartość pięciokartowej ręki pokerowej złożona z kategorii układu oraz
 * uporządkowanej listy rang rozstrzygających remisy wewnątrz tej samej kategorii (kickery).
 *
 * <p>Porównanie zależy wyłącznie od {@link HandCategory} i {@link Rank}; kolor kart nigdy
 * nie bierze udziału w rozstrzyganiu remisów.
 *
 * @param category kategoria układu pokerowego
 * @param tieBreakers malejąco uporządkowane rangi rozstrzygające porównania w ramach kategorii
 */
public record HandValue(HandCategory category, List<Rank> tieBreakers) implements Comparable<HandValue> {

    /**
     * Tworzy niezmienną wartość ręki, kopiując defensywnie listę rang rozstrzygających.
     */
    public HandValue {
        Objects.requireNonNull(category, "Kategoria układu nie może być null");
        Objects.requireNonNull(tieBreakers, "Lista rang rozstrzygających nie może być null");
        tieBreakers = List.copyOf(tieBreakers);
    }

    @Override
    public int compareTo(HandValue other) {
        Objects.requireNonNull(other, "Porównywana wartość ręki nie może być null");
        int categoryCmp = Integer.compare(this.category.getStrength(), other.category.getStrength());
        if (categoryCmp != 0) {
            return categoryCmp;
        }
        int len = Math.min(this.tieBreakers.size(), other.tieBreakers.size());
        for (int i = 0; i < len; i++) {
            int rankCmp = Integer.compare(
                    this.tieBreakers.get(i).getValue(),
                    other.tieBreakers.get(i).getValue());
            if (rankCmp != 0) {
                return rankCmp;
            }
        }
        return Integer.compare(this.tieBreakers.size(), other.tieBreakers.size());
    }
}
