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

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serial;
import java.time.LocalDateTime;

/**
 * JPA entity mapped to {@code ereferral_questionnaire_response} storing Ontario eForms SDC v1.2.0
 * {@code QuestionnaireResponse} payloads and XSS-escaped EN/FR narratives linked to an
 * {@link EReferralRequest}.
 *
 * <p>On referral revocation, BOTH {@link #responseJson} and {@link #narrativeHtml} MUST be
 * atomically erased ({@code null}). {@link #toString()} strictly omits both PHI fields.</p>
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "ereferral_questionnaire_response")
public class EReferralQuestionnaireResponse extends AbstractModel<Long> {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fhir_qr_id", nullable = false, length = 128, unique = true)
    private String fhirQrId;

    @Column(name = "ereferral_request_id", nullable = false)
    private Long ereferralRequestId;

    @Column(name = "questionnaire_url", nullable = false, length = 512)
    private String questionnaireUrl;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "authored_at")
    private LocalDateTime authoredAt;

    @Column(name = "response_json", columnDefinition = "MEDIUMTEXT")
    private String responseJson;

    @Column(name = "narrative_html", columnDefinition = "MEDIUMTEXT")
    private String narrativeHtml;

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

    public String getFhirQrId() {
        return fhirQrId;
    }

    public void setFhirQrId(String fhirQrId) {
        this.fhirQrId = fhirQrId;
    }

    public Long getEreferralRequestId() {
        return ereferralRequestId;
    }

    public void setEreferralRequestId(Long ereferralRequestId) {
        this.ereferralRequestId = ereferralRequestId;
    }

    public String getQuestionnaireUrl() {
        return questionnaireUrl;
    }

    public void setQuestionnaireUrl(String questionnaireUrl) {
        this.questionnaireUrl = questionnaireUrl;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getAuthoredAt() {
        return authoredAt;
    }

    public void setAuthoredAt(LocalDateTime authoredAt) {
        this.authoredAt = authoredAt;
    }

    public String getResponseJson() {
        return responseJson;
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
    }

    public String getNarrativeHtml() {
        return narrativeHtml;
    }

    public void setNarrativeHtml(String narrativeHtml) {
        this.narrativeHtml = narrativeHtml;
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
        return "EReferralQuestionnaireResponse{id=" + id
                + ", fhirQrId='" + fhirQrId + '\''
                + ", ereferralRequestId=" + ereferralRequestId
                + ", status='" + status + '\''
                + '}';
    }
}
