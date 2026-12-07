/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.tickler.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * View gate for {@code tickler/ticklerEdit.jsp}. Enforces {@code _tickler}
 * {@code w} privilege and target-patient record access ({@link PatientRecordAccess#require})
 * before forwarding to the JSP at its {@code /WEB-INF/jsp/tickler/} location.
 * Part of the tickler-module JSP-gating migration (PR #1670).
 *
 * @since 2026-04-13
 */
public final class ViewTicklerEdit2Action extends ActionSupport {

    /** Request attribute holding the canonical positive tickler identifier authorized by this gate. */
    public static final String AUTHORIZED_TICKLER_ATTRIBUTE = "authorizedTicklerEditNo";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient TicklerManager ticklerManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewTicklerEdit2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(TicklerManager.class));
    }

    /**
     * Creates the action with an explicit {@link SecurityInfoManager} for testing;
     * {@link TicklerManager} is resolved from Spring only when a {@code tickler_no} parameter is present.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewTicklerEdit2Action(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, null);
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param ticklerManager TicklerManager the injected collaborator
     */
    public ViewTicklerEdit2Action(SecurityInfoManager securityInfoManager, TicklerManager ticklerManager) {
        this.securityInfoManager = securityInfoManager;
        this.ticklerManager = ticklerManager;
    }

    /**
     * Executes the privilege and target-patient record-access checks and forwards to the gated JSP.
     *
     * @return {@code SUCCESS} when the caller holds {@code _tickler w} and (for an identified tickler)
     *         may access its patient record; {@code NONE} with HTTP 400 when {@code tickler_no} is malformed
     *         or conflicting. The package-level {@code global-exception-mappings} in
     *         {@code struts-scheduling.xml} routes the {@link SecurityException}
     *         thrown on denial to {@code /securityError}.
     * @throws SecurityException when the caller lacks {@code _tickler w} or patient record access
     * @throws Exception if the underlying {@code ActionSupport.execute} contract
     *         declares one (not thrown by this implementation)
     * @since 2026-04-13
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", null) || loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        final Integer ticklerNo;
        try {
            ticklerNo = requestedTicklerNo(request);
        } catch (IllegalArgumentException invalid) {
            ServletActionContext.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        if (ticklerNo != null) {
            TicklerManager manager = this.ticklerManager != null
                    ? this.ticklerManager
                    : SpringUtils.getBean(TicklerManager.class);
            Integer patient = manager.getTicklerDemographicNo(loggedInInfo, ticklerNo);
            if (patient != null && patient > 0) {
                PatientRecordAccess.require(securityInfoManager, loggedInInfo,
                        Integer.toString(patient), "_tickler", SecurityInfoManager.WRITE);
            }
            request.setAttribute(AUTHORIZED_TICKLER_ATTRIBUTE, ticklerNo);
        }

        return SUCCESS;
    }

    /**
     * Resolves every {@code tickler_no} parameter value to one positive integer, or {@code null}
     * when absent/blank (letting the JSP route to its error page without touching any patient).
     * Conflicting or non-numeric values throw {@link IllegalArgumentException}.
     */
    static Integer requestedTicklerNo(HttpServletRequest request) {
        String[] values = request.getParameterValues("tickler_no");
        if (values == null) {
            return null;
        }
        Integer selected = null;
        for (String value : values) {
            if (value == null) {
                throw new IllegalArgumentException("Invalid tickler identifier");
            }
            String trimmed = value.trim();
            if (trimmed.isEmpty()) {
                if (selected != null) {
                    throw new IllegalArgumentException("Conflicting tickler identifier");
                }
                continue;
            }
            if (!trimmed.matches("[0-9]+")) {
                throw new IllegalArgumentException("Invalid tickler identifier");
            }
            final int parsed;
            try {
                parsed = Integer.parseInt(trimmed);
            } catch (NumberFormatException overflow) {
                throw new IllegalArgumentException("Invalid tickler identifier", overflow);
            }
            if (parsed <= 0) {
                throw new IllegalArgumentException("Invalid tickler identifier");
            }
            if (selected != null && selected.intValue() != parsed) {
                throw new IllegalArgumentException("Conflicting tickler identifier");
            }
            selected = parsed;
        }
        return selected;
    }
}
