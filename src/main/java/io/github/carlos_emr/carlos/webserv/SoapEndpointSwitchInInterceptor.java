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

import com.google.common.base.Ascii;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Checks the container-mapped service before WSDL handling, authentication or body reads. */
public final class SoapEndpointSwitchInInterceptor {
    static final String DISABLED_ENDPOINTS = "soap.endpoints.disabled";

    public void handleMessage(HttpServletRequest request) {
        String configured = CarlosProperties.getInstance().getProperty(DISABLED_ENDPOINTS);
        if (isDisabled(configured, ContainerRequestPath.of(request))) {
            throw new SoapRequestRejection(HttpServletResponse.SC_NOT_FOUND, "Server", "SOAP endpoint unavailable");
        }
    }

    /**
     * Evaluates whether a path or endpoint address matches {@code configured}.
     *
     * @param configured String comma-separated {@code soap.endpoints.disabled} property value
     * @param path       String endpoint address or request path (e.g. {@code /ws/LoginService/extra})
     * @return boolean {@code true} when the resolved SOAP service is disabled
     */
    static boolean isDisabled(String configured, String path) {
        if (!hasConfiguredEntries(configured)) {
            return false;
        }
        String service = extractServiceNameFromPath(path);
        if (service == null || service.isEmpty()) {
            return true;
        }
        return matchesConfigured(configured, service);
    }

    /**
     * Extracts the SOAP endpoint service name from a path by stripping path parameters and reading
     * the <strong>first</strong> non-empty segment after {@code /ws/} (or the first non-empty
     * segment when no {@code /ws/} prefix is present). Trailing path segments such as
     * {@code /ws/LoginService/extra} therefore always resolve to {@code LoginService}.
     */
    static String extractServiceNameFromPath(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String path = ContainerRequestPath.stripPathParameters(rawPath.strip());
        int queryIdx = path.indexOf('?');
        if (queryIdx >= 0) {
            path = path.substring(0, queryIdx);
        }
        String[] segments = path.split("/");
        for (int i = 0; i < segments.length; i++) {
            if ("ws".equals(segments[i])) {
                for (int j = i + 1; j < segments.length; j++) {
                    if (!segments[j].isEmpty()) {
                        return segments[j];
                    }
                }
                return null;
            }
        }
        for (String segment : segments) {
            if (!segment.isEmpty()) {
                return segment;
            }
        }
        return null;
    }

    private static boolean hasConfiguredEntries(String configured) {
        if (configured == null || configured.isBlank()) {
            return false;
        }
        for (String entry : configured.split(",")) {
            if (!entry.strip().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesConfigured(String configured, String service) {
        for (String entry : configured.split(",")) {
            String disabled = entry.strip();
            if ("*".equals(disabled) || (!disabled.isEmpty() && Ascii.equalsIgnoreCase(disabled, service))) {
                return true;
            }
        }
        return false;
    }
}
