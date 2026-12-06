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
 */

package io.github.carlos_emr.carlos.webserv;

import java.net.URI;

import com.google.common.base.Ascii;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.cxf.endpoint.Endpoint;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.message.Exchange;
import org.apache.cxf.message.Message;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.service.model.EndpointInfo;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

/**
 * Applies the operator's endpoint switch ({@code soap.endpoints.disabled}) before SOAP
 * authentication and WSDL handling.
 *
 * <p>Resolves the canonical endpoint identifier from CXF's matched {@link EndpointInfo#getAddress()}
 * rather than parsing the last path segment of the raw request URI, preventing trailing path
 * segments (such as {@code /ws/LoginService/extra}) from bypassing per-endpoint disablement.
 * When endpoint metadata is unavailable, falls back to the first non-empty path segment after
 * {@code /ws/} of {@link ContainerRequestPath#of(HttpServletRequest)} and fails closed whenever
 * disabled endpoints are configured but no service identifier can be determined.</p>
 *
 * @since 2026-12-04
 */
public final class SoapEndpointSwitchInInterceptor extends AbstractPhaseInterceptor<Message> {
    static final String DISABLED_ENDPOINTS = "soap.endpoints.disabled";

    public SoapEndpointSwitchInInterceptor() {
        super(Phase.RECEIVE);
    }

    @Override
    public void handleMessage(Message message) throws Fault {
        String configured = CarlosProperties.getInstance().getProperty(DISABLED_ENDPOINTS);
        if (!hasConfiguredEntries(configured)) {
            return;
        }
        if (isDisabled(configured, message)) {
            Fault fault = new Fault(new SecurityException("SOAP endpoint unavailable"));
            fault.setStatusCode(HttpServletResponse.SC_NOT_FOUND);
            throw fault;
        }
    }

    /**
     * Evaluates whether the SOAP endpoint targeted by {@code message} is disabled under
     * {@code configured}. Fails closed if {@code configured} lists disabled endpoints and no
     * endpoint identifier can be determined from CXF metadata or the request path.
     *
     * @param configured String comma-separated {@code soap.endpoints.disabled} property value
     * @param message    Message incoming CXF message
     * @return boolean {@code true} when the endpoint must be rejected
     */
    static boolean isDisabled(String configured, Message message) {
        if (!hasConfiguredEntries(configured)) {
            return false;
        }
        String service = resolveServiceName(message);
        if (service == null || service.isEmpty()) {
            // Fail closed when disabled endpoints are configured but the endpoint cannot be identified.
            return true;
        }
        return matchesConfigured(configured, service);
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
     * Resolves the canonical SOAP service name from CXF's {@link EndpointInfo#getAddress()},
     * falling back to the first service segment after {@code /ws/} in {@link ContainerRequestPath}.
     *
     * @param message Message incoming CXF message
     * @return String canonical service name, or {@code null} if unavailable
     */
    static String resolveServiceName(Message message) {
        if (message == null) {
            return null;
        }
        Exchange exchange = message.getExchange();
        Endpoint endpoint = exchange == null ? null : exchange.getEndpoint();
        EndpointInfo endpointInfo = endpoint == null ? null : endpoint.getEndpointInfo();
        String address = endpointInfo == null ? null : endpointInfo.getAddress();
        String fromEndpoint = extractServiceNameFromEndpointAddress(address);
        if (fromEndpoint != null && !fromEndpoint.isEmpty()) {
            return fromEndpoint;
        }
        Object rawRequest = message.get(AbstractHTTPDestination.HTTP_REQUEST);
        if (rawRequest instanceof HttpServletRequest request) {
            String containerPath = ContainerRequestPath.of(request);
            if (containerPath != null && !containerPath.isEmpty()) {
                return extractServiceNameFromPath(containerPath);
            }
            String pathInfo = request.getPathInfo();
            if (pathInfo != null && !pathInfo.isEmpty()) {
                return extractServiceNameFromPath(pathInfo);
            }
            return extractServiceNameFromPath(request.getRequestURI());
        }
        return null;
    }

    private static String extractServiceNameFromEndpointAddress(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        String candidate = address.strip();
        int schemeIdx = candidate.indexOf("://");
        if (schemeIdx >= 0) {
            try {
                URI uri = URI.create(candidate);
                candidate = uri.getPath();
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return extractServiceNameFromPath(candidate);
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
