/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Per-invocation SOAP transport state, bound only during synchronous servlet dispatch. */
public final class SoapRequestContext {
    private static final ScopedValue<SoapRequestContext> CURRENT = ScopedValue.newInstance();

    private final HttpServletRequest request;
    private final HttpServletResponse response;
    private final Map<String, List<String>> headers;
    private final Map<String, Object> attributes = new HashMap<>();
    private XmlWireProfile profile = XmlWireProfile.PUBLISHED;
    private boolean authenticated;

    public SoapRequestContext(HttpServletRequest request, HttpServletResponse response) {
        this.request = Objects.requireNonNull(request);
        this.response = Objects.requireNonNull(response);
        var snapshot = new TreeMap<String, List<String>>(String.CASE_INSENSITIVE_ORDER);
        var names = request.getHeaderNames();
        if (names != null) {
            while (names.hasMoreElements()) {
                String name = names.nextElement();
                snapshot.put(name, List.copyOf(Collections.list(request.getHeaders(name))));
            }
        }
        headers = Collections.unmodifiableMap(snapshot);
    }

    public HttpServletRequest request() { return request; }
    public HttpServletResponse response() { return response; }
    public Map<String, List<String>> headers() { return headers; }
    public Map<String, Object> attributes() { return attributes; }
    public XmlWireProfile profile() { return profile; }
    boolean isAuthenticated() { return authenticated; }
    void markAuthenticated() { authenticated = true; }

    public void selectProfile() {
        var values = headers.get(XmlWireProfile.HEADER);
        if (values == null) return;
        if (values.size() == 1) {
            try {
                profile = XmlWireProfile.parse(values.getFirst());
                return;
            } catch (IllegalArgumentException unsupported) {
                // All unsupported or repeated values have the same published client fault.
            }
        }
        throw new SoapRequestRejection(400, "Client", "Unsupported XML compatibility profile");
    }

    public static ScopedValue.Carrier bind(SoapRequestContext context) {
        return ScopedValue.where(CURRENT, context).where(XmlWireProfile.SCOPE, context.profile());
    }

    /** Returns null when application code is called outside a SOAP request. */
    public static SoapRequestContext current() { return CURRENT.isBound() ? CURRENT.get() : null; }
}
