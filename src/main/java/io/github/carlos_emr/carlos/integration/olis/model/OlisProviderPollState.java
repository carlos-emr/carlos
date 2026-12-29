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
 * Per-practitioner ({@code PROVIDER_Z04}) or per-facility ({@code FACILITY_Z06}) OLIS HL7
 * polling watermark and continuation state mapped to {@code olis_provider_poll_state}.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_provider_poll_state")
public class OlisProviderPollState extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Scope type for practitioner Z04 polling targets. */
    public static final String SCOPE_PROVIDER_Z04 = "PROVIDER_Z04";

    /** Scope type for facility/clinic Z06 polling targets. */
    public static final String SCOPE_FACILITY_Z06 = "FACILITY_Z06";
    /** Stands in the licence type of a facility: OLIS defines licence types for practitioners only. */
    public static final String LICENSE_TYPE_FACILITY = "FAC";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "scope_type", nullable = false, length = 24)
    private String scopeType;

    @Column(name = "provider_no", length = 16)
    private String providerNo;

    @Column(name = "license_type", nullable = false, length = 16)
    private String licenseType;

    @Column(name = "license_number", nullable = false, length = 64)
    private String licenseNumber;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "last_poll_timestamp")
    private Instant lastPollTimestamp;

    @Column(name = "continuation_pointer", length = 1024)
    private String continuationPointer;

    @Column(name = "last_run_status", length = 24)
    private String lastRunStatus;

    @Column(name = "last_error_category", length = 64)
    private String lastErrorCategory;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    /** When the target was last read to the end or changed by an administrator; a poll that fails leaves it. */
    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisProviderPollState() {
        // Required by JPA
    }

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getScopeType() {
        return scopeType;
    }

    public void setScopeType(String scopeType) {
        this.scopeType = scopeType;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getLicenseType() {
        return licenseType;
    }

    public void setLicenseType(String licenseType) {
        this.licenseType = licenseType;
    }

    public String getLicenseNumber() {
        return licenseNumber;
    }

    public void setLicenseNumber(String licenseNumber) {
        this.licenseNumber = licenseNumber;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getLastPollTimestamp() {
        return lastPollTimestamp;
    }

    public void setLastPollTimestamp(Instant lastPollTimestamp) {
        this.lastPollTimestamp = lastPollTimestamp;
    }

    public String getContinuationPointer() {
        return continuationPointer;
    }

    public void setContinuationPointer(String continuationPointer) {
        this.continuationPointer = continuationPointer;
    }

    public String getLastRunStatus() {
        return lastRunStatus;
    }

    public void setLastRunStatus(String lastRunStatus) {
        this.lastRunStatus = lastRunStatus;
    }

    public String getLastErrorCategory() {
        return lastErrorCategory;
    }

    public void setLastErrorCategory(String lastErrorCategory) {
        this.lastErrorCategory = lastErrorCategory;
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
        return "OlisProviderPollState{"
                + "id=" + id
                + ", scopeType='" + scopeType + '\''
                + ", licenseType='" + licenseType + '\''
                + ", enabled=" + enabled
                + ", lastRunStatus='" + lastRunStatus + '\''
                + '}';
    }
}
