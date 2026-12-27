/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Makes profile selection observable and prevents a shared cache mixing different JSON date contracts. */
public final class JsonDateProfileOutInterceptor implements RestResponseFilter {
    @Override
    public void filter(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader(JsonDateProfile.HEADER, JsonDateProfile.current().wireName());
    }
}
