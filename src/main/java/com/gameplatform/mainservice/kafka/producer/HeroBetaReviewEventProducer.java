package com.gameplatform.mainservice.kafka.producer;

import com.gameplatform.mainservice.kafka.event.HeroBetaReviewRequiredEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class HeroBetaReviewEventProducer {

    private final KafkaTemplate<String, HeroBetaReviewRequiredEvent> heroBetaReviewRequiredKafkaTemplate;

    @Value("${app.kafka.topics.hero-beta-review-required}")
    private String topic;

    public void send(HeroBetaReviewRequiredEvent event) {
        heroBetaReviewRequiredKafkaTemplate.send(topic, event.eventId().toString(), event).join();
    }
}
