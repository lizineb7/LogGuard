package com.loguard.common;

import jakarta.json.bind.annotation.JsonbProperty;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

public class LogEvent {

    @JsonbProperty("ts")
    private Instant timestamp;
    private String service;
    private String level;
    private String event;
    private String ip;
    private String user;
    private String method;
    private String path;
    private String reason;
    private String raw;
    private Long latencyMs;
    private Integer status;
    private Map<String, String> extra = new HashMap<>();

    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
    public String getService() { return service; }
    public void setService(String service) { this.service = service; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getEvent() { return event; }
    public void setEvent(String event) { this.event = event; }
    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }
    public String getUser() { return user; }
    public void setUser(String user) { this.user = user; }
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getRaw() { return raw; }
    public void setRaw(String raw) { this.raw = raw; }
    public Long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(Long latencyMs) { this.latencyMs = latencyMs; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Map<String, String> getExtra() { return extra; }
    public void setExtra(Map<String, String> extra) { this.extra = extra; }

    @Override
    public String toString() {
        return "LogEvent{ts=" + timestamp + ", service=" + service + ", level=" + level
                + ", event=" + event + ", ip=" + ip + ", user=" + user
                + ", latencyMs=" + latencyMs + ", status=" + status + "}";
    }
}