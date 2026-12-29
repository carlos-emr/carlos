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
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

/**
 * Struts 7 action for managing the Programs &amp; Waitlist queue and referral status transitions.
 *
 * @since 2026-12-13
 */
@PageController
public class ProgramWaitlistController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Set<String> TRANSITION_METHODS = Set.of(
            "enroll", "hold", "resume", "complete", "decline", "withdraw");

    private final SecurityInfoManager securityInfoManager;
    private final ProgramReferralManager referralManager;

    public ProgramWaitlistController(SecurityInfoManager securityInfoManager, ProgramReferralManager referralManager) {
        this.securityInfoManager = securityInfoManager;
        this.referralManager = referralManager;
    }

    @RequestMapping(path = "/programs/ProgramWaitlist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "list", view = "/WEB-INF/jsp/programs/programWaitlist.jsp")
    @Outcome(name = "input", status = 400)
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute ProgramWaitlistForm form, BindingResult problems,
            PageMessages messages) throws IOException {
        if (problems.hasErrors()) {
            messages.addErrors(problems);
            return INPUT;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String rawMethod = form.getMethod() != null ? form.getMethod() : request.getParameter("method");
        String action = StringUtils.trimToEmpty(rawMethod).toLowerCase(Locale.ROOT);
        if (TRANSITION_METHODS.contains(action)) {
            requireProgramPrivilege(loggedInInfo, "w");
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            try {
                referralManager.transitionReferral(
                        loggedInInfo, form.getReferralId(), action, form.isConfirmOverCapacity(), form.getOutcomeNotes());
                messages.addNoteText("Referral status updated.");
            } catch (IllegalArgumentException | IllegalStateException ex) {
                messages.addErrorText(ex.getMessage());
            }
        } else {
            requireProgramPrivilege(loggedInInfo, "r");
        }
        return list(loggedInInfo, request, form);
    }

    private void requireProgramPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", right, null)) {
            throw new SecurityException("missing required sec object (_program)");
        }
    }

    private String list(LoggedInInfo loggedInInfo, HttpServletRequest request, ProgramWaitlistForm form) {
        String effectiveStatus = StringUtils.isBlank(form.getStatus()) ? "ACTIVE" : form.getStatus().trim().toUpperCase(Locale.ROOT);
        request.setAttribute("accessiblePrograms", referralManager.getAccessibleProgramsForClinicalView(loggedInInfo));
        request.setAttribute("selectedProgramId", form.getProgramId());
        request.setAttribute("selectedStatus", effectiveStatus);
        request.setAttribute("selectedAssignedProviderNo", StringUtils.trimToEmpty(form.getAssignedProviderNo()));
        request.setAttribute("activeProviders", referralManager.getSelectableProviders(loggedInInfo));
        request.setAttribute(
                "referrals",
                referralManager.getWaitlistRows(loggedInInfo, form.getProgramId(), effectiveStatus, form.getAssignedProviderNo()));
        return "list";
    }
}
