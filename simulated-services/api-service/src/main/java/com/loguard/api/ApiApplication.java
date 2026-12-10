package com.loguard.api;

import com.loguard.common.GlobalErrorMapper;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

import java.util.Set;

/** Turns on JAX-RS under /api: POST /api/orders and GET /api/orders/{id}. */
@ApplicationPath("/api")
public class ApiApplication extends Application {

    @Override
    public Set<Class<?>> getClasses() {
        return Set.of(OrderResource.class, GlobalErrorMapper.class);
    }
}
