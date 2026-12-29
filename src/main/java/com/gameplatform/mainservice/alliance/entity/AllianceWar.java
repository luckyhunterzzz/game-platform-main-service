package com.gameplatform.mainservice.alliance.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "alliance", name = "wars")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AllianceWar {
    @Enumerated(EnumType.STRING)
    @Column(length = 32)
    private WarMode mode;

    public void changeMode(WarMode mode) { this.mode = mode; }

    @Id
    @GeneratedValue
    private UUID id;
    @Column(name = "alliance_id", nullable = false)
    private UUID allianceId;
    @Column(name = "war_date", nullable = false)
    private LocalDate warDate;
    @Column(name = "opponent_name", length = 100, nullable = false)
    private String opponentName;
    @Column(name = "team_size", nullable = false)
    private int teamSize;
    @Column(name = "opponent_size", nullable = false)
    private int opponentSize;
    @Column(name = "team_unused")
    private Integer teamUnused;
    @Column(name = "opponent_unused")
    private Integer opponentUnused;

    public void changeUnused(int team, int opponent) {
        if (team < 0 || team > teamSize * 6 || opponent < 0 || opponent > opponentSize * 6)
            throw new IllegalArgumentException("Invalid unused attack count");
        teamUnused = team;
        opponentUnused = opponent;
    }

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public AllianceWar(UUID allianceId, LocalDate warDate, String opponentName, int teamSize,
                       int opponentSize, UUID createdBy) {
        this.allianceId = allianceId;
        this.warDate = warDate;
        this.opponentName = opponentName;
        this.teamSize = teamSize;
        this.opponentSize = opponentSize;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
    }
}
