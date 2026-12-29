/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmFetchReportsViewModel.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Read-only page on which anyone who may read hospital reports can fetch them, and sees how that ended.
 *
 * @since 2026-12-25
 */
public class ViewFetchHrmReports2Action extends ActionSupport {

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
    public ViewFetchHrmReports2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), new HrmFeatureAvailability(),
                HrmAdminSupport.optionalBean(HrmSftpPollingOrchestrator.class),
                HrmAdminSupport.optionalBean(HrmPollRunDao.class),
                HrmAdminSupport.optionalBean(HrmSftpConfigDao.class));
    }

    ViewFetchHrmReports2Action(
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

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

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
                "true".equals(request.getParameter("failed")) ? Outcome.FAILED : outcomeOf(run),
                run == null ? 0 : run.getFilesIngested(),
                run == null ? "" : localTime(run.getStartedAt()),
                config != null && config.isEnabled(),
                config == null ? 0 : config.getPollIntervalMinutes(),
                config == null ? "" : localTime(config.getLastSuccessAt()),
                // Rounded up to the minute shown.
                localTime(pollingOrchestrator.nextFetchAt().map(next -> next.plusSeconds(59)).orElse(null))));
        return SUCCESS;
    }

    private static Outcome outcomeOf(HrmPollRun run) {
        if (run == null) {
            return null;
        }
        return switch (HrmPollRun.RunStatus.valueOf(run.getStatus())) {
            case SUCCESS -> Outcome.FETCHED;
            // Nothing is missing when the only trouble was a file that the server did not delete.
            case PARTIAL -> "ACK_DELETE_FAILED".equals(run.getErrorCategory()) ? Outcome.FETCHED : Outcome.INCOMPLETE;
            case FAILED -> Outcome.FAILED;
            case RUNNING, SKIPPED_LOCKED -> Outcome.BUSY;
            // The page says that fetching is switched off.
            case DISABLED -> null;
        };
    }

    private static String localTime(Instant time) {
        return time == null ? "" : LOCAL_TIME.format(time.atZone(ZoneId.systemDefault()));
    }
}
