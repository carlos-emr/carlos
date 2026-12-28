/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.webserv;

import java.net.InetAddress;

import org.apache.logging.log4j.Logger;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Restricts a web-service endpoint to callers on the host loopback address.
 *
 * <p>Used to keep the unauthenticated {@code SystemInfoService} liveness endpoint
 * reachable by a local health check while refusing every off-host client — a
 * liveness probe cannot present a WS-Security token, so gating the endpoint on
 * authentication would break the very use it exists for. Restricting it to the
 * host itself removes the anonymous reconnaissance surface while preserving local
 * monitoring.
 *
 * <p>The Host-level {@code RemoteIpValve} runs before this interceptor and has
 * already replaced the peer address with the real client address from
 * {@code X-Forwarded-For}. As defense-in-depth when Tomcat runs behind a reverse
 * proxy without {@code RemoteIpValve}, any request carrying client-IP forwarding
 * headers ({@code X-Forwarded-For}, {@code X-Real-IP}, or {@code Forwarded}) is
 * also refused even when {@code getRemoteAddr()} is loopback.</p>
 */
public class LoopbackOnlyInInterceptor {

    private static final Logger logger = MiscUtils.getLogger();

    public void handleMessage(HttpServletRequest request) {
        if (isLoopback(request.getRemoteAddr()) && !hasClientForwardingHeader(request)) {
            return;
        }
        logger.warn("Refused off-host or forwarded request to a loopback-only web service from {}",
                LogSafe.sanitize(request.getRemoteAddr()));
        throw new SoapRequestRejection(HttpServletResponse.SC_FORBIDDEN, "Server", "loopback-only endpoint");
    }

    private static boolean hasClientForwardingHeader(HttpServletRequest request) {
        return isNonBlank(request.getHeader("X-Forwarded-For"))
                || isNonBlank(request.getHeader("X-Real-IP"))
                || isNonBlank(request.getHeader("Forwarded"));
    }

    private static boolean isNonBlank(String value) {
        return value != null && !value.isBlank();
    }

    /**
     * @param ip the {@code RemoteIpValve}-resolved client address
     * @return true when the address is an IPv4 or IPv6 host loopback address
     */
    private static boolean isLoopback(String ip) {
        if (ip == null) {
            return false;
        }
        try {
            return InetAddress.ofLiteral(ip).isLoopbackAddress();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
