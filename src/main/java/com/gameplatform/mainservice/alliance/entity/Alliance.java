package com.gameplatform.mainservice.alliance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "alliance", name = "alliances")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Alliance {
    @Id
    @GeneratedValue
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 50, updatable = false)
    private String slug;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Alliance(String name, String slug) {
        this.name = name;
        this.slug = slug;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }
}
