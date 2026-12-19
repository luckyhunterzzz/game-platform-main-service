package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.AllianceMember;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AllianceMemberRepository extends JpaRepository<AllianceMember, UUID> {
    Optional<AllianceMember> findByAllianceIdAndUserId(UUID allianceId, UUID userId);
    List<AllianceMember> findAllByAllianceIdOrderByJoinedAt(UUID allianceId);

    @EntityGraph(attributePaths = "alliance")
    List<AllianceMember> findAllByUserIdOrderByJoinedAtDesc(UUID userId);

    @EntityGraph(attributePaths = "alliance")
    Optional<AllianceMember> findByUserIdAndAllianceSlug(UUID userId, String slug);
}
