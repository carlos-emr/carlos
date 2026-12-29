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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * POST-only endpoint that refiles a document to a different queue. Replaces
 * the GET-triggerable scriptlet in the legacy {@code documentBrowser.jsp}.
 * {@code ManageDocumentController.refileDocumentAjax} handles the AJAX-from-UI
 * path; this action is the redirect-after-post equivalent used by
 * documentBrowser's full-page submit flow.
 *
 * Refile exceptions are caught and surfaced via an {@code errorMessage} query
 * parameter on the redirect, matching the behavior of the legacy scriptlet.
 */
@PageController
public class DocumentRefileController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public DocumentRefileController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @PostMapping("/documentManager/DocumentRefile")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute DocumentRefileForm form) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String errorMessage = null;
        if (form.refileDocumentNo() != null && !form.refileDocumentNo().isEmpty()) {
            if (!isPositiveInteger(form.refileDocumentNo()) || !isPositiveInteger(form.queueId())) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid refileDocumentNo or queueId");
                return NONE;
            }
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, form.queueId());
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireRefileSourceAccess(
                    securityInfoManager, loggedInInfo, Integer.parseInt(form.refileDocumentNo()));
            try {
                refileDocument(form.refileDocumentNo(), form.queueId());
            } catch (SecurityException | Error e) {
                // Never swallow auth failures or JVM errors.
                throw e;
            } catch (Exception e) {
                // Log with IDs + provider (non-PHI) for ops triage. Show the user
                // a generic message — e.getMessage() from EDocUtil.refileDocument
                // can contain the document description, which is PHI-adjacent.
                MiscUtils.getLogger().error(
                    "refileDocument failed docNo=" + form.refileDocumentNo()
                    + " queueId=" + form.queueId()
                    + " provider=" + loggedInInfo.getLoggedInProviderNo(), e);
                errorMessage = "Refile failed. Please contact support if the issue persists.";
            }
        }

        String redirect = new RedirectUrlBuilder(
                    request.getContextPath() + "/documentManager/ViewDocumentBrowser")
                .param("demographicID", form.demographicID())
                .param("function", form.function())
                .param("doctype", form.doctype())
                .param("functionid", form.functionid())
                .param("categorykey", form.categorykey())
                .param("viewstatus", form.viewstatus())
                .param("errorMessage", errorMessage)
                .toString();
        response.sendRedirect(redirect);
        return NONE;
    }

    /** Test seam: delegates to {@link EDocUtil#refileDocument(String,String)}. */
    protected void refileDocument(String docNo, String queue) throws Exception {
        EDocUtil.refileDocument(docNo, queue);
    }

    private static boolean isPositiveInteger(String s) {
        return io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.positiveId(s);
    }
}
