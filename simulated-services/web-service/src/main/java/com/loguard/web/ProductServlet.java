package com.loguard.web;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.Optional;

/** GET /product?id=3: one product. Unknown or invalid id: the same page with "not found" and status 404. */
@WebServlet("/product")
public class ProductServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        Optional<Product> product = parseId(req.getParameter("id")).flatMap(Catalog::find);
        if (product.isPresent()) {
            req.setAttribute("product", product.get());
            req.setAttribute("pageTitle", product.get().getName());
        } else {
            resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
            req.setAttribute("pageTitle", "Product not found");
        }
        req.getRequestDispatcher("/WEB-INF/jsp/product.jsp").forward(req, resp);
    }

    static Optional<Integer> parseId(String value) {
        try {
            return value == null ? Optional.empty() : Optional.of(Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }
}
