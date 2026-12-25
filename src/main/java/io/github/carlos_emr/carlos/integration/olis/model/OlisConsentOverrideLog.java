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
 * PHIPA audit record for every clinician consent-block override decision across OLIS FHIR R4
 * (PCOI/CMS) and HL7 inline override workflows, mapped to
 * {@code olis_consent_override_log}.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_consent_override_log")
public class OlisConsentOverrideLog extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** What became of a consent override in an HL7 query; its name is stored in {@code pcoi_outcome_code}. */
    public enum Hl7Result {
        /** Recorded before the query is sent; stays when no answer tells whether OLIS applied it. */
        HL7_UNKNOWN,
        HL7_ACCEPTED,
        HL7_REJECTED,
        /** OLIS answered the query, but held results back or said that it did not apply the override. */
        HL7_NOT_APPLIED,
        /** OLIS answered, but not with a usable answer. */
        HL7_FAULT,
        HL7_NOT_SENT
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "provider_no", nullable = false, length = 16)
    private String providerNo;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "transport", nullable = false, length = 16)
    private String transport;

    @Column(name = "block_type", nullable = false, length = 24)
    private String blockType;

    @Column(name = "decision", nullable = false, length = 16)
    private String decision;

    @Column(name = "consent_basis", nullable = false, length = 24)
    private String consentBasis;

    @Column(name = "reason_text", length = 500)
    private String reasonText;

    @Column(name = "pcoi_outcome_code", length = 64)
    private String pcoiOutcomeCode;

    @Column(name = "cms_hub_topic_hash", length = 64)
    private String cmsHubTopicHash;

    @Column(name = "transaction_log_id")
    private Long transactionLogId;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisConsentOverrideLog() {
        // Required by JPA
    }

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

    public String getTransport() {
        return transport;
    }

    public void setTransport(String transport) {
        this.transport = transport;
    }

    public String getBlockType() {
        return blockType;
    }

    public void setBlockType(String blockType) {
        this.blockType = blockType;
    }

    public String getDecision() {
        return decision;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    public String getConsentBasis() {
        return consentBasis;
    }

    public void setConsentBasis(String consentBasis) {
        this.consentBasis = consentBasis;
    }

    public String getReasonText() {
        return reasonText;
    }

    public void setReasonText(String reasonText) {
        this.reasonText = reasonText;
    }

    public String getPcoiOutcomeCode() {
        return pcoiOutcomeCode;
    }

    public void setPcoiOutcomeCode(String pcoiOutcomeCode) {
        this.pcoiOutcomeCode = pcoiOutcomeCode;
    }

    public String getCmsHubTopicHash() {
        return cmsHubTopicHash;
    }

    public void setCmsHubTopicHash(String cmsHubTopicHash) {
        this.cmsHubTopicHash = cmsHubTopicHash;
    }

    public Long getTransactionLogId() {
        return transactionLogId;
    }

    public void setTransactionLogId(Long transactionLogId) {
        this.transactionLogId = transactionLogId;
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

    @Override
    public String toString() {
        return "OlisConsentOverrideLog{"
                + "id=" + id
                + ", transport='" + transport + '\''
                + ", blockType='" + blockType + '\''
                + ", decision='" + decision + '\''
                + ", consentBasis='" + consentBasis + '\''
                + '}';
    }
}
