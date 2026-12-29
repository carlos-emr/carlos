/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Acknowledge only a write profile actually selected by this request's resource method. */
public final class DemographicWriteProfileResponseFilter implements RestResponseFilter {
    @Override
    public void filter(HttpServletRequest request, HttpServletResponse response) {
        HttpServletRequest active = RestRequestContext.current();
        DemographicWriteProfile profile = DemographicWriteProfile.selected(active != null ? active : request);
        if (profile != null) {
            response.setHeader(DemographicWriteProfile.HEADER, profile.wireName());
        }
    }
}
