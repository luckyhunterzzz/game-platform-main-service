package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.entity.*;
import com.gameplatform.mainservice.alliance.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;
import java.util.UUID;

import static com.gameplatform.mainservice.alliance.entity.AllianceMember.Role.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AllianceNicknameTest {
    private final AllianceRepository alliances = mock(AllianceRepository.class);
    private final AllianceMemberRepository members = mock(AllianceMemberRepository.class);
    private final AllianceJoinRequestRepository requests = mock(AllianceJoinRequestRepository.class);
    private final AllianceAccessService service = new AllianceAccessService(alliances, members, requests);
    private final UUID id = UUID.randomUUID(), user = UUID.randomUUID(), target = UUID.randomUUID();
    private final Alliance alliance = new Alliance("Team", "team");

    AllianceNicknameTest() {
        when(alliances.lockById(id)).thenReturn(Optional.of(alliance));
    }

    private AllianceMember add(UUID player, AllianceMember.Role role) {
        var member = new AllianceMember(alliance, player, "private@example.org", role);
        when(members.findByAllianceIdAndUserId(id, player)).thenReturn(Optional.of(member));
        return member;
    }

    @Test void approvalCopiesNicknameWithoutMessageOrLogin() {
        add(user, MANAGER);
        service.apply(id, target, "  ☆Игрок☆ ", "Hello");
        var captor = org.mockito.ArgumentCaptor.forClass(AllianceJoinRequest.class);
        verify(requests).save(captor.capture());
        var request = captor.getValue();
        assertEquals("Hello", request.getMessage());
        UUID requestId = UUID.randomUUID();
        when(requests.findByAllianceIdAndId(id, requestId)).thenReturn(Optional.of(request));
        service.decide(id, user, requestId, true);
        verify(members).save(argThat(m -> "☆Игрок☆".equals(m.getNickname()) && m.getUsername() == null));
        verify(requests).delete(request);
    }

    @Test void observerCanOnlyEditOwnNickname() {
        var me = add(user, OBSERVER);
        var other = add(target, OBSERVER);
        service.changeNickname(id, user, user, " MyNick ");
        assertEquals("MyNick", me.getNickname());
        assertThrows(AccessDeniedException.class, () -> service.changeNickname(id, user, target, "Other"));
        assertNull(other.getNickname());
        assertThrows(IllegalArgumentException.class, () -> service.changeNickname(id, user, user, "  "));
    }

    @Test void bothManagementRolesCanRenameExistingMembers() {
        var other = add(target, OBSERVER);
        for (var role : java.util.List.of(OWNER, MANAGER)) {
            add(user, role);
            service.changeNickname(id, user, target, role.name());
            assertEquals(role.name(), other.getNickname());
            assertEquals(OBSERVER, other.getRole());
        }
    }
}
