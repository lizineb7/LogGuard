package com.loguard.auth;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;

/**
 * In-memory users of the simulated login service. No database: this service only exists to
 * produce believable login logs. (Plain-text passwords are acceptable only because this is a fake service.)
 */
@ApplicationScoped
public class UserStore {

    private record Account(String password, String role) {
    }

    private final Map<String, Account> accounts = Map.of(
            "admin", new Account("secret", "admin"),
            "alice", new Account("alice123", "user"),
            "bob", new Account("bob123", "user"));

    public boolean exists(String user) {
        return user != null && accounts.containsKey(user);
    }

    public boolean check(String user, String password) {
        Account account = user == null ? null : accounts.get(user);
        return account != null && account.password().equals(password);
    }

    public String role(String user) {
        Account account = user == null ? null : accounts.get(user);
        return account == null ? null : account.role();
    }
}
