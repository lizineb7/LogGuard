package com.loguard.processing.report;

import jakarta.ejb.ApplicationException;

/**
 * A problem the caller should hear about as a clean JSON error (400, 401, 403, 503).
 * @ApplicationException lets it cross the ReportService EJB without being wrapped in an EJBException.
 */
@ApplicationException(rollback = false)
public class ReportException extends RuntimeException {

    private final int status;
    private final String error;

    public ReportException(int status, String error, String message) {
        super(message);
        this.status = status;
        this.error = error;
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}