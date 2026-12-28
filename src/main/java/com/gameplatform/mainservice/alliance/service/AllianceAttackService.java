package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory.Attack;
import com.gameplatform.mainservice.alliance.dto.AttackPreview;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
@RequiredArgsConstructor
public class AllianceAttackService {
    private final AllianceAccessService access;
    private final JdbcTemplate jdbc;

    public static class StaleHistoryException extends RuntimeException {}

    long revision(UUID allianceId, UUID warId) {
        return jdbc.query("SELECT attack_revision FROM alliance.wars WHERE alliance_id = ? AND id = ?",
                        (rs, index) -> rs.getLong(1), allianceId, warId)
                .stream().findFirst().orElseThrow(() -> new NotFoundException("War not found"));
    }

    @Transactional(readOnly = true)
    public void authorizeScan(UUID allianceId, UUID warId, UUID user) {
        access.requireManager(allianceId, user);
        revision(allianceId, warId);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AllianceHistory history(UUID allianceId, UUID warId, UUID user) {
        access.member(allianceId, user);
        return savedHistory(allianceId, warId);
    }

    AllianceHistory savedHistory(UUID allianceId, UUID warId) {
        return evaluate(allianceId, warId, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AllianceHistory preview(UUID allianceId, UUID warId, UUID user, AttackPreview input) {
        access.requireManager(allianceId, user);
        return evaluate(allianceId, warId, input);
    }

    private AllianceHistory evaluate(UUID id, UUID warId, AttackPreview input) {
        String revision = Long.toString(revision(id, warId));
        if (input != null && !revision.equals(input.revision())) throw new StaleHistoryException();
        var aliases = aliases(id);
        var war = jdbc.queryForObject("SELECT team_size, opponent_size, newest_first FROM alliance.wars WHERE id = ?",
                (rs, i) -> new Settings(rs.getInt(1), rs.getInt(2), rs.getBoolean(3)), warId);
        List<Attack> saved = input != null && input.replace() ? List.of() : jdbc.query("""
                SELECT attacker, score, defender, attacking_team, target_defeated, cleanup
                FROM alliance.war_attacks WHERE war_id = ? ORDER BY position_index
                """, (rs, i) -> readAttack(rs), warId);
        return war.evaluate(revision, saved, input, aliases);
    }

    record Settings(int blue, int red, boolean newest) {
        AllianceHistory evaluate(String revision, List<Attack> saved, AttackPreview input, Map<String, String> aliases) {
            boolean reverse = input != null && input.newestFirst() != null ? input.newestFirst() : newest;
            var rows = input != null && input.replace() ? new ArrayList<Attack>() : new ArrayList<>(saved);
            int start = input == null || input.prepend() ? 0 : rows.size();
            if (input != null) rows.addAll(start, input.attacks().stream().map(AttackPreview.Draft::attack).toList());
            var calculated = AttackOutcomeCalculator.calculate(rows, blue, red, reverse, aliases);
            return new AllianceHistory(revision, input == null ? calculated :
                    calculated.subList(start, start + input.attacks().size()), reverse);
        }
    }

    Map<String, String> aliases(UUID id) {
        var aliases = new HashMap<String, String>();
        jdbc.query("SELECT alias, canonical_name FROM alliance.player_aliases WHERE alliance_id = ?",
                rs -> { aliases.put(rs.getString(1), rs.getString(2)); }, id);
        return aliases;
    }

    static Attack readAttack(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Attack(rs.getString("attacker"), rs.getInt("score"),
                rs.getString("defender"), Team.valueOf(rs.getString("attacking_team")), null, null, null, null,
                rs.getObject("target_defeated", Boolean.class), rs.getObject("cleanup", Boolean.class));
    }

    @Transactional(readOnly = true)
    public Map<String,String> signatures(UUID id, UUID warId, UUID user) {
        authorizeScan(id, warId, user);
        var known = new LinkedHashMap<String,String>();
        jdbc.query("""
                SELECT s.signature, coalesce(a.canonical_name,s.nickname)
                FROM alliance.player_signatures s LEFT JOIN alliance.player_aliases a
                ON a.alliance_id=s.alliance_id AND a.alias=s.nickname
                WHERE s.alliance_id=? ORDER BY s.updated_at DESC LIMIT 500
                """, rs -> { known.put(rs.getString(1),rs.getString(2)); }, id);
        return known;
    }

    @Transactional
    public AllianceHistory save(UUID allianceId, UUID warId, UUID user, AllianceHistory history, boolean learn) {
        access.lock(allianceId);
        access.requireManager(allianceId, user);
        long version = revision(allianceId, warId);
        if (!Long.toString(version).equals(history.revision())) throw new StaleHistoryException();
        int changed = jdbc.update("""
                UPDATE alliance.wars SET attack_revision = attack_revision + 1,
                    newest_first = coalesce(?, newest_first)
                WHERE alliance_id = ? AND id = ? AND attack_revision = ?
                """, history.newestFirst(), allianceId, warId, version);
        if (changed != 1) throw new StaleHistoryException();

        var rows = history.attacks();
        if (learn) {
            var confirmed = new HashMap<String,String>();
            for (var row : rows) {
                boolean blue = row.team() == Team.BLUE;
                String key = blue ? row.leftPattern() : row.rightPattern();
                String name = blue ? row.leftName() : row.rightName();
                if (key != null) confirmed.merge(key, name, (a,b) -> a.equals(b) ? a : "");
            }
            confirmed.forEach((key,name) -> {
                if (!name.isBlank() && !"UNKNOWN".equalsIgnoreCase(name)) jdbc.update("""
                        INSERT INTO alliance.player_signatures(alliance_id,signature,nickname) VALUES (?,?,?)
                        ON CONFLICT (alliance_id,signature) DO UPDATE SET nickname=excluded.nickname,updated_at=now()
                        """, allianceId,key,name);
            });
        }
        jdbc.update("DELETE FROM alliance.war_attacks WHERE war_id = ?", warId);
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("""
                    INSERT INTO alliance.war_attacks
                    (war_id, position_index, attacking_team, attacker, score, defender, target_defeated, cleanup)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                public int getBatchSize() { return rows.size(); }
                public void setValues(java.sql.PreparedStatement ps, int index) throws java.sql.SQLException {
                    Attack row = rows.get(index);
                    ps.setObject(1, warId);
                    ps.setInt(2, index);
                    ps.setString(3, row.team().name());
                    ps.setString(4, row.leftName());
                    ps.setInt(5, row.score());
                    ps.setString(6, row.rightName());
                    ps.setObject(7, row.targetDefeated(), java.sql.Types.BOOLEAN);
                    ps.setObject(8, row.cleanup(), java.sql.Types.BOOLEAN);
                }
            });
        }
        return evaluate(allianceId, warId, null);
    }
}
