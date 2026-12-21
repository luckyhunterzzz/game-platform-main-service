package com.gameplatform.mainservice.alliance.dto;

import com.gameplatform.mainservice.alliance.entity.AllianceMember;

import java.time.Instant;
import java.util.UUID;

public record AllianceResponse(UUID id, String name, String slug, AllianceMember.Role role, Instant createdAt, String nickname) {
    public static AllianceResponse from(AllianceMember member) {
        var alliance = member.getAlliance();
        return new AllianceResponse(alliance.getId(), alliance.getName(), alliance.getSlug(),
                member.getRole(), alliance.getCreatedAt(), member.getNickname());
    }
}
