package pl.edu.agh.kis.pz1.poker.model.game;

import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Strategia licytacji {@link BettingLimit#FIXED_LIMIT}: stałe kroki {@code smallBet}/{@code bigBet},
 * limit 3 podbić w rundzie oraz minimalne żetony startowe pokrywające maksymalny koszt całego rozdania.
 */
final class FixedLimitRules implements BettingRules {

    static final FixedLimitRules INSTANCE = new FixedLimitRules();

    private FixedLimitRules() {
    }

    @Override
    public BettingLimit getLimit() {
        return BettingLimit.FIXED_LIMIT;
    }

    @Override
    public int minRequiredChips(PokerVariant variant, int ante, int smallBet) {
        int bigBet = 2 * smallBet;
        if (variant == PokerVariant.TEXAS_HOLDEM) {
            return ante + 2 * GameConfig.MAX_BETS_PER_ROUND * (smallBet + bigBet);
        }
        return ante + GameConfig.MAX_BETS_PER_ROUND * (smallBet + bigBet);
    }

    @Override
    public int initialRoundMinBet(int smallBet, int fixedLimitPhaseStep) {
        return fixedLimitPhaseStep;
    }

    @Override
    public int resolveBetAmount(Player player, int minBet, Integer requestedAmount) {
        if (requestedAmount != null) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "W trybie Fixed-Limit kwota zakładu jest stała — pomiń parametr AMOUNT");
        }
        return minBet;
    }

    @Override
    public int resolveRaiseTarget(
            Player player,
            int currentBet,
            int minRaiseIncrement,
            int raisesInRound,
            Integer requestedTarget) {
        if (requestedTarget != null) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "W trybie Fixed-Limit kwota podbicia jest stała — pomiń parametr AMOUNT");
        }
        if (raisesInRound >= GameConfig.MAX_RAISES_PER_ROUND) {
            throw new PokerException(ErrorCode.INVALID_MOVE,
                    "Osiągnięto limit " + GameConfig.MAX_RAISES_PER_ROUND + " podbić w tej rundzie");
        }
        return currentBet + minRaiseIncrement;
    }

    @Override
    public int nextMinRaiseIncrement(int currentMinRaise, int appliedIncrement, int fixedLimitPhaseStep) {
        return fixedLimitPhaseStep;
    }

    @Override
    public int remainingRaises(int raisesInRound) {
        return GameConfig.MAX_RAISES_PER_ROUND - raisesInRound;
    }
}
