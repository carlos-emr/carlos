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
package io.github.carlos_emr.carlos.integration.olis.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Operational audit record for a scheduled or manual OntarioMD OLIS polling batch execution,
 * mapped to {@code olis_poll_run}. Contains strictly PHI-free counts and fixed error summaries.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_poll_run")
public class OlisPollRun extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Error category of a run that had to stop because another server may have taken over. */
    public static final String LEASE_LOST = "LEASE_LOST";

    /** Trigger mechanism for an OLIS poll execution. */
    public enum TriggerType {
        SCHEDULED,
        MANUAL
    }

    /** Lifecycle status for an OLIS poll execution. */
    public enum RunStatus {
        RUNNING,
        SUCCESS,
        PARTIAL,
        FAILED,
        SKIPPED_LOCKED,
        DISABLED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trigger_type", nullable = false, length = 16)
    private String triggerType;

    @Column(name = "triggered_by_provider", length = 16)
    private String triggeredByProvider;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "targets_polled", nullable = false)
    private int targetsPolled;

    @Column(name = "reports_received", nullable = false)
    private int reportsReceived;

    @Column(name = "reports_ingested", nullable = false)
    private int reportsIngested;

    @Column(name = "reports_duplicate", nullable = false)
    private int reportsDuplicate;

    @Column(name = "targets_failed", nullable = false)
    private int targetsFailed;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "error_summary", length = 255)
    private String errorSummary;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisPollRun() {
        // Required by JPA
    }

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTriggerType() {
        return triggerType;
    }

    public void setTriggerType(String triggerType) {
        this.triggerType = triggerType;
    }

    public String getTriggeredByProvider() {
        return triggeredByProvider;
    }

    public void setTriggeredByProvider(String triggeredByProvider) {
        this.triggeredByProvider = triggeredByProvider;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public int getTargetsPolled() {
        return targetsPolled;
    }

    public void setTargetsPolled(int targetsPolled) {
        this.targetsPolled = targetsPolled;
    }

    public int getReportsReceived() {
        return reportsReceived;
    }

    public void setReportsReceived(int reportsReceived) {
        this.reportsReceived = reportsReceived;
    }

    public int getReportsIngested() {
        return reportsIngested;
    }

    public void setReportsIngested(int reportsIngested) {
        this.reportsIngested = reportsIngested;
    }

    public int getReportsDuplicate() {
        return reportsDuplicate;
    }

    public void setReportsDuplicate(int reportsDuplicate) {
        this.reportsDuplicate = reportsDuplicate;
    }

    public int getTargetsFailed() {
        return targetsFailed;
    }

    public void setTargetsFailed(int targetsFailed) {
        this.targetsFailed = targetsFailed;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getErrorSummary() {
        return errorSummary;
    }

    public void setErrorSummary(String errorSummary) {
        this.errorSummary = errorSummary;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public Instant getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Instant lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }
}
