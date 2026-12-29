package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.AllianceMember;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AllianceMemberRepository extends JpaRepository<AllianceMember, UUID> {
    @Query("select m.role from AllianceMember m where m.alliance.id = ?1 and m.userId = ?2")
    Optional<AllianceMember.Role> findMembershipRole(UUID allianceId, UUID userId);

    Optional<AllianceMember> findByAllianceIdAndUserId(UUID allianceId, UUID userId);
    List<AllianceMember> findAllByAllianceIdOrderByJoinedAt(UUID allianceId);

    @EntityGraph(attributePaths = "alliance")
    List<AllianceMember> findAllByUserIdOrderByJoinedAtDesc(UUID userId);

    @EntityGraph(attributePaths = "alliance")
    Optional<AllianceMember> findByUserIdAndAllianceSlug(UUID userId, String slug);
}
