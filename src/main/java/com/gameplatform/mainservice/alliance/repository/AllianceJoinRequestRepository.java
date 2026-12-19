package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.AllianceJoinRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AllianceJoinRequestRepository extends JpaRepository<AllianceJoinRequest, UUID> {
    List<AllianceJoinRequest> findAllByAllianceIdOrderBySubmittedAt(UUID allianceId);
    Optional<AllianceJoinRequest> findByAllianceIdAndId(UUID allianceId, UUID id);
    boolean existsByAllianceIdAndUserId(UUID allianceId, UUID userId);
}
