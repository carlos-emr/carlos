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
package io.github.carlos_emr.carlos.integration.dhdr.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One answer to the DHDR consent-block prompt: continue, refuse or cancel ({@code dhdr_consent_override}).
 *
 * <p>Meets OntarioMD DHDR09.04, DHDR13.02 and DHDR15.02. The row is written before anything else
 * happens, so a refusal or a cancel is always on record even when a later step fails, and it is
 * then updated as the consent sequence moves on. {@code searchTransactionId} links the blocked
 * search; {@code resubmitTransactionId} links the search that followed the viewlet.</p>
 *
 * <p>{@code reason} is the user's own text and is shown only on the consent report. {@code version}
 * is the optimistic-lock column, so two requests for the same override cannot both advance it.</p>
 *
 * <p>The row is also the record of the consent session that follows a Continue. {@code grantId}
 * is the ONE ID grant the session ran under; it is a plain number, because this row outlives the
 * grant. {@code patientOpenedAt} is when the patient context was first sent. {@code openProviderNo}
 * holds the user's provider number while the session is open and is null before and after.</p>
 *
 * <p>Two unique keys carry rules that a read followed by a write could not, because two requests
 * can read at the same moment: one decision for a blocked search, and one open session for a
 * user. A unique key admits any number of nulls, so a user has any number of finished sessions.
 * Both are declared here as well as in the migration, so a test schema built from the entities
 * refuses the same writes.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "dhdr_consent_override", uniqueConstraints = {
        @UniqueConstraint(name = "uq_dhdr_override_search", columnNames = "search_transaction_id"),
        @UniqueConstraint(name = "uq_dhdr_override_open", columnNames = "open_provider_no")
})
public class DhdrConsentOverride extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "decision", nullable = false, length = 16)
    private String decision;

    @Column(name = "reason", length = 512)
    private String reason;

    @Column(name = "search_transaction_id", nullable = false)
    private Long searchTransactionId;

    @Column(name = "search_mode", nullable = false, length = 16)
    private String searchMode;

    @Column(name = "search_from")
    private LocalDate searchFrom;

    @Column(name = "search_to")
    private LocalDate searchTo;

    @Column(name = "state", nullable = false, length = 32)
    private String state;

    @Column(name = "hub_topic", length = 255)
    private String hubTopic;

    /** The ONE ID grant the consent session ran under. No foreign key: the row outlives the grant. */
    @Column(name = "grant_id")
    private Long grantId;

    /** When the patient context was first sent, acknowledged or not. */
    @Column(name = "patient_opened_at")
    private Instant patientOpenedAt;

    /** The user's provider number while the consent session is open; null before and after. */
    @Column(name = "open_provider_no", length = 6)
    private String openProviderNo;

    @Column(name = "patient_close_status", length = 16)
    private String patientCloseStatus;

    @Column(name = "final_outcome", length = 32)
    private String finalOutcome;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "resubmit_transaction_id")
    private Long resubmitTransactionId;

    @Column(name = "resubmit_outcome", length = 32)
    private String resubmitOutcome;

    /** Provider number of the user whose request last wrote this row. */
    @Column(name = "lastUpdateUser", nullable = false, length = 6)
    private String lastUpdateUser;

    /** When this row was last written. */
    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public Long getSearchTransactionId() {
        return searchTransactionId;
    }

    public void setSearchTransactionId(Long searchTransactionId) {
        this.searchTransactionId = searchTransactionId;
    }

    public String getSearchMode() {
        return searchMode;
    }

    public void setSearchMode(String searchMode) {
        this.searchMode = searchMode;
    }

    public LocalDate getSearchFrom() {
        return searchFrom;
    }

    public void setSearchFrom(LocalDate searchFrom) {
        this.searchFrom = searchFrom;
    }

    public LocalDate getSearchTo() {
        return searchTo;
    }

    public void setSearchTo(LocalDate searchTo) {
        this.searchTo = searchTo;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public String getHubTopic() {
        return hubTopic;
    }

    public void setHubTopic(String hubTopic) {
        this.hubTopic = hubTopic;
    }

    public Long getGrantId() {
        return grantId;
    }

    public void setGrantId(Long grantId) {
        this.grantId = grantId;
    }

    public Instant getPatientOpenedAt() {
        return patientOpenedAt;
    }

    public void setPatientOpenedAt(Instant patientOpenedAt) {
        this.patientOpenedAt = patientOpenedAt;
    }

    public String getOpenProviderNo() {
        return openProviderNo;
    }

    public void setOpenProviderNo(String openProviderNo) {
        this.openProviderNo = openProviderNo;
    }

    public String getPatientCloseStatus() {
        return patientCloseStatus;
    }

    public void setPatientCloseStatus(String patientCloseStatus) {
        this.patientCloseStatus = patientCloseStatus;
    }

    public String getFinalOutcome() {
        return finalOutcome;
    }

    public void setFinalOutcome(String finalOutcome) {
        this.finalOutcome = finalOutcome;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Long getResubmitTransactionId() {
        return resubmitTransactionId;
    }

    public void setResubmitTransactionId(Long resubmitTransactionId) {
        this.resubmitTransactionId = resubmitTransactionId;
    }

    public String getResubmitOutcome() {
        return resubmitOutcome;
    }

    public void setResubmitOutcome(String resubmitOutcome) {
        this.resubmitOutcome = resubmitOutcome;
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

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
