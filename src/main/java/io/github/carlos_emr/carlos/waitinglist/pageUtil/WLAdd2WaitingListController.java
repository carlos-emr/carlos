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
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;
import java.util.ResourceBundle;

import org.owasp.encoder.Encode;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.WaitingListAvailabilityService;
import io.github.carlos_emr.carlos.waitinglist.util.WLWaitingListUtil;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * POST-only endpoint that adds a patient to a waiting list and redirects back
 * to the demographic edit page. Replaces the scriptlet-driven
 * {@code waitinglist/Add2WaitingList.jsp} which ran {@code add2WaitingList}
 * against any GET request without privilege or HTTP-method enforcement.
 *
 * <p>The list must still be one {@link WaitingListAvailabilityService} offers the
 * provider: this POST is the second half of the Master Record save (posted by
 * {@code demographicupdatearecord.jsp}, after a confirm when the patient has an
 * upcoming appointment), so it re-checks rather than trusting the first half.</p>
 */
@PageController
public final class WLAdd2WaitingListController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final WaitingListAvailabilityService waitingListAvailabilityService;

    public WLAdd2WaitingListController(SecurityInfoManager securityInfoManager,
            WaitingListAvailabilityService waitingListAvailabilityService) {
        this.securityInfoManager = securityInfoManager;
        this.waitingListAvailabilityService = waitingListAvailabilityService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/waitinglist/Add2WaitingList", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic w)");
        }

        String listId = normalizePositiveId(request.getParameter("listId"));
        String waitingListNote = request.getParameter("waitingListNote");
        String demographicNo = normalizePositiveId(request.getParameter("demographicNo"));
        String onListSince = request.getParameter("onListSince");

        if (listId == null || demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        if (ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(loggedInInfo, java.util.List.of(Integer.valueOf(demographicNo)),
                        "_demographic", SecurityInfoManager.WRITE).isEmpty()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        ProviderPreference providerPreference = (ProviderPreference) request.getSession()
                .getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
        // The Master Record save checks the note before it posts here; a direct POST is checked
        // here, so a longer note is refused rather than cut at the column (#6141).
        List<String> noteErrors = WLWaitingListUtil.noteLengthErrors(waitingListNote);
        if (!noteErrors.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, String.join(" ", noteErrors));
            return NONE;
        }
        if (WLWaitingListUtil.isInvalidOnListSince(onListSince)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, ResourceBundle.getBundle("oscarResources", request.getLocale())
                    .getString("oscarwaitinglist.displayWaitingList.invalidDate"));
            return NONE;
        }

        if (!waitingListAvailabilityService.mutateIfSelectable(
                providerPreference, Integer.parseInt(listId),
                () -> WLWaitingListUtil.add2WaitingList(listId, waitingListNote, demographicNo, onListSince))) {
            response.sendError(HttpServletResponse.SC_CONFLICT,
                    "The selected waiting list is no longer available. Reload the patient record and choose a current list.");
            return NONE;
        }

        response.sendRedirect(request.getContextPath()
                + "/demographic/DemographicEdit?demographic_no=" + Encode.forUriComponent(demographicNo));
        return NONE;
    }

    private static String normalizePositiveId(String rawValue) {
        if (rawValue == null) {
            return null;
        }

        String trimmedValue = rawValue.trim();
        if (trimmedValue.isEmpty()) {
            return null;
        }

        try {
            int parsedValue = Integer.parseInt(trimmedValue);
            return parsedValue > 0 ? Integer.toString(parsedValue) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
