package com.gameplatform.mainservice.hero.dto.response;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.hero.dto.json.CostumeBonusJson;

public record HeroCostumeResponse(
        Long id,
        String slug,
        String name,
        ContentStatus status,
        Integer costumeIndex,
        CostumeBonusJson bonus
) {}
