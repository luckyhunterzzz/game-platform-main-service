package com.gameplatform.mainservice.kafka.event;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record HeroBetaReviewRequiredEvent(
        UUID eventId,
        OffsetDateTime createdAt,
        List<HeroItem> heroes
) {
    public record HeroItem(Long heroId, String heroName, String heroSlug, LocalDate releaseDate) {
    }
}
