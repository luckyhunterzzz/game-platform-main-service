package com.gameplatform.mainservice.outbox.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.gameplatform.mainservice.kafka.event.HeroBetaReviewRequiredEvent;
import com.gameplatform.mainservice.kafka.event.HeroBugReportCreatedEvent;
import com.gameplatform.mainservice.kafka.producer.HeroBetaReviewEventProducer;
import com.gameplatform.mainservice.kafka.producer.HeroBugReportEventProducer;
import com.gameplatform.mainservice.outbox.domain.entity.OutboxEvent;
import com.gameplatform.mainservice.outbox.repository.OutboxEventRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class OutboxEventServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    void retriesTheSameBatchAfterFailedKafkaAcknowledgementWithoutBlockingBugReports() {
        OutboxEventRepository repository = mock(OutboxEventRepository.class);
        KafkaTemplate<String, HeroBetaReviewRequiredEvent> kafka = mock(KafkaTemplate.class);
        HeroBetaReviewEventProducer producer = new HeroBetaReviewEventProducer(kafka);
        String topic = "hero-beta-review-required";
        ReflectionTestUtils.setField(producer, "topic", topic);
        OffsetDateTime now = OffsetDateTime.parse("2026-12-31T08:00:00Z");
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        HeroBugReportEventProducer bugReports = mock(HeroBugReportEventProducer.class);
        OutboxEventService service = new OutboxEventService(repository, mapper, bugReports,
                producer, Clock.fixed(now.toInstant(), ZoneOffset.UTC));
        ReflectionTestUtils.setField(service, "batchSize", 100);
        HeroBetaReviewRequiredEvent event = new HeroBetaReviewRequiredEvent(UUID.randomUUID(), now,
                List.of(new HeroBetaReviewRequiredEvent.HeroItem(1L, "Hero", "hero", now.toLocalDate())));

        service.enqueueHeroBetaReviewRequired(event);
        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(repository).save(captor.capture());
        OutboxEvent pending = captor.getValue();
        assertThat(pending.getEventType()).isEqualTo("HERO_BETA_REVIEW_REQUIRED");
        assertThat(pending.getAggregateId()).isEqualTo(event.eventId());
        assertThat(pending.getPayload().at("/heroes/0/releaseDate").asText()).isEqualTo("2026-12-31");
        HeroBugReportCreatedEvent report = new HeroBugReportCreatedEvent(UUID.randomUUID(), UUID.randomUUID(),
                2L, "other-hero", "Other Hero", null, "Player", "Incorrect stats", now);
        OutboxEvent pendingReport = OutboxEvent.builder()
                .eventType(OutboxEventService.HERO_BUG_REPORT_CREATED_EVENT_TYPE)
                .payload(mapper.valueToTree(report)).build();
        when(repository.lockPendingEvents(100))
                .thenReturn(List.of(pending, pendingReport))
                .thenReturn(List.of(pending));
        when(kafka.send(topic, event.eventId().toString(), event))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("Kafka unavailable")))
                .thenReturn(CompletableFuture.completedFuture(null));

        assertThat(service.dispatchPendingEvents()).isOne();
        assertThat(pendingReport.isProcessed()).isTrue();
        verify(bugReports).sendHeroBugReportCreated(report);
        assertThat(pending.isProcessed()).isFalse();
        assertThat(pending.getProcessedAt()).isNull();
        assertThat(service.dispatchPendingEvents()).isOne();
        assertThat(pending.isProcessed()).isTrue();
        assertThat(pending.getProcessedAt()).isEqualTo(now);
        verify(kafka, times(2)).send(topic, event.eventId().toString(), event);
    }
}
