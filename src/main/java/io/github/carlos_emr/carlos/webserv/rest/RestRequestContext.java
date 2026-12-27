/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv.rest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import org.glassfish.jersey.uri.UriComponent;

/** Synchronous servlet dispatch, including the Spring audit and transaction proxies around each resource. */
public final class RestRequestContext {
    private static final ScopedValue<HttpServletRequest> REQUEST = ScopedValue.newInstance();
    private static final ScopedValue<HttpServletResponse> RESPONSE = ScopedValue.newInstance();

    private RestRequestContext() { }

    public static ScopedValue.Carrier bind(HttpServletRequest request, HttpServletResponse response) {
        return ScopedValue.where(REQUEST, request).where(RESPONSE, response);
    }

    public static HttpServletRequest current() {
        return REQUEST.isBound() ? REQUEST.get() : null;
    }

    public static HttpServletResponse response() {
        return RESPONSE.isBound() ? RESPONSE.get() : null;
    }

    public static String queryParameter(String name) {
        HttpServletRequest request = current();
        String query = request == null ? null : request.getQueryString();
        return query == null ? null : UriComponent.decodeQuery(query, true, true).getFirst(name);
    }

    /** Preserve repeated lines and leave comma-separated values intact. */
    public static List<String> headers(HttpServletRequest request, String name) {
        var values = request.getHeaders(name);
        return values == null || !values.hasMoreElements() ? null : Collections.list(values);
    }
}
