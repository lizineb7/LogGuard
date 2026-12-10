package com.loguard.api;

import jakarta.enterprise.context.ApplicationScoped;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory orders (no database: this service only exists to produce believable logs).
 * Products 1 to 6 with fixed unit prices; the web-service shop (Day 4) shows the same catalogue.
 */
@ApplicationScoped
public class OrderStore {

    private static final Map<Integer, BigDecimal> PRICES = Map.of(
            1, new BigDecimal("49.90"),    // keyboard
            2, new BigDecimal("19.90"),    // mouse
            3, new BigDecimal("59.90"),    // headset
            4, new BigDecimal("189.00"),   // monitor
            5, new BigDecimal("79.90"),    // webcam
            6, new BigDecimal("34.90"));   // USB-C hub

    private final Map<Long, Order> orders = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(1);

    /** Unit price, or null if the product does not exist. */
    public static BigDecimal price(int productId) {
        return PRICES.get(productId);
    }

    public Order create(String user, int productId, int quantity) {
        BigDecimal amount = price(productId).multiply(BigDecimal.valueOf(quantity));
        Order order = new Order(nextId.getAndIncrement(), user, productId, quantity, amount, Instant.now());
        orders.put(order.id(), order);
        return order;
    }

    public Optional<Order> find(long id) {
        return Optional.ofNullable(orders.get(id));
    }
}
