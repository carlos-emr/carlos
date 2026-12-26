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
package io.github.carlos_emr.carlos.integration.smart.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/**
 * Singleton Ontario SMART-on-FHIR, Contextual Launch, and eReferral-eConsult platform
 * configuration ({@code ereferral_config}).
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "ereferral_config")
public class SmartPlatformConfig extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final int SINGLETON_ID = 1;

    @Id
    @Column(name = "id", nullable = false)
    private Integer id = SINGLETON_ID;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "smart_enabled", nullable = false)
    private boolean smartEnabled;

    @Column(name = "direct_messaging_enabled", nullable = false)
    private boolean directMessagingEnabled;

    @Column(name = "contextual_launch_enabled", nullable = false)
    private boolean contextualLaunchEnabled;

    @Column(name = "cwm_analytics_enabled", nullable = false)
    private boolean cwmAnalyticsEnabled;

    @Column(name = "fhir_base_url", length = 512)
    private String fhirBaseUrl;

    @Column(name = "pccg_endpoint_url", length = 512)
    private String pccgEndpointUrl;

    @Column(name = "otnhub_launch_url", length = 512)
    private String otnhubLaunchUrl;

    @Column(name = "allowed_partner_origins", columnDefinition = "TEXT")
    private String allowedPartnerOrigins;

    @Column(name = "connect_timeout_seconds", nullable = false)
    private int connectTimeoutSeconds = 10;

    @Column(name = "read_timeout_seconds", nullable = false)
    private int readTimeoutSeconds = 30;

    @Column(name = "max_retry_attempts", nullable = false)
    private int maxRetryAttempts = 5;

    @Column(name = "access_token_ttl_seconds", nullable = false)
    private int accessTokenTtlSeconds = 900;

    @Column(name = "refresh_token_ttl_seconds", nullable = false)
    private int refreshTokenTtlSeconds = 28800;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isSmartEnabled() {
        return smartEnabled;
    }

    public void setSmartEnabled(boolean smartEnabled) {
        this.smartEnabled = smartEnabled;
    }

    public boolean isDirectMessagingEnabled() {
        return directMessagingEnabled;
    }

    public void setDirectMessagingEnabled(boolean directMessagingEnabled) {
        this.directMessagingEnabled = directMessagingEnabled;
    }

    public boolean isContextualLaunchEnabled() {
        return contextualLaunchEnabled;
    }

    public void setContextualLaunchEnabled(boolean contextualLaunchEnabled) {
        this.contextualLaunchEnabled = contextualLaunchEnabled;
    }

    public boolean isCwmAnalyticsEnabled() {
        return cwmAnalyticsEnabled;
    }

    public void setCwmAnalyticsEnabled(boolean cwmAnalyticsEnabled) {
        this.cwmAnalyticsEnabled = cwmAnalyticsEnabled;
    }

    public String getFhirBaseUrl() {
        return fhirBaseUrl;
    }

    public void setFhirBaseUrl(String fhirBaseUrl) {
        this.fhirBaseUrl = fhirBaseUrl;
    }

    public String getPccgEndpointUrl() {
        return pccgEndpointUrl;
    }

    public void setPccgEndpointUrl(String pccgEndpointUrl) {
        this.pccgEndpointUrl = pccgEndpointUrl;
    }

    /**
     * Address messages are sent to, or {@code null} while none is set that CARLOS can reach. The delivery runs without
     * a signed-in clinician, so a path on the provincial gateway, which needs one, does not count.
     */
    public String findPartnerMessagingUrl() {
        String address = pccgEndpointUrl == null ? "" : pccgEndpointUrl.trim();
        return address.regionMatches(true, 0, "https://", 0, 8) ? address : null;
    }

    /** Whether CARLOS sends messages to the partner; nothing is queued for delivery otherwise. */
    public boolean isMessageDeliveryConfigured() {
        return enabled && directMessagingEnabled && findPartnerMessagingUrl() != null;
    }

    public String getOtnhubLaunchUrl() {
        return otnhubLaunchUrl;
    }

    public void setOtnhubLaunchUrl(String otnhubLaunchUrl) {
        this.otnhubLaunchUrl = otnhubLaunchUrl;
    }

    public String getAllowedPartnerOrigins() {
        return allowedPartnerOrigins;
    }

    public void setAllowedPartnerOrigins(String allowedPartnerOrigins) {
        this.allowedPartnerOrigins = allowedPartnerOrigins;
    }

    public int getConnectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
        this.connectTimeoutSeconds = connectTimeoutSeconds;
    }

    public int getReadTimeoutSeconds() {
        return readTimeoutSeconds;
    }

    public void setReadTimeoutSeconds(int readTimeoutSeconds) {
        this.readTimeoutSeconds = readTimeoutSeconds;
    }

    public int getMaxRetryAttempts() {
        return maxRetryAttempts;
    }

    public void setMaxRetryAttempts(int maxRetryAttempts) {
        this.maxRetryAttempts = maxRetryAttempts;
    }

    public int getAccessTokenTtlSeconds() {
        return accessTokenTtlSeconds;
    }

    public void setAccessTokenTtlSeconds(int accessTokenTtlSeconds) {
        this.accessTokenTtlSeconds = accessTokenTtlSeconds;
    }

    public int getRefreshTokenTtlSeconds() {
        return refreshTokenTtlSeconds;
    }

    public void setRefreshTokenTtlSeconds(int refreshTokenTtlSeconds) {
        this.refreshTokenTtlSeconds = refreshTokenTtlSeconds;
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
        return "SmartPlatformConfig[id=" + id + ", enabled=" + enabled
                + ", smartEnabled=" + smartEnabled
                + ", directMessagingEnabled=" + directMessagingEnabled
                + ", contextualLaunchEnabled=" + contextualLaunchEnabled + "]";
    }
}
