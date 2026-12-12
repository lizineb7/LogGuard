package com.loguard.processing.security;

import jakarta.annotation.security.DeclareRoles;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.security.enterprise.identitystore.DatabaseIdentityStoreDefinition;
import jakarta.security.enterprise.identitystore.Pbkdf2PasswordHash;

/**
 * Jakarta Security configuration (guide 12.3), as annotations:
 *
 * - Identity store: users and roles are read from PostgreSQL (table app_user, created by JPA and seeded by
 *   SeedData). callerQuery gives the password hash of an ENABLED user, groupsQuery gives the role
 *   (ADMIN or ANALYST) which becomes the caller's group, i.e. the role checked by @RolesAllowed and web.xml.
 * - Passwords are checked with Pbkdf2PasswordHash (same format as PasswordHashing).
 * - The two application roles.
 *
 * The authentication mechanism (how a user logs in and stays logged in) is SessionAuthMechanism.
 */
@ApplicationScoped
@DeclareRoles({"ADMIN", "ANALYST"})
@DatabaseIdentityStoreDefinition(
        dataSourceLookup = "java:jboss/datasources/LogGuardDS",
        callerQuery = "select password_hash from app_user where username = ? and enabled = true",
        groupsQuery = "select role from app_user where username = ?",
        hashAlgorithm = Pbkdf2PasswordHash.class)
public class SecurityConfig {
}
