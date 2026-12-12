package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;

import java.util.EnumSet;
import java.util.List;

public record HeroCatalogVisibility(boolean includeDrafts, boolean includeBeta) {

    public List<ContentStatus> statuses() {
        EnumSet<ContentStatus> statuses = EnumSet.of(ContentStatus.READY);
        if (includeDrafts) {
            statuses.add(ContentStatus.DRAFT);
        }
        if (includeBeta) {
            statuses.add(ContentStatus.BETA);
        }
        return List.copyOf(statuses);
    }

    public List<String> statusNames() {
        return statuses().stream().map(Enum::name).toList();
    }
}
