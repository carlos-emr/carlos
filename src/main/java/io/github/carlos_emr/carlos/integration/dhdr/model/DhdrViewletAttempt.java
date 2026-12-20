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

import java.time.Instant;

/**
 * One attempt to open the consent viewlet for an override ({@code dhdr_viewlet_attempt}).
 *
 * <p>Meets OntarioMD Viewlet Framework VF05.01 and VF06.01. {@code viewletEndpoint} holds the
 * origin and path only, never the launch query string, which carries the hub topic and the
 * authorisation identifier. An override has at most one row per attempt number, which a unique
 * key enforces here and in the migration.</p>
 *
 * <p>{@code blockedOrigin} is the origin the page's frame policy refused, when that is why the
 * attempt failed: the origin only, never a path or a query string, so an administrator can see
 * which origin to allow.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "dhdr_viewlet_attempt", uniqueConstraints =
        @UniqueConstraint(name = "uq_dhdr_viewlet_attempt", columnNames = {"override_id", "attempt_no"}))
public class DhdrViewletAttempt extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "override_id", nullable = false)
    private Long overrideId;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "viewlet_endpoint", nullable = false, length = 512)
    private String viewletEndpoint;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "return_codes", length = 1024)
    private String returnCodes;

    @Column(name = "blocked_origin", length = 255)
    private String blockedOrigin;

    @Column(name = "completed_at")
    private Instant completedAt;

    /** Provider number of the user whose request last wrote this row. */
    @Column(name = "lastUpdateUser", nullable = false, length = 6)
    private String lastUpdateUser;

    /** When this row was last written. */
    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOverrideId() {
        return overrideId;
    }

    public void setOverrideId(Long overrideId) {
        this.overrideId = overrideId;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public void setAttemptNo(int attemptNo) {
        this.attemptNo = attemptNo;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public String getViewletEndpoint() {
        return viewletEndpoint;
    }

    public void setViewletEndpoint(String viewletEndpoint) {
        this.viewletEndpoint = viewletEndpoint;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReturnCodes() {
        return returnCodes;
    }

    public void setReturnCodes(String returnCodes) {
        this.returnCodes = returnCodes;
    }

    public String getBlockedOrigin() {
        return blockedOrigin;
    }

    public void setBlockedOrigin(String blockedOrigin) {
        this.blockedOrigin = blockedOrigin;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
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
}
