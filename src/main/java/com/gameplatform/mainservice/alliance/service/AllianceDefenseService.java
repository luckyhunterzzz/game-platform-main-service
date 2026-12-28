package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.hero.domain.entity.Hero;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.publication.resolver.MediaUrlResolver;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.recognition.service.DefenseLabService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@Service
@RequiredArgsConstructor
public class AllianceDefenseService {
    private final AllianceAccessService access;
    private final AllianceAttackService attacks;
    private final HeroRepository heroes;
    private final MediaUrlResolver urls;
    private final DefenseLabService scanner;
    private final JdbcTemplate jdbc;

    public record Card(long id, String slug, String ru, String en, boolean costume, Integer costumeIndex, String url) {}
    public record Lineup(String name, List<Long> ids, UUID revision, boolean ambiguous) {}
    public record Edit(@NotBlank @Size(max=128) String name, UUID revision,
                       @Size(min=5,max=5) List<@NotNull @Positive Long> ids,
                       @Pattern(regexp="[A-Za-z0-9+/]{128}") String signature, boolean ambiguous, boolean append) {}
    public record Changes(@NotBlank String history, @NotEmpty @Size(max=30) List<@Valid @NotNull Edit> edits) {}

    private Card card(Hero h) {
        return new Card(h.getId(), h.getSlug(), h.getNameJson().ru(), h.getNameJson().en(), h.isCostume(),
                h.getCostumeIndex(), urls.resolveUrl(h.getPreviewBucket(),h.getPreviewObjectKey()));
    }

    public List<Card> catalog(UUID id, UUID user, UUID war) {
        access.member(id,user);
        attacks.revision(id,war);
        return heroes.findAllById(heroes.defenseIds(ContentStatus.READY)).stream()
                .filter(h -> h.getStatus()==ContentStatus.READY).map(this::card).toList();
    }

    public List<DefenseLabService.Defense> scan(UUID id, UUID user, UUID war, Team team, MultipartFile file) {
        attacks.authorizeScan(id,war,user);
        var allowed = new HashSet<>(heroes.defenseIds(ContentStatus.READY));
        var rows = scanner.scan(file,team,allowed);
        if (team == Team.RED) return rows;
        var known = new HashMap<String,Set<String>>();
        jdbc.query("""
                SELECT d.signature,coalesce(a.canonical_name,d.nickname) FROM alliance.defenses d
                JOIN alliance.wars w ON w.id=d.war_id
                LEFT JOIN alliance.player_aliases a ON a.alliance_id=w.alliance_id AND a.alias=d.nickname
                WHERE w.alliance_id=? AND d.team='BLUE' AND d.signature IS NOT NULL AND d.hero_ids IS NOT NULL
                """, rs -> { known.computeIfAbsent(rs.getString(1), k -> new HashSet<>()).add(rs.getString(2)); },id);
        return rows.stream().map(row -> {
            var names = known.get(row.signature());
            if (names == null || names.size()!=1) return row;
            return new DefenseLabService.Defense(names.iterator().next(),row.x(),row.y(),row.width(),row.height(),
                    row.slots(),row.signature());
        }).toList();
    }

    private Set<String> blocked(UUID id, UUID war, Team team) {
        var blocked = new HashSet<>(jdbc.queryForList("""
                SELECT nickname FROM alliance.player_activity WHERE war_id=? AND team=? AND attacking
                GROUP BY nickname HAVING count(*) > 6
                """, String.class,war,team.name()));
        if (team == Team.BLUE) blocked.addAll(jdbc.queryForList("""
                SELECT coalesce(a.canonical_name,c.nickname) FROM alliance.war_account_counts c
                LEFT JOIN alliance.player_aliases a ON a.alliance_id=? AND a.alias=c.nickname
                WHERE c.war_id=? AND c.accounts>1
                """,String.class,id,war));
        return blocked;
    }

    @Transactional(readOnly=true)
    public List<Lineup> list(UUID id, UUID user, UUID war, Team team) {
        access.member(id,user);
        attacks.revision(id,war);
        return savedLineups(id, war, team);
    }

    List<Card> sharedCards(Set<Long> ids) {
        return heroes.findAllById(ids).stream().filter(h -> h.getStatus() == ContentStatus.READY)
                .map(this::card).toList();
    }

    List<Lineup> savedLineups(UUID id, UUID war, Team team) {
        var blocked = blocked(id,war,team);
        Map<String,String> aliases = team == Team.BLUE ? attacks.aliases(id) : Map.of();
        var result = new ArrayList<Lineup>();
        var seen = new HashSet<String>();
        jdbc.query("SELECT nickname,hero_ids,revision FROM alliance.defenses WHERE war_id=? AND team=? ORDER BY position_id", rs -> {
            String name = aliases.getOrDefault(rs.getString(1),rs.getString(1));
            var array = rs.getArray(2);
            if (!seen.add(name) || array == null) blocked.add(name);
            result.add(new Lineup(name, array==null ? List.of() : Arrays.asList((Long[])array.getArray()),
                    rs.getObject(3,UUID.class),false));
        },war,team.name());
        blocked.stream().filter(n -> !seen.contains(n)).forEach(n -> result.add(new Lineup(n,List.of(),null,true)));
        // Only unambiguous rows can be attributed to individual heroes in statistics.
        return result.stream().map(d -> new Lineup(d.name(),d.ids(),d.revision(),blocked.contains(d.name()))).toList();
    }

    @Transactional
    public void save(UUID id, UUID user, UUID war, Team team, Changes changes) {
        access.lock(id);
        access.requireManager(id,user);
        if (!changes.history().equals(Long.toString(attacks.revision(id,war))))
            throw new AllianceAttackService.StaleHistoryException();
        var available = new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT nickname FROM alliance.player_activity WHERE war_id=? AND team=?",
                String.class,war,team.name()));
        var current = list(id,user,war,team);
        var allowed = new HashSet<>(heroes.defenseIds(ContentStatus.READY));
        var seen = new HashSet<UUID>();
        var occupied = new HashSet<String>();
        current.stream().filter(d -> !d.ids().isEmpty()).forEach(d -> occupied.add(d.name()));
        long count = current.stream().filter(d -> !d.ids().isEmpty()).count();
        for (var edit : changes.edits()) {
            String name = edit.name();
            if (!available.contains(name) || Set.of("unknown","неизвестный","неизвестно","?","???")
                    .contains(name.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Select a unique participant");
            if (edit.revision()!=null) {
                if (!seen.add(edit.revision()) || current.stream().noneMatch(d ->
                        name.equals(d.name()) && edit.revision().equals(d.revision()) &&
                        (edit.ids()==null || !d.ids().isEmpty())))
                    throw new AllianceAttackService.StaleHistoryException();
            } else if (edit.ids()!=null) {
                if (!occupied.add(name) && !edit.append()) throw new AllianceAttackService.StaleHistoryException();
                if (++count > 30) throw new IllegalArgumentException("Too many lineups");
            }
            if (edit.ids()==null && !edit.ambiguous()) {
                if (edit.revision()==null) throw new IllegalArgumentException("Missing revision");
                jdbc.update("DELETE FROM alliance.defenses WHERE war_id=? AND team=? AND revision=?",
                        war,team.name(),edit.revision());
                continue;
            }
            if (edit.ambiguous() && (team!=Team.RED || edit.ids()!=null || edit.revision()!=null))
                throw new IllegalArgumentException("Invalid ambiguity marker");
            if (edit.ids()!=null && !allowed.containsAll(edit.ids())) throw new IllegalArgumentException("Unknown hero");
            jdbc.update(connection -> {
                if (edit.revision()!=null) {
                    var update = connection.prepareStatement("""
                            UPDATE alliance.defenses SET hero_ids=?, revision=?, signature=coalesce(?,signature)
                            WHERE war_id=? AND team=? AND revision=?
                            """);
                    update.setArray(1,connection.createArrayOf("bigint",edit.ids().toArray()));
                    update.setObject(2,UUID.randomUUID());
                    update.setString(3,team==Team.BLUE ? edit.signature() : null);
                    update.setObject(4,war);
                    update.setString(5,team.name());
                    update.setObject(6,edit.revision());
                    return update;
                }
                var ps = connection.prepareStatement("""
                        INSERT INTO alliance.defenses(war_id,team,nickname,hero_ids,signature,revision)
                        VALUES (?,?,?,?,?,?)
                        """);
                ps.setObject(1,war);
                ps.setString(2,team.name());
                ps.setString(3,name);
                ps.setArray(4,edit.ids()==null ? null : connection.createArrayOf("bigint",edit.ids().toArray()));
                ps.setString(5,team==Team.BLUE ? edit.signature() : null);
                ps.setObject(6,UUID.randomUUID());
                return ps;
            });
        }
    }
}
