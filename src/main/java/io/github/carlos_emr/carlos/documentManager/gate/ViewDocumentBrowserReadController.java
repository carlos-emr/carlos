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
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code documentManager/ViewDocumentBrowser}. Extends the shared
 * {@code _edoc r} gate with the one request check the browser JSP cannot make
 * for itself.
 *
 * <p>{@code documentBrowser.jsp} selects the document set by branching on
 * {@code categorykey} ({@code indexOf("Private")} / {@code indexOf("Public")}),
 * and dereferences the parameter without a null check. A request that omits it
 * — a bookmark, a hand-typed support link, anything that is not the browser's
 * own form — therefore answered HTTP 500 with a {@code NullPointerException}
 * out of the compiled JSP (issue #3730).
 *
 * <p>Deciding this in the view is what CLAUDE.md's direct-response guidance
 * warns against, so the gate rejects the request instead: a missing or blank
 * {@code categorykey} is a malformed request and gets 400. Every real caller
 * already supplies it — the browser's own {@code DisplayDoc} form posts it as a
 * hidden field, {@code documentReport.jsp} and {@code demographic/edit.jsp}
 * put it in the link, and the delete / undelete / refile actions carry it
 * through their redirects — so nothing that works today starts failing.
 *
 * <p>Callers send the scope tokens {@code private} / {@code public}. The report
 * once linked with its display heading ({@code "<LAST, FIRST> Private Documents"}),
 * which put the patient's name in the URL and access logs (issue #4131); the JSP
 * still recognises that legacy form so old links resolve, but only re-emits the
 * token.
 *
 * <p>A present-but-unrecognized value is deliberately still forwarded: the JSP
 * has an existing branch that renders "Remote documents not supported" for it,
 * and that behaviour is left alone.
 *
 * <p>On rejection this action writes the error response itself and returns
 * {@link #NONE} so Struts does not also resolve the {@code success} JSP
 * forward, per the direct-response contract in CLAUDE.md.
 */
@PageController
public final class ViewDocumentBrowserReadController extends ViewDocumentReadController {

    public ViewDocumentBrowserReadController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String afterPrivilegeGranted(HttpServletRequest request,
                                           HttpServletResponse response,
                                           SecurityInfoManager sim,
                                           LoggedInInfo loggedInInfo) throws Exception {
        String categoryKey = request.getParameter("categorykey");
        if (categoryKey == null || categoryKey.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "missing categorykey");
            return NONE;
        }
        return SUCCESS;
    }

    @RequestMapping(path = "/documentManager/ViewDocumentBrowser", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/documentBrowser.jsp")
    public String viewDocumentBrowser(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
