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
package io.github.carlos_emr.carlos.integration.oneid.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * JPA entity mapped to {@code oneid_security_epoch}, storing monotonic per-{@code security_no}
 * invalidation epochs and verified account-holder security notification contact metadata.
 *
 * <p>Intentionally carries no foreign-key {@code ON DELETE CASCADE} to {@code security} so
 * deleting and recreating a {@code security} row can never reset generations back to {@code 1}.</p>
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_security_epoch")
public class OneIdSecurityEpoch extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "security_no", nullable = false)
    private Integer securityNo;

    @Column(name = "account_generation", nullable = false)
    private long accountGeneration = 1L;

    @Column(name = "direct_mode_generation", nullable = false)
    private long directModeGeneration = 1L;

    @Column(name = "step_up_mode_generation", nullable = false)
    private long stepUpModeGeneration = 1L;

    @Column(name = "verified_notification_email", length = 255)
    private String verifiedNotificationEmail;

    @Column(name = "supervised_channel_ref", length = 128)
    private String supervisedChannelRef;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    public Integer getId() {
        return securityNo;
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public long getAccountGeneration() {
        return accountGeneration;
    }

    public void setAccountGeneration(long accountGeneration) {
        this.accountGeneration = accountGeneration;
    }

    public long getDirectModeGeneration() {
        return directModeGeneration;
    }

    public void setDirectModeGeneration(long directModeGeneration) {
        this.directModeGeneration = directModeGeneration;
    }

    public long getStepUpModeGeneration() {
        return stepUpModeGeneration;
    }

    public void setStepUpModeGeneration(long stepUpModeGeneration) {
        this.stepUpModeGeneration = stepUpModeGeneration;
    }

    public String getVerifiedNotificationEmail() {
        return verifiedNotificationEmail;
    }

    public void setVerifiedNotificationEmail(String verifiedNotificationEmail) {
        this.verifiedNotificationEmail = verifiedNotificationEmail;
    }

    public String getSupervisedChannelRef() {
        return supervisedChannelRef;
    }

    public void setSupervisedChannelRef(String supervisedChannelRef) {
        this.supervisedChannelRef = supervisedChannelRef;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
