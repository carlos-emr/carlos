/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;


import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import jakarta.ws.rs.BadRequestException;


/** Selects the JSON date contract before JAXB reads any request body, on the OAuth REST server. */
public final class JsonDateProfileInInterceptor implements RestRequestFilter {
    @Override
    public HttpServletRequest filter(HttpServletRequest request, HttpServletResponse response) {
        var values = RestRequestContext.headers(request, JsonDateProfile.HEADER);
        if (values != null && values.size() != 1) throw new BadRequestException();
        try {
            var profile = values == null ? JsonDateProfile.DECLARED : JsonDateProfile.parse(values.getFirst());
            JsonDateProfile.select(request, profile);
            RestServlet.profileHeader(response, JsonDateProfile.HEADER, profile.wireName());
            return request;
        } catch (IllegalArgumentException invalid) {
            throw new BadRequestException();
        }
    }
}
