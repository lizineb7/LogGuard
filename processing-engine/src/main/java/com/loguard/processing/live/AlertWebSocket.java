package com.loguard.processing.live;

import jakarta.websocket.CloseReason;
import jakarta.websocket.OnClose;
import jakarta.websocket.OnError;
import jakarta.websocket.OnMessage;
import jakarta.websocket.OnOpen;
import jakarta.websocket.Session;
import jakarta.websocket.server.ServerEndpoint;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Live alerts for the UI (guide 13.2, Student B): ws://host:8080/ws/alerts.
 *
 * The browser opens this WebSocket once it is logged in. When the rule engine creates an alert, AlertBroadcaster
 * sends one JSON message to every open connection, and the UI shows a toast and refreshes its counters:
 *   {"type": "ALERT_CREATED", "alert": {"id": 13, "rule": "BRUTE_FORCE", "severity": "HIGH", ...}}
 *
 * Security: /ws/* is protected in web.xml (ANALYST or ADMIN), so the handshake is refused (401) without a valid
 * login session. The browser sends the session cookie with the handshake automatically (same origin).
 *
 * The container creates one instance of this class per connection, so the open sessions are kept in a static set.
 */
@ServerEndpoint("/ws/alerts")
public class AlertWebSocket {

    private static final Logger LOG = Logger.getLogger(AlertWebSocket.class.getName());
    private static final Set<Session> SESSIONS = ConcurrentHashMap.newKeySet();

    @OnOpen
    public void open(Session session) {
        SESSIONS.add(session);
        LOG.fine(() -> "Live alerts: connection opened (" + SESSIONS.size() + " open)");
    }

    /** The UI sends "ping" every 30 s so idle connections are not closed by a proxy; we answer "pong". */
    @OnMessage
    public void message(String text, Session session) {
        if ("ping".equals(text)) {
            send(session, "pong");
        }
    }

    @OnClose
    public void close(Session session, CloseReason reason) {
        SESSIONS.remove(session);
    }

    @OnError
    public void error(Session session, Throwable error) {
        SESSIONS.remove(session);
        LOG.fine(() -> "Live alerts: connection error: " + error);
    }

    /** Sends the text to every open connection; returns how many received it. */
    static int broadcast(String text) {
        int sent = 0;
        for (Session session : SESSIONS) {
            if (session.isOpen() && send(session, text)) {
                sent++;
            } else {
                SESSIONS.remove(session);
            }
        }
        return sent;
    }

    static int openConnections() {
        return SESSIONS.size();
    }

    /** One message at a time per connection (synchronized): two alerts at once must not interleave. */
    private static boolean send(Session session, String text) {
        synchronized (session) {
            try {
                session.getBasicRemote().sendText(text);
                return true;
            } catch (IOException | IllegalStateException e) {
                return false;
            }
        }
    }
}
