package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.entity.Alliance;
import com.gameplatform.mainservice.alliance.entity.AllianceMember.Role;
import com.gameplatform.mainservice.alliance.repository.*;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class AllianceDeletionTest {
    private final AllianceRepository alliances = mock(AllianceRepository.class);
    private final AllianceMemberRepository members = mock(AllianceMemberRepository.class);
    private final AllianceAccessService service = new AllianceAccessService(alliances, members, mock(AllianceJoinRequestRepository.class));
    private final UUID id = UUID.randomUUID(), user = UUID.randomUUID();
    private final Alliance alliance = new Alliance("Test", "test");

    @Test
    void ownerDeletesOnlyLockedAllianceWithoutLoadingMember() {
        when(alliances.lockById(id)).thenReturn(Optional.of(alliance));
        when(members.findMembershipRole(id, user)).thenReturn(Optional.of(Role.OWNER));
        service.delete(id, user);
        var order = inOrder(alliances, members);
        order.verify(alliances).lockById(id);
        order.verify(members).findMembershipRole(id, user);
        order.verify(alliances).delete(alliance);
        verifyNoMoreInteractions(alliances, members);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"MANAGER", "OBSERVER"})
    void rejectsNonOwner(Role role) {
        when(alliances.lockById(id)).thenReturn(Optional.of(alliance));
        when(members.findMembershipRole(id, user)).thenReturn(Optional.of(role));
        assertThrows(AccessDeniedException.class, () -> service.delete(id, user));
        verify(alliances, never()).delete(any());
    }

    @Test
    void rejectsMissingMembership() {
        when(alliances.lockById(id)).thenReturn(Optional.of(alliance));
        assertThrows(NotFoundException.class, () -> service.delete(id, user));
        verify(alliances, never()).delete(any());
    }
}
