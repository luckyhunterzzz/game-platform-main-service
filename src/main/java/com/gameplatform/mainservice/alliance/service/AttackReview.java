package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.model.Team;

import java.text.Normalizer;
import java.util.*;

/** Advisory matches only. Repeated attacks with the same score can be legitimate. */
public final class AttackReview {
    public record Suggestion(String name, String reason) {}
    public record Finding(int row, Suggestion left, Suggestion right, Integer savedRow, Integer earlierRow) {}
    public record Report(String revision, List<Finding> findings) {}
    private record Signature(Team team, String attacker, int score, String defender) {}

    private final Map<Team, Names> names = Map.of(Team.BLUE, new Names(), Team.RED, new Names());
    private record Pair(Signature first, Signature second) {}
    private final Map<Integer, Set<Signature>> saved = new HashMap<>();

    private static String key(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value.strip(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    void learn(Team team, String name, String ocr, String pattern) {
        names.get(team).learn(name, ocr, pattern);
    }

    void remember(AttackRow row, int index) {
        Signature signature = signature(row, null, null);
        if (signature != null) saved.computeIfAbsent(index, ignored -> new HashSet<>()).add(signature);
    }

    private static Signature signature(AttackRow row, Suggestion left, Suggestion right) {
        String attacker = key(left == null ? row.leftName() : left.name());
        String defender = key(right == null ? row.rightName() : right.name());
        if (attacker.isEmpty() || defender.isEmpty() || row.score() == null || row.team() == null) return null;
        return new Signature(row.team(), attacker, row.score(), defender);
    }

    Report review(String revision, List<AttackRow> rows, boolean suggest) {
        Map<Pair, Integer> history = new HashMap<>();
        saved.forEach((index, variants) -> {
            for (var first : variants) {
                for (var second : saved.getOrDefault(index + 1, Set.of())) {
                    history.merge(new Pair(first, second), index, Math::min);
                }
            }
        });
        Map<Pair, Integer> seen = new HashMap<>();
        Integer[] matches = new Integer[rows.size()];
        Integer[] earlier = new Integer[rows.size()];
        Suggestion[] left = new Suggestion[rows.size()];
        Suggestion[] right = new Suggestion[rows.size()];
        Signature previous = null;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (suggest && row.team() != null) {
                left[i] = names.get(row.team()).suggest(row.leftName(), row.leftPattern());
                right[i] = names.get(row.team().opposite()).suggest(row.rightName(), row.rightPattern());
            }
            Signature current = signature(row, reliable(left[i]), reliable(right[i]));
            if (previous != null && current != null) {
                var pair = new Pair(previous, current);
                Integer match = history.get(pair);
                if (match != null) {
                    if (matches[i - 1] == null) matches[i - 1] = match;
                    matches[i] = match + 1;
                }
                Integer prior = seen.putIfAbsent(pair, i - 1);
                if (prior != null && prior + 1 < i - 1) {
                    if (earlier[i - 1] == null) earlier[i - 1] = prior;
                    earlier[i] = prior + 1;
                }
            }
            previous = current;
        }
        List<Finding> findings = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            if (left[i] != null || right[i] != null || matches[i] != null || earlier[i] != null) {
                findings.add(new Finding(i, left[i], right[i], matches[i], earlier[i]));
            }
        }
        return new Report(revision, findings);
    }

    private static Suggestion reliable(Suggestion suggestion) {
        return suggestion != null && !"SIMILAR".equals(suggestion.reason()) ? suggestion : null;
    }

    private static class Names {
        private final Map<String, String> known = new HashMap<>();
        private final Map<String, String> aliases = new HashMap<>();
        private final Map<String, String> patterns = new HashMap<>();

        private static void add(Map<String, String> index, String key, String name) {
            if (key == null || key.isBlank()) return;
            index.merge(key, name, (old, next) -> old.equals(next) ? old : "");
        }

        void learn(String name, String ocr, String pattern) {
            add(known, key(name), name);
            add(aliases, key(ocr), name);
            add(patterns, pattern, name);
        }

        Suggestion suggest(String input, String pattern) {
            String text = key(input);
            String exact = known.get(text);
            if (exact != null) return exact.isEmpty() || exact.equals(input) ? null : new Suggestion(exact, "NAME");
            String image = patterns.get(pattern);
            String alias = aliases.get(text);
            if (image != null && !image.isEmpty()) {
                if (alias != null && !alias.isEmpty() && !alias.equals(image)) return null;
                return new Suggestion(image, "PATTERN");
            }
            if (alias != null) return alias.isEmpty() ? null : new Suggestion(alias, "PREVIOUS_CORRECTION");
            if (text.length() < 5 || text.length() > 128) return null;
            String candidate = null;
            for (var entry : known.entrySet()) {
                if (!oneEdit(text, entry.getKey())) continue;
                if (candidate != null || entry.getValue().isEmpty()) return null;
                candidate = entry.getValue();
            }
            return candidate == null ? null : new Suggestion(candidate, "SIMILAR");
        }

        private static boolean oneEdit(String a, String b) {
            if (a.length() > b.length()) return oneEdit(b, a);
            if (b.length() - a.length() > 1) return false;
            int i = 0;
            while (i < a.length() && a.charAt(i) == b.charAt(i)) i++;
            if (i == a.length()) return b.length() > i;
            int rest = i + (a.length() == b.length() ? 1 : 0);
            return a.regionMatches(rest, b, i + 1, a.length() - rest);
        }
    }
}
