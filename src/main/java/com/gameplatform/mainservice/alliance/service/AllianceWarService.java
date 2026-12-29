package com.gameplatform.mainservice.alliance.service;

import com.gameplatform.mainservice.alliance.entity.AllianceWar;
import com.gameplatform.mainservice.alliance.entity.WarMode;
import com.gameplatform.mainservice.alliance.repository.AllianceWarRepository;
import com.gameplatform.mainservice.exception.exceptions.NotFoundException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Max;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AllianceWarService {
    private final AllianceAccessService access;
    private final AllianceWarRepository wars;

    public record CreateWar(@NotNull WarMode mode, @NotNull LocalDate warDate, @NotBlank String opponentName,
                            @Positive @Max(30) int teamSize, @Positive @Max(30) int opponentSize,
                            @NotNull Integer teamUnused, @NotNull Integer opponentUnused) {}
    public record Unused(@NotNull Integer teamUnused, @NotNull Integer opponentUnused) {}
    public record War(UUID id, LocalDate warDate, String opponentName, int teamSize, int opponentSize, WarMode mode,
                      Integer teamUnused, Integer opponentUnused) {
        public java.math.BigDecimal getTeamAverage() { return AttackOutcomeCalculator.average(teamSize); }
        public java.math.BigDecimal getOpponentAverage() { return AttackOutcomeCalculator.average(opponentSize); }

        static War from(AllianceWar war) {
            return new War(war.getId(), war.getWarDate(), war.getOpponentName(), war.getTeamSize(), war.getOpponentSize(), war.getMode(),
                    war.getTeamUnused(), war.getOpponentUnused());
        }
    }
    public record History(List<War> items, long total, boolean hasNext) {}

    @Transactional
    public War create(UUID id, UUID user, CreateWar input) {
        access.lock(id);
        access.requireManager(id, user);
        var war = new AllianceWar(id, input.warDate(), AllianceService.validatedName(input.opponentName()),
                input.teamSize(), input.opponentSize(), user);
        war.changeMode(input.mode());
        war.changeUnused(input.teamUnused(), input.opponentUnused());
        return War.from(wars.save(war));
    }

    @Transactional
    public War changeUnused(UUID id, UUID user, UUID warId, Unused input) {
        access.lock(id);
        access.requireManager(id, user);
        var war = wars.findById(warId).filter(item -> id.equals(item.getAllianceId()))
                .orElseThrow(() -> new NotFoundException("War not found"));
        war.changeUnused(input.teamUnused(), input.opponentUnused());
        return War.from(war);
    }

    @Transactional
    public War changeMode(UUID id, UUID user, UUID warId, WarMode mode) {
        access.lock(id);
        access.requireManager(id, user);
        if (wars.updateMode(id, warId, mode) != 1) throw new NotFoundException("War not found");
        return War.from(wars.findById(warId).orElseThrow(() -> new NotFoundException("War not found")));
    }

    @Transactional(readOnly = true)
    public History history(UUID id, UUID user, int page) {
        access.member(id, user);
        if (page < 0 || page > 100000) throw new IllegalArgumentException("Invalid page");
        var result = wars.findByAllianceIdOrderByWarDateDescCreatedAtDescIdDesc(id, PageRequest.of(page, 20));
        return new History(result.map(War::from).getContent(), result.getTotalElements(), result.hasNext());
    }

    @Transactional
    public void delete(UUID id, UUID user, UUID warId) {
        access.lock(id);
        access.requireManager(id, user);
        var war = wars.findById(warId).filter(item -> id.equals(item.getAllianceId()))
                .orElseThrow(() -> new NotFoundException("War not found"));
        wars.delete(war);
    }
}
