package com.loguard.web;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogTest {

    @Test
    void sixProductsWithTheSamePricesAsApiService() {
        assertEquals(6, Catalog.all().size());
        assertEquals(new BigDecimal("49.90"), Catalog.find(1).orElseThrow().getPrice());
        assertEquals(new BigDecimal("189.00"), Catalog.find(4).orElseThrow().getPrice());
        assertEquals("34.90 EUR", Catalog.find(6).orElseThrow().getPriceLabel());
    }

    @Test
    void unknownProductIsEmpty() {
        assertTrue(Catalog.find(99).isEmpty());
    }

    @Test
    void searchIgnoresCaseAndLooksInTheDescription() {
        assertEquals(1, Catalog.search("MOUSE").size());
        assertEquals(1, Catalog.search("hdmi").size());
        assertEquals(0, Catalog.search("printer").size());
    }

    @Test
    void blankSearchReturnsEverything() {
        assertEquals(6, Catalog.search("  ").size());
        assertEquals(6, Catalog.search(null).size());
    }

    @Test
    void productIdParsing() {
        assertEquals(3, ProductServlet.parseId(" 3 ").orElseThrow());
        assertTrue(ProductServlet.parseId("abc").isEmpty());
        assertTrue(ProductServlet.parseId(null).isEmpty());
    }
}
