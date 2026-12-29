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
package io.github.carlos_emr.carlos.integration.cms.model;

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

/**
 * The Context Management Service hub topic of one ONE ID grant ({@code cms_context_session}).
 *
 * <p>Records the topic and the organisation and language sent with the sign-in event. There is at
 * most one row per grant, which a unique key enforces here and in the migration. A grant is one
 * ONE ID authorisation for one organisation, so the organisation on a topic never changes:
 * switching organisation creates a new grant and with it a new topic.</p>
 *
 * <p>Which patient is open on the topic is not recorded here. The service that opened the
 * patient keeps that record (DHDR keeps it on its consent decision), because it must outlive
 * the grant and this row is removed with the grant.</p>
 *
 * <p>{@code grantId} is a plain column, as the ONE ID account link maps its own cascading key. In
 * MariaDB the row is removed with its grant by a foreign key with cascading delete, so a purged
 * grant leaves no topic behind. A test schema built from the entities has no such key; readers
 * therefore also treat a row whose grant is gone, or newer than the row, as stale.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "cms_context_session", uniqueConstraints =
        @UniqueConstraint(name = "uq_cms_session_grant", columnNames = "grant_id"))
public class CmsContextSession extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grant_id", nullable = false)
    private Long grantId;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "hub_topic", nullable = false, length = 255)
    private String hubTopic;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "user_login_at")
    private Instant userLoginAt;

    @Column(name = "sent_uao_upi", length = 128)
    private String sentUaoUpi;

    @Column(name = "sent_app_language", length = 8)
    private String sentAppLanguage;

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

    public Long getGrantId() {
        return grantId;
    }

    public void setGrantId(Long grantId) {
        this.grantId = grantId;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getHubTopic() {
        return hubTopic;
    }

    public void setHubTopic(String hubTopic) {
        this.hubTopic = hubTopic;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUserLoginAt() {
        return userLoginAt;
    }

    public void setUserLoginAt(Instant userLoginAt) {
        this.userLoginAt = userLoginAt;
    }

    public String getSentUaoUpi() {
        return sentUaoUpi;
    }

    public void setSentUaoUpi(String sentUaoUpi) {
        this.sentUaoUpi = sentUaoUpi;
    }

    public String getSentAppLanguage() {
        return sentAppLanguage;
    }

    public void setSentAppLanguage(String sentAppLanguage) {
        this.sentAppLanguage = sentAppLanguage;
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
