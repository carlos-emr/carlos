/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.report.gate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

/**
 * The roles that are ticked for the providers without one.
 *
 * @param byProvider the role under the number of each provider, in the order of the page
 * @since 2026-12-31
 */
record ProviderRolesForm(Map<String, String> byProvider) {

    private static final String ROLE_OF = "type";

    /**
     * Each provider has buttons of its own, so the name of the field is {@code type} and the number of the provider, such as
     * {@code type999998}, and its value is the role.
     */
    static ProviderRolesForm read(HttpServletRequest request) {
        Map<String, String> roles = new LinkedHashMap<>();
        for (String name : Collections.list(request.getParameterNames())) {
            if (name.startsWith(ROLE_OF)) {
                roles.put(name.substring(ROLE_OF.length()), request.getParameter(name));
            }
        }
        return new ProviderRolesForm(roles);
    }
}
