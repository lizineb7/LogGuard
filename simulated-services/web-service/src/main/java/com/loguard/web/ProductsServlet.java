package com.loguard.web;

import com.loguard.common.ChaosConfig;
import jakarta.inject.Inject;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;

/**
 * GET /products: the product list. The chaos delay applies here (guide 8.4): about 10% of the pages take
 * 1.5 s more, which feeds the latency dashboards; /sim/incident?slowRate=... makes most pages slow.
 * The HTTP_REQUEST log line (with latencyMs) is written by RequestLogFilter from common.
 */
@WebServlet("/products")
public class ProductsServlet extends HttpServlet {

    @Inject
    ChaosConfig chaos;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        chaos.applyDelay();
        req.setAttribute("products", Catalog.all());
        req.setAttribute("pageTitle", "Products");
        req.getRequestDispatcher("/WEB-INF/jsp/products.jsp").forward(req, resp);
    }
}
