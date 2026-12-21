package com.gameplatform.mainservice.alliance.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "alliance", name = "join_requests")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AllianceJoinRequest {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "alliance_id", nullable = false)
    private UUID allianceId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // Reuse the legacy column. Never show a legacy login as user-entered text.
    private static final String MESSAGE_PREFIX = "message:v1:";
    @Column(name = "username")
    private String requestText;

    public String getMessage() {
        return requestText != null && requestText.startsWith(MESSAGE_PREFIX)
                ? requestText.substring(MESSAGE_PREFIX.length()) : null;
    }

    @Column(name = "submitted_at", nullable = false)
    private Instant submittedAt;

    @Column(length = 128)
    private String nickname;

    public AllianceJoinRequest(UUID allianceId, UUID userId, String nickname, String message) {
        this.nickname = nickname;
        this.allianceId = allianceId;
        this.userId = userId;
        this.requestText = message == null || message.isBlank() ? null : MESSAGE_PREFIX + message.strip();
        this.submittedAt = Instant.now();
    }
}
