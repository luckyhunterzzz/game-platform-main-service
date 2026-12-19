package com.gameplatform.mainservice.recognition.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

public record WarHistory(
        @NotBlank String revision,
        @NotNull @Size(max = 2000) List<@NotNull @Valid Attack> attacks
) {
    public record Attack(
            @NotBlank @Size(max = 128) String leftName,
            @NotNull @Min(0) @Max(999) Integer score,
            @NotBlank @Size(max = 128) String rightName,
            @NotNull Team team,
            @Size(max = 128) String leftOcr,
            @Size(max = 128) String rightOcr,
            @Pattern(regexp = "[A-Za-z0-9+/]{128}") String leftPattern,
            @Pattern(regexp = "[A-Za-z0-9+/]{128}") String rightPattern
    ) {}
}
