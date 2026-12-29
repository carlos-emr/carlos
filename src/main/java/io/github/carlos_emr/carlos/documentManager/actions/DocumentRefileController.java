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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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

    private static final String METHOD_NOT_ALLOWED = "methodNotAllowed";

    @FormField
    private String refileDocumentNo;
    @FormField
    private String queueId;
    @FormField
    private String demographicID;
    @FormField
    private String function;
    @FormField
    private String doctype;
    @FormField
    private String functionid;
    @FormField
    private String categorykey;
    @FormField
    private String viewstatus;
    private final SecurityInfoManager securityInfoManager;

    public DocumentRefileController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/documentManager/DocumentRefile", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "methodNotAllowed", status = 405)
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc w)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return METHOD_NOT_ALLOWED;
        }

        String errorMessage = null;
        if (refileDocumentNo != null && !refileDocumentNo.isEmpty()) {
            if (!isPositiveInteger(refileDocumentNo) || !isPositiveInteger(queueId)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid refileDocumentNo or queueId");
                return NONE;
            }
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, queueId);
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireRefileSourceAccess(
                    securityInfoManager, loggedInInfo, Integer.parseInt(refileDocumentNo));
            try {
                refileDocument(refileDocumentNo, queueId);
            } catch (SecurityException | Error e) {
                // Never swallow auth failures or JVM errors.
                throw e;
            } catch (Exception e) {
                // Log with IDs + provider (non-PHI) for ops triage. Show the user
                // a generic message — e.getMessage() from EDocUtil.refileDocument
                // can contain the document description, which is PHI-adjacent.
                MiscUtils.getLogger().error(
                    "refileDocument failed docNo=" + refileDocumentNo
                    + " queueId=" + queueId
                    + " provider=" + loggedInInfo.getLoggedInProviderNo(), e);
                errorMessage = "Refile failed. Please contact support if the issue persists.";
            }
        }

        String redirect = new RedirectUrlBuilder(
                    request.getContextPath() + "/documentManager/ViewDocumentBrowser")
                .param("demographicID", demographicID)
                .param("function", function)
                .param("doctype", doctype)
                .param("functionid", functionid)
                .param("categorykey", categorykey)
                .param("viewstatus", viewstatus)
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

    public String getRefileDocumentNo() { return refileDocumentNo; }
    public void setRefileDocumentNo(String v) { this.refileDocumentNo = v; }
    public String getQueueId() { return queueId; }
    public void setQueueId(String v) { this.queueId = v; }
    public String getDemographicID() { return demographicID; }
    public void setDemographicID(String v) { this.demographicID = v; }
    public String getFunction() { return function; }
    public void setFunction(String v) { this.function = v; }
    public String getDoctype() { return doctype; }
    public void setDoctype(String v) { this.doctype = v; }
    public String getFunctionid() { return functionid; }
    public void setFunctionid(String v) { this.functionid = v; }
    public String getCategorykey() { return categorykey; }
    public void setCategorykey(String v) { this.categorykey = v; }
    public String getViewstatus() { return viewstatus; }
    public void setViewstatus(String v) { this.viewstatus = v; }
}
