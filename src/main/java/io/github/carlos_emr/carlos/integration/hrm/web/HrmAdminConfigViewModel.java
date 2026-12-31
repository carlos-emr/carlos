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
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun.RunStatus;
import java.util.List;

/**
 * What {@code adminHrmConfig.jsp} shows. It holds no secret, neither readable nor encrypted, only whether one is stored.
 *
 * @param canWrite       whether the user may change the settings
 * @param schemaReadable whether the HRM tables could be read; without them the page says so and shows nothing else
 * @param outcome        what the user has just done, or {@code null}
 * @param pollStatus     how the poll ended that he has just started, or {@code null}
 * @param errors         why the settings were not saved
 * @param vaultStatus    the stored settings, or {@code null} if they could not be read
 * @param recentRuns     the last polls, newest first
 * @param openAlerts     the alerts of the shown page that nobody has dealt with
 * @param openAlertCount the number of such alerts on all pages
 * @param alertsPage     the shown page of the alerts, from 1
 * @since 2026-12-20
 */
public record HrmAdminConfigViewModel(
        boolean canWrite,
        boolean schemaReadable,
        Outcome outcome,
        RunStatus pollStatus,
        List<String> errors,
        HrmVaultStatus vaultStatus,
        List<PollRunSummary> recentRuns,
        List<AlertSummary> openAlerts,
        long openAlertCount,
        int alertsPage) {

    /** How many alerts one page of the list shows. */
    static final int ALERTS_PER_PAGE = 50;

    /** What the administrator can have done before the page is shown again. */
    public enum Outcome {
        SAVED,
        POLL_COMPLETED,
        ALERT_ACKED,
        ALERT_NOT_FOUND
    }

    /** @return long number of the first alert shown, counted from 1 */
    public long firstAlertShown() {
        return (alertsPage - 1L) * ALERTS_PER_PAGE + 1;
    }

    /** @return long number of the last alert shown, counted from 1 */
    public long lastAlertShown() {
        return firstAlertShown() + openAlerts.size() - 1;
    }

    /** One poll; the times are in UTC. */
    public record PollRunSummary(
            long id,
            String triggerType,
            String startedAtDisplay,
            String status,
            int filesDiscovered,
            int filesIngested,
            int filesDuplicate,
            int filesFailed,
            String errorCategory) {
    }

    /** One alert that nobody has dealt with; the time is in UTC. */
    public record AlertSummary(
            long id,
            String alertType,
            String severity,
            String summary,
            String createdAtDisplay) {
    }
}
