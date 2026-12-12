package com.loguard.processing.security;

import com.loguard.processing.api.ApiException;
import com.loguard.processing.entity.AppUser;
import com.loguard.processing.entity.Role;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ejb.Stateless;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.Instant;
import java.util.List;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * User management (REST API /api/users), ADMIN only: the whole class is @RolesAllowed("ADMIN").
 * Passwords are stored as PBKDF2 hashes (PasswordHashing) and never returned.
 * An admin cannot delete, disable or demote their own account (no lock-out by mistake).
 * A disabled user can no longer log in (callerQuery of SecurityConfig: "and enabled = true").
 */
@Stateless
@RolesAllowed("ADMIN")
public class UserService {

    private static final Logger LOG = Logger.getLogger(UserService.class.getName());
    private static final Pattern USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,64}");
    static final int MIN_PASSWORD = 8;

    /** A user as the REST API returns it (no password hash). */
    public record UserView(String username, Role role, boolean enabled, Instant createdAt) {
        static UserView of(AppUser u) {
            return new UserView(u.getUsername(), u.getRole(), u.isEnabled(), u.getCreatedAt());
        }
    }

    /** Fields of PUT /api/users/{username}; null = keep the current value. */
    public record UserUpdate(String password, Role role, Boolean enabled) {
    }

    @PersistenceContext(unitName = "loguardPU")
    EntityManager em;

    public List<UserView> list() {
        return em.createQuery("select u from AppUser u order by u.username", AppUser.class)
                .getResultList().stream().map(UserView::of).toList();
    }

    public UserView create(String username, String password, Role role, Boolean enabled, String caller) {
        checkUsername(username);
        checkPassword(password);
        if (role == null) {
            throw ApiException.badRequest("Field 'role' is required (ADMIN or ANALYST)");
        }
        if (em.find(AppUser.class, username) != null) {
            throw ApiException.conflict("User '" + username + "' already exists");
        }
        AppUser u = new AppUser();
        u.setUsername(username);
        u.setPasswordHash(PasswordHashing.hash(password));
        u.setRole(role);
        u.setEnabled(enabled == null || enabled);
        u.setCreatedAt(Instant.now());
        em.persist(u);
        LOG.info(() -> "User " + username + " (" + role + ") created by " + caller);
        return UserView.of(u);
    }

    public UserView update(String username, UserUpdate update, String caller) {
        AppUser u = load(username);
        boolean self = username.equals(caller);
        if (self && (Boolean.FALSE.equals(update.enabled()) || (update.role() != null && update.role() != Role.ADMIN))) {
            throw ApiException.badRequest("You cannot disable or demote your own account");
        }
        if (update.password() != null) {
            checkPassword(update.password());
            u.setPasswordHash(PasswordHashing.hash(update.password()));
        }
        if (update.role() != null) {
            u.setRole(update.role());
        }
        if (update.enabled() != null) {
            u.setEnabled(update.enabled());
        }
        LOG.info(() -> "User " + username + " updated by " + caller);
        return UserView.of(u);
    }

    public void delete(String username, String caller) {
        if (username.equals(caller)) {
            throw ApiException.badRequest("You cannot delete your own account");
        }
        em.remove(load(username));
        LOG.info(() -> "User " + username + " deleted by " + caller);
    }

    private AppUser load(String username) {
        AppUser u = username == null ? null : em.find(AppUser.class, username);
        if (u == null) {
            throw ApiException.notFound("No user '" + username + "'");
        }
        return u;
    }

    static void checkUsername(String username) {
        if (username == null || !USERNAME.matcher(username).matches()) {
            throw ApiException.badRequest("Username: 3 to 64 letters, digits, '.', '_' or '-'");
        }
    }

    static void checkPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD) {
            throw ApiException.badRequest("Password: at least " + MIN_PASSWORD + " characters");
        }
    }
}
