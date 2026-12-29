/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Keeps report previews readable while authorizing the day sheet's appointment mutation. */
@PageController
public final class ViewReportDaySheetController extends PageSupport {
    private final ViewReportController reportGate = new ViewReportController();
    private final SecurityInfoManager security = SpringUtils.getBean(SecurityInfoManager.class);

    @RequestMapping(path = "/report/ViewReportdaysheet", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportdaysheet.jsp")
    public String execute() throws Exception {
        String result = reportGate.execute();
        if (!SUCCESS.equals(result)) return result;
        var request = CurrentRequest.getRequest();
        if ("POST".equals(request.getMethod())
                && "true".equals(request.getParameter("acknowledge"))
                && !"all".equals(request.getParameter("dsmode"))
                && !security.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request),
                        "_appointment", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_appointment w)");
        }
        return SUCCESS;
    }
}
