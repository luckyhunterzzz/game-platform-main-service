package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.config.PublicCacheEvictionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.hero-beta-release.enabled", havingValue = "true", matchIfMissing = true)
public class HeroBetaReleaseScheduler {

    private final HeroBetaReleaseService releaseService;
    private final PublicCacheEvictionService cacheEvictionService;

    @Scheduled(cron = "${app.hero-beta-release.cron}", zone = "UTC")
    public void releaseDueHeroes() {
        int released = releaseService.releaseDueHeroes();
        if (released > 0) {
            cacheEvictionService.evictHeroCaches();
            log.info("Moved {} beta heroes to DRAFT for review", released);
        }
    }
}
