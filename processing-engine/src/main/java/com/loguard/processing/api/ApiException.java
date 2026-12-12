package com.loguard.processing.api;

import jakarta.ejb.ApplicationException;

/**
 * An error the client caused or must know about (bad input, unknown id, duplicate...), with its HTTP status.
 * ApiExceptionMapper turns it into {"error": "...", "message": "..."}.
 *
 * @ApplicationException(rollback = true): when an EJB service throws it, the container passes it on unchanged
 * (instead of wrapping it into an EJBException and logging a stack trace) and rolls the transaction back.
 */
@ApplicationException(rollback = true)
public class ApiException extends RuntimeException {

    private final int status;
    private final String error;

    public ApiException(int status, String error, String message) {
        super(message);
        this.status = status;
        this.error = error;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, "bad_request", message);
    }

    public static ApiException notFound(String message) {
        return new ApiException(404, "not_found", message);
    }

    public static ApiException conflict(String message) {
        return new ApiException(409, "conflict", message);
    }

    public int getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}
