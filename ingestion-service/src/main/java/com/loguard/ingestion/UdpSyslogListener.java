package com.loguard.ingestion;

import com.loguard.common.Env;
import com.loguard.common.LogEvent;    // Student B
import com.loguard.common.LogParser;   // Student B
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.ejb.ConcurrencyManagement;
import jakarta.ejb.ConcurrencyManagementType;
import jakarta.ejb.Singleton;
import jakarta.ejb.Startup;
import jakarta.enterprise.concurrent.ManagedExecutorService;
import jakarta.inject.Inject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Receives syslog lines over UDP (port 5514) and hands them to the parser and the JMS producer.
 *
 * @Singleton @Startup: one instance, created when ingestion.war is deployed.
 * The receive loop never ends, so it runs on a thread of WildFly's ManagedExecutorService
 * (a server-managed thread, the Jakarta EE way to run background work) instead of a raw Thread.
 */
@Singleton
@Startup
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)   // no container lock: nothing here needs one
public class UdpSyslogListener {

    private static final Logger LOG = Logger.getLogger(UdpSyslogListener.class.getName());
    private static final int MAX_DATAGRAM = 8192;
    private static final LogParser PARSER = new LogParser();   // no state: one instance is thread-safe

    @Resource
    ManagedExecutorService executor;

    @Inject
    LogProducer producer;

    @Inject
    IngestionStats stats;

    private final int port = Env.getInt("INGESTION_UDP_PORT", 5514);
    private volatile DatagramSocket socket;

    @PostConstruct
    void start() {
        try {
            socket = new DatagramSocket(port);
            socket.setReceiveBufferSize(1 << 20);   // 1 MB kernel buffer: fewer lost datagrams during spikes
            executor.submit(this::loop);
            LOG.info("UDP syslog listener started on port " + port);
        } catch (SocketException e) {
            // HTTP ingestion keeps working even if UDP cannot start
            LOG.log(Level.SEVERE, "Cannot open UDP port " + port + ": UDP ingestion disabled", e);
        }
    }

    private void loop() {
        byte[] buffer = new byte[MAX_DATAGRAM];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
        while (!socket.isClosed()) {
            try {
                packet.setLength(buffer.length);
                socket.receive(packet);   // waits for the next datagram
                stats.udp();
                handle(new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                if (socket.isClosed()) {
                    return;   // normal stop (undeploy or shutdown)
                }
                LOG.warning("UDP receive failed: " + e);
            } catch (RuntimeException e) {
                stats.dropped();   // one bad datagram must never stop the listener
                LOG.warning("UDP datagram dropped: " + e);
            }
        }
    }

    private void handle(String line) {
        Optional<LogEvent> event = PARSER.parse(line);
        if (event.isPresent()) {
            stats.parsed();
            producer.send(event.get());
        } else {
            stats.rejected();
        }
    }

    @PreDestroy
    void stop() {
        if (socket != null) {
            socket.close();   // makes receive() throw, which ends the loop
        }
    }
}
