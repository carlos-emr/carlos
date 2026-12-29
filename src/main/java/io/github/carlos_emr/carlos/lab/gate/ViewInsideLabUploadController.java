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
package io.github.carlos_emr.carlos.lab.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code lab/CA/ALL/testUploader.jsp} (the HL7 Lab Upload
 * page). Enforces {@code _lab w} privilege and forwards to the JSP on
 * GET/HEAD.
 *
 * <p>Separates the page-display path from the multipart upload submit
 * path handled by {@link io.github.carlos_emr.carlos.lab.ca.all.pageUtil.InsideLabUploadController}
 * at {@code lab/CA/ALL/insideLabUpload}. Routing plain page loads through
 * the upload action caused intermittent failures because every GET fell
 * through that action's "no files uploaded" branch and was forwarded as
 * an INPUT result of a multipart-stack action — same separation pattern
 * applied for the Create Lab page in PR #2037 (issue #2008).
 *
 * @since 2026-05-03
 */
@PageController
public final class ViewInsideLabUploadController extends PageSupport {

    static final String VIEW_ROUTE = "lab/CA/ALL/ViewInsideLabUpload";
    private static final String HTTP_GET = "GET";
    private static final String HTTP_HEAD = "HEAD";
    private static final String ALLOW_PAGE_DISPLAY_METHODS = HTTP_GET + ", " + HTTP_HEAD;

    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates a view gate backed by the application security manager.
     */
    public ViewInsideLabUploadController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Test seam that avoids static Spring lookup in focused unit tests.
     * Package-private visibility keeps production callers on the
     * Spring-backed default constructor while allowing same-package tests to
     * inject a mock without registering a {@link SpringUtils} mock through
     * {@code CarlosUnitTestBase}.
     *
     * @param securityInfoManager security manager used for the view-gate check
     */
    ViewInsideLabUploadController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Enforces the HL7 lab upload view gate and forwards to the configured
     * success result.
     *
     * @return {@link #SUCCESS} when the caller is authenticated and has
     *         {@code _lab w}; {@link #NONE} after setting {@code 405} when
     *         the request is not GET/HEAD
     * @throws Exception when action processing fails
     */
    @RequestMapping(path = "/lab/CA/ALL/ViewInsideLabUpload", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        requireLabUploadAccess(request);

        if (rejectNonDisplayMethod(request, response)) {
            return NONE;
        }

        return SUCCESS;
    }

    private boolean rejectNonDisplayMethod(HttpServletRequest request, HttpServletResponse response) throws Exception {
        if (isDisplayMethod(request.getMethod())) {
            return false;
        }
        response.setHeader("Allow", ALLOW_PAGE_DISPLAY_METHODS);
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return true;
    }

    private boolean isDisplayMethod(String method) {
        // HTTP method names are case-sensitive (RFC 9110 §9.1) and arrive
        // canonicalized from the container, so a case-sensitive comparison is
        // correct and avoids a FindSecBugs IMPROPER_UNICODE finding.
        return HTTP_GET.equals(method) || HTTP_HEAD.equals(method);
    }

    private void requireLabUploadAccess(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab w) for " + VIEW_ROUTE);
        }
    }
}
