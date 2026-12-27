/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.BadRequestException;
import java.util.List;

/** Explicit compatibility for old full-record clients that intentionally clear identifiers with null. */
public enum DemographicWriteProfile {
    PRESERVE_HIDDEN_IDENTIFIERS("preserve-hidden-identifiers"),
    LEGACY_NULL_IDENTIFIERS("legacy-null-identifiers");

    public static final String HEADER = "X-Carlos-Demographic-Write-Profile";
    private static final String EXCHANGE_KEY = DemographicWriteProfile.class.getName();
    private final String wireName;
    DemographicWriteProfile(String wireName) { this.wireName = wireName; }

    public String wireName() { return wireName; }

    public static DemographicWriteProfile selected(HttpServletRequest request) {
        return request == null ? null : (DemographicWriteProfile) request.getAttribute(EXCHANGE_KEY);
    }

    public static DemographicWriteProfile parse(List<String> values) {
        if (values == null) return PRESERVE_HIDDEN_IDENTIFIERS;
        if (values.size() == 1) {
            for (DemographicWriteProfile profile : values()) {
                if (profile.wireName.equals(values.getFirst())) return profile;
            }
        }
        throw invalid();
    }

    public static DemographicWriteProfile current() {
        var request = RestRequestContext.current();
        if (request == null) return PRESERVE_HIDDEN_IDENTIFIERS;
        var profile = parse(RestRequestContext.headers(request, HEADER));
        request.setAttribute(EXCHANGE_KEY, profile);
        return profile;
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Unsupported demographic write profile");
    }
}
