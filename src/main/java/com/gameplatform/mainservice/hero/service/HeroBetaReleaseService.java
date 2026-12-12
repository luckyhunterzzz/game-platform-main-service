package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.hero.domain.entity.Hero;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.kafka.event.HeroBetaReviewRequiredEvent;
import com.gameplatform.mainservice.outbox.service.OutboxEventService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class HeroBetaReleaseService {

    private final HeroRepository heroRepository;
    private final OutboxEventService outboxEventService;
    private final Clock clock;

    @Transactional
    public int releaseDueHeroes() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<Hero> heroes = heroRepository.findAllByStatusAndReleaseDateLessThanEqualOrderByIdAsc(
                ContentStatus.BETA, now.toLocalDate()
        );
        if (heroes.isEmpty()) {
            return 0;
        }

        for (Hero hero : heroes) {
            hero.setStatus(ContentStatus.DRAFT);
            hero.setUpdatedAt(now);
            hero.setUpdatedBy("SYSTEM");
            hero.setUpdatedByEmail(null);
        }

        List<HeroBetaReviewRequiredEvent.HeroItem> items = heroes.stream()
                .map(hero -> new HeroBetaReviewRequiredEvent.HeroItem(
                        hero.getId(), HeroPublicService.resolveHeroDisplayName(hero), hero.getSlug(), hero.getReleaseDate()
                ))
                .toList();
        outboxEventService.enqueueHeroBetaReviewRequired(new HeroBetaReviewRequiredEvent(UUID.randomUUID(), now, items));
        return heroes.size();
    }
}
