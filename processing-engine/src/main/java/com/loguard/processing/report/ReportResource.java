package com.loguard.processing.report;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.SecurityContext;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * GET /api/reports/summary.pdf?from=&to=&severity=&status=
 * Login is already required for everything under /api/* (web.xml). Here we only check the role.
 */
@Path("/reports")
@RequestScoped
public class ReportResource {

    private static final String PDF = "application/pdf";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

    @Inject
    private ReportService service;

    @GET
    @Path("/summary.pdf")
    @Produces(PDF)
    public Response summary(@QueryParam("from") String from,
                            @QueryParam("to") String to,
                            @QueryParam("severity") String severity,
                            @QueryParam("status") String status,
                            @Context SecurityContext security) {
        requireRole(security);
        Instant now = Instant.now();
        ReportParams params = ReportParams.parse(from, to, severity, status, now);
        String user = security.getUserPrincipal().getName();

        // 1. collect all the data (JSON errors are still possible here)   2. only then build the PDF
        ReportData data = service.collect(params, user);
        byte[] pdf = new ReportPdfWriter().write(data);

        String fileName = "loguard-report-" + DAY.format(now) + ".pdf";
        return Response.ok(pdf, PDF)
                .header("Content-Disposition", "attachment; filename=\"" + fileName + "\"")
                .header("Cache-Control", "no-store")
                .build();
    }

    private static void requireRole(SecurityContext security) {
        if (security == null || security.getUserPrincipal() == null) {
            throw new ReportException(401, "unauthorized", "Please log in first");
        }
        if (!(security.isUserInRole("ANALYST") || security.isUserInRole("ADMIN"))) {
            throw new ReportException(403, "forbidden", "Your role is not allowed to do this");
        }
    }
}