/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Shared read-privilege view gate for encounter + casemgmt JSPs relocated
 * behind {@code /WEB-INF/jsp/}. Enforces {@code _eChart r} -- the prevailing
 * clinical-work privilege used across both modules -- before the container
 * forwards to the JSP result. In-JSP {@code <security:oscarSec>} taglibs
 * continue to enforce narrower per-page privileges
 * ({@code _casemgmt.notes}, {@code _con}, {@code _flowsheet},
 * {@code _measurement}, {@code _admin.consult}, etc.) as a second line of
 * defense.
 *
 * <p>GET/HEAD only. Some gated JSPs contain self-POST scriptlets that mutate
 * state; those mutations continue to be handled by their own purpose-built
 * {@code *2Action} endpoints, not by hitting the JSP directly. Blocking
 * non-GET at the gate closes the "POST straight to a JSP under a read-only
 * gate" surface.
 */
public final class ViewClinical2Action extends ActionSupport {

    private final SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws Exception {
        return render(false);
    }

    public String newFlowsheet() throws Exception {
        return render(true);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String render(boolean newFlowsheet) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (newFlowsheet) {
            if (loggedInInfo == null || !(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                    || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.flowsheet", "w", null))) {
                throw new SecurityException("missing required sec object (_admin.flowsheet)");
            }
            return SUCCESS;
        }
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        final Integer patient;
        try {
            patient = requestedPatient(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (patient != null && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient)) {
            throw new SecurityException("Patient record access denied");
        }
        return SUCCESS;
    }
    private static Integer requestedPatient(HttpServletRequest request) {
        Integer selected = null;
        for (String alias : new String[]{"demographic_no", "demographicNo", "demographicId", "demographicID", "demoNo", "demographic", "demo"}) {
            String[] values = request.getParameterValues(alias);
            if (values == null) continue;
            for (String value : values) {
                final int patient;
                try {
                    if (value == null || !value.matches("[0-9]{1,10}")) throw new NumberFormatException();
                    patient = Integer.parseInt(value);
                } catch (NumberFormatException invalid) {
                    throw new IllegalArgumentException("Invalid patient scope", invalid);
                }
                if (patient <= 0) {
                    throw new IllegalArgumentException("Invalid patient scope");
                }
                if (selected != null && selected != patient) {
                    throw new SecurityException("Conflicting patient scope");
                }
                selected = patient;
            }
        }
        return selected;
    }
}
