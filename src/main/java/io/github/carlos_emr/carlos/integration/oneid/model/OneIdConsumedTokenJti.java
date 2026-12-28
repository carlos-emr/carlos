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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

/**
 * JPA entity mapped to {@code oneid_consumed_token_jti}, enforcing cross-node atomic
 * {@code DC_GR_10} access-token and optional back-channel {@code logout_token} {@code jti} replay
 * prevention using byte-exact {@code VARBINARY} keys.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_consumed_token_jti", uniqueConstraints = @UniqueConstraint(
        name = "uq_oneid_jti", columnNames = {"issuer_exact", "token_use", "jti_exact"}))
public class OneIdConsumedTokenJti extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "issuer_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] issuerExact;

    @Column(name = "token_use", nullable = false, length = 16)
    private String tokenUse;

    @Column(name = "jti_exact", nullable = false, length = 255, columnDefinition = "VARBINARY(255)")
    private byte[] jtiExact;

    @Column(name = "consumed_at", nullable = false)
    private Instant consumedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public byte[] getIssuerExact() {
        return OneIdExactBytes.copy(issuerExact);
    }

    public void setIssuerExact(byte[] issuerExact) {
        this.issuerExact = OneIdExactBytes.copy(issuerExact);
    }

    public String getTokenUse() {
        return tokenUse;
    }

    public void setTokenUse(String tokenUse) {
        this.tokenUse = tokenUse;
    }

    public byte[] getJtiExact() {
        return OneIdExactBytes.copy(jtiExact);
    }

    public void setJtiExact(byte[] jtiExact) {
        this.jtiExact = OneIdExactBytes.copy(jtiExact);
    }

    public Instant getConsumedAt() {
        return consumedAt;
    }

    public void setConsumedAt(Instant consumedAt) {
        this.consumedAt = consumedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }
}
