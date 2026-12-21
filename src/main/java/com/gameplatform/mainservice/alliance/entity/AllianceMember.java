package com.gameplatform.mainservice.alliance.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@org.hibernate.annotations.DynamicUpdate
@Table(schema = "alliance", name = "alliance_members")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AllianceMember {
    public enum Role { OWNER, MANAGER, OBSERVER }

    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alliance_id", nullable = false)
    private Alliance alliance;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(length = 255)
    private String username;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Role role;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    public AllianceMember(Alliance alliance, UUID userId, String username, Role role) {
        this.alliance = alliance;
        this.userId = userId;
        this.username = username;
        this.role = role;
        this.joinedAt = Instant.now();
    }

    @Column(length = 128)
    private String nickname;

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void rememberUsername(String name) {
        if (name != null && !name.isBlank()) username = name;
    }

    public void changeRole(Role next) {
        if (role == Role.OWNER || next == Role.OWNER) {
            throw new IllegalArgumentException("The owner role cannot be changed");
        }
        role = next;
    }
}
