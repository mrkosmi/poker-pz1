package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.eval.HandValue;

/**
 * Niezmienne podsumowanie zakończonego rozdania.
 *
 * <p>Dla zakończenia przez pasy ({@link EndReason#FOLD}) mapy {@code evaluatedHands} i
 * {@code revealedHands} są puste — karty zwycięzcy nie są ujawniane.
 * Dla {@link EndReason#SHOWDOWN} zawierają wyłącznie karty graczy, którzy nie spasowali.
 *
 * @param reason przyczyna zakończenia rozdania
 * @param evaluatedHands obliczone wartości rąk graczy biorących udział w wyłożeniu
 * @param revealedHands ujawnione karty graczy biorących udział w wyłożeniu
 * @param payouts wypłaty żetonów z puli dla zwycięzców
 */
public record HandResult(
        EndReason reason,
        Map<String, HandValue> evaluatedHands,
        Map<String, List<Card>> revealedHands,
        Map<String, Integer> payouts) {

    /**
     * Sposób zakończenia rozdania.
     */
    public enum EndReason {
        SHOWDOWN,
        FOLD
    }

    /**
     * Tworzy niemodyfikowalne kopie wszystkich map wynikowych.
     */
    public HandResult {
        Objects.requireNonNull(reason, "Przyczyna zakończenia nie może być null");
        Objects.requireNonNull(evaluatedHands, "Mapa ocen rąk nie może być null");
        Objects.requireNonNull(revealedHands, "Mapa ujawnionych rąk nie może być null");
        Objects.requireNonNull(payouts, "Mapa wypłat nie może być null");

        evaluatedHands = Collections.unmodifiableMap(new LinkedHashMap<>(evaluatedHands));
        Map<String, List<Card>> copiedHands = new LinkedHashMap<>();
        for (Map.Entry<String, List<Card>> entry : revealedHands.entrySet()) {
            copiedHands.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        revealedHands = Collections.unmodifiableMap(copiedHands);
        payouts = Collections.unmodifiableMap(new LinkedHashMap<>(payouts));
    }
}
