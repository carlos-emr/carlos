/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only page on which anyone who may read hospital reports can fetch them, and sees how that ended.
 *
 * @since 2026-12-25
 */
@PageController
public class ViewFetchHrmReportsController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Request attribute with the {@link HrmFetchReportsViewModel}. */
    public static final String VIEW_MODEL_ATTR = "hrmFetchReports";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HrmFeatureAvailability featureAvailability;
    private final transient HrmSftpPollingOrchestrator pollingOrchestrator;
    private final transient HrmPollRunDao pollRunDao;
    private final transient HrmSftpConfigDao configDao;

    /** Resolves the collaborators from Spring, because Struts creates the action. */
    public ViewFetchHrmReportsController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), new HrmFeatureAvailability(),
                HrmAdminSupport.optionalBean(HrmSftpPollingOrchestrator.class),
                HrmAdminSupport.optionalBean(HrmPollRunDao.class),
                HrmAdminSupport.optionalBean(HrmSftpConfigDao.class));
    }

    ViewFetchHrmReportsController(
            SecurityInfoManager securityInfoManager,
            HrmFeatureAvailability featureAvailability,
            HrmSftpPollingOrchestrator pollingOrchestrator,
            HrmPollRunDao pollRunDao,
            HrmSftpConfigDao configDao) {
        this.securityInfoManager = securityInfoManager;
        this.featureAvailability = featureAvailability;
        this.pollingOrchestrator = pollingOrchestrator;
        this.pollRunDao = pollRunDao;
        this.configDao = configDao;
    }

    @RequestMapping(path = "/hospitalReportManager/ViewFetchReports", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/hospitalReportManager/fetchReports.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!HrmAdminSupport.requireGet(request, response)) {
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
        if (pollingOrchestrator == null || pollRunDao == null || configDao == null) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return NONE;
        }

        // Runs that CARLOS started by itself are the administrator's business.
        HrmPollRun run = pollRunDao.findById(HrmAdminSupport.parsePositiveLong(request.getParameter("run")))
                .filter(found -> HrmPollRun.TriggerType.MANUAL.name().equals(found.getTriggerType()))
                .orElse(null);
        HrmSftpConfig config = configDao.findSingleton().orElse(null);
        HrmAdminSupport.applyNoStoreHeaders(response);
        request.setAttribute(VIEW_MODEL_ATTR, new HrmFetchReportsViewModel(
                "true".equals(request.getParameter("failed")) ? HrmFetchReportsViewModel.Outcome.FAILED : outcomeOf(run),
                run == null ? 0 : run.getFilesIngested(),
                run == null ? "" : localTime(run.getStartedAt()),
                config != null && config.isEnabled(),
                config == null ? 0 : config.getPollIntervalMinutes(),
                config == null ? "" : localTime(config.getLastSuccessAt()),
                // Rounded up to the minute shown.
                localTime(pollingOrchestrator.nextFetchAt().map(next -> next.plusSeconds(59)).orElse(null))));
        return SUCCESS;
    }

    private static HrmFetchReportsViewModel.Outcome outcomeOf(HrmPollRun run) {
        if (run == null) {
            return null;
        }
        return switch (HrmPollRun.RunStatus.valueOf(run.getStatus())) {
            case SUCCESS -> HrmFetchReportsViewModel.Outcome.FETCHED;
            // Nothing is missing when the only trouble was a file that the server did not delete.
            case PARTIAL -> "ACK_DELETE_FAILED".equals(run.getErrorCategory()) ? HrmFetchReportsViewModel.Outcome.FETCHED : HrmFetchReportsViewModel.Outcome.INCOMPLETE;
            case FAILED -> HrmFetchReportsViewModel.Outcome.FAILED;
            case RUNNING, SKIPPED_LOCKED -> HrmFetchReportsViewModel.Outcome.BUSY;
            // The page says that fetching is switched off.
            case DISABLED -> null;
        };
    }

    private static String localTime(Instant time) {
        return time == null ? "" : LOCAL_TIME.format(time.atZone(ZoneId.systemDefault()));
    }
}
