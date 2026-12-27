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
package io.github.carlos_emr.carlos.integration.ereferral.model;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serial;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * JPA entity mapped to {@code ereferral_request} tracking an Ontario eReferral or eConsult
 * FHIR R4 {@code ServiceRequest} lifecycle and optional link to OSCAR 19
 * {@code consultationRequests}.
 *
 * <p>On revocation ({@code revoke-service-request}), {@link #payloadJson} and {@link #reconciliationHcn}
 * MUST be atomically erased (set to {@code null}) while non-PHI tombstone metadata ({@code fhirServiceRequestId},
 * {@code status = REVOKED}, {@code revoked = true}, {@code revokedAt}) is preserved.</p>
 *
 * <p>{@link #toString()} strictly omits {@code payloadJson} and patient-identifying values.</p>
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "ereferral_request")
public class EReferralRequest extends AbstractModel<Long> {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Canonical workflow kind for Ontario eReferral requests. */
    public static final String WORKFLOW_EREFERRAL = "EREFERRAL";

    /** Canonical workflow kind for Ontario eConsult requests. */
    public static final String WORKFLOW_ECONSULT = "ECONSULT";

    /** Terminal status recorded when a referral has been revoked and its PHI erased. */
    public static final String STATUS_REVOKED = "REVOKED";

    // Match the conditional updates in EReferralRequestDao.
    private static final Set<String> TERMINAL_STATUSES =
            Set.of("completed", "rejected", "revoked", "entered-in-error");

    /** Identifies statuses that close the referral to further workflow transitions. */
    public static boolean isTerminalStatus(String status) {
        return status != null && TERMINAL_STATUSES.contains(Ascii.toLowerCase(status.trim()));
    }

    /** A correction stays available for review until reconciled or superseded. */
    public boolean awaitsCorrection() {
        return status != null && Ascii.equalsIgnoreCase("data-correction-pending", status);
    }

    /** A new review or a closed referral supersedes any earlier reconciliation notification. */
    public boolean allowsReconciliationNotification() {
        return !isRevoked() && !awaitsCorrection() && !isTerminalStatus(status);
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fhir_service_request_id", nullable = false, length = 128, unique = true)
    private String fhirServiceRequestId;

    @Column(name = "consultation_request_id")
    private Integer consultationRequestId;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "provider_no", nullable = false, length = 16)
    private String providerNo;

    @Column(name = "workflow_kind", nullable = false, length = 32)
    private String workflowKind = WORKFLOW_EREFERRAL;

    @Column(name = "actor_role", nullable = false, length = 32)
    private String actorRole = "REQUESTER";

    @Column(name = "status", nullable = false, length = 32)
    private String status = "draft";

    @Column(name = "task_status", length = 32)
    private String taskStatus;

    @Column(name = "status_after_correction", length = 32)
    private String statusAfterCorrection;

    @Column(name = "needs_in_person_visit", nullable = false)
    private boolean inPersonVisitRequired;

    @Column(name = "placer_identifier", length = 128)
    private String placerIdentifier;

    @Column(name = "central_intake_routing_id", length = 128)
    private String centralIntakeRoutingId;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "revoked_at")
    private LocalDateTime revokedAt;

    @Column(name = "payload_json", columnDefinition = "MEDIUMTEXT")
    private String payloadJson;

    /** Ontario health number verified on the latest correction, independent of subsequent status messages. */
    @Column(name = "reconciliation_hcn", length = 10)
    private String reconciliationHcn;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private LocalDateTime lastUpdateDate;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getFhirServiceRequestId() {
        return fhirServiceRequestId;
    }

    public void setFhirServiceRequestId(String fhirServiceRequestId) {
        this.fhirServiceRequestId = fhirServiceRequestId;
    }

    public Integer getConsultationRequestId() {
        return consultationRequestId;
    }

    public void setConsultationRequestId(Integer consultationRequestId) {
        this.consultationRequestId = consultationRequestId;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getWorkflowKind() {
        return workflowKind;
    }

    public void setWorkflowKind(String workflowKind) {
        this.workflowKind = workflowKind;
    }

    public String getActorRole() {
        return actorRole;
    }

    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
        if (!awaitsCorrection()) {
            statusAfterCorrection = null;
        }
    }

    /** Keep the workflow status separate from the review marker shown to clinicians. */
    public void beginCorrectionReview() {
        if (!awaitsCorrection()) {
            statusAfterCorrection = status;
            status = "data-correction-pending";
        }
    }

    /** A related Task or routing event can change the workflow without reviewing the correction. */
    public void applyRelatedStatus(String nextStatus) {
        if (isTerminalStatus(nextStatus)) {
            inPersonVisitRequired = false;
        } else if (awaitsCorrection()) {
            statusAfterCorrection = nextStatus;
            return;
        }
        setStatus(nextStatus);
    }

    /** Legacy pending corrections lack a saved status. Retain a known hold on those rows. */
    public String workflowStatus() {
        if (!awaitsCorrection()) {
            return status;
        }
        if (statusAfterCorrection != null) {
            return statusAfterCorrection;
        }
        return "on-hold".equals(taskStatus) ? "on-hold" : "active";
    }

    public String getTaskStatus() {
        return taskStatus;
    }

    public void setTaskStatus(String taskStatus) {
        this.taskStatus = taskStatus;
    }

    public boolean isInPersonVisitRequired() {
        return inPersonVisitRequired;
    }

    public void setInPersonVisitRequired(boolean inPersonVisitRequired) {
        this.inPersonVisitRequired = inPersonVisitRequired;
    }

    public String getPlacerIdentifier() {
        return placerIdentifier;
    }

    public void setPlacerIdentifier(String placerIdentifier) {
        this.placerIdentifier = placerIdentifier;
    }

    public String getCentralIntakeRoutingId() {
        return centralIntakeRoutingId;
    }

    public void setCentralIntakeRoutingId(String centralIntakeRoutingId) {
        this.centralIntakeRoutingId = centralIntakeRoutingId;
    }

    /**
     * Legacy referrals can have a revoked status without the PHI erasure flag.
     * Completed and rejected referrals still allow follow-up communication.
     *
     * @return whether this referral's current state allows a clinician to send a message
     */
    public boolean allowsMessaging() {
        return !isRevoked() && (status == null
                || (!Ascii.equalsIgnoreCase(STATUS_REVOKED, status)
                        && !Ascii.equalsIgnoreCase("entered-in-error", status)));
    }

    public boolean isRevoked() {
        return revoked;
    }

    public void setRevoked(boolean revoked) {
        this.revoked = revoked;
    }

    public LocalDateTime getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(LocalDateTime revokedAt) {
        this.revokedAt = revokedAt;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public void setPayloadJson(String payloadJson) {
        this.payloadJson = payloadJson;
    }

    public String getReconciliationHcn() {
        return reconciliationHcn;
    }

    public void setReconciliationHcn(String reconciliationHcn) {
        this.reconciliationHcn = reconciliationHcn;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public LocalDateTime getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(LocalDateTime lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    @Override
    public String toString() {
        return "EReferralRequest{id=" + id
                + ", fhirServiceRequestId='" + fhirServiceRequestId + '\''
                + ", workflowKind='" + workflowKind + '\''
                + ", actorRole='" + actorRole + '\''
                + ", status='" + status + '\''
                + ", taskStatus='" + taskStatus + '\''
                + ", revoked=" + revoked
                + '}';
    }
}
