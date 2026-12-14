package com.loguard.web;

import com.loguard.common.Env;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.Form;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Calls auth-service with the JAX-RS client (guide 8.4). The visitor's IP is forwarded in X-Forwarded-For:
 * without it, auth-service would see web-service as the caller of every login, and all visitors would look
 * like one single attacker to the BRUTE_FORCE rule.
 *
 * A new client per call: the default RESTEasy client keeps only one connection, which is not safe when two
 * visitors log in at the same time. Login traffic is small, so the cost does not matter here.
 * Configuration: AUTH_SERVICE_URL (default http://auth-service:8080).
 */
@ApplicationScoped
public class AuthClient {

    /** Returned instead of an HTTP status when auth-service cannot be reached or times out. */
    public static final int UNAVAILABLE = -1;

    private static final Logger LOG = Logger.getLogger(AuthClient.class.getName());

    private final String baseUrl = Env.get("AUTH_SERVICE_URL", "http://auth-service:8080");

    /** POST /api/login: 200 (ok), 401 (wrong password), 403 (IP blocked), 500 (auth-service failed) or UNAVAILABLE. */
    public int login(String user, String password, String visitorIp) {
        return post("/api/login", new Form().param("user", user).param("password", password), visitorIp);
    }

    /** POST /api/logout, so auth-service records the LOGOUT event. The result does not matter. */
    public void logout(String user, String visitorIp) {
        post("/api/logout", new Form().param("user", user), visitorIp);
    }

    private int post(String path, Form form, String visitorIp) {
        Client client = ClientBuilder.newBuilder()
                .connectTimeout(2, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .build();
        try (Response response = client.target(baseUrl).path(path)
                .request(MediaType.APPLICATION_JSON)
                .header("X-Forwarded-For", visitorIp)
                .post(Entity.form(form))) {
            return response.getStatus();
        } catch (RuntimeException e) {   // connection refused, timeout...
            LOG.warning("auth-service unavailable for " + path + ": " + e);
            return UNAVAILABLE;
        } finally {
            client.close();
        }
    }
}
