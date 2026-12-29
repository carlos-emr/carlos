/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * POST-only action that fetches hospital reports at once for anyone who may read them, and then leads to
 * {@link ViewFetchHrmReportsController}, which tells the result.
 *
 * @since 2026-12-25
 */
@PageController
public class FetchHrmReportsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HrmSftpPollingOrchestrator pollingOrchestrator;

    /** Resolves the collaborators from Spring, because Struts creates the action. */
    public FetchHrmReportsController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), new HrmFeatureAvailability(),
                HrmAdminSupport.optionalBean(HrmSftpPollingOrchestrator.class));
    }

    FetchHrmReportsController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmSftpPollingOrchestrator pollingOrchestrator) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.pollingOrchestrator = pollingOrchestrator;
    }

    @RequestMapping(path = "/hospitalReportManager/FetchReports", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!HrmAdminSupport.requirePost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }
        if (!featureAvailability.isOntarioDeployment()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        String result = "failed=true";
        try {
            HrmPollRun run = pollingOrchestrator == null ? null : pollingOrchestrator.fetchReports(loggedInInfo);
            if (run != null && run.getId() != null) {
                result = "run=" + run.getId();
            }
        } catch (RuntimeException | OutOfMemoryError unexpected) {
            // The poll is closed as failed by now; an error page would not say what that means for the reports.
            MiscUtils.getLogger().error("Fetching HRM reports by hand failed: {}",
                    unexpected.getClass().getSimpleName());
        }
        HrmAdminSupport.redirectSeeOther(request, response, "/hospitalReportManager/ViewFetchReports?" + result);
        return NONE;
    }
}
