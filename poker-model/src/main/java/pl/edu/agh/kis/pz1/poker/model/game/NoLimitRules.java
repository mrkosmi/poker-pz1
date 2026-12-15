package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Strategia licytacji {@link BettingLimit#NO_LIMIT}: brak limitu liczby podbić,
 * dowolne zakłady od {@code minBet} / {@code currentBet + minRaise} aż po cały stack ({@code all-in}),
 * w tym dopuszczalny skrócony {@code all-in} poniżej minimalnego kroku.
 */
final class NoLimitRules implements BettingRules {

    static final NoLimitRules INSTANCE = new NoLimitRules();

    private NoLimitRules() {
    }

    @Override
    public BettingLimit getLimit() {
        return BettingLimit.NO_LIMIT;
    }

    @Override
    public int minRequiredChips(PokerVariant variant, int ante, int smallBet) {
        return ante + smallBet;
    }

    @Override
    public int initialRoundMinBet(int smallBet, int fixedLimitPhaseStep) {
        return smallBet;
    }

    @Override
    public int resolveBetAmount(Player player, int minBet, Integer requestedAmount) {
        int available = player.getChips();
        int amount = requestedAmount != null ? requestedAmount : Math.min(minBet, available);
        if (amount <= 0) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Kwota zakładu musi być dodatnia, podano: " + amount);
        }
        if (amount > available) {
            throw new PokerException(ErrorCode.INSUFFICIENT_CHIPS,
                    "Brak żetonów na zakład " + amount + " (dostępne: " + available + ")");
        }
        if (amount < minBet && amount < available) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Minimalny zakład wynosi " + minBet + " (lub all-in za " + available + ")");
        }
        return amount;
    }

    @Override
    public int resolveRaiseTarget(
            Player player,
            int currentBet,
            int minRaiseIncrement,
            int raisesInRound,
            Integer requestedTarget) {
        int maxTarget = player.getCurrentRoundBet() + player.getChips();
        if (maxTarget <= currentBet) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Niewystarczająca liczba żetonów na podbicie ponad " + currentBet + " — użyj CALL");
        }
        int minTarget = currentBet + minRaiseIncrement;
        int target = requestedTarget != null ? requestedTarget : Math.min(minTarget, maxTarget);
        if (target <= currentBet) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Docelowa kwota podbicia musi być większa niż aktualny zakład (" + currentBet + ")");
        }
        if (target > maxTarget) {
            throw new PokerException(ErrorCode.INSUFFICIENT_CHIPS,
                    "Brak żetonów na podbicie do " + target + " (maksymalnie all-in do " + maxTarget + ")");
        }
        if (target < minTarget && target < maxTarget) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Minimalne podbicie wynosi do " + minTarget + " (lub all-in do " + maxTarget + ")");
        }
        return target;
    }

    @Override
    public int nextMinRaiseIncrement(int currentMinRaise, int appliedIncrement, int fixedLimitPhaseStep) {
        return Math.max(currentMinRaise, appliedIncrement);
    }

    @Override
    public int remainingRaises(int raisesInRound) {
        return UNLIMITED_RAISES;
    }
}
