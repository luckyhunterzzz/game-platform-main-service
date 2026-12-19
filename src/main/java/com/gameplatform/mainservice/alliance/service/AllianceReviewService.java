package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.dto.AllianceHistory;
import com.gameplatform.mainservice.alliance.dto.AttackPreview;
import com.gameplatform.mainservice.recognition.dto.response.AttackRow;
import com.gameplatform.mainservice.recognition.model.Team;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AllianceReviewService {
    private final AllianceAccessService access;
    private final AllianceAttackService attacks;
    private final JdbcTemplate jdbc;

    public record Alias(@NotBlank @Size(max = 128) String alias,
                        @NotBlank @Size(max = 128) String canonicalName) {}

    public record AliasBatch(@NotBlank @Size(max = 128) String canonicalName,
                             @jakarta.validation.constraints.NotEmpty
                             List<@NotBlank @Size(max = 128) String> aliases) {}

    @Transactional
    public void addAliases(UUID id, UUID user, AliasBatch input) {
        access.lock(id);
        access.requireManager(id, user);
        String to = input.canonicalName().strip();
        var variants = input.aliases().stream().map(String::strip).collect(Collectors.toSet());
        var existing = aliases(id, user).stream().collect(Collectors.toMap(Alias::alias, Alias::canonicalName));
        if (variants.contains(to) || existing.containsKey(to)) throw new IllegalArgumentException("Invalid primary name");
        variants.removeIf(name -> to.equals(existing.get(name)));
        if (variants.isEmpty()) return;
        var names = jdbc.queryForList("""
                SELECT DISTINCT nickname FROM alliance.player_activity WHERE alliance_id = ? AND team = 'BLUE'
                """, String.class, id);
        if (!names.contains(to) || !names.containsAll(variants)) {
            throw new IllegalArgumentException("Select existing blue players");
        }
        for (String from : variants) {
            // Flatten the entire selected group so lookup always needs one join.
            jdbc.update("UPDATE alliance.player_aliases SET canonical_name = ? WHERE alliance_id = ? AND canonical_name = ?",
                    to, id, from);
            jdbc.update("INSERT INTO alliance.player_aliases (alliance_id, alias, canonical_name) VALUES (?, ?, ?)",
                    id, from, to);
        }
    }

    @Transactional(readOnly = true)
    public List<Alias> aliases(UUID id, UUID user) {
        access.member(id, user);
        return jdbc.query("SELECT alias, canonical_name FROM alliance.player_aliases WHERE alliance_id = ? ORDER BY alias",
                (rs, i) -> new Alias(rs.getString(1), rs.getString(2)), id);
    }

    @Transactional
    public void addAlias(UUID id, UUID user, Alias input) {
        access.lock(id);
        access.requireManager(id, user);
        String from = input.alias().strip();
        String to = input.canonicalName().strip();
        if (from.equals(to) || from.indexOf(0) >= 0 || to.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Invalid nickname pair");
        }
        for (Alias item : aliases(id, user)) {
            if (item.alias().equals(from) && item.canonicalName().equals(to)) return;
            if (item.alias().equals(from) || item.alias().equals(to) || item.canonicalName().equals(from)) {
                throw new IllegalArgumentException("Remove conflicting aliases before merging players");
            }
        }
        Integer count = jdbc.queryForObject("""
                SELECT count(DISTINCT nickname) FROM alliance.player_activity
                WHERE alliance_id = ? AND team = 'BLUE' AND nickname IN (?, ?)
                """, Integer.class, id, from, to);
        if (count == null || count != 2) throw new IllegalArgumentException("Select two existing blue players");
        jdbc.update("INSERT INTO alliance.player_aliases (alliance_id, alias, canonical_name) VALUES (?, ?, ?)",
                id, from, to);
    }

    @Transactional
    public void removeAlias(UUID id, UUID user, String alias) {
        access.lock(id);
        access.requireManager(id, user);
        if (alias.isBlank() || alias.length() > 128 || alias.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Invalid alias");
        }
        jdbc.update("DELETE FROM alliance.player_aliases WHERE alliance_id = ? AND alias = ?", id, alias.strip());
    }

    public static AttackPreview scanPreview(List<AttackRow> rows, AttackReview.Report report, Boolean newest, boolean prepend) {
        var findings = report.findings().stream().collect(Collectors.toMap(AttackReview.Finding::row, f -> f));
        var drafts = new java.util.ArrayList<AttackPreview.Draft>();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            var finding = findings.get(i);
            String left = resolve(row.leftName(), row.team() == Team.RED, finding == null ? null : finding.left());
            String right = resolve(row.rightName(), row.team() == Team.BLUE, finding == null ? null : finding.right());
            drafts.add(new AttackPreview.Draft(left, row.score(), right, row.team(), null, null));
        }
        return new AttackPreview(report.revision(), drafts, newest, prepend, false);
    }

    private static String resolve(String raw, boolean opponent, AttackReview.Suggestion suggestion) {
        if (suggestion != null && !"SIMILAR".equals(suggestion.reason())) return suggestion.name();
        return opponent && (raw == null || raw.isBlank()) ? "UNKNOWN" : raw;
    }

    public static List<AttackRow> rows(AllianceHistory history) {
        return history.attacks().stream().map(a -> new AttackRow(a.leftName(), a.score(), a.rightName(),
                a.team(), a.leftPattern(), a.rightPattern())).toList();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AttackReview.Report existing(UUID id, UUID warId, UUID user) {
        var history = attacks.history(id, warId, user);
        Map<String, String> merged = aliases(id, user).stream().collect(Collectors.toMap(Alias::alias, Alias::canonicalName));
        var saved = rows(history).stream().map(row -> new AttackRow(
                row.team() == Team.BLUE ? merged.getOrDefault(row.leftName(), row.leftName()) : row.leftName(),
                row.score(),
                row.team() == Team.RED ? merged.getOrDefault(row.rightName(), row.rightName()) : row.rightName(),
                row.team(), null, null)).toList();
        return new AttackReview().review(history.revision(), saved, false);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AttackReview.Report incoming(UUID id, UUID warId, UUID user, List<AttackRow> rows) {
        access.requireManager(id, user);
        String revision = Long.toString(attacks.revision(id, warId));
        var review = new AttackReview();
        Map<String, String> merged = aliases(id, user).stream().collect(Collectors.toMap(Alias::alias, Alias::canonicalName));
        merged.forEach((alias, name) -> review.learn(Team.BLUE, name, alias, null));
        // Keep only blue examples from previous wars. Never train on a different opponent.
        jdbc.query("""
                SELECT DISTINCT CASE WHEN a.attacking_team = 'BLUE' THEN a.attacker ELSE a.defender END AS nickname
                FROM alliance.wars w JOIN alliance.war_attacks a ON a.war_id = w.id
                WHERE w.alliance_id = ? AND w.id <> ?
                """, rs -> {
            String name = rs.getString("nickname");
            review.learn(Team.BLUE, merged.getOrDefault(name, name), null, null);
        }, id, warId);
        jdbc.query("SELECT attacking_team, attacker, defender, score, position_index FROM alliance.war_attacks WHERE war_id = ? ORDER BY position_index", rs -> {
            Team team = Team.valueOf(rs.getString("attacking_team"));
            String left = rs.getString("attacker");
            String right = rs.getString("defender");
            String canonical = merged.get(team == Team.BLUE ? left : right);
            review.remember(new AttackRow(left, rs.getInt("score"), right, team, null, null),
                    rs.getInt("position_index"));
            if (canonical != null) {
                if (team == Team.BLUE) left = canonical;
                else right = canonical;
                review.remember(new AttackRow(left, rs.getInt("score"), right, team, null, null),
                        rs.getInt("position_index"));
            }
            review.learn(team, left, null, null);
            review.learn(team.opposite(), right, null, null);
        }, warId);
        return review.review(revision, rows, true);
    }
}
