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
package io.github.carlos_emr.carlos.documentManager.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentLifecycleService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ScheduleNav;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * POST-only endpoint that soft-deletes a document after checking access to its stored source.
 * Returns to the document browser or report, or closes the document popup and reloads its opener.
 */
@Controller
public class DocumentDeleteController {

    private final SecurityInfoManager securityInfoManager;
    private final StoredDocumentLifecycleService storedDocumentLifecycleService;

    public DocumentDeleteController(SecurityInfoManager securityInfoManager,
            StoredDocumentLifecycleService storedDocumentLifecycleService) {
        this.securityInfoManager = securityInfoManager;
        this.storedDocumentLifecycleService = storedDocumentLifecycleService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @PostMapping("/documentManager/DocumentDelete")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute DocumentDeleteForm form) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (form.delDocumentNo() != null && !form.delDocumentNo().isEmpty()) {
            if (!IncomingDocumentCapacityResponse.positiveId(form.delDocumentNo())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid delDocumentNo");
                return null;
            }
            requireDocumentWriteAccess(securityInfoManager, loggedInInfo, form.delDocumentNo());
            deleteDocument(form.delDocumentNo());
        }

        if ("popup".equals(form.source())) {
            return "common/closenreload";
        }

        String target = "browser".equalsIgnoreCase(form.source())
                ? "/documentManager/ViewDocumentBrowser"
                : "/documentManager/ViewDocumentReport";
        String redirect = new RedirectUrlBuilder(request.getContextPath() + target)
                .param("function", form.function())
                .param("doctype", form.doctype())
                .param("functionid", form.functionid())
                .param("curUser", form.curUser())
                .param("view", form.view())
                .param("viewstatus", form.viewstatus())
                .param("categorykey", form.categorykey())
                // Redirect => new request, so the schedule-shell flag the report page posted
                // with this action would otherwise be dropped and the navigation header tabs
                // would disappear. paramValue() yields null (and is skipped) when inactive.
                .param(ScheduleNav.PARAM, ScheduleNav.paramValue(request))
                .toString();
        response.sendRedirect(redirect);
        return null;
    }

    /** Test seam: delegates to {@link StoredDocumentLifecycleService#deleteDocument(int)}. */
    protected void deleteDocument(String docNo) {
        storedDocumentLifecycleService.deleteDocument(Integer.parseInt(docNo));
    }

    protected void requireDocumentWriteAccess(SecurityInfoManager security, LoggedInInfo info, String docNo) {
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(security, info, docNo);
    }
}
