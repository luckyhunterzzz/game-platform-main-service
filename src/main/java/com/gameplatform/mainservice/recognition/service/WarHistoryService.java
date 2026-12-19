package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.recognition.model.WarHistory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class WarHistoryService {
    private static final WarHistory EMPTY = new WarHistory("0", List.of());
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    private record Session(WarHistory history, Instant lastAccess) {}

    public WarHistory get(String user) {
        var session = sessions.computeIfPresent(user, (key, old) -> new Session(old.history(), Instant.now()));
        return session == null ? EMPTY : session.history();
    }

    public WarHistory save(String user, WarHistory update) {
        return sessions.compute(user, (key, old) -> {
            WarHistory current = old == null ? EMPTY : old.history();
            if (!current.revision().equals(update.revision())) {
                throw new IllegalArgumentException("History changed or expired. Reload the page before saving.");
            }
            var history = new WarHistory(UUID.randomUUID().toString(), List.copyOf(update.attacks()));
            return new Session(history, Instant.now());
        }).history();
    }

    @Scheduled(fixedDelayString = "PT30M")
    void expire() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        sessions.entrySet().removeIf(entry -> entry.getValue().lastAccess().isBefore(cutoff));
    }
}
