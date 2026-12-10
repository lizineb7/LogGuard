package com.loguard.ingestion;

import com.loguard.common.LogEvent;   // Student B
import jakarta.annotation.Resource;
import jakarta.ejb.Stateless;
import jakarta.inject.Inject;
import jakarta.jms.JMSConnectionFactory;
import jakarta.jms.JMSContext;
import jakarta.jms.Queue;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.util.logging.Logger;

/**
 * Puts one LogEvent on the JMS queue "logs", as JSON text (JSON-B).
 * The LogConsumer MDB in ROOT.war reads it on the other side.
 *
 * java:/JmsXA is WildFly's pooled in-VM connection factory (same server, no network).
 * The queue itself is created by deploy/wildfly/configure.cli.
 */
@Stateless
public class LogProducer {

    private static final Logger LOG = Logger.getLogger(LogProducer.class.getName());
    private static final Jsonb JSONB = JsonbBuilder.create();   // thread-safe, created once

    @Inject
    @JMSConnectionFactory("java:/JmsXA")
    JMSContext jms;

    @Resource(lookup = "java:/jms/queue/logs")
    Queue queue;

    @Inject
    IngestionStats stats;

    public void send(LogEvent event) {
        try {
            jms.createProducer().send(queue, JSONB.toJson(event));
            stats.enqueued();
        } catch (RuntimeException e) {
            // never block or crash the listener: count it and move on
            stats.dropped();
            LOG.warning("Could not enqueue a log event: " + e);
        }
    }
}
