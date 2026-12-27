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
 * JPA entity mapped to {@code ereferral_communication} tracking bidirectional FHIR
 * {@code Communication} thread messages attached to an {@link EReferralRequest}.
 *
 * <p>On referral revocation, {@link #messageText} and {@link #earlierTextsJson} are atomically erased ({@code null})
 * and {@link #payloadRedacted} is set to {@code true}. {@link #toString()} omits both texts.</p>
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "ereferral_communication")
public class EReferralCommunication extends AbstractModel<Long> {

    @Serial
    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "fhir_communication_id", nullable = false, length = 128, unique = true)
    private String fhirCommunicationId;

    @Column(name = "ereferral_request_id", nullable = false)
    private Long ereferralRequestId;

    @Column(name = "direction", nullable = false, length = 16)
    private String direction;

    @Column(name = "sender_role", nullable = false, length = 32)
    private String senderRole;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    /** For a late positive answer, the newest Task already known when that answer arrived. */
    @Column(name = "answer_visible_through")
    private LocalDateTime answerVisibleThrough;

    @Column(name = "payload_redacted", nullable = false)
    private boolean payloadRedacted;

    @Column(name = "message_text", columnDefinition = "MEDIUMTEXT")
    private String messageText;

    /** The texts an amended message had before, in the form that {@code EReferralEarlierTexts} writes and reads. */
    @Column(name = "earlier_texts_json", columnDefinition = "MEDIUMTEXT")
    private String earlierTextsJson;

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

    public String getFhirCommunicationId() {
        return fhirCommunicationId;
    }

    public void setFhirCommunicationId(String fhirCommunicationId) {
        this.fhirCommunicationId = fhirCommunicationId;
    }

    public Long getEreferralRequestId() {
        return ereferralRequestId;
    }

    public void setEreferralRequestId(Long ereferralRequestId) {
        this.ereferralRequestId = ereferralRequestId;
    }

    public String getDirection() {
        return direction;
    }

    public void setDirection(String direction) {
        this.direction = direction;
    }

    public String getSenderRole() {
        return senderRole;
    }

    public void setSenderRole(String senderRole) {
        this.senderRole = senderRole;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public void setSentAt(LocalDateTime sentAt) {
        this.sentAt = sentAt;
    }

    public LocalDateTime getAnswerVisibleThrough() {
        return answerVisibleThrough;
    }

    public void setAnswerVisibleThrough(LocalDateTime answerVisibleThrough) {
        this.answerVisibleThrough = answerVisibleThrough;
    }

    public boolean isPayloadRedacted() {
        return payloadRedacted;
    }

    public void setPayloadRedacted(boolean payloadRedacted) {
        this.payloadRedacted = payloadRedacted;
    }

    public String getMessageText() {
        return messageText;
    }

    public void setMessageText(String messageText) {
        this.messageText = messageText;
    }

    public String getEarlierTextsJson() {
        return earlierTextsJson;
    }

    public void setEarlierTextsJson(String earlierTextsJson) {
        this.earlierTextsJson = earlierTextsJson;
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
        return "EReferralCommunication{id=" + id
                + ", fhirCommunicationId='" + fhirCommunicationId + '\''
                + ", ereferralRequestId=" + ereferralRequestId
                + ", direction='" + direction + '\''
                + ", senderRole='" + senderRole + '\''
                + ", payloadRedacted=" + payloadRedacted
                + '}';
    }
}
