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

import java.time.Instant;

/**
 * JPA entity mapped to {@code oneid_uao_authority}, storing clinic-managed provider Under
 * Authority Of (UAO) assignments for {@code LOCAL_AUTHORIZATION} + {@code RP_PICKER} mode.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_uao_authority")
public class OneIdUaoAuthority extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "uao_upi_exact", nullable = false, length = 128, columnDefinition = "VARBINARY(128)")
    private byte[] uaoUpiExact;

    @Column(name = "friendly_name", nullable = false, length = 255)
    private String friendlyName;

    @Column(name = "uao_type", nullable = false, length = 64)
    private String uaoType = "Organization";

    @Column(name = "is_default", nullable = false)
    private boolean defaultAuthority;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "updated_by_security_no")
    private Integer updatedBySecurityNo;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public byte[] getUaoUpiExact() {
        return OneIdExactBytes.copy(uaoUpiExact);
    }

    public void setUaoUpiExact(byte[] uaoUpiExact) {
        this.uaoUpiExact = OneIdExactBytes.copy(uaoUpiExact);
    }

    public String getUaoUpiAsString() {
        return OneIdExactBytes.fromUtf8Bytes(uaoUpiExact);
    }

    public void setUaoUpiFromString(String uaoUpi) {
        this.uaoUpiExact = OneIdExactBytes.toUtf8Bytes(uaoUpi);
    }

    public String getFriendlyName() {
        return friendlyName;
    }

    public void setFriendlyName(String friendlyName) {
        this.friendlyName = friendlyName;
    }

    public String getUaoType() {
        return uaoType;
    }

    public void setUaoType(String uaoType) {
        this.uaoType = uaoType;
    }

    public boolean isDefaultAuthority() {
        return defaultAuthority;
    }

    public void setDefaultAuthority(boolean defaultAuthority) {
        this.defaultAuthority = defaultAuthority;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Integer getUpdatedBySecurityNo() {
        return updatedBySecurityNo;
    }

    public void setUpdatedBySecurityNo(Integer updatedBySecurityNo) {
        this.updatedBySecurityNo = updatedBySecurityNo;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
