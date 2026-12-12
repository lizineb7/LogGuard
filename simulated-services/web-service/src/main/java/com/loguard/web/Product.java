package com.loguard.web;

import java.math.BigDecimal;

/**
 * One product of the shop. A class with getters (not a record) because the JSP pages read it with EL,
 * e.g. ${product.name}, and EL in Jakarta EE 10 only understands getXxx() methods.
 */
public final class Product {

    private final int id;
    private final String name;
    private final String description;
    private final BigDecimal price;

    public Product(int id, String name, String description, BigDecimal price) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.price = price;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getPrice() {
        return price;
    }

    /** e.g. "49.90 EUR", ready for display. */
    public String getPriceLabel() {
        return price.toPlainString() + " EUR";
    }
}
