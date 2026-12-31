/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmSftpConfigDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmFetchReportsViewModel.Outcome;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Lets everybody who may read hospital reports fetch them from HRM at once, and tells how that ended.
 *
 * @since 2026-12-29
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
@RequiresPrivilege("_hrm")
public class HrmFetchController {

    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ObjectProvider<HrmSftpPollingOrchestrator> poller;
    private final ObjectProvider<HrmPollRunDao> pollRunDao;
    private final ObjectProvider<HrmSftpConfigDao> configDao;

    public HrmFetchController(
            ObjectProvider<HrmSftpPollingOrchestrator> poller,
            ObjectProvider<HrmPollRunDao> pollRunDao,
            ObjectProvider<HrmSftpConfigDao> configDao) {
        this.poller = poller;
        this.pollRunDao = pollRunDao;
        this.configDao = configDao;
    }

    /**
     * @param run    the fetch that the user has just asked for
     * @param failed whether it ended before CARLOS could note it as a run
     */
    @GetMapping("/hospitalReportManager/ViewFetchReports")
    public String show(@RequestParam(required = false) Long run, @RequestParam(defaultValue = "false") boolean failed,
                       Model model) {
        // Runs that CARLOS started by itself are the administrator's business.
        HrmPollRun fetch = pollRunDao.getObject().findById(run)
                .filter(found -> HrmPollRun.TriggerType.MANUAL.name().equals(found.getTriggerType()))
                .orElse(null);
        HrmSftpConfig config = configDao.getObject().findSingleton().orElse(null);
        model.addAttribute("hrmFetchReports", new HrmFetchReportsViewModel(
                failed ? Outcome.FAILED : outcomeOf(fetch),
                fetch == null ? 0 : fetch.getFilesIngested(),
                fetch == null ? "" : localTime(fetch.getStartedAt()),
                config != null && config.isEnabled(),
                config == null ? 0 : config.getPollIntervalMinutes(),
                config == null ? "" : localTime(config.getLastSuccessAt()),
                // Rounded up to the minute shown.
                localTime(poller.getObject().nextFetchAt().map(next -> next.plusSeconds(59)).orElse(null))));
        return "hospitalReportManager/fetchReports";
    }

    @PostMapping("/hospitalReportManager/FetchReports")
    public String fetch(LoggedInInfo user) {
        try {
            HrmPollRun run = poller.getObject().fetchReports(user);
            return "redirect:" + LocalAddress.of("/hospitalReportManager/ViewFetchReports").with("run", run.getId());
        } catch (RuntimeException | OutOfMemoryError unexpected) {
            // The poll is closed as failed by now; an error page would not say what that means for the reports.
            MiscUtils.getLogger().error("Fetching HRM reports by hand failed{}", LogSafe.exceptionTrace(unexpected));
            return "redirect:/hospitalReportManager/ViewFetchReports?failed=true";
        }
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
