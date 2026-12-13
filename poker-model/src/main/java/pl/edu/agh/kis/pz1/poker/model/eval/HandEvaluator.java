package pl.edu.agh.kis.pz1.poker.model.eval;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Rank;
import pl.edu.agh.kis.pz1.poker.model.card.Suit;

/**
 * Bezstanowy ewaluator pięciokartowych układów pokerowych dla 5-Card Draw.
 *
 * <p>Kontrakt zasad:
 * <ul>
 *   <li>As pełni rolę karty wysokiej (m.in. {@code A-K-Q-J-T}) oraz niskiej w stricie {@code A-2-3-4-5}
 *       (najniższy możliwy strit, o najwyższej karcie {@link Rank#FIVE}).</li>
 *   <li>Sekwencje zawijane (np. {@code Q-K-A-2-3}) nie są stritem.</li>
 *   <li>Kolory nie rozstrzygają remisów między równorzędnymi układami.</li>
 * </ul>
 */
public final class HandEvaluator {

    private static final int HAND_SIZE = 5;
    private static final List<Rank> WHEEL_RANKS =
            List.of(Rank.ACE, Rank.FIVE, Rank.FOUR, Rank.THREE, Rank.TWO);

    private HandEvaluator() {
    }

    /**
     * Ocenia pięciokartową rękę niezależnie od kolejności kart na liście wejściowej.
     *
     * @param cards lista dokładnie 5 unikatowych kart
     * @return obliczona {@link HandValue} gotowa do porównywania
     * @throws IllegalArgumentException gdy lista jest {@code null}, nie ma 5 kart, zawiera {@code null} lub duplikaty
     */
    public static HandValue evaluate(List<Card> cards) {
        validateHand(cards);

        boolean flush = isFlush(cards);
        Map<Rank, Integer> counts = countRanks(cards);
        List<Map.Entry<Rank, Integer>> groups = sortGroups(counts);

        List<Rank> orderedRanks = new ArrayList<>(groups.size());
        for (Map.Entry<Rank, Integer> entry : groups) {
            orderedRanks.add(entry.getKey());
        }

        Rank straightHigh = groups.size() == HAND_SIZE ? detectStraightHigh(orderedRanks) : null;

        if (flush && straightHigh != null) {
            HandCategory category = straightHigh == Rank.ACE
                    ? HandCategory.ROYAL_FLUSH
                    : HandCategory.STRAIGHT_FLUSH;
            return new HandValue(category, List.of(straightHigh));
        }

        int primaryCount = groups.get(0).getValue();
        int secondaryCount = groups.get(1).getValue();

        if (primaryCount == 4) {
            return new HandValue(HandCategory.FOUR_OF_A_KIND, orderedRanks);
        }
        if (primaryCount == 3 && secondaryCount == 2) {
            return new HandValue(HandCategory.FULL_HOUSE, orderedRanks);
        }
        if (flush) {
            return new HandValue(HandCategory.FLUSH, orderedRanks);
        }
        if (straightHigh != null) {
            return new HandValue(HandCategory.STRAIGHT, List.of(straightHigh));
        }
        if (primaryCount == 3) {
            return new HandValue(HandCategory.THREE_OF_A_KIND, orderedRanks);
        }
        if (primaryCount == 2 && secondaryCount == 2) {
            return new HandValue(HandCategory.TWO_PAIR, orderedRanks);
        }
        if (primaryCount == 2) {
            return new HandValue(HandCategory.ONE_PAIR, orderedRanks);
        }
        return new HandValue(HandCategory.HIGH_CARD, orderedRanks);
    }

    private static void validateHand(List<Card> cards) {
        if (cards == null || cards.size() != HAND_SIZE) {
            throw new IllegalArgumentException("Ręka pokerowa musi składać się dokładnie z 5 kart");
        }
        Set<Card> unique = new HashSet<>(HAND_SIZE);
        for (Card card : cards) {
            if (card == null) {
                throw new IllegalArgumentException("Ręka nie może zawierać karty null");
            }
            if (!unique.add(card)) {
                throw new IllegalArgumentException("Ręka zawiera duplikat karty: " + card);
            }
        }
    }

    private static boolean isFlush(List<Card> cards) {
        Suit firstSuit = cards.get(0).getSuit();
        for (int i = 1; i < cards.size(); i++) {
            if (cards.get(i).getSuit() != firstSuit) {
                return false;
            }
        }
        return true;
    }

    private static Map<Rank, Integer> countRanks(List<Card> cards) {
        Map<Rank, Integer> counts = new EnumMap<>(Rank.class);
        for (Card card : cards) {
            counts.merge(card.getRank(), 1, Integer::sum);
        }
        return counts;
    }

    private static List<Map.Entry<Rank, Integer>> sortGroups(Map<Rank, Integer> counts) {
        List<Map.Entry<Rank, Integer>> groups = new ArrayList<>(counts.entrySet());
        groups.sort(Comparator.<Map.Entry<Rank, Integer>>comparingInt(Map.Entry::getValue).reversed()
                .thenComparing(Comparator.comparingInt((Map.Entry<Rank, Integer> e) -> e.getKey().getValue()).reversed()));
        return groups;
    }

    private static Rank detectStraightHigh(List<Rank> descendingDistinctRanks) {
        if (descendingDistinctRanks.equals(WHEEL_RANKS)) {
            return Rank.FIVE;
        }
        int highest = descendingDistinctRanks.get(0).getValue();
        int lowest = descendingDistinctRanks.get(HAND_SIZE - 1).getValue();
        if (highest - lowest == HAND_SIZE - 1) {
            return descendingDistinctRanks.get(0);
        }
        return null;
    }
}
