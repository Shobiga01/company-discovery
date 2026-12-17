package com.onboarding.mcp.research;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Bounded in-memory store of recent {@link ResearchTrace} records for developer inspection.
 */
@Component
public class ResearchTraceStore {

    private static final int MAX_TRACES = 20;

    private final Deque<ResearchTrace> history = new ArrayDeque<>();
    private final Map<String, ResearchTrace> latestByDomain = new ConcurrentHashMap<>();

    public synchronized void record(ResearchTrace trace) {
        if (trace == null) {
            return;
        }
        history.addFirst(trace);
        while (history.size() > MAX_TRACES) {
            history.removeLast();
        }
        if (trace.domain() != null) {
            latestByDomain.put(trace.domain(), trace);
        }
    }

    public synchronized Optional<ResearchTrace> latest() {
        return Optional.ofNullable(history.peekFirst());
    }

    public Optional<ResearchTrace> findByDomain(String domain) {
        if (domain == null || domain.isBlank()) {
            return latest();
        }
        return Optional.ofNullable(latestByDomain.get(domain.trim().toLowerCase()));
    }
}
