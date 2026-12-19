package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.entity.Alliance;
import com.gameplatform.mainservice.alliance.entity.AllianceJoinRequest;
import com.gameplatform.mainservice.alliance.entity.AllianceMember;
import com.gameplatform.mainservice.alliance.entity.AllianceMember.Role;
import com.gameplatform.mainservice.alliance.repository.AllianceJoinRequestRepository;
import com.gameplatform.mainservice.alliance.repository.AllianceMemberRepository;
import com.gameplatform.mainservice.alliance.repository.AllianceRepository;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class AllianceAccessService {
    private final AllianceRepository alliances;
    private final AllianceMemberRepository members;
    private final AllianceJoinRequestRepository requests;

    public record Member(UUID userId, String username, Role role, Instant joinedAt) {}
    public record Request(UUID id, String message, Instant submittedAt) {}
    public record SearchPage(List<AllianceRepository.SearchItem> items, boolean hasNext) {}

    @Transactional(readOnly = true)
    public SearchPage search(UUID user, String query, int page) {
        String term = query.strip();
        if (term.isEmpty() || term.length() > 200 || page < 0 || page > 100000) {
            throw new IllegalArgumentException("Invalid alliance search");
        }
        var result = alliances.search(user, term, PageRequest.of(page, 20));
        return new SearchPage(result.getContent(), result.hasNext());
    }

    public void apply(UUID id, UUID user, String message) {
        if (message != null && message.indexOf(0) >= 0) throw new IllegalArgumentException("Invalid message");
        lock(id);
        if (members.findByAllianceIdAndUserId(id, user).isPresent()) {
            throw new IllegalArgumentException("Already a member");
        }
        if (!requests.existsByAllianceIdAndUserId(id, user)) {
            requests.save(new AllianceJoinRequest(id, user, message));
        }
    }

    @Transactional(readOnly = true)
    public List<Request> pending(UUID id, UUID user) {
        requireManager(id, user);
        return requests.findAllByAllianceIdOrderBySubmittedAt(id).stream()
                .map(r -> new Request(r.getId(), r.getMessage(), r.getSubmittedAt())).toList();
    }

    public void decide(UUID id, UUID user, UUID requestId, boolean accept) {
        var alliance = lock(id);
        requireManager(id, user);
        var request = requests.findByAllianceIdAndId(id, requestId)
                .orElseThrow(() -> new NotFoundException("Request already processed or not found"));
        if (accept) {
            members.save(new AllianceMember(alliance, request.getUserId(), null, Role.OBSERVER));
        }
        requests.delete(request);
    }

    @Transactional(readOnly = true)
    public List<Member> users(UUID id, UUID user) {
        requireManager(id, user);
        return members.findAllByAllianceIdOrderByJoinedAt(id).stream()
                .map(m -> new Member(m.getUserId(), m.getUsername() != null && m.getUsername().contains("@")
                        ? null : m.getUsername(), m.getRole(), m.getJoinedAt())).toList();
    }

    public void changeRole(UUID id, UUID user, UUID target, Role role) {
        lock(id);
        requireOwner(id, user);
        member(id, target).changeRole(role);
    }

    public void remove(UUID id, UUID user, UUID target) {
        lock(id);
        if (!user.equals(target)) requireOwner(id, user);
        var membership = member(id, target);
        if (membership.getRole() == Role.OWNER) throw new IllegalArgumentException("Owner cannot leave");
        members.delete(membership);
    }

    public void delete(UUID id, UUID user) {
        var alliance = lock(id);
        requireOwner(id, user);
        alliances.delete(alliance);
    }

    // Serialize membership changes for this alliance, including simultaneous decisions on the same request.
    Alliance lock(UUID id) {
        return alliances.lockById(id).orElseThrow(() -> new NotFoundException("Alliance not found"));
    }

    AllianceMember member(UUID id, UUID user) {
        return members.findByAllianceIdAndUserId(id, user)
                .orElseThrow(() -> new NotFoundException("Membership not found"));
    }

    void requireManager(UUID id, UUID user) {
        if (member(id, user).getRole() == Role.OBSERVER) throw new AccessDeniedException("Manager access required");
    }

    private void requireOwner(UUID id, UUID user) {
        if (member(id, user).getRole() != Role.OWNER) throw new AccessDeniedException("Owner access required");
    }
}
