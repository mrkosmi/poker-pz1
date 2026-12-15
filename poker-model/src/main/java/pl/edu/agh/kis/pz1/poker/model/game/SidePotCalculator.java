package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;

/**
 * Bezstanowy kalkulator puli głównej i pul bocznych (side pots) na podstawie całkowitych wkładów
 * graczy ({@link Player#getTotalCommitted()}).
 *
 * <p>Zapewnia ścisłe zachowanie sumy żetonów również w scenariuszach wielokrotnych {@code all-in},
 * zwrotu niesprawdzonej nadwyżki oraz remisów z podziałem niepodzielnej reszty (odd-chip)
 * w kolejności miejsc przy stole.
 */
final class SidePotCalculator {

    private SidePotCalculator() {
    }

    /**
     * Pojedyncza pula (główna lub boczna) wraz ze zbiorem niepasujących graczy uprawnionych do jej wygrania.
     *
     * @param amount kwota żetonów w tej puli
     * @param eligiblePlayers niepasujący gracze uprawnieni do udziału w tej puli (w kolejności miejsc)
     */
    record SidePot(int amount, List<Player> eligiblePlayers) {
    }

    /**
     * Dzieli łączną pulę na pulę główną i ewentualne pule boczne, łącząc sąsiednie warstwy o identycznym
     * zbiorze uprawnionych graczy.
     *
     * @param players wszyscy gracze biorący udział w rozdaniu (w kolejności miejsc przy stole)
     * @return uporządkowana lista pul (od puli głównej po kolejne pule boczne)
     */
    static List<SidePot> calculate(List<Player> players) {
        Set<Integer> levels = new TreeSet<>();
        for (Player player : players) {
            if (player.getTotalCommitted() > 0) {
                levels.add(player.getTotalCommitted());
            }
        }

        List<SidePot> pots = new ArrayList<>();
        int prevLevel = 0;
        for (int level : levels) {
            int sliceAmount = 0;
            for (Player player : players) {
                int contribution = Math.min(player.getTotalCommitted(), level) - prevLevel;
                if (contribution > 0) {
                    sliceAmount += contribution;
                }
            }
            if (sliceAmount == 0) {
                prevLevel = level;
                continue;
            }

            List<Player> eligible = new ArrayList<>();
            for (Player player : players) {
                if (!player.isFolded() && player.getTotalCommitted() >= level) {
                    eligible.add(player);
                }
            }
            if (eligible.isEmpty()) {
                eligible = highestCommittedActivePlayers(players);
            }

            if (!pots.isEmpty() && pots.get(pots.size() - 1).eligiblePlayers().equals(eligible)) {
                SidePot last = pots.get(pots.size() - 1);
                pots.set(pots.size() - 1, new SidePot(last.amount() + sliceAmount, last.eligiblePlayers()));
            } else {
                pots.add(new SidePot(sliceAmount, List.copyOf(eligible)));
            }
            prevLevel = level;
        }
        return List.copyOf(pots);
    }

    /**
     * Oblicza łączne wypłaty dla zwycięzców na wszystkich pulach (głównej i bocznych) bez mutowania
     * obiektów {@link Player}.
     *
     * @param players wszyscy gracze w kolejności miejsc przy stole
     * @param evaluatedHands obliczone wartości rąk dla niepasujących graczy
     * @return mapa {@code playerId -> łączna wypłata} (zawiera wyłącznie graczy z wypłatą {@code > 0})
     */
    static Map<String, Integer> distribute(List<Player> players, Map<String, HandValue> evaluatedHands) {
        Map<String, Integer> accumulated = new LinkedHashMap<>();
        for (SidePot sidePot : calculate(players)) {
            HandValue best = null;
            List<Player> winners = new ArrayList<>();
            for (Player candidate : sidePot.eligiblePlayers()) {
                HandValue value = evaluatedHands.get(candidate.getId());
                if (best == null || value.compareTo(best) > 0) {
                    best = value;
                    winners.clear();
                    winners.add(candidate);
                } else if (value.compareTo(best) == 0) {
                    winners.add(candidate);
                }
            }

            int share = sidePot.amount() / winners.size();
            int remainder = sidePot.amount() % winners.size();
            for (int i = 0; i < winners.size(); i++) {
                int award = share + (i < remainder ? 1 : 0);
                if (award > 0) {
                    accumulated.merge(winners.get(i).getId(), award, Integer::sum);
                }
            }
        }

        // Zachowanie deterministycznej kolejności miejsc przy stole w mapie wypłat
        Map<String, Integer> ordered = new LinkedHashMap<>();
        for (Player player : players) {
            Integer award = accumulated.get(player.getId());
            if (award != null && award > 0) {
                ordered.put(player.getId(), award);
            }
        }
        return ordered;
    }

    private static List<Player> highestCommittedActivePlayers(List<Player> players) {
        int maxCommitted = -1;
        for (Player player : players) {
            if (!player.isFolded() && player.getTotalCommitted() > maxCommitted) {
                maxCommitted = player.getTotalCommitted();
            }
        }
        List<Player> result = new ArrayList<>();
        for (Player player : players) {
            if (!player.isFolded() && player.getTotalCommitted() == maxCommitted) {
                result.add(player);
            }
        }
        return result;
    }
}
