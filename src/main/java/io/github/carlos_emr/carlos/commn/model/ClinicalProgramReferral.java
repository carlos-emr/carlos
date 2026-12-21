/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import jakarta.persistence.UniqueConstraint;

import java.util.Date;
import java.util.Set;

/**
 * Referral, waitlist, and enrollment record for a patient in a {@link ClinicalProgram}.
 *
 * <p>Uses {@code activeKey = 1} for active states ({@code WAITLISTED}, {@code ON_HOLD},
 * {@code ENROLLED}) and {@code activeKey = null} for terminal states ({@code COMPLETED},
 * {@code DECLINED}, {@code WITHDRAWN}), backing the database unique constraint
 * {@code uk_cpr_one_active (program_id, demographic_no, active_key)}.</p>
 *
 * @since 2026-12-13
 */
@Entity
@Table(
        name = "clinical_program_referral",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_cpr_one_active",
                columnNames = {"program_id", "demographic_no", "active_key"}))
public class ClinicalProgramReferral extends AbstractModel<Integer> {

    public static final String STATUS_WAITLISTED = "WAITLISTED";
    public static final String STATUS_ON_HOLD = "ON_HOLD";
    public static final String STATUS_ENROLLED = "ENROLLED";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_DECLINED = "DECLINED";
    public static final String STATUS_WITHDRAWN = "WITHDRAWN";

    public static final String PRIORITY_ROUTINE = "ROUTINE";
    public static final String PRIORITY_PRIORITY = "PRIORITY";
    public static final String PRIORITY_URGENT = "URGENT";

    public static final Integer ACTIVE_KEY_ACTIVE = 1;

    public static final Set<String> ACTIVE_STATUSES = Set.of(
            STATUS_WAITLISTED, STATUS_ON_HOLD, STATUS_ENROLLED);
    public static final Set<String> TERMINAL_STATUSES = Set.of(
            STATUS_COMPLETED, STATUS_DECLINED, STATUS_WITHDRAWN);
    public static final Set<String> ALL_STATUSES = Set.of(
            STATUS_WAITLISTED, STATUS_ON_HOLD, STATUS_ENROLLED,
            STATUS_COMPLETED, STATUS_DECLINED, STATUS_WITHDRAWN);
    public static final Set<String> ALL_PRIORITIES = Set.of(
            PRIORITY_ROUTINE, PRIORITY_PRIORITY, PRIORITY_URGENT);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "program_id", nullable = false)
    private Integer programId;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "referring_provider_no", nullable = false, length = 6)
    private String referringProviderNo;

    @Column(name = "assigned_provider_no", length = 6)
    private String assignedProviderNo;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "priority", nullable = false, length = 16)
    private String priority = PRIORITY_ROUTINE;

    @Column(name = "active_key", columnDefinition = "SMALLINT")
    private Integer activeKey;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    @Column(name = "outcome_notes", columnDefinition = "TEXT")
    private String outcomeNotes;

    @Column(name = "referred_at", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date referredAt;

    @Column(name = "hold_started_at")
    @Temporal(TemporalType.TIMESTAMP)
    private Date holdStartedAt;

    @Column(name = "hold_total_seconds", nullable = false)
    private long holdTotalSeconds = 0L;

    @Column(name = "enrolled_at")
    @Temporal(TemporalType.TIMESTAMP)
    private Date enrolledAt;

    @Column(name = "completed_at")
    @Temporal(TemporalType.TIMESTAMP)
    private Date completedAt;

    @Column(name = "tickler_id")
    private Integer ticklerId;

    @Column(name = "created_at", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date createdAt;

    @Column(name = "updated_at", nullable = false)
    @Temporal(TemporalType.TIMESTAMP)
    private Date updatedAt;

    public static boolean isActiveStatus(String status) {
        return status != null && ACTIVE_STATUSES.contains(status);
    }

    public static boolean isValidPriority(String priority) {
        return priority != null && ALL_PRIORITIES.contains(priority);
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public Integer getProgramId() {
        return programId;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getReferringProviderNo() {
        return referringProviderNo;
    }

    public void setReferringProviderNo(String referringProviderNo) {
        this.referringProviderNo = referringProviderNo;
    }

    public String getAssignedProviderNo() {
        return assignedProviderNo;
    }

    public void setAssignedProviderNo(String assignedProviderNo) {
        this.assignedProviderNo = assignedProviderNo;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPriority() {
        return priority;
    }

    public void setPriority(String priority) {
        this.priority = priority;
    }

    public Integer getActiveKey() {
        return activeKey;
    }

    public void setActiveKey(Integer activeKey) {
        this.activeKey = activeKey;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getOutcomeNotes() {
        return outcomeNotes;
    }

    public void setOutcomeNotes(String outcomeNotes) {
        this.outcomeNotes = outcomeNotes;
    }

    public Date getReferredAt() {
        return referredAt;
    }

    public void setReferredAt(Date referredAt) {
        this.referredAt = referredAt;
    }

    public Date getHoldStartedAt() {
        return holdStartedAt;
    }

    public void setHoldStartedAt(Date holdStartedAt) {
        this.holdStartedAt = holdStartedAt;
    }

    public long getHoldTotalSeconds() {
        return holdTotalSeconds;
    }

    public void setHoldTotalSeconds(long holdTotalSeconds) {
        this.holdTotalSeconds = holdTotalSeconds;
    }

    public Date getEnrolledAt() {
        return enrolledAt;
    }

    public void setEnrolledAt(Date enrolledAt) {
        this.enrolledAt = enrolledAt;
    }

    public Date getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Date completedAt) {
        this.completedAt = completedAt;
    }

    public Integer getTicklerId() {
        return ticklerId;
    }

    public void setTicklerId(Integer ticklerId) {
        this.ticklerId = ticklerId;
    }

    public Date getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Date createdAt) {
        this.createdAt = createdAt;
    }

    public Date getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Date updatedAt) {
        this.updatedAt = updatedAt;
    }
}
