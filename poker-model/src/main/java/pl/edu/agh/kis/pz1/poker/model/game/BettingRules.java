package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.Objects;

/**
 * Strategia zasad licytacji (wzorzec Strategy) oddzielająca logikę stawek i limitów podbić
 * ({@link FixedLimitRules} vs {@link NoLimitRules}) od mechaniki kart i faz konkretnego wariantu gry.
 */
public interface BettingRules {

    /**
     * Wartość zwracana przez {@link #remainingRaises(int)}, gdy liczba podbić w rundzie jest nieograniczona.
     */
    int UNLIMITED_RAISES = -1;

    /**
     * Zwraca identyfikator struktury limitów realizowanej przez tę strategię.
     *
     * @return struktura limitów
     */
    BettingLimit getLimit();

    /**
     * Oblicza minimalną liczbę żetonów wymaganą na wejściu do stołu dla podanego wariantu i stawek.
     *
     * @param variant wariant pokera
     * @param ante wysokość ante
     * @param smallBet stawka bazowa ({@code smallBet} / {@code Big Blind})
     * @return minimalna liczba żetonów startowych
     */
    int minRequiredChips(PokerVariant variant, int ante, int smallBet);

    /**
     * Wyznacza początkowy minimalny zakład / krok podbicia dla nowej rundy licytacji.
     *
     * @param smallBet stawka bazowa gry
     * @param fixedLimitPhaseStep krok rundy dla trybu Fixed-Limit ({@code smallBet} lub {@code bigBet})
     * @return początkowy krok / minimalny zakład rundy
     */
    int initialRoundMinBet(int smallBet, int fixedLimitPhaseStep);

    /**
     * Waliduje i wyznacza kwotę otwierającego zakładu ({@code BET}).
     *
     * @param player aktywny gracz wykonujący zakład
     * @param minBet minimalny dozwolony zakład w bieżącej rundzie
     * @param requestedAmount opcjonalna żądana kwota (lub {@code null} dla wartości domyślnej)
     * @return zwalidowana kwota dokładana do puli
     */
    int resolveBetAmount(Player player, int minBet, Integer requestedAmount);

    /**
     * Waliduje i wyznacza docelowy poziom zakładu w rundzie dla akcji {@code RAISE} („podbij DO”).
     *
     * @param player aktywny gracz wykonujący podbicie
     * @param currentBet aktualny najwyższy zakład w rundzie
     * @param minRaiseIncrement minimalna wielkość przebicia ponad {@code currentBet}
     * @param raisesInRound liczba dotychczasowych podbić w bieżącej rundzie
     * @param requestedTarget opcjonalny docelowy zakład w rundzie (lub {@code null} dla minimalnego podbicia)
     * @return zwalidowany docelowy poziom {@code currentBet} po podbiciu
     */
    int resolveRaiseTarget(
            Player player,
            int currentBet,
            int minRaiseIncrement,
            int raisesInRound,
            Integer requestedTarget);

    /**
     * Wyznacza nowy minimalny krok podbicia po wykonanym zakładzie lub przebiciu.
     *
     * @param currentMinRaiseIncrement dotychczasowy minimalny krok podbicia
     * @param appliedIncrement wielkość właśnie wykonanego zakładu lub przebicia
     * @param fixedLimitPhaseStep krok rundy dla trybu Fixed-Limit
     * @return zaktualizowany minimalny krok podbicia
     */
    int nextMinRaiseIncrement(int currentMinRaiseIncrement, int appliedIncrement, int fixedLimitPhaseStep);

    /**
     * Zwraca liczbę pozostałych podbić w bieżącej rundzie albo {@link #UNLIMITED_RAISES}.
     *
     * @param raisesInRound dotychczasowa liczba podbić w rundzie
     * @return pozostałe podbicia lub {@code -1}
     */
    int remainingRaises(int raisesInRound);

    /**
     * Zwraca bezstanową instancję strategii odpowiadającą wskazanej strukturze limitów.
     *
     * @param limit struktura limitów
     * @return implementacja {@link BettingRules}
     */
    static BettingRules forLimit(BettingLimit limit) {
        Objects.requireNonNull(limit, "Struktura limitów nie może być null");
        return switch (limit) {
            case FIXED_LIMIT -> FixedLimitRules.INSTANCE;
            case NO_LIMIT -> NoLimitRules.INSTANCE;
        };
    }
}
