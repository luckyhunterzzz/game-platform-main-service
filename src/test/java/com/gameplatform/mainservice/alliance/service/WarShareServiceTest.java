package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.service.AllianceStatisticsService.*;
import com.gameplatform.mainservice.alliance.service.WarShareService.*;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import com.gameplatform.mainservice.recognition.model.Team;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WarShareServiceTest {
    private final AllianceAccessService access = mock(AllianceAccessService.class);
    private final AllianceAttackService attacks = mock(AllianceAttackService.class);
    private final AllianceStatisticsService stats = mock(AllianceStatisticsService.class);
    private final AllianceDefenseService defenses = mock(AllianceDefenseService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final WarShareService service = new WarShareService(access, attacks, stats, defenses, jdbc);
    private final UUID id = UUID.randomUUID(), war = UUID.randomUUID(), user = UUID.randomUUID();
    private final Options options = new Options(Set.of(Section.RED_DEFENSE), "test", 3);

    @Test void observersCannotPublishPreviewListOrRevoke() {
        doThrow(AccessDeniedException.class).when(access).requireManager(id, user);
        assertThrows(AccessDeniedException.class, () -> service.create(id, war, user, options));
        assertThrows(AccessDeniedException.class, () -> service.preview(id, war, user, options));
        assertThrows(AccessDeniedException.class, () -> service.active(id, war, user));
        assertThrows(AccessDeniedException.class, () -> service.revoke(id, war, user, UUID.randomUUID()));
        verifyNoInteractions(jdbc, attacks, stats, defenses);
    }

    @Test void foreignWarCannotBeShared() {
        when(attacks.revision(id, war)).thenThrow(NotFoundException.class);
        assertThrows(NotFoundException.class, () -> service.create(id, war, user, options));
        assertThrows(NotFoundException.class, () -> service.revoke(id, war, user, UUID.randomUUID()));
        verifyNoInteractions(jdbc);
    }

    @Test void missingLinkCannotLoadWar() {
        assertThrows(NotFoundException.class, () -> service.read(UUID.randomUUID()));
        verifyNoInteractions(attacks, stats, defenses);
    }

    @Test void invalidLifetimeCannotBeStored() {
        assertThrows(IllegalArgumentException.class, () -> service.create(id, war, user,
                new Options(options.sections(), null, 2)));
        verifyNoInteractions(jdbc);
    }

    @Test void onlySelectedMetricsAndParticipantsAreExposed() {
        var attacker = mock(Metrics.class);
        var defender = mock(Metrics.class);
        when(attacker.attacks()).thenReturn(1L);
        when(defender.defenses()).thenReturn(1L);
        var data = new Statistics(Team.RED, 1, attacker,
                List.of(new AllianceStatisticsService.Player("a", attacker), new AllianceStatisticsService.Player("b", defender)));
        var offense = WarShareService.project(data, true, false);
        var defense = WarShareService.project(data, false, true);
        assertEquals(List.of("a"), offense.players().stream().map(WarShareService.Player::name).toList());
        assertEquals(List.of("b"), defense.players().stream().map(WarShareService.Player::name).toList());
        assertEquals(Set.of("attacks","points","averagePoints","successPercent","oneShots","cleanups",
                "failedCleanups","failedFullAttacks"), offense.totals().keySet());
        assertEquals(Set.of("defenses","resistance","hitsPerKill","shotsTaken","shotsStopped","cleanupsTaken",
                "cleanupsStopped","pointsConceded"), defense.totals().keySet());
        for (var table : List.of(offense, defense))
            assertEquals(table.totals().keySet(), table.players().getFirst().metrics().keySet());
        assertEquals(2, WarShareService.project(data, true, true).players().size());
    }
}
