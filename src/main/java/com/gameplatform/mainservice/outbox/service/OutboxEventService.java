package com.gameplatform.mainservice.outbox.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gameplatform.mainservice.kafka.event.HeroBetaReviewRequiredEvent;
import com.gameplatform.mainservice.kafka.event.HeroBugReportCreatedEvent;
import com.gameplatform.mainservice.kafka.producer.HeroBetaReviewEventProducer;
import com.gameplatform.mainservice.kafka.producer.HeroBugReportEventProducer;
import com.gameplatform.mainservice.outbox.domain.entity.OutboxEvent;
import com.gameplatform.mainservice.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxEventService {

    public static final String HERO_BUG_REPORT_AGGREGATE_TYPE = "BUG_REPORT";
    public static final String HERO_BUG_REPORT_CREATED_EVENT_TYPE = "HERO_BUG_REPORT_CREATED";
    public static final String HERO_BETA_REVIEW_REQUIRED_EVENT_TYPE = "HERO_BETA_REVIEW_REQUIRED";

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final HeroBugReportEventProducer heroBugReportEventProducer;
    private final HeroBetaReviewEventProducer heroBetaReviewEventProducer;
    private final Clock clock;

    @Value("${app.outbox.batch-size:100}")
    private int batchSize;

    @Transactional
    public void enqueueHeroBugReportCreated(UUID aggregateId, HeroBugReportCreatedEvent event) {
        enqueue(HERO_BUG_REPORT_AGGREGATE_TYPE, aggregateId, HERO_BUG_REPORT_CREATED_EVENT_TYPE, event);
    }

    @Transactional
    public void enqueueHeroBetaReviewRequired(HeroBetaReviewRequiredEvent event) {
        enqueue("HERO_BETA_RELEASE_BATCH", event.eventId(), HERO_BETA_REVIEW_REQUIRED_EVENT_TYPE, event);
    }

    private void enqueue(String aggregateType, UUID aggregateId, String eventType, Object event) {
        JsonNode payload = objectMapper.valueToTree(event);

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(UUID.randomUUID())
                .aggregateType(aggregateType)
                .aggregateId(aggregateId)
                .eventType(eventType)
                .payload(payload)
                .createdAt(OffsetDateTime.now(clock))
                .processed(false)
                .build();

        outboxEventRepository.save(outboxEvent);
    }

    @Transactional
    public int dispatchPendingEvents() {
        List<OutboxEvent> candidates = outboxEventRepository.lockPendingEvents(Math.min(batchSize, 100));
        int processedCount = 0;

        for (OutboxEvent event : candidates) {
            if (HERO_BUG_REPORT_CREATED_EVENT_TYPE.equals(event.getEventType())) {
                heroBugReportEventProducer.sendHeroBugReportCreated(
                        objectMapper.convertValue(event.getPayload(), HeroBugReportCreatedEvent.class)
                );
            } else if (HERO_BETA_REVIEW_REQUIRED_EVENT_TYPE.equals(event.getEventType())) {
                try {
                    heroBetaReviewEventProducer.send(
                            objectMapper.convertValue(event.getPayload(), HeroBetaReviewRequiredEvent.class)
                    );
                } catch (RuntimeException exception) {
                    log.error("Beta review event {} remains pending for retry", event.getId(), exception);
                    continue;
                }
            } else {
                log.warn("Skipping unsupported outbox event type: {}", event.getEventType());
                continue;
            }
            event.setProcessed(true);
            event.setProcessedAt(OffsetDateTime.now(clock));
            processedCount++;
        }

        return processedCount;
    }
}
