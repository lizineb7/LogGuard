package com.loguard.ingestion;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/**
 * Counters of the ingestion pipeline, shown by GET /ingestion/stats.
 * LongAdder is a counter that many threads can increment at the same time without locking.
 * (A CDI @ApplicationScoped bean, not an EJB @Singleton: an EJB singleton would lock every call.)
 */
@ApplicationScoped
public class IngestionStats {

    private final LongAdder udpReceived = new LongAdder();
    private final LongAdder httpReceived = new LongAdder();
    private final LongAdder parsedOk = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder enqueued = new LongAdder();
    private final LongAdder dropped = new LongAdder();

    public void udp() {
        udpReceived.increment();
    }

    public void http() {
        httpReceived.increment();
    }

    public void parsed() {
        parsedOk.increment();
    }

    /** A line that could not be parsed. */
    public void rejected() {
        rejected.increment();
    }

    public void enqueued() {
        enqueued.increment();
    }

    /** A parsed event that could not be put on the queue. */
    public void dropped() {
        dropped.increment();
    }

    public Map<String, Long> snapshot() {
        Map<String, Long> map = new LinkedHashMap<>();
        map.put("udpReceived", udpReceived.sum());
        map.put("httpReceived", httpReceived.sum());
        map.put("parsedOk", parsedOk.sum());
        map.put("rejected", rejected.sum());
        map.put("enqueued", enqueued.sum());
        map.put("dropped", dropped.sum());
        return map;
    }
}
