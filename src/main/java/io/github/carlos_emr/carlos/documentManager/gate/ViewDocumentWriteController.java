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
package io.github.carlos_emr.carlos.documentManager.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for document-manager JSPs that render add/edit/upload forms.
 * Requires {@code _edoc w}. GET-renderable (the JSPs themselves are
 * interactive forms); the underlying save endpoints
 * ({@code addEditDocument}, {@code addEditHtml}, {@code documentUpload}) are
 * already separate action routes with their own writes.
 */
@PageController
public final class ViewDocumentWriteController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    public ViewDocumentWriteController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/documentManager/ViewAddDocument", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/addDocument.jsp")
    public String viewAddDocument(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @RequestMapping(path = "/documentManager/ViewEditDocument", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/editDocument.jsp")
    public String viewEditDocument(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @RequestMapping(path = "/documentManager/ViewAddEditHtml", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/addedithtmldocument.jsp")
    public String viewAddEditHtml(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    @RequestMapping(path = "/documentManager/ViewHtml5AddDocuments", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/html5AddDocuments.jsp")
    public String viewHtml5AddDocuments(HttpServletRequest request) throws Exception {
        return execute(request);
    }

    public String execute(HttpServletRequest request) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc w)");
        }
        // Match editDocument.jsp: a server forward's attribute takes precedence,
        // including an empty attribute that deliberately renders no existing row.
        Object forwardedDocument = request.getAttribute("editDocumentNo");
        if (forwardedDocument != null && !(forwardedDocument instanceof String)) {
            throw new SecurityException("Invalid document selection");
        }
        String document = forwardedDocument != null ? (String) forwardedDocument : request.getParameter("editDocumentNo");
        if (document != null && !document.isEmpty()) {
            IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, loggedInInfo, document);
        }
        return SUCCESS;
    }
}
