/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.hrm.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Operational audit record for a scheduled or manual OntarioMD HRM SFTP poll execution,
 * mapped to {@code hrm_poll_run}. Contains strictly PHI-free counts and error summaries.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "hrm_poll_run")
public class HrmPollRun extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Trigger mechanism for an HRM poll run. */
    public enum TriggerType {
        SCHEDULED,
        MANUAL
    }

    /** Lifecycle status of an HRM poll run. */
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

    @Column(name = "files_discovered", nullable = false)
    private int filesDiscovered;

    @Column(name = "files_ingested", nullable = false)
    private int filesIngested;

    @Column(name = "files_duplicate", nullable = false)
    private int filesDuplicate;

    @Column(name = "files_failed", nullable = false)
    private int filesFailed;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "error_summary", length = 255)
    private String errorSummary;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /**
     * Default JPA constructor.
     */
    public HrmPollRun() {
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

    public int getFilesDiscovered() {
        return filesDiscovered;
    }

    public void setFilesDiscovered(int filesDiscovered) {
        this.filesDiscovered = filesDiscovered;
    }

    public int getFilesIngested() {
        return filesIngested;
    }

    public void setFilesIngested(int filesIngested) {
        this.filesIngested = filesIngested;
    }

    public int getFilesDuplicate() {
        return filesDuplicate;
    }

    public void setFilesDuplicate(int filesDuplicate) {
        this.filesDuplicate = filesDuplicate;
    }

    public int getFilesFailed() {
        return filesFailed;
    }

    public void setFilesFailed(int filesFailed) {
        this.filesFailed = filesFailed;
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
