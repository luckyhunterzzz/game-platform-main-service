package com.gameplatform.mainservice.alliance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAllianceRequest(
        @NotBlank String name,
        @NotBlank @Size(min = 3, max = 50) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*") String slug
) {}
