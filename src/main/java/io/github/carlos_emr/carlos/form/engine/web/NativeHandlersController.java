/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReportLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code form/nativeHandlers}: the administration report on installed forms and saved records, as a page or a CSV file. It
 * changes nothing. The rights are those of its link in the administration menu.
 */
@PageController
public class NativeHandlersController extends PageSupport {
    static final String ATTRIBUTE = "availability";
    private final transient AvailabilityReportLoader reports;
    private final transient SecurityInfoManager security;

    public NativeHandlersController(AvailabilityReportLoader reports, SecurityInfoManager security) {
        this.reports = reports;
        this.security = security;
    }

    @RequestMapping(path = "/form/nativeHandlers", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/form/engine/handlers.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!FormRouteController.reads(request)) {
            JsonReply.allowOnly(response, "GET, HEAD");
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null || !security.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                && !security.hasPrivilege(user, "_admin.eform", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin.eform)");
        }
        response.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, NativeFormController.POLICY);
        JsonReply.noStore(response);
        Locale locale = PageTexts.locale(user, request);
        AvailabilityPage page = AvailabilityPage.of(reports.load("true".equals(request.getParameter("again"))), AvailabilityPage.Choice.of(request), locale);
        if (!"csv".equals(request.getParameter("format"))) {
            request.setAttribute(ATTRIBUTE, page);
            return SUCCESS;
        }
        byte[] file = page.csv(PageTexts.bundle(locale)).getBytes(StandardCharsets.UTF_8);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"forms-" + page.report().created().toLocalDate() + ".csv\"");
        response.setContentLength(file.length);
        response.getOutputStream().write(file);
        return NONE;
    }
}
