package com.gameplatform.mainservice.alliance.repository;

import com.gameplatform.mainservice.alliance.entity.AllianceWar;
import com.gameplatform.mainservice.alliance.entity.WarMode;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AllianceWarRepository extends JpaRepository<AllianceWar, UUID> {
    @Modifying
    @Query("update AllianceWar w set w.mode = ?3 where w.allianceId = ?1 and w.id = ?2")
    int updateMode(UUID allianceId, UUID warId, WarMode mode);

    Page<AllianceWar> findByAllianceIdOrderByWarDateDescCreatedAtDescIdDesc(UUID allianceId, Pageable page);
}
