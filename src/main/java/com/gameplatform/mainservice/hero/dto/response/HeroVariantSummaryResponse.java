package com.gameplatform.mainservice.hero.dto.response;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;

public record HeroVariantSummaryResponse(
        Long id,
        String slug,
        String name,
        ContentStatus status,
        Integer costumeIndex,
        String imageUrl,
        String previewUrl,
        String elementName,
        String rarityName,
        Integer rarityStars
) {
}
