package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.dto.AllianceResponse;
import com.gameplatform.mainservice.alliance.dto.CreateAllianceRequest;
import com.gameplatform.mainservice.alliance.entity.Alliance;
import com.gameplatform.mainservice.alliance.entity.AllianceMember;
import com.gameplatform.mainservice.alliance.repository.AllianceMemberRepository;
import com.gameplatform.mainservice.alliance.repository.AllianceRepository;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AllianceService {
    private static final Pattern VISIBLE = Pattern.compile("[\\p{L}\\p{N}\\p{P}\\p{S}]");
    private static final Pattern FORBIDDEN = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}\\u202A-\\u202E\\u2066-\\u2069]");
    private final AllianceRepository alliances;
    private final AllianceMemberRepository members;

    static String validatedName(String input) {
        String name = input.strip();
        if (name.codePointCount(0, name.length()) > 100 || !VISIBLE.matcher(name).find()
                || FORBIDDEN.matcher(name).find()) {
            throw new IllegalArgumentException("Invalid alliance name");
        }
        return name;
    }

    @Transactional
    public AllianceResponse create(UUID userId, String username, CreateAllianceRequest request) {
        String name = validatedName(request.name());
        Alliance alliance;
        try {
            alliance = alliances.saveAndFlush(new Alliance(name, request.slug()));
        } catch (DataIntegrityViolationException ex) {
            if (ex.getCause() instanceof ConstraintViolationException violation
                    && "uq_alliance_slug".equals(violation.getConstraintName())) {
                throw new SlugTakenException();
            }
            throw ex;
        }
        var owner = members.save(new AllianceMember(alliance, userId, username, AllianceMember.Role.OWNER));
        return AllianceResponse.from(owner);
    }

    public List<AllianceResponse> mine(UUID userId) {
        return members.findAllByUserIdOrderByJoinedAtDesc(userId).stream().map(AllianceResponse::from).toList();
    }

    @Transactional
    public AllianceResponse get(UUID userId, String slug, String username) {
        var member = members.findByUserIdAndAllianceSlug(userId, slug)
                .orElseThrow(() -> new NotFoundException("Alliance not found"));
        member.rememberUsername(username);
        return AllianceResponse.from(member);
    }

    public static class SlugTakenException extends RuntimeException {}
}
