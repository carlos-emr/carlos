/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.ALERTS_PER_PAGE;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmAlertEventDao;
import io.github.carlos_emr.carlos.integration.hrm.dao.HrmPollRunDao;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.AlertSummary;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.PollRunSummary;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * What the page with the HRM settings shows: the settings without their secrets, the last polls and the open alerts.
 *
 * <p>Created on first use, because the HRM transport beans it asks are not created at start-up either.</p>
 *
 * @since 2026-12-29
 */
@Service
@Lazy
class HrmAdminConfigViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int RECENT_RUNS_LIMIT = 20;
    private static final DateTimeFormatter UTC =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC);

    private final SecurityInfoManager securityInfoManager;
    private final ObjectProvider<HrmCredentialVaultService> vault;
    private final HrmPollRunDao pollRunDao;
    private final HrmAlertEventDao alertEventDao;

    HrmAdminConfigViewModelAssembler(
            SecurityInfoManager securityInfoManager,
            ObjectProvider<HrmCredentialVaultService> vault,
            HrmPollRunDao pollRunDao,
            HrmAlertEventDao alertEventDao) {
        this.securityInfoManager = securityInfoManager;
        this.vault = vault;
        this.pollRunDao = pollRunDao;
        this.alertEventDao = alertEventDao;
    }

    /**
     * @param outcome             what the user has just done, or {@code null}
     * @param pollStatus          how the poll ended that he has just started, or {@code null}
     * @param requestedAlertsPage the page of the list of alerts, from 1, or {@code null} for the first
     */
    HrmAdminConfigViewModel assemble(LoggedInInfo user, Outcome outcome, RunStatus pollStatus, List<String> errors,
                                     Long requestedAlertsPage) {
        boolean canWrite = HrmAdminRight.has(securityInfoManager, user, SecurityInfoManager.WRITE);
        try {
            HrmVaultStatus status = vault.getObject().getStatus(user);
            long openAlerts = alertEventDao.countUnacknowledged();
            // Acknowledging the last alert of the last page leaves that page empty.
            long lastPage = Math.max(1, Math.ceilDiv(openAlerts, ALERTS_PER_PAGE));
            int page = (int) Math.clamp(requestedAlertsPage == null ? 1 : requestedAlertsPage, 1, lastPage);
            return new HrmAdminConfigViewModel(canWrite, true, outcome, pollStatus, errors, status,
                    recentRuns(), alerts(page), openAlerts, page);
        } catch (RuntimeException e) {
            logger.warn("Unable to load HRM SFTP transport configuration tables{}", LogSafe.exceptionTrace(e));
            return new HrmAdminConfigViewModel(canWrite, false, outcome, pollStatus, errors, null,
                    List.of(), List.of(), 0, 1);
        }
    }

    private List<PollRunSummary> recentRuns() {
        return pollRunDao.findRecent(RECENT_RUNS_LIMIT).stream()
                .map(run -> new PollRunSummary(run.getId(), run.getTriggerType(), UTC.format(run.getStartedAt()),
                        run.getStatus(), run.getFilesDiscovered(), run.getFilesIngested(), run.getFilesDuplicate(),
                        run.getFilesFailed(), run.getErrorCategory()))
                .toList();
    }

    private List<AlertSummary> alerts(int page) {
        return alertEventDao.findUnacknowledged((page - 1) * ALERTS_PER_PAGE, ALERTS_PER_PAGE).stream()
                .map(alert -> new AlertSummary(alert.getId(), alert.getAlertType(), alert.getSeverity(),
                        alert.getMessage(), UTC.format(alert.getCreatedAt())))
                .toList();
    }
}
