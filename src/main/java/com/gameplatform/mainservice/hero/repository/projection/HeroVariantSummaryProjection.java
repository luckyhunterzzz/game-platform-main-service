package com.gameplatform.mainservice.hero.repository.projection;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;

public interface HeroVariantSummaryProjection {
    Long getId();
    String getSlug();
    String getName();
    ContentStatus getStatus();
    Integer getCostumeIndex();
    String getImageBucket();
    String getImageObjectKey();
    String getPreviewBucket();
    String getPreviewObjectKey();
    String getElementName();
    String getRarityName();
    Integer getRarityStars();
}
