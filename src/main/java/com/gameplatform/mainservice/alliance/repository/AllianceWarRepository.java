package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.AllianceWar;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AllianceWarRepository extends JpaRepository<AllianceWar, UUID> {
    Page<AllianceWar> findByAllianceIdOrderByWarDateDescCreatedAtDescIdDesc(UUID allianceId, Pageable page);
}
