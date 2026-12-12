package com.loguard.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The shop's hardcoded product list (guide 8.4: about 6 products, no database).
 * Same ids and prices as api-service's OrderStore, so an order for product 3 means the same thing everywhere.
 */
public final class Catalog {

    private static final List<Product> PRODUCTS = List.of(
            new Product(1, "Mechanical keyboard", "Full-size keyboard with brown switches.", new BigDecimal("49.90")),
            new Product(2, "Wireless mouse", "Silent clicks, 18 months of battery.", new BigDecimal("19.90")),
            new Product(3, "Headset", "Closed headset with a noise-cancelling microphone.", new BigDecimal("59.90")),
            new Product(4, "27-inch monitor", "QHD IPS screen, height-adjustable stand.", new BigDecimal("189.00")),
            new Product(5, "HD webcam", "1080p webcam with a privacy shutter.", new BigDecimal("79.90")),
            new Product(6, "USB-C hub", "7 ports: HDMI, USB-A, SD card, Ethernet.", new BigDecimal("34.90")));

    private Catalog() {
    }

    public static List<Product> all() {
        return PRODUCTS;
    }

    public static Optional<Product> find(int id) {
        return PRODUCTS.stream().filter(p -> p.getId() == id).findFirst();
    }

    /** Products whose name or description contains the text (case ignored). Blank text = all products. */
    public static List<Product> search(String text) {
        if (text == null || text.isBlank()) {
            return PRODUCTS;
        }
        String needle = text.trim().toLowerCase(Locale.ROOT);
        return PRODUCTS.stream()
                .filter(p -> p.getName().toLowerCase(Locale.ROOT).contains(needle)
                        || p.getDescription().toLowerCase(Locale.ROOT).contains(needle))
                .toList();
    }
}
