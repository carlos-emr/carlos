/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest.util;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestContext;
import jakarta.servlet.http.HttpServletRequest;


/** Explicit, request-scoped exceptions to the published OAuth JSON date contract. Never guesses from a value. */
public enum JsonDateProfile {
    DECLARED("declared"),
    LEGACY_VALUE_INFERENCE("legacy-value-inference");

    public static final String HEADER = "X-Carlos-JSON-Date-Profile";
    private static final String EXCHANGE_KEY = JsonDateProfile.class.getName();
    private final String wireName;

    JsonDateProfile(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /** Unknown/empty names fail explicitly; no fallback can silently change date semantics. */
    public static JsonDateProfile parse(String value) {
        for (JsonDateProfile profile : values()) {
            if (profile.wireName.equals(value)) return profile;
        }
        throw new IllegalArgumentException("Unsupported JSON date compatibility profile");
    }

    public static void select(HttpServletRequest request, JsonDateProfile profile) {
        request.setAttribute(EXCHANGE_KEY, java.util.Objects.requireNonNull(profile));
    }

    public static JsonDateProfile current() {
        var request = RestRequestContext.current();
        Object selected = request == null ? null : request.getAttribute(EXCHANGE_KEY);
        return selected instanceof JsonDateProfile profile ? profile : DECLARED;
    }
}
