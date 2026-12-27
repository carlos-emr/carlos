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

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmVaultStatus;
import java.util.List;

/**
 * Immutable non-secret ViewModel rendered by
 * {@code /WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp}.
 *
 * <p>Carries only non-secret vault configuration flags, poll-run operational audit summaries,
 * and active outage/failure alerts. Plaintext or encrypted cryptographic keys are NEVER
 * included in this ViewModel.</p>
 *
 * @param canWrite       boolean whether the caller holds write privilege for HRM admin forms
 * @param schemaReadable boolean whether HRM transport tables were readable
 * @param outcomeCode    String allowlisted PRG banner outcome token (or {@code ""})
 * @param pollStatusCode String allowlisted manual poll result status token (or {@code ""})
 * @param errors         List of safe validation or operational error messages
 * @param vaultStatus    HrmVaultStatus non-secret SFTP transport and credential vault snapshot
 * @param recentRuns     List of recent poll run summaries
 * @param openAlerts     List of unacknowledged operational alerts on the shown page
 * @param openAlertCount long number of unacknowledged alerts on all pages
 * @param alertsPage     int the shown page of the alerts, from 1
 * @since 2026-12-20
 */
public record HrmAdminConfigViewModel(
        boolean canWrite,
        boolean schemaReadable,
        String outcomeCode,
        String pollStatusCode,
        List<String> errors,
        HrmVaultStatus vaultStatus,
        List<PollRunSummary> recentRuns,
        List<AlertSummary> openAlerts,
        long openAlertCount,
        int alertsPage) {

    /** How many alerts one page of the list shows. */
    static final int ALERTS_PER_PAGE = 50;

    public HrmAdminConfigViewModel {
        outcomeCode = outcomeCode == null ? "" : outcomeCode;
        pollStatusCode = pollStatusCode == null ? "" : pollStatusCode;
        errors = errors == null ? List.of() : List.copyOf(errors);
        recentRuns = recentRuns == null ? List.of() : List.copyOf(recentRuns);
        openAlerts = openAlerts == null ? List.of() : List.copyOf(openAlerts);
    }

    /** @return long number of the first alert shown, counted from 1 */
    public long firstAlertShown() {
        return (alertsPage - 1L) * ALERTS_PER_PAGE + 1;
    }

    /** @return long number of the last alert shown, counted from 1 */
    public long lastAlertShown() {
        return firstAlertShown() + openAlerts.size() - 1;
    }

    /**
     * Immutable summary of one {@code hrm_poll_run} execution audit row.
     */
    public record PollRunSummary(
            long id,
            String triggerType,
            String triggeredByProvider,
            String startedAtDisplay,
            String completedAtDisplay,
            String status,
            int filesDiscovered,
            int filesIngested,
            int filesDuplicate,
            int filesFailed,
            String errorCategory) {
    }

    /**
     * Immutable summary of one unacknowledged {@code hrm_alert_event} operational alert.
     */
    public record AlertSummary(
            long id,
            String alertType,
            String severity,
            String summary,
            String createdAtDisplay) {
    }
}
