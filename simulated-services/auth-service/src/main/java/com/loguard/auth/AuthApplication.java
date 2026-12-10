package com.loguard.auth;

import com.loguard.common.GlobalErrorMapper;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

import java.util.Set;

/**
 * Turns on JAX-RS under /api. Resources are listed explicitly (no classpath scanning surprises),
 * plus GlobalErrorMapper from common, which turns unexpected exceptions into INTERNAL_ERROR + 500 JSON.
 */
@ApplicationPath("/api")
public class AuthApplication extends Application {

    @Override
    public Set<Class<?>> getClasses() {
        return Set.of(LoginResource.class, LogoutResource.class, GlobalErrorMapper.class);
    }
}
