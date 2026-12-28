package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.dto.AllianceHistory;
import com.gameplatform.mainservice.alliance.entity.WarMode;
import com.gameplatform.mainservice.alliance.service.AllianceStatisticsService.Metrics;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import com.gameplatform.mainservice.recognition.model.Team;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class WarShareService {
    private final AllianceAccessService access;
    private final AllianceAttackService attacks;
    private final AllianceStatisticsService stats;
    private final AllianceDefenseService defenses;
    private final JdbcTemplate jdbc;

    public enum Section { HISTORY, BLUE_ATTACK, BLUE_DEFENSE, BLUE_LINEUPS, RED_ATTACK, RED_DEFENSE, RED_LINEUPS }
    public record Options(@NotEmpty Set<@NotNull Section> sections, @Size(max = 80) String label, Integer expiresInDays) {}
    public record Link(UUID token, Set<Section> sections, String label, Instant expiresAt) {}
    private record War(UUID alliance, UUID id, LocalDate date, WarMode mode, String blue, String red) {}
    public record Player(String name, Map<String, Number> metrics) {}
    public record Table(Map<String, Number> totals, List<Player> players) {}
    public record Lineup(String name, List<Long> ids, boolean ambiguous) {}
    public record Hit(String leftName, int score, String rightName, Team team, AllianceHistory.Outcome outcome,
                      boolean uncertain) {}
    public record History(List<Hit> attacks, boolean newestFirst) {}
    public record Report(LocalDate date, WarMode mode, String blue, String red, History history,
                         Map<Team, Table> tables, Map<Team, List<Lineup>> lineups, List<AllianceDefenseService.Card> heroes) {}

    private static Set<Section> parse(String value) {
        return Arrays.stream(value.split(",")).map(Section::valueOf).collect(Collectors.toSet());
    }

    private void authorize(UUID id, UUID war, UUID user) {
        access.requireManager(id, user);
        attacks.revision(id, war);
    }

    @Transactional
    public Link create(UUID id, UUID war, UUID user, Options options) {
        access.lock(id);
        authorize(id, war, user);
        Integer days = options.expiresInDays();
        if (days != null && !Set.of(1, 3, 7).contains(days)) throw new IllegalArgumentException("Invalid expiration");
        Instant expires = days == null ? null : Instant.now().plus(days, ChronoUnit.DAYS);
        String label = options.label() == null ? "" : options.label().strip();
        UUID token = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO alliance.war_shares(token, war_id, created_by, label, sections, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, token, war, user, label, options.sections().stream().map(Enum::name).collect(Collectors.joining(",")),
                expires == null ? null : Timestamp.from(expires));
        return new Link(token, options.sections(), label, expires);
    }

    public List<Link> active(UUID id, UUID war, UUID user) {
        authorize(id, war, user);
        return jdbc.query("""
                SELECT token, sections, label, expires_at FROM alliance.war_shares
                WHERE war_id = ? AND (expires_at IS NULL OR expires_at > now()) ORDER BY created_at DESC
                """, (rs, i) -> new Link(rs.getObject(1, UUID.class), parse(rs.getString(2)), rs.getString(3),
                Optional.ofNullable(rs.getTimestamp(4)).map(Timestamp::toInstant).orElse(null)), war);
    }

    @Transactional
    public void revoke(UUID id, UUID war, UUID user, UUID token) {
        access.lock(id);
        authorize(id, war, user);
        if (jdbc.update("DELETE FROM alliance.war_shares WHERE war_id = ? AND token = ?", war, token) == 0)
            throw new NotFoundException("Share not found");
    }

    public Report preview(UUID id, UUID war, UUID user, Options options) {
        authorize(id, war, user);
        return report(war, options.sections());
    }

    public Report read(UUID token) {
        var link = jdbc.query("""
                SELECT war_id, sections FROM alliance.war_shares
                WHERE token = ? AND (expires_at IS NULL OR expires_at > now())
                """, (rs, i) -> Map.entry(rs.getObject(1, UUID.class), parse(rs.getString(2))), token)
                .stream().findFirst().orElseThrow(() -> new NotFoundException("Share unavailable"));
        return report(link.getKey(), link.getValue());
    }

    private Report report(UUID warId, Set<Section> sections) {
        var war = jdbc.queryForObject("""
                SELECT a.id, w.war_date, w.mode, a.name, w.opponent_name
                FROM alliance.wars w JOIN alliance.alliances a ON a.id = w.alliance_id WHERE w.id = ?
                """, (rs, i) -> new War(rs.getObject(1, UUID.class), warId, rs.getObject(2, LocalDate.class),
                rs.getString(3) == null ? null : WarMode.valueOf(rs.getString(3)), rs.getString(4), rs.getString(5)), warId);
        History history = null;
        if (sections.contains(Section.HISTORY)) {
            var saved = attacks.savedHistory(war.alliance(), war.id());
            history = new History(saved.attacks().stream().map(h -> new Hit(h.leftName(), h.score(), h.rightName(),
                    h.team(), h.outcome(), h.estimate() != null && h.estimate().needsReview())).toList(), saved.newestFirst());
        }
        var tables = new EnumMap<Team, Table>(Team.class);
        var lineups = new EnumMap<Team, List<Lineup>>(Team.class);
        var ids = new HashSet<Long>();
        for (Team team : Team.values()) {
            boolean attack = sections.contains(Section.valueOf(team + "_ATTACK"));
            boolean defense = sections.contains(Section.valueOf(team + "_DEFENSE"));
            if (attack || defense) {
                var data = stats.calculate(war.alliance(), war.id(), team, null);
                tables.put(team, project(data, attack, defense));
            }
            if (sections.contains(Section.valueOf(team + "_LINEUPS"))) {
                var rows = defenses.savedLineups(war.alliance(), war.id(), team).stream()
                        .filter(l -> !l.ids().isEmpty()).map(l -> new Lineup(l.name(), l.ids(), l.ambiguous())).toList();
                rows.forEach(l -> ids.addAll(l.ids()));
                lineups.put(team, rows);
            }
        }
        return new Report(war.date(), war.mode(), war.blue(), war.red(), history, tables, lineups,
                ids.isEmpty() ? List.of() : defenses.sharedCards(ids));
    }

    static Table project(AllianceStatisticsService.Statistics data, boolean attack, boolean defense) {
        var players = data.players().stream()
                .filter(p -> (attack && p.metrics().attacks() > 0) || (defense && p.metrics().defenses() > 0))
                .map(p -> new Player(p.name(), visible(p.metrics(), attack, defense)))
                .sorted(Comparator.comparing(Player::name)).toList();
        return new Table(visible(data.totals(), attack, defense), players);
    }

    private static Map<String, Number> visible(Metrics m, boolean attack, boolean defense) {
        var values = new HashMap<String, Number>();
        if (attack) {
            values.put("points", m.points());
            values.put("attacks", m.attacks());
            values.put("averagePoints", m.averagePoints());
            values.put("successPercent", m.successPercent());
            values.put("oneShots", m.oneShots());
            values.put("failedFullAttacks", m.failedFullAttacks());
            values.put("cleanups", m.cleanups());
            values.put("failedCleanups", m.failedCleanups());
        }
        if (defense) {
            values.put("defenses", m.defenses());
            values.put("resistance", m.resistance());
            values.put("hitsPerKill", m.hitsPerKill());
            values.put("shotsTaken", m.shotsTaken());
            values.put("shotsStopped", m.shotsStopped());
            values.put("cleanupsTaken", m.cleanupsTaken());
            values.put("cleanupsStopped", m.cleanupsStopped());
            values.put("pointsConceded", m.pointsConceded());
        }
        return values;
    }
}
