/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.providers.gate;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Base class for provider-module view gates. Subclasses declare a security
 * object + right pair; this class enforces the privilege check and, when
 * {@link #requirePost()} returns {@code true}, also enforces POST-only access
 * (returning HTTP 405 for other methods).
 *
 * <p>Subclasses cannot override {@link #execute} (it is {@code final}).
 * Configure behavior via {@link #getSecurityObject()},
 * {@link #getAccessRight()}, and {@link #requirePost()}.
 *
 * <p>Unauthenticated requests are rejected before {@link LoggedInInfo} is loaded. The servlet
 * {@code LoginFilter} is the canonical gate, but this class keeps the same check as
 * defence-in-depth so direct action invocation and future filter-order changes cannot surface as
 * server errors or JSP execution.
 *
 * <p>Provider-module convention: {@code _appointment r} is the default
 * provider-area entry privilege and is used for most view gates regardless of
 * topical relevance (encounter history, vaccine registry, signature edit,
 * preferences, etc.). This reflects that any practicing provider holds
 * {@code _appointment r} — it is effectively "logged-in-as-a-provider."
 * Only gates that mutate admin-level state ({@code _admin w}) or require
 * demographic writes ({@code _demographic w}) deviate.
 *
 * <p>{@link #checkRequest} adds the checks of a gate whose request needs more than the shared one,
 * after the gate privilege passed.
 *
 * @since 2026-04-13
 */
public abstract class BaseProviderViewGateController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    protected BaseProviderViewGateController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /** The privilege service, for subclasses whose request checks need more than the gate object. */
    protected final SecurityInfoManager securityInfoManager() {
        return securityInfoManager;
    }

    /**
     * Request-specific checks that run after the gate privilege passed.
     *
     * <p>Return {@code null} to render the view. To stop, write the response (for example
     * {@code sendError}) and return {@link #NONE}, or throw {@link SecurityException} for a
     * missing request-specific privilege.</p>
     *
     * @return {@code null} to continue, or the result to return instead of the view
     * @throws IOException when writing an error response fails
     */
    protected String checkRequest(HttpServletRequest request, HttpServletResponse response,
                                  LoggedInInfo loggedInInfo) throws IOException {
        return null;
    }

    public final String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String stop = checkRequest(request, response, loggedInInfo);
        return stop != null ? stop : SUCCESS;
    }
}
