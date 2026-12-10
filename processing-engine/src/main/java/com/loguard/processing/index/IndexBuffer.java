package com.loguard.processing.index;

import com.loguard.common.LogEvent;   // Student B
import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Schedule;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.inject.Inject;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Collects log events in memory and writes them to Elasticsearch in batches (one HTTP request per
 * 100 events instead of one per event).
 *
 * A batch is sent when 100 events are waiting, and in any case every 2 seconds (EJB timer).
 * If Elasticsearch is down, events stay in memory (at most 10 000; beyond that the oldest are dropped
 * and counted) and are sent when it comes back. Each event goes to the daily index logs-YYYY.MM.dd,
 * which takes its mappings from the template installed first.
 *
 * @Singleton @Startup: one instance, created at deployment so the timer starts at once.
 * Bean-managed concurrency: the queue and counters are thread-safe by themselves, no container lock.
 * NOT_SUPPORTED: no transaction, it only makes HTTP calls (and never rolls back the MDB's message).
 */
@Singleton
@Startup
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
@TransactionAttribute(TransactionAttributeType.NOT_SUPPORTED)
public class IndexBuffer {

    static final int BATCH_SIZE = 100;
    static final int MAX_BUFFERED = 10_000;
    private static final int MAX_BATCHES_PER_FLUSH = 20;

    private static final Logger LOG = Logger.getLogger(IndexBuffer.class.getName());
    private static final DateTimeFormatter INDEX_DAY =
            DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneOffset.UTC);
    private static final Jsonb JSONB = JsonbBuilder.create();

    @Inject
    EsClient es;

    private final ConcurrentLinkedDeque<LogEvent> queue = new ConcurrentLinkedDeque<>();
    private final AtomicInteger size = new AtomicInteger();
    private final ReentrantLock flushLock = new ReentrantLock();

    private final LongAdder indexed = new LongAdder();
    private final LongAdder dropped = new LongAdder();
    private final LongAdder refusedByEs = new LongAdder();

    private volatile boolean templateReady;
    private volatile boolean esUp = true;

    /** Called by the MDB for every event. Never throws. */
    public void add(LogEvent event) {
        if (event == null) {
            return;
        }
        queue.offerLast(event);
        if (size.incrementAndGet() > MAX_BUFFERED) {
            dropOldest();
        }
        // flush early only when Elasticsearch works; otherwise the timer retries (never block the MDB)
        if (size.get() >= BATCH_SIZE && esUp && templateReady) {
            flush();
        }
    }

    @Schedule(second = "*/2", minute = "*", hour = "*", persistent = false)
    void tick() {
        flush();
    }

    /** Sends what is waiting. Only one thread flushes at a time; the others return at once. */
    public void flush() {
        if (!flushLock.tryLock()) {
            return;
        }
        try {
            if (!templateReady) {
                templateReady = es.putTemplate();   // mappings first, or the daily index gets wrong types
                if (!templateReady) {
                    return;
                }
            }
            for (int i = 0; i < MAX_BATCHES_PER_FLUSH && !queue.isEmpty(); i++) {
                if (!sendOneBatch()) {
                    return;
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Flush to Elasticsearch failed", e);
        } finally {
            flushLock.unlock();
        }
    }

    /** @return false if Elasticsearch could not be reached (the batch is put back) */
    private boolean sendOneBatch() {
        List<LogEvent> batch = new ArrayList<>(BATCH_SIZE);
        LogEvent event;
        while (batch.size() < BATCH_SIZE && (event = queue.pollFirst()) != null) {
            size.decrementAndGet();
            batch.add(event);
        }
        if (batch.isEmpty()) {
            return false;
        }
        try {
            int refused = es.bulk(toNdjson(batch));
            indexed.add(batch.size() - refused);
            refusedByEs.add(refused);
            if (!esUp) {
                esUp = true;
                LOG.info("Elasticsearch reachable again, " + size.get() + " buffered event(s) left");
            }
            return true;
        } catch (IOException e) {
            // put the batch back at the front, in the same order, and retry at the next tick
            for (int i = batch.size() - 1; i >= 0; i--) {
                queue.offerFirst(batch.get(i));
                size.incrementAndGet();
            }
            while (size.get() > MAX_BUFFERED) {
                dropOldest();
            }
            if (esUp) {
                esUp = false;
                LOG.warning("Elasticsearch unreachable, buffering logs in memory: " + e.getMessage());
            }
            return false;
        }
    }

    private void dropOldest() {
        if (queue.pollFirst() != null) {
            size.decrementAndGet();
            dropped.increment();
        }
    }

    /** Bulk format: {"index":{"_index":"logs-2026.12.10"}} then the event as JSON, one line each. */
    static String toNdjson(List<LogEvent> events) {
        StringBuilder sb = new StringBuilder(events.size() * 400);
        for (LogEvent event : events) {
            Instant ts = event.getTimestamp() != null ? event.getTimestamp() : Instant.now();
            sb.append("{\"index\":{\"_index\":\"logs-").append(INDEX_DAY.format(ts)).append("\"}}\n");
            sb.append(JSONB.toJson(event)).append('\n');
        }
        return sb.toString();
    }

    /** Counters for the system health API and debugging. */
    public Map<String, Object> stats() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("buffered", size.get());
        map.put("indexed", indexed.sum());
        map.put("dropped", dropped.sum());
        map.put("refusedByElasticsearch", refusedByEs.sum());
        map.put("elasticsearchUp", esUp);
        map.put("templateReady", templateReady);
        return map;
    }
}
