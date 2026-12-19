package com.gameplatform.mainservice.alliance.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.gameplatform.mainservice.recognition.model.Team;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

public record AllianceHistory(
        @NotBlank @Pattern(regexp = "[0-9]{1,19}") String revision,
        @NotNull @Size(max = 2000) List<@NotNull @Valid Attack> attacks,
        Boolean newestFirst
) {
    public record Estimate(Boolean defeated, Boolean cleanup, java.math.BigDecimal averagePoints,
                           int cyclePoints, Integer thresholdPoints, boolean needsReview) {}

    public enum Outcome { UNKNOWN, SUCCESS, SUCCESS_ONE_SHOT, SUCCESS_CLEANUP, FAIL, FAIL_FULL_ATTACK, FAIL_CLEANUP }

    public record Attack(
            @NotBlank @Size(max = 128) String leftName,
            @NotNull @Min(0) @Max(1500) Integer score,
            @NotBlank @Size(max = 128) String rightName,
            @NotNull Team team,
            @Size(max = 128) String leftOcr,
            @Size(max = 128) String rightOcr,
            @Pattern(regexp = "[A-Za-z0-9+/]{128}") String leftPattern,
            @Pattern(regexp = "[A-Za-z0-9+/]{128}") String rightPattern,
            Boolean targetDefeated, Boolean cleanup,
            @JsonProperty(access = JsonProperty.Access.READ_ONLY) Estimate estimate
    ) {
        public Attack(String leftName, Integer score, String rightName, Team team, String leftOcr,
                      String rightOcr, String leftPattern, String rightPattern, Boolean targetDefeated, Boolean cleanup) {
            this(leftName, score, rightName, team, leftOcr, rightOcr, leftPattern, rightPattern, targetDefeated, cleanup, null);
        }

        public Attack {
            leftName = clean(leftName);
            rightName = clean(rightName);
            leftOcr = clean(leftOcr);
            rightOcr = clean(rightOcr);
        }

        private static String clean(String name) {
            if (name == null) return null;
            if (name.indexOf(0) >= 0) throw new IllegalArgumentException("Invalid nickname");
            return name.strip();
        }

        @JsonProperty(value = "outcome", access = JsonProperty.Access.READ_ONLY)
        public Outcome outcome() {
            Boolean won = estimate == null ? targetDefeated : estimate.defeated();
            Boolean finishing = estimate == null ? cleanup : estimate.cleanup();
            if (won == null) return Outcome.UNKNOWN;
            if (finishing == null) return won ? Outcome.SUCCESS : Outcome.FAIL;
            if (won) return finishing ? Outcome.SUCCESS_CLEANUP : Outcome.SUCCESS_ONE_SHOT;
            return finishing ? Outcome.FAIL_CLEANUP : Outcome.FAIL_FULL_ATTACK;
        }
    }
}
