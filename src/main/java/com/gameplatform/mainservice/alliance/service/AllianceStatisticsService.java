package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Attack;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AllianceStatisticsService {
    private final AllianceAccessService access;
    private final AllianceAttackService attacks;
    private final NamedParameterJdbcTemplate jdbc;

    public record AccountCount(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 128) String name,
                               @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(30) int accounts) {}
    public record RosterEntry(String name, int accounts, int attacks, int limit, List<String> aliases) {}

    public List<RosterEntry> roster(UUID id, UUID user, UUID warId) {
        access.member(id, user);
        attacks.revision(id, warId);
        var aliases = new java.util.HashMap<String, List<String>>();
        jdbc.query("SELECT canonical_name, alias FROM alliance.player_aliases WHERE alliance_id = :id",
                java.util.Map.of("id", id), rs -> {
                    aliases.computeIfAbsent(rs.getString(1), ignored -> new java.util.ArrayList<>()).add(rs.getString(2));
                });
        return jdbc.query("""
                SELECT p.nickname, coalesce(c.accounts, 1) AS accounts,
                       count(*) FILTER (WHERE p.war_id = :war AND p.attacking) AS hits
                FROM (
                    SELECT nickname, war_id, attacking, war_date
                    FROM alliance.player_activity WHERE alliance_id = :id AND team = 'BLUE'
                    UNION ALL
                    SELECT coalesce(a.canonical_name, m.nickname), NULL, false, NULL
                    FROM alliance.alliance_members m
                    LEFT JOIN alliance.player_aliases a ON a.alliance_id = m.alliance_id AND a.alias = m.nickname
                    WHERE m.alliance_id = :id AND nullif(trim(m.nickname), '') IS NOT NULL
                ) p
                LEFT JOIN alliance.war_account_counts c ON c.war_id = :war AND c.nickname = p.nickname
                GROUP BY p.nickname, c.accounts
                ORDER BY bool_or(p.war_id = :war) DESC NULLS LAST, max(p.war_date) DESC NULLS LAST, p.nickname
                """, java.util.Map.of("id", id, "war", warId), (rs, i) -> {
            int accounts = rs.getInt("accounts");
            String name = rs.getString("nickname");
            return new RosterEntry(name, accounts, rs.getInt("hits"), accounts * 6, aliases.getOrDefault(name, List.of()));
        });
    }

    @Transactional
    public void setAccounts(UUID id, UUID user, UUID warId, AccountCount input) {
        access.lock(id);
        access.requireManager(id, user);
        if (input.name().indexOf(0) >= 0) throw new IllegalArgumentException("Invalid nickname");
        int changed = jdbc.update("""
                INSERT INTO alliance.war_account_counts (war_id, nickname, accounts)
                SELECT w.id, :name, :accounts FROM alliance.wars w
                WHERE w.id = :war AND w.alliance_id = :id AND w.team_size >= :accounts
                  AND EXISTS (SELECT 1 FROM alliance.player_activity p
                              WHERE p.war_id = w.id AND p.team = 'BLUE' AND p.nickname = :name)
                ON CONFLICT (war_id, nickname) DO UPDATE SET accounts = excluded.accounts
                """, java.util.Map.of("war", warId, "id", id, "name", input.name(), "accounts", input.accounts()));
        if (changed != 1) throw new IllegalArgumentException("Invalid player or account count for this war");
    }

    public record Metrics(long wars, long attacks, long points, long defenses, long pointsConceded,
                          long wins, long failures, long unknown, long oneShots, long cleanups,
                          long failedCleanups, long failedFullAttacks, BigDecimal successPercent,
                          LocalDate lastWar, long needsReview, BigDecimal averagePoints, long shotsTaken,
                          long shotsStopped, long cleanupsTaken, long cleanupsStopped, BigDecimal resistance,
                          BigDecimal hitsPerKill) {}
    public record Player(String name, Metrics metrics) {}
    public record Statistics(Team team, long warsCreated, Metrics totals, List<Player> players) {}

    public Statistics statistics(UUID id, UUID user, UUID warId, Team team,
                                 com.gameplatform.mainservice.alliance.entity.WarMode mode) {
        access.member(id, user);
        if (warId != null) attacks.revision(id, warId);
        return calculate(id, warId, team, mode);
    }

    Statistics calculate(UUID id, UUID warId, Team team, com.gameplatform.mainservice.alliance.entity.WarMode mode) {
        if (team == Team.RED && warId == null) throw new IllegalArgumentException("Select a war for red team stats");
        var params = new MapSqlParameterSource("id", id).addValue("war", warId);
        if (mode != null) params.addValue("mode", mode.name());
        var aliases = attacks.aliases(id);
        var players = new HashMap<String, Counter>();
        var totals = new Counter();
        String sql = """
                SELECT w.id, w.war_date, w.team_size, w.opponent_size, w.newest_first,
                       a.position_index, a.attacker, a.score, a.defender, a.attacking_team, a.target_defeated, a.cleanup
                FROM alliance.wars w LEFT JOIN alliance.war_attacks a ON a.war_id = w.id
                WHERE w.alliance_id = :id
                """ + (warId == null ? "" : " AND w.id = :war ") + (mode == null ? "" : " AND w.mode = :mode ")
                + " ORDER BY w.id, a.position_index";
        return jdbc.query(sql, params, rs -> {
            long created = 0;
            boolean more = rs.next();
            while (more) {
                created++;
                UUID current = rs.getObject("id", UUID.class);
                LocalDate date = rs.getObject("war_date", LocalDate.class);
                int blue = rs.getInt("team_size"), red = rs.getInt("opponent_size");
                boolean newest = rs.getBoolean("newest_first");
                var rows = new ArrayList<Attack>();
                do {
                    if (rs.getObject("position_index") != null) rows.add(AllianceAttackService.readAttack(rs));
                    more = rs.next();
                } while (more && current.equals(rs.getObject("id", UUID.class)));
                var evaluated = AttackOutcomeCalculator.calculate(rows, blue, red, newest, aliases);
                var chains = new HashMap<String,Integer>();
                for (Attack row : newest ? evaluated.reversed() : evaluated) {
                    boolean attacking = row.team() == team;
                    String name = attacking ? row.leftName() : row.rightName();
                    if (team == Team.BLUE) name = aliases.getOrDefault(name, name);
                    var player = players.computeIfAbsent(name, ignored -> new Counter());
                    totals.add(current, date, row, attacking);
                    player.add(current, date, row, attacking);
                    if (!attacking) {
                        Integer prior = chains.remove(name);
                        int length = switch (row.outcome()) {
                            case FAIL_FULL_ATTACK, SUCCESS_ONE_SHOT -> 1;
                            case FAIL_CLEANUP, SUCCESS_CLEANUP -> prior == null ? 0 : prior + 1;
                            default -> 0;
                        };
                        if (length > 0 && Boolean.TRUE.equals(row.estimate().defeated())) {
                            totals.completed(length);
                            player.completed(length);
                        } else if (length > 0) chains.put(name, length);
                    }
                }
            }
            var ordered = players.entrySet().stream().map(e -> new Player(e.getKey(), e.getValue().metrics()))
                    .sorted(Comparator.comparingLong((Player p) -> p.metrics().points())
                            .thenComparingLong(p -> p.metrics().wins()).reversed().thenComparing(Player::name))
                    .toList();
            return new Statistics(team, created, totals.metrics(), ordered);
        });
    }

    static final class Counter {
        private UUID lastId;
        private LocalDate lastWar;
        private long shotsTaken, shotsStopped, cleanupsTaken, cleanupsStopped, completedHits, kills;

        void completed(int hits) {
            completedHits += hits;
            kills++;
        }

        private static BigDecimal ratio(long amount, long count) {
            return count == 0 ? null : BigDecimal.valueOf(amount)
                    .divide(BigDecimal.valueOf(count), 2, java.math.RoundingMode.HALF_UP);
        }
        private long wars, attacks, points, defenses, conceded, wins, failures, shots, cleanups, failedCleanups, failedFull, review;

        void add(UUID id, LocalDate date, Attack row, boolean attacking) {
            // Rows arrive grouped by war, including wars on the same date.
            if (!id.equals(lastId)) {
                wars++;
                lastId = id;
                if (lastWar == null || date.isAfter(lastWar)) lastWar = date;
            }
            if (!attacking) {
                defenses++;
                conceded += row.score();
                switch (row.outcome()) {
                    case SUCCESS_ONE_SHOT -> shotsTaken++;
                    case FAIL_FULL_ATTACK -> shotsStopped++;
                    case SUCCESS_CLEANUP -> cleanupsTaken++;
                    case FAIL_CLEANUP -> cleanupsStopped++;
                    default -> { }
                }
                return;
            }
            attacks++;
            points += row.score();
            if (row.estimate().needsReview()) review++;
            switch (row.outcome()) {
                case SUCCESS_ONE_SHOT -> { wins++; shots++; }
                case SUCCESS_CLEANUP -> { wins++; cleanups++; }
                case SUCCESS -> wins++;
                case FAIL_FULL_ATTACK -> { failures++; failedFull++; }
                case FAIL_CLEANUP -> { failures++; failedCleanups++; }
                case FAIL -> failures++;
                case UNKNOWN -> { }
            }
        }

        Metrics metrics() {
            long known = wins + failures;
            BigDecimal percent = known == 0 ? null : BigDecimal.valueOf(wins * 100)
                    .divide(BigDecimal.valueOf(known), 2, java.math.RoundingMode.HALF_UP);
            return new Metrics(wars, attacks, points, defenses, conceded, wins, failures, attacks - known,
                    shots, cleanups, failedCleanups, failedFull, percent, lastWar, review,
                    ratio(points, attacks), shotsTaken, shotsStopped, cleanupsTaken, cleanupsStopped,
                    ratio(shotsStopped * 100, shotsStopped + shotsTaken), ratio(completedHits, kills));
        }
    }
}
