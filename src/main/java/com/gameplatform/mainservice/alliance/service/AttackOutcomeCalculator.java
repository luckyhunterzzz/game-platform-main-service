package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Attack;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Estimate;
import com.gameplatform.mainservice.recognition.model.Team;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

final class AttackOutcomeCalculator {
    private static final Set<String> ANONYMOUS = Set.of("unknown", "неизвестный", "неизвестно", "?", "???");
    private static final int BUDGET = 1500;
    private record Target(Team attacker, String name) {}
    private record Limits(BigDecimal average, Integer minimum, int maximum) {
        static Limits forSize(int size) {
            if (size < 1 || size > 30) return new Limits(null, null, 0);
            var average = BigDecimal.valueOf(BUDGET).divide(BigDecimal.valueOf(size), 2, RoundingMode.HALF_UP);
            int minimum = Math.ceilDiv(BUDGET * 95, size * 100);
            int maximum = average.multiply(new BigDecimal("1.05")).setScale(0, RoundingMode.CEILING).intValueExact();
            return new Limits(average, minimum, maximum);
        }
    }

    static BigDecimal average(int size) {
        return Limits.forSize(size).average();
    }

    static List<Attack> calculate(List<Attack> rows, int blue, int red, boolean newestFirst, Map<String, String> aliases) {
        var limits = Map.of(Team.BLUE, Limits.forSize(red), Team.RED, Limits.forSize(blue));
        var pending = new HashMap<Target, Integer>();
        var result = new ArrayList<>(rows);
        for (int step = 0; step < rows.size(); step++) {
            int i = newestFirst ? rows.size() - 1 - step : step;
            Attack row = rows.get(i);
            if (row.team() == null || row.score() == null || row.rightName() == null || row.rightName().isBlank()) continue;
            String name = row.team() == Team.RED ? aliases.getOrDefault(row.rightName(), row.rightName()) : row.rightName();
            var key = new Target(row.team(), name);
            boolean anonymous = ANONYMOUS.contains(name.toLowerCase(Locale.ROOT));
            Integer previous = pending.remove(key);
            if (Boolean.FALSE.equals(row.cleanup())) previous = null;
            Estimate estimate = estimate(row, limits.get(row.team()), previous, anonymous);
            if (!anonymous && Boolean.FALSE.equals(estimate.defeated())) pending.put(key, estimate.cyclePoints());
            result.set(i, new Attack(row.leftName(), row.score(), row.rightName(), row.team(), row.leftOcr(),
                    row.rightOcr(), row.leftPattern(), row.rightPattern(), row.targetDefeated(), row.cleanup(), estimate));
        }
        return result;
    }

    private static Estimate estimate(Attack row, Limits limits, Integer previous, boolean anonymous) {
        boolean pending = previous != null;
        int points = row.score() + (pending ? previous : 0);
        Boolean cleanup = row.cleanup() == null ? pending : row.cleanup();
        Boolean won = row.targetDefeated();
        Integer minimum = limits.minimum();
        if (won == null && minimum != null) {
            // A full hit after a missing kill or respawn starts a new defense.
            if (pending && row.cleanup() == null && row.score() >= minimum && points > limits.maximum() + 2) {
                cleanup = false;
                points = row.score();
            }
            if (points >= minimum) won = true;
            else if (!anonymous && (pending || !cleanup)) won = false;
        }
        if (anonymous && row.cleanup() == null && minimum != null && row.score() < minimum) cleanup = null;
        boolean review = (row.targetDefeated() == null || row.cleanup() == null) &&
                (anonymous || won == null || minimum == null || points > limits.maximum() + (Boolean.TRUE.equals(cleanup) ? 2 : 0)
                        || (points < minimum && points >= minimum - 2) || (pending && Boolean.FALSE.equals(cleanup))
                        || (Boolean.TRUE.equals(row.cleanup()) && !pending));
        return new Estimate(won, cleanup, limits.average(), points, minimum, review);
    }
}
