package com.loguard.common;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Finds the client IP of a request: the first entry of the X-Forwarded-For header if present,
 * otherwise the IP of the socket.
 *
 * Lab note: trusting X-Forwarded-For from any client is only acceptable because this is a closed lab.
 * It is what lets the simulator pretend to be many different IPs.
 */
public final class ClientIp {

    private ClientIp() {
    }

    public static String of(HttpServletRequest request) {
        return of(request.getHeader("X-Forwarded-For"), request.getRemoteAddr());
    }

    /** Same logic without a servlet request, so it can be unit tested. */
    static String of(String forwardedFor, String remoteAddr) {
        if (forwardedFor != null) {
            String first = forwardedFor.split(",", 2)[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return remoteAddr;
    }
}
