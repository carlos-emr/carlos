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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.AlertSummary;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminConfigViewModel.PollRunSummary;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.OptionalBean;
import java.util.ArrayList;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * The strictly non-secret model of the HRM settings page: vault key-presence flags, recent poll runs and
 * open operational alerts. Used by the page itself and by the save that comes back with errors.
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

    private final ObjectProvider<HrmCredentialVaultService> credentialVaultService;
    private final HrmPollRunDao pollRunDao;
    private final HrmAlertEventDao alertEventDao;

    HrmAdminConfigViewModelAssembler(
            ObjectProvider<HrmCredentialVaultService> credentialVaultService,
            HrmPollRunDao pollRunDao,
            HrmAlertEventDao alertEventDao) {
        this.credentialVaultService = credentialVaultService;
        this.pollRunDao = pollRunDao;
        this.alertEventDao = alertEventDao;
    }

    HrmAdminConfigViewModel assemble(
            LoggedInInfo loggedInInfo,
            boolean canWrite,
            String outcomeCode,
            String pollStatusCode,
            List<String> errors,
            Long requestedAlertsPage) {
        boolean schemaReadable = true;
        long openAlertCount = 0;
        int alertsPage = 1;
        HrmVaultStatus status;
        List<PollRunSummary> runSummaries = new ArrayList<>();
        List<AlertSummary> alertSummaries = new ArrayList<>();

        try {
            HrmCredentialVaultService vault = OptionalBean.orNull(credentialVaultService);
            status = vault != null
                    ? vault.getStatus(loggedInInfo)
                    : defaultEmptyStatus();
            if (pollRunDao != null) {
                List<HrmPollRun> runs = pollRunDao.findRecent(RECENT_RUNS_LIMIT);
                if (runs != null) {
                    for (HrmPollRun run : runs) {
                        if (run == null) {
                            continue;
                        }
                        runSummaries.add(new PollRunSummary(
                                run.getId() == null ? 0L : run.getId().longValue(),
                                HrmAdminSupport.trimToEmpty(run.getTriggerType()),
                                HrmAdminSupport.trimToEmpty(run.getTriggeredByProvider()),
                                HrmAdminSupport.formatInstantUtc(run.getStartedAt()),
                                HrmAdminSupport.formatInstantUtc(run.getCompletedAt()),
                                HrmAdminSupport.trimToEmpty(run.getStatus()),
                                run.getFilesDiscovered(),
                                run.getFilesIngested(),
                                run.getFilesDuplicate(),
                                run.getFilesFailed(),
                                HrmAdminSupport.trimToEmpty(run.getErrorCategory())));
                    }
                }
            }
            if (alertEventDao != null) {
                openAlertCount = alertEventDao.countUnacknowledged();
                // Acknowledging the last alert of the last page leaves that page empty.
                long lastPage = Math.max(1, (openAlertCount + ALERTS_PER_PAGE - 1) / ALERTS_PER_PAGE);
                alertsPage = (int) Math.min(lastPage, requestedAlertsPage == null ? 1 : requestedAlertsPage);
                List<HrmAlertEvent> alerts = alertEventDao.findUnacknowledged(
                        (alertsPage - 1) * ALERTS_PER_PAGE, ALERTS_PER_PAGE);
                if (alerts != null) {
                    for (HrmAlertEvent alert : alerts) {
                        if (alert == null) {
                            continue;
                        }
                        alertSummaries.add(new AlertSummary(
                                alert.getId() == null ? 0L : alert.getId().longValue(),
                                HrmAdminSupport.trimToEmpty(alert.getAlertType()),
                                HrmAdminSupport.trimToEmpty(alert.getSeverity()),
                                HrmAdminSupport.trimToEmpty(alert.getMessage()),
                                HrmAdminSupport.formatInstantUtc(alert.getCreatedAt())));
                    }
                }
            }
        } catch (RuntimeException e) {
            logger.warn("Unable to load HRM SFTP transport configuration tables: {}", e.getClass().getSimpleName());
            schemaReadable = false;
            status = defaultEmptyStatus();
        }

        return new HrmAdminConfigViewModel(
                canWrite,
                schemaReadable,
                outcomeCode,
                pollStatusCode,
                errors,
                status,
                runSummaries,
                alertSummaries,
                openAlertCount,
                alertsPage);
    }

    private static HrmVaultStatus defaultEmptyStatus() {
        return new HrmVaultStatus(
                false,
                null,
                HrmSftpConfig.DEFAULT_SFTP_PORT,
                null,
                HrmSftpConfig.DEFAULT_REMOTE_DIRECTORY,
                HrmSftpConfig.DEFAULT_POLL_INTERVAL_MINUTES,
                HrmSftpConfig.DEFAULT_MAX_FILE_SIZE_BYTES,
                true,
                HrmSftpConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD,
                0,
                null,
                null,
                null,
                HrmSftpConfig.DEFAULT_DEMO_MATCHING_MODE,
                null,
                false,
                false,
                null,
                false,
                false,
                null,
                0,
                false,
                false,
                false);
    }
}
