package com.gameplatform.mainservice.alliance.controller;

import com.gameplatform.mainservice.alliance.dto.AllianceResponse;
import com.gameplatform.mainservice.alliance.dto.CreateAllianceRequest;
import com.gameplatform.mainservice.alliance.service.AllianceService;
import com.gameplatform.mainservice.alliance.service.AllianceAccessService;
import com.gameplatform.mainservice.alliance.service.AllianceWarService;
import com.gameplatform.mainservice.alliance.service.WarShareService;
import com.gameplatform.mainservice.alliance.service.AllianceDefenseService;
import com.gameplatform.mainservice.recognition.service.DefenseLabService;
import com.gameplatform.mainservice.alliance.service.AllianceAttackService;
import com.gameplatform.mainservice.alliance.service.AllianceStatisticsService;
import com.gameplatform.mainservice.alliance.service.AllianceReviewService;
import com.gameplatform.mainservice.alliance.service.AttackReview;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.recognition.dto.response.ScanResponse;
import com.gameplatform.mainservice.recognition.exception.RecognitionUnavailableException;
import com.gameplatform.mainservice.alliance.dto.AllianceHistory;
import com.gameplatform.mainservice.alliance.dto.AttackPreview;
import com.gameplatform.mainservice.recognition.service.RecognitionService;
import com.gameplatform.mainservice.recognition.service.VisualTable;
import com.gameplatform.mainservice.recognition.service.NicknameMask;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import com.gameplatform.mainservice.alliance.entity.AllianceMember.Role;
import com.gameplatform.mainservice.alliance.entity.WarMode;
import com.gameplatform.mainservice.exception.exceptions.InvalidAuthenticationException;
import com.gameplatform.mainservice.exception.model.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/public/alliances")
public class AllianceController {
    private final AllianceService service;
    private final AllianceAccessService access;
    private final AllianceWarService wars;
    private final WarShareService shares;

    @PostMapping("/{id}/wars/{warId}/shares")
    public WarShareService.Link createShare(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                             @Valid @RequestBody WarShareService.Options options) {
        return shares.create(id, warId, userId(principal), options);
    }

    @PostMapping("/{id}/wars/{warId}/shares/preview")
    public WarShareService.Report previewShare(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                                @Valid @RequestBody WarShareService.Options options) {
        return shares.preview(id, warId, userId(principal), options);
    }

    @GetMapping("/{id}/wars/{warId}/shares")
    public List<WarShareService.Link> activeShares(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        return shares.active(id, warId, userId(principal));
    }

    @DeleteMapping("/{id}/wars/{warId}/shares/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeShare(Principal principal, @PathVariable UUID id, @PathVariable UUID warId, @PathVariable UUID token) {
        shares.revoke(id, warId, userId(principal), token);
    }
    private final AllianceDefenseService defenses;
    private final DefenseLabService defenseScanner;

    @GetMapping("/{id}/wars/{warId}/defenses/heroes")
    public List<AllianceDefenseService.Card> cards(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        return defenses.catalog(id,userId(principal),warId);
    }

    @PostMapping("/{id}/wars/{warId}/defenses/prepare")
    public DefenseLabService.Progress prepare(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        attacks.authorizeScan(id,warId,userId(principal));
        return defenseScanner.prepare(false);
    }

    @PostMapping(value="/{id}/wars/{warId}/defenses/scan",consumes="multipart/form-data")
    public List<DefenseLabService.Defense> scanDefenses(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
            @RequestParam Team team, @RequestPart("file") org.springframework.web.multipart.MultipartFile file) {
        return defenses.scan(id,userId(principal),warId,team,file);
    }

    @GetMapping("/{id}/wars/{warId}/defenses")
    public List<AllianceDefenseService.Lineup> lineups(Principal principal, @PathVariable UUID id,
            @PathVariable UUID warId, @RequestParam Team team) {
        return defenses.list(id,userId(principal),warId,team);
    }

    @PutMapping("/{id}/wars/{warId}/defenses")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveDefenses(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
            @RequestParam Team team, @Valid @RequestBody AllianceDefenseService.Changes changes) {
        defenses.save(id,userId(principal),warId,team,changes);
    }
    private final AllianceAttackService attacks;
    private final RecognitionService recognition;
    private final AllianceStatisticsService statistics;

    @GetMapping("/{id}/wars/{warId}/roster")
    public List<AllianceStatisticsService.RosterEntry> roster(Principal principal, @PathVariable UUID id,
                                                           @PathVariable UUID warId) {
        return statistics.roster(id, userId(principal), warId);
    }

    @PutMapping("/{id}/wars/{warId}/accounts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setAccounts(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                            @Valid @RequestBody AllianceStatisticsService.AccountCount input) {
        statistics.setAccounts(id, userId(principal), warId, input);
    }
    private final AllianceReviewService review;

    @GetMapping("/{id}/aliases")
    public List<AllianceReviewService.Alias> aliases(Principal principal, @PathVariable UUID id) {
        return review.aliases(id, userId(principal));
    }

    @PostMapping("/{id}/aliases")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addAlias(Principal principal, @PathVariable UUID id,
                         @Valid @RequestBody AllianceReviewService.Alias alias) {
        review.addAlias(id, userId(principal), alias);
    }

    @PostMapping("/{id}/aliases/batch")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addAliases(Principal principal, @PathVariable UUID id,
                           @Valid @RequestBody AllianceReviewService.AliasBatch input) {
        review.addAliases(id, userId(principal), input);
    }

    @DeleteMapping("/{id}/aliases")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeAlias(Principal principal, @PathVariable UUID id, @RequestParam String alias) {
        review.removeAlias(id, userId(principal), alias);
    }

    @GetMapping("/{id}/wars/{warId}/attacks/review")
    public AttackReview.Report duplicates(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        return review.existing(id, warId, userId(principal));
    }

    @PostMapping("/{id}/wars/{warId}/attacks/review")
    public AttackReview.Report preview(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                       @Valid @RequestBody AllianceHistory incoming) {
        var result = review.incoming(id, warId, userId(principal), AllianceReviewService.rows(incoming));
        if (!result.revision().equals(incoming.revision())) throw new AllianceAttackService.StaleHistoryException();
        return result;
    }

    public record ModeChange(@NotNull WarMode mode) {}

    @PutMapping("/{id}/wars/{warId}/unused")
    public AllianceWarService.War unused(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                         @Valid @RequestBody AllianceWarService.Unused input) {
        return wars.changeUnused(id, userId(principal), warId, input);
    }

    @RequestMapping(value = "/{id}/wars/{warId}/mode", method = {RequestMethod.PUT, RequestMethod.PATCH})
    public AllianceWarService.War mode(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
            @Valid @RequestBody ModeChange input) {
        return wars.changeMode(id, userId(principal), warId, input.mode());
    }

    @GetMapping("/{id}/statistics")
    public AllianceStatisticsService.Statistics statistics(Principal principal, @PathVariable UUID id,
            @RequestParam(required = false) WarMode mode) {
        return statistics.statistics(id, userId(principal), null, Team.BLUE, mode);
    }

    @GetMapping("/{id}/wars/{warId}/statistics")
    public AllianceStatisticsService.Statistics warStatistics(Principal principal, @PathVariable UUID id,
            @PathVariable UUID warId, @RequestParam(defaultValue = "BLUE") Team team) {
        return statistics.statistics(id, userId(principal), warId, team, null);
    }

    @GetMapping("/{id}/wars/{warId}/attacks")
    public AllianceHistory attacks(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        return attacks.history(id, warId, userId(principal));
    }

    @PutMapping("/{id}/wars/{warId}/attacks")
    public AllianceHistory saveAttacks(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                       @RequestParam(defaultValue = "false") boolean learn,
                                       @Valid @RequestBody AllianceHistory history) {
        return attacks.save(id, warId, userId(principal), history, learn);
    }

    public record VisualInput(@NotNull VisualTable.Area area,
            @NotNull @jakarta.validation.constraints.Size(max = 500)
            List<@NotNull @jakarta.validation.constraints.Pattern(regexp = "(BLUE|RED):[A-Za-z0-9+/]{128}") String> roster) {}

    @PostMapping(value = "/{id}/wars/{warId}/visual", consumes = "multipart/form-data")
    public VisualTable.Page visual(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
            @RequestPart("file") org.springframework.web.multipart.MultipartFile file,
            @Valid @RequestPart("input") VisualInput input,
            @RequestParam(defaultValue = "false") boolean samples) {
        var known = attacks.signatures(id, warId, userId(principal));
        return recognition.visual(file, input.area(), samples ? List.of() : input.roster(), known, samples);
    }

    public record Nicknames(@NotNull @Size(min = 1, max = 12) List<@NotNull @Valid NicknameMask> masks) {}

    @PostMapping("/{id}/wars/{warId}/visual/names")
    public List<String> nicknames(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                  @Valid @RequestBody Nicknames input) {
        attacks.authorizeScan(id, warId, userId(principal));
        return recognition.nicknames(input.masks());
    }

    @PostMapping("/{id}/wars/{warId}/attacks/preview")
    public AllianceHistory previewOutcomes(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                                           @Valid @RequestBody AttackPreview input) {
        return attacks.preview(id, warId, userId(principal), input);
    }

    public record ReviewedScan(@JsonUnwrapped ScanResponse scan, AttackReview.Report review, AllianceHistory preview) {
        public ReviewedScan(ScanResponse scan, AttackReview.Report review) {
            this(scan, review, null);
        }
    }

    @PostMapping(value = "/{id}/wars/{warId}/scan", consumes = "multipart/form-data")
    public ReviewedScan scan(Principal principal, @PathVariable UUID id, @PathVariable UUID warId,
                             MultipartHttpServletRequest request,
                             @RequestParam(required = false) Boolean newestFirst,
                             @RequestParam(defaultValue = "false") boolean prepend) {
        attacks.authorizeScan(id, warId, userId(principal));
        if (request.getFileMap().size() != 1 || request.getFiles("file").size() != 1) {
            throw new IllegalArgumentException("Upload exactly one screenshot in the file field");
        }
        var result = recognition.scan(request.getFiles("file").get(0));
        var report = review.incoming(id, warId, userId(principal), result.rows());
        var input = AllianceReviewService.scanPreview(result.rows(), report, newestFirst, prepend);
        return new ReviewedScan(result, report, attacks.preview(id, warId, userId(principal), input));
    }

    @ExceptionHandler(AllianceAttackService.StaleHistoryException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse stale(HttpServletRequest request) {
        return new ErrorResponse(OffsetDateTime.now(), 409, "Conflict", "War history changed",
                request.getRequestURI());
    }

    @ExceptionHandler(RecognitionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse unavailable(HttpServletRequest request, RecognitionUnavailableException failure) {
        return new ErrorResponse(OffsetDateTime.now(), 503, "Service Unavailable",
                failure instanceof RecognitionUnavailableException.Busy ? "SCANNER_BUSY" : "OCR unavailable",
                request.getRequestURI());
    }

    @GetMapping("/{id}/wars")
    public AllianceWarService.History history(Principal principal, @PathVariable UUID id,
                                              @RequestParam(defaultValue = "0") int page) {
        return wars.history(id, userId(principal), page);
    }

    @DeleteMapping("/{id}/wars/{warId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWar(Principal principal, @PathVariable UUID id, @PathVariable UUID warId) {
        wars.delete(id, userId(principal), warId);
    }

    @PostMapping("/{id}/wars")
    @ResponseStatus(HttpStatus.CREATED)
    public AllianceWarService.War createWar(Principal principal, @PathVariable UUID id,
                                            @Valid @RequestBody AllianceWarService.CreateWar input) {
        return wars.create(id, userId(principal), input);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AllianceResponse create(Principal principal, HttpServletRequest http, @Valid @RequestBody CreateAllianceRequest request) {
        return service.create(userId(principal), username(http), request);
    }

    @GetMapping
    public AllianceAccessService.SearchPage search(Principal principal, @RequestParam String query,
                                                    @RequestParam(defaultValue = "0") int page) {
        return access.search(userId(principal), query, page);
    }

    public record Application(@NotBlank @Size(max = 128) String nickname, @Size(max = 200) String message) {}

    @PostMapping("/{id}/requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void apply(Principal principal, @PathVariable UUID id,
                      @Valid @RequestBody Application input) {
        access.apply(id, userId(principal), input.nickname(), input.message());
    }

    @GetMapping("/{id}/requests")
    public List<AllianceAccessService.Request> pending(Principal principal, @PathVariable UUID id) {
        return access.pending(id, userId(principal));
    }

    public record Decision(@NotNull Boolean accept) {}
    public record RoleChange(@NotNull Role role) {}

    @PatchMapping("/{id}/requests/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(Principal principal, @PathVariable UUID id, @PathVariable UUID requestId,
                       @Valid @RequestBody Decision decision) {
        access.decide(id, userId(principal), requestId, decision.accept());
    }

    @GetMapping("/{id}/members")
    public List<AllianceAccessService.Member> members(Principal principal, @PathVariable UUID id) {
        return access.users(id, userId(principal));
    }

    public record NicknameChange(@NotBlank @Size(max = 128) String nickname) {}

    @PatchMapping("/{id}/members/{target}/nickname")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeNickname(Principal principal, @PathVariable UUID id, @PathVariable UUID target,
                               @Valid @RequestBody NicknameChange input) {
        access.changeNickname(id, userId(principal), target, input.nickname());
    }

    @PatchMapping("/{id}/members/{target}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeRole(Principal principal, @PathVariable UUID id, @PathVariable UUID target,
                           @Valid @RequestBody RoleChange change) {
        access.changeRole(id, userId(principal), target, change.role());
    }

    @DeleteMapping("/{id}/members/{target}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(Principal principal, @PathVariable UUID id, @PathVariable UUID target) {
        access.remove(id, userId(principal), target);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Principal principal, @PathVariable UUID id) {
        access.delete(id, userId(principal));
    }

    private String username(HttpServletRequest request) {
        String name = request.getHeader("X-User-Username");
        if (name == null || name.isBlank() || name.contains("@") || name.length() > 255) return null;
        return name.strip();
    }

    @GetMapping("/my")
    public List<AllianceResponse> mine(Principal principal) {
        return service.mine(userId(principal));
    }

    @GetMapping("/{slug}")
    public AllianceResponse get(Principal principal, @PathVariable String slug, HttpServletRequest http) {
        return service.get(userId(principal), slug, username(http));
    }

    @ExceptionHandler(AllianceService.SlugTakenException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public ErrorResponse conflict(HttpServletRequest request) {
        return new ErrorResponse(OffsetDateTime.now(), 409, "Conflict", "Alliance slug is already taken",
                request.getRequestURI());
    }

    private UUID userId(Principal principal) {
        try {
            return UUID.fromString(principal.getName());
        } catch (IllegalArgumentException ex) {
            throw new InvalidAuthenticationException("Invalid user ID", ex);
        }
    }
}
