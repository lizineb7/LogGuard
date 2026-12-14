package com.loguard.common;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One canonical text form per IP address, so the block list of the platform and the address a service sees
 * compare as plain strings: "192.000.002.010" and "192.0.2.10" are the same IPv4 address, "2001:DB8::1" and
 * "2001:db8:0:0:0:0:0:1" the same IPv6 address.
 *
 * Only IP literals are accepted, never host names: no DNS lookup can happen here.
 */
public final class IpAddresses {

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    /** Hex digits and colons (and dots for the IPv4 tail of "::ffff:192.0.2.1"), at least one colon. */
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]*:[0-9A-Fa-f:.]*");

    private IpAddresses() {
    }

    /** The canonical form of an IPv4 or IPv6 literal, or null if the text is not one. */
    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        if (v.startsWith("[") && v.endsWith("]")) {   // "[2001:db8::1]"
            v = v.substring(1, v.length() - 1);
        }
        var m = IPV4.matcher(v);
        if (m.matches()) {
            StringBuilder sb = new StringBuilder(15);
            for (int i = 1; i <= 4; i++) {
                int octet = Integer.parseInt(m.group(i));
                if (octet > 255) {
                    return null;
                }
                sb.append(i > 1 ? "." : "").append(octet);
            }
            return sb.toString();
        }
        if (v.length() <= 45 && IPV6.matcher(v).matches()) {
            try {
                // a literal (checked above) is parsed, never resolved; IPv4-mapped addresses come back as IPv4
                return InetAddress.getByName(v).getHostAddress().toLowerCase(Locale.ROOT);
            } catch (UnknownHostException e) {
                return null;
            }
        }
        return null;
    }
}
