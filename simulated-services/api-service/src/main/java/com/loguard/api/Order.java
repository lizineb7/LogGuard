package com.loguard.api;

import jakarta.json.Json;

import java.math.BigDecimal;
import java.time.Instant;

/** One order (kept in memory only). amount = unit price x quantity. */
public record Order(long id, String user, int productId, int quantity, BigDecimal amount, Instant createdAt) {

    public String toJson() {
        return Json.createObjectBuilder()
                .add("id", id)
                .add("user", user)
                .add("productId", productId)
                .add("quantity", quantity)
                .add("amount", amount)
                .add("createdAt", createdAt.toString())
                .build().toString();
    }
}
