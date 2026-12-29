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
package io.github.carlos_emr.carlos.integration.ereferral.web;

/**
 * The fields of a request to {@link SaveEReferralSettingsController}.
 *
 * @since 2026-12-29
 */
public class SaveEReferralSettingsForm {

    private boolean enabled;
    private boolean directMessagingEnabled;
    private boolean contextualLaunchEnabled;
    private String fhirBaseUrl;
    private String pccgEndpointUrl;
    private String otnhubLaunchUrl;
    private String allowedPartnerOrigins;
    private Integer maxRetryAttempts = 5;
    private String partnerCredential;

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setDirectMessagingEnabled(boolean directMessagingEnabled) {
        this.directMessagingEnabled = directMessagingEnabled;
    }

    public void setContextualLaunchEnabled(boolean contextualLaunchEnabled) {
        this.contextualLaunchEnabled = contextualLaunchEnabled;
    }

    public void setFhirBaseUrl(String fhirBaseUrl) {
        this.fhirBaseUrl = fhirBaseUrl;
    }

    public void setPccgEndpointUrl(String pccgEndpointUrl) {
        this.pccgEndpointUrl = pccgEndpointUrl;
    }

    public void setOtnhubLaunchUrl(String otnhubLaunchUrl) {
        this.otnhubLaunchUrl = otnhubLaunchUrl;
    }

    public void setAllowedPartnerOrigins(String allowedPartnerOrigins) {
        this.allowedPartnerOrigins = allowedPartnerOrigins;
    }

    public void setMaxRetryAttempts(Integer maxRetryAttempts) {
        if (maxRetryAttempts != null) {
            this.maxRetryAttempts = maxRetryAttempts;
        }
    }

    public void setPartnerCredential(String partnerCredential) {
        this.partnerCredential = partnerCredential;
    }

    public String getAllowedPartnerOrigins() {
        return allowedPartnerOrigins;
    }

    public boolean isContextualLaunchEnabled() {
        return contextualLaunchEnabled;
    }

    public boolean isDirectMessagingEnabled() {
        return directMessagingEnabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getFhirBaseUrl() {
        return fhirBaseUrl;
    }

    public Integer getMaxRetryAttempts() {
        return maxRetryAttempts;
    }

    public String getOtnhubLaunchUrl() {
        return otnhubLaunchUrl;
    }

    public String getPartnerCredential() {
        return partnerCredential;
    }

    public String getPccgEndpointUrl() {
        return pccgEndpointUrl;
    }
}
