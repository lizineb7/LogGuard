package com.loguard.processing.mdb;

import com.loguard.common.LogEvent;                    // Student B
import com.loguard.processing.index.IndexBuffer;
import com.loguard.processing.rules.RuleEngine;        // Student B
import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.MessageDriven;
import jakarta.inject.Inject;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.jms.TextMessage;
import jakarta.json.bind.Jsonb;
import jakarta.json.bind.JsonbBuilder;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Message-Driven Bean: WildFly calls onMessage() for every message on the queue "logs".
 * Up to 4 instances run in parallel (maxSession).
 *
 * Each event goes to two places:
 *   1. IndexBuffer -> Elasticsearch (search and Grafana dashboards)
 *   2. RuleEngine  -> detection rules -> alerts (Student B)
 */
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:/jms/queue/logs"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue"),
        @ActivationConfigProperty(propertyName = "maxSession", propertyValue = "4")})
public class LogConsumer implements MessageListener {

    private static final Logger LOG = Logger.getLogger(LogConsumer.class.getName());
    private static final Jsonb JSONB = JsonbBuilder.create();

    @Inject
    IndexBuffer buffer;

    @Inject
    RuleEngine rules;

    @Override
    public void onMessage(Message message) {
        try {
            String json = ((TextMessage) message).getText();
            LogEvent event = JSONB.fromJson(json, LogEvent.class);
            // FINE: hidden by default now that Elasticsearch stores every event (it was INFO on Day 2)
            LOG.fine(() -> "MDB received: " + json);
            buffer.add(event);
            rules.process(event);
        } catch (Exception e) {
            // log and swallow: a poison message must not be redelivered forever
            LOG.log(Level.WARNING, "Dropping an unreadable log message", e);
        }
    }
}
