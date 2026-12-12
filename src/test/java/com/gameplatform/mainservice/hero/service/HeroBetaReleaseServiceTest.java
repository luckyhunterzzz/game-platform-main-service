package com.gameplatform.mainservice.hero.service;

import com.gameplatform.mainservice.common.domain.enums.ContentStatus;
import com.gameplatform.mainservice.config.PublicCacheEvictionService;
import com.gameplatform.mainservice.hero.domain.entity.Hero;
import com.gameplatform.mainservice.hero.dto.json.LocalizedTextJson;
import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.kafka.event.HeroBetaReviewRequiredEvent;
import com.gameplatform.mainservice.outbox.service.OutboxEventService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class HeroBetaReleaseServiceTest {

    private final OffsetDateTime now = OffsetDateTime.parse("2026-12-31T08:00:00Z");
    private final LocalDate today = now.toLocalDate();
    private final HeroRepository heroes = mock(HeroRepository.class);
    private final OutboxEventService outbox = mock(OutboxEventService.class);
    private final PublicCacheEvictionService caches = mock(PublicCacheEvictionService.class);
    private final HeroBetaReleaseScheduler scheduler = new HeroBetaReleaseScheduler(
            new HeroBetaReleaseService(heroes, outbox, Clock.fixed(now.toInstant(), ZoneOffset.UTC)), caches
    );

    @Test
    void runsOncePerDayAtEightUtc() throws NoSuchMethodException {
        Scheduled schedule = HeroBetaReleaseScheduler.class.getMethod("releaseDueHeroes").getAnnotation(Scheduled.class);
        assertThat(schedule.zone()).isEqualTo("UTC");
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        String expression = yaml.getObject().getProperty("app.hero-beta-release.cron");
        CronExpression cron = CronExpression.parse(expression);
        assertThat(cron.next(now.minusHours(8))).isEqualTo(now);
        assertThat(cron.next(now)).isEqualTo(now.plusDays(1));
    }

    @Test
    void groupsDueAndOverdueHeroesAndDoesNotRepeatOnNextRun() {
        Hero overdue = beta(1L, today.minusDays(2));
        Hero due = beta(2L, today);
        Hero future = beta(3L, today.plusDays(1));
        List<Hero> all = List.of(overdue, due, future);
        when(heroes.findAllByStatusAndReleaseDateLessThanEqualOrderByIdAsc(ContentStatus.BETA, today))
                .thenAnswer(call -> all.stream()
                        .filter(hero -> hero.getStatus() == call.getArgument(0, ContentStatus.class))
                        .filter(hero -> !hero.getReleaseDate().isAfter(call.getArgument(1, LocalDate.class)))
                        .toList());

        scheduler.releaseDueHeroes();
        scheduler.releaseDueHeroes();

        assertThat(List.of(overdue, due)).allSatisfy(hero -> {
            assertThat(hero.getStatus()).isEqualTo(ContentStatus.DRAFT);
            assertThat(hero.getUpdatedAt()).isEqualTo(now);
            assertThat(hero.getUpdatedBy()).isEqualTo("SYSTEM");
            assertThat(hero.getUpdatedByEmail()).isNull();
        });
        assertThat(future.getStatus()).isEqualTo(ContentStatus.BETA);
        verify(caches).evictHeroCaches();
        ArgumentCaptor<HeroBetaReviewRequiredEvent> event = ArgumentCaptor.forClass(HeroBetaReviewRequiredEvent.class);
        verify(outbox).enqueueHeroBetaReviewRequired(event.capture());
        assertThat(event.getValue().eventId()).isNotNull();
        assertThat(event.getValue().createdAt()).isEqualTo(now);
        assertThat(event.getValue().heroes()).containsExactly(
                new HeroBetaReviewRequiredEvent.HeroItem(1L, "Hero 1", "hero-1", today.minusDays(2)),
                new HeroBetaReviewRequiredEvent.HeroItem(2L, "Hero 2", "hero-2", today)
        );
    }

    @Test
    void doesNothingWhenNoHeroesAreDue() {
        scheduler.releaseDueHeroes();
        verifyNoInteractions(outbox, caches);
    }

    private Hero beta(long id, LocalDate date) {
        return Hero.builder().id(id).slug("hero-" + id).nameJson(new LocalizedTextJson(null, "Hero " + id))
                .status(ContentStatus.BETA).releaseDate(date).updatedByEmail("editor@example.com").build();
    }
}
