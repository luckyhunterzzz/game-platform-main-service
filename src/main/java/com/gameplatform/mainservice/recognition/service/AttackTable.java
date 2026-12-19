package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.recognition.service.PositionedTesseract.Word;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Pattern;

final class AttackTable {
    private static final Pattern SCORE = Pattern.compile("[0-9]{1,3}|1[0-4][0-9]{2}|1500");
    private static final int MIN_CONFIDENCE = 40;

    private AttackTable() {}

    static List<AttackRow> from(List<Word> words, BufferedImage image) {
        return from(words, image, null);
    }

    static List<AttackRow> from(List<Word> words, BufferedImage image, ScoreReader fallback) {
        if (words.isEmpty()) return List.of();
        int width = image.getWidth();

        // A manual crop may have unequal margins. Locate the column of short numbers first.
        var numbers = words.stream()
                .filter(w -> Math.abs(w.x() - width / 2) <= width / 5)
                .filter(w -> SCORE.matcher(w.text()).matches())
                .sorted(Comparator.comparingInt(Word::x))
                .toList();
        int center = numbers.isEmpty() ? width / 2 : numbers.get(numbers.size() / 2).x();
        var sample = numbers.isEmpty() ? words : numbers;
        int[] heights = sample.stream().mapToInt(Word::height).sorted().toArray();
        int height = heights[heights.length / 2];

        // Start at score baselines, then add rows where only the names were detected.
        var lines = new TreeMap<Integer, Line>();
        var ordered = words.stream().sorted(Comparator.comparingInt(Word::y)).toList();
        for (Word word : ordered) {
            if (Math.abs(word.x() - center) < height && SCORE.matcher(word.text()).matches()) {
                lineAt(lines, word.y(), height).anchor = true;
            }
        }
        for (Word word : ordered) {
            if (word.height() > 2 * height) continue;
            var line = lineAt(lines, word.y(), height);
            if (word.right() <= center - height) {
                line.left.add(word);
            } else if (word.left() >= center + height) {
                line.right.add(word);
            } else {
                line.middle.add(word);
            }
        }

        // Ignore separate UI blocks above or below the attack list on uncropped screenshots.
        var anchors = lines.entrySet().stream().filter(e -> e.getValue().anchor).toList();
        if (!anchors.isEmpty()) {
            int first = anchors.get(0).getKey();
            int last = anchors.get(anchors.size() - 1).getKey();
            while (lines.lowerKey(first) != null && first - lines.lowerKey(first) <= height * 2.6) {
                first = lines.lowerKey(first);
            }
            while (lines.higherKey(last) != null && lines.higherKey(last) - last <= height * 2.6) {
                last = lines.higherKey(last);
            }
            return rows(lines.subMap(first, true, last, true), height, image, center, fallback);
        }
        return rows(lines, height, image, center, fallback);
    }

    private static Line lineAt(TreeMap<Integer, Line> lines, int y, int height) {
        var above = lines.floorEntry(y);
        var below = lines.ceilingEntry(y);
        var closest = above == null || (below != null && below.getKey() - y < y - above.getKey()) ? below : above;
        if (closest != null && Math.abs(closest.getKey() - y) <= height * 0.75) return closest.getValue();
        return lines.computeIfAbsent(y, ignored -> new Line());
    }

    private static List<AttackRow> rows(java.util.Map<Integer, Line> lines, int height, BufferedImage image,
                                        int center, ScoreReader fallback) {
        List<AttackRow> rows = new ArrayList<>();
        for (var entry : lines.entrySet()) {
            var line = entry.getValue();
            if (!line.anchor && line.left.isEmpty() && line.right.isEmpty()) continue;
            Integer score = null;
            if (line.middle.size() == 1) {
                Word word = line.middle.get(0);
                if (word.confidence() >= MIN_CONFIDENCE && SCORE.matcher(word.text()).matches()) {
                    score = Integer.valueOf(word.text());
                }
            }
            if (score == null && fallback != null && (!line.middle.isEmpty() ||
                    (!line.left.isEmpty() && !line.right.isEmpty()))) {
                score = fallback.read(image, center, entry.getKey(), height);
            }
            var left = TextPixels.read(image, line.left);
            var right = TextPixels.read(image, line.right);
            var middle = TextPixels.read(image, line.middle);
            // The score and attacker share a color. The defender belongs to the opposite team.
            Team team = attacker(left.team(), middle.team(), right.team());
            rows.add(new AttackRow(name(line.left, height), score, name(line.right, height),
                    team, left.pattern(), right.pattern()));
        }
        return rows;
    }

    private static Team attacker(Team left, Team middle, Team right) {
        if (left != null && middle != null && left != middle) return null;
        Team team = left != null ? left : middle;
        if (right == null) return team;
        return team == right ? null : right.opposite();
    }

    private static String name(List<Word> words, int height) {
        if (words.isEmpty()) return null;
        words.sort(Comparator.comparingInt(Word::left));
        StringBuilder name = new StringBuilder();
        Word previous = null;
        for (Word word : words) {
            if (word.confidence() < MIN_CONFIDENCE) return null;
            if (previous != null) {
                int gap = word.left() - previous.right();
                if (gap > height || gap < -height / 2) return null;
                if (gap > height * 0.3) name.append(' ');
            }
            name.append(word.text());
            previous = word;
        }
        return name.toString().codePoints().anyMatch(Character::isLetterOrDigit) ? name.toString() : null;
    }

    private static final class Line {
        boolean anchor;
        final List<Word> left = new ArrayList<>();
        final List<Word> middle = new ArrayList<>();
        final List<Word> right = new ArrayList<>();
    }
}
