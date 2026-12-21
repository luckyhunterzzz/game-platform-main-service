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
    private static final int TOLERANCE_PERCENT = 7;
    private record Target(Team attacker, String name) {}
    private record Limits(BigDecimal average, Integer minimum, int maximum) {
        Limits personal(int points) {
            return new Limits(BigDecimal.valueOf(points), points, points + 1);
        }
        static Limits forSize(int size) {
            if (size < 1 || size > 30) return new Limits(null, null, 0);
            var average = BigDecimal.valueOf(BUDGET).divide(BigDecimal.valueOf(size), 2, RoundingMode.HALF_UP);
            int minimum = Math.ceilDiv(BUDGET * (100 - TOLERANCE_PERCENT), size * 100);
            int maximum = Math.ceilDiv(BUDGET * (100 + TOLERANCE_PERCENT), size * 100);
            return new Limits(average, minimum, maximum);
        }
    }

    static BigDecimal average(int size) {
        return Limits.forSize(size).average();
    }

    static List<Attack> calculate(List<Attack> rows, int blue, int red, boolean newestFirst, Map<String, String> aliases) {
        var limits = Map.of(Team.BLUE, Limits.forSize(red), Team.RED, Limits.forSize(blue));
        var pending = new HashMap<Target, Integer>();
        var observed = new HashMap<Target, List<Attack>>();
        for (Attack row : newestFirst ? rows.reversed() : rows) {
            if (row.team() == null || row.score() == null || row.rightName() == null || row.rightName().isBlank()) continue;
            var key = target(row, aliases);
            if (!ANONYMOUS.contains(key.name().toLowerCase(Locale.ROOT)))
                observed.computeIfAbsent(key, ignored -> new ArrayList<>()).add(row);
        }
        var personal = new HashMap<Target,Limits>();
        observed.forEach((key, history) -> personal.put(key, infer(history, limits.get(key.attacker()))));
        var result = new ArrayList<>(rows);
        for (int step = 0; step < rows.size(); step++) {
            int i = newestFirst ? rows.size() - 1 - step : step;
            Attack row = rows.get(i);
            if (row.team() == null || row.score() == null || row.rightName() == null || row.rightName().isBlank()) continue;
            var key = target(row, aliases);
            boolean anonymous = ANONYMOUS.contains(key.name().toLowerCase(Locale.ROOT));
            Integer previous = pending.remove(key);
            if (Boolean.FALSE.equals(row.cleanup())) previous = null;
            var baseline = limits.get(row.team());
            Estimate estimate = estimate(row, anonymous ? baseline : personal.getOrDefault(key,baseline), previous, anonymous);
            if (!anonymous && Boolean.FALSE.equals(estimate.defeated())) pending.put(key, estimate.cyclePoints());
            result.set(i, new Attack(row.leftName(), row.score(), row.rightName(), row.team(), row.leftOcr(),
                    row.rightOcr(), row.leftPattern(), row.rightPattern(), row.targetDefeated(), row.cleanup(), estimate));
        }
        return result;
    }

    // Test a defense value against the entire chronological sequence, including split kills.
    // The alliance-wide threshold is only a fallback, not a filter for successful attacks.
    private static Limits infer(List<Attack> history, Limits baseline) {
        if (baseline.average() == null) return baseline;
        var candidates = new HashSet<Integer>();
        var confirmed = new HashSet<Integer>();
        double average = baseline.average().doubleValue();
        for (var hit : history) {
            if (Boolean.TRUE.equals(hit.cleanup()) || Boolean.FALSE.equals(hit.targetDefeated())) continue;
            int score = hit.score();
            if (score < average * .80 || score > average * 1.20) continue;
            if (Boolean.TRUE.equals(hit.targetDefeated()) && Boolean.FALSE.equals(hit.cleanup())) confirmed.add(score);
            candidates.add(score);
        }
        if (confirmed.size() == 1) return baseline.personal(confirmed.iterator().next());
        if (confirmed.size() > 1) return baseline;

        // Check repeated near-full hits followed by small cleanups before applying the wider fallback.
        for (int i = 1; i < history.size(); i++) {
            var first = history.get(i-1);
            var second = history.get(i);
            if (Boolean.TRUE.equals(first.targetDefeated()) || Boolean.FALSE.equals(second.cleanup())) continue;
            int sum = first.score() + second.score();
            if (first.score() >= baseline.minimum() && second.score() > 0 && sum <= baseline.maximum())
                candidates.add(sum);
        }

        Limits winner = baseline;
        int best = 0;
        for (int value : candidates) {
            int points = 0, shots = 0, finishes = 0, conflicts = 0;
            boolean pending = false;
            for (var hit : history) {
                if (Boolean.FALSE.equals(hit.cleanup())) {
                    points = 0;
                    pending = false;
                }
                boolean cleanup = hit.cleanup() == null ? pending : hit.cleanup();
                points += hit.score();
                if (Boolean.FALSE.equals(hit.targetDefeated()) || (hit.targetDefeated() == null && points < value)) {
                    pending = true;
                    continue;
                }
                if (!cleanup && points == value) shots++;
                else if (pending && points >= value && points <= value + 2) finishes++;
                else conflicts++;
                pending = false;
                points = 0;
            }
            if (shots + finishes < 2 || shots + finishes <= conflicts) continue;
            int support = shots + finishes - conflicts;
            if (support > best) winner = baseline.personal(value);
            else if (support == best) winner = baseline;
            best = Math.max(best, support);
        }
        return winner;
    }

    private static Target target(Attack row, Map<String,String> aliases) {
        return new Target(row.team(), row.team() == Team.RED
                ? aliases.getOrDefault(row.rightName(),row.rightName()) : row.rightName());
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
