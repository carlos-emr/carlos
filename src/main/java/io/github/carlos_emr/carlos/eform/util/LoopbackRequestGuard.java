/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;

import jakarta.servlet.http.HttpServletResponse;

import com.google.common.net.InetAddresses;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import org.apache.logging.log4j.Logger;

/**
 * Shared IP-literal loopback check, context-path normalizer, and guarded HTTP error responder
 * for the loopback eForm PDF render servlets.
 *
 * @since 2026-12-18
 */
final class LoopbackRequestGuard {

    private static final Logger logger = MiscUtils.getLogger();

    private LoopbackRequestGuard() {
    }

    /**
     * Parses {@code remoteAddr} strictly as an IP literal (zero DNS lookups) and returns
     * {@code true} only when it represents an IPv4, IPv6, or IPv4-mapped IPv6 loopback address.
     *
     * @param remoteAddr String raw socket remote address
     * @return boolean {@code true} for loopback IP literals only
     */
    static boolean isLoopbackIpLiteral(String remoteAddr) {
        InetAddress addr = parseLoopbackLiteral(remoteAddr);
        return addr != null;
    }

    /**
     * Formats a validated IP-literal loopback address for safe inclusion in a CSP origin URI
     * ({@code 127.0.0.1} for IPv4 / IPv4-mapped IPv6, or {@code [::1]} for IPv6 loopback).
     *
     * @param localAddr String raw local socket address
     * @return String URI host component, or {@code null} if {@code localAddr} is not loopback
     */
    static String formatLoopbackOriginHost(String localAddr) {
        InetAddress addr = parseLoopbackLiteral(localAddr);
        if (addr == null) {
            return null;
        }
        if (addr instanceof Inet4Address) {
            return addr.getHostAddress();
        }
        return "[::1]";
    }

    private static InetAddress parseLoopbackLiteral(String rawAddr) {
        if (rawAddr == null) {
            return null;
        }
        String trimmed = rawAddr.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        // Strip IPv6 zone identifier if present only after verifying it is an IP literal? No: reject zone IDs
        // and reject hostnames outright using Guava's DNS-free IP-literal parser.
        if (!InetAddresses.isInetAddress(trimmed)) {
            return null;
        }
        try {
            InetAddress parsed = InetAddresses.forString(trimmed);
            return parsed.isLoopbackAddress() ? parsed : null;
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    /**
     * Computes a single normalized effective context path.
     *
     * <p>When {@code contextPath} is non-null, ROOT deployments ({@code ""} or {@code "/"})
     * normalize strictly to {@code ""} without falling back to {@code project_home}. Fallback
     * to {@code project_home} occurs ONLY when {@code contextPath == null}.</p>
     *
     * @param contextPath String servlet request context path (may be null)
     * @return String normalized empty string or single-leading-slash context path with no trailing slash
     */
    static String normalizeEffectiveContextPath(String contextPath) {
        if (contextPath != null) {
            return normalizePathSegment(contextPath);
        }
        String projectHome = CarlosProperties.getInstance().getProperty("project_home");
        return normalizePathSegment(projectHome);
    }

    private static String normalizePathSegment(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        int start = 0;
        int end = trimmed.length();
        while (start < end && trimmed.charAt(start) == '/') {
            start++;
        }
        while (end > start && trimmed.charAt(end - 1) == '/') {
            end--;
        }
        if (start >= end) {
            return "";
        }
        return "/" + trimmed.substring(start, end);
    }

    /**
     * Sends an HTTP error status only when the response is uncommitted, swallowing client-disconnect
     * {@link IOException}s so error handlers never leak secondary exceptions.
     *
     * @param response HttpServletResponse target HTTP response
     * @param status int HTTP error status code
     * @param message String fixed non-PHI error message
     */
    static void sendErrorQuietly(HttpServletResponse response, int status, String message) {
        if (response == null || response.isCommitted()) {
            return;
        }
        try {
            response.sendError(status, message);
        } catch (IOException e) {
            logger.debug("Failed to send HTTP {} error response after disconnect: {}",
                    status, RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
        }
    }
}
