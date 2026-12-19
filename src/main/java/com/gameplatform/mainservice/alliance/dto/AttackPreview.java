package com.gameplatform.mainservice.alliance.dto;

import com.gameplatform.mainservice.recognition.model.Team;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;

public record AttackPreview(@NotBlank @Pattern(regexp = "[0-9]{1,19}") String revision,
                            @NotNull @Size(max = 2000) List<@NotNull @Valid Draft> attacks,
                            Boolean newestFirst, boolean prepend, boolean replace) {
    // OCR and partially edited rows may still be missing values. Save validation stays strict.
    public record Draft(@Size(max = 128) String leftName, @Min(0) @Max(1500) Integer score,
                        @Size(max = 128) String rightName, Team team, Boolean targetDefeated, Boolean cleanup) {
        public AllianceHistory.Attack attack() {
            return new AllianceHistory.Attack(leftName, score, rightName, team, null, null, null, null, targetDefeated, cleanup);
        }
    }
}
