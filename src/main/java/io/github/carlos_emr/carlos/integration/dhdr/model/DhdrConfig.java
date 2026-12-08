/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.LocalDate;

/**
 * The single Ontario DHDR settings row ({@code dhdr_config}, id {@link #SINGLETON_ID}).
 *
 * <p>Holds only what an administrator may change from the browser. Anything that widens a trust
 * boundary (which origins the gateway or the consent viewlet may use) lives in the server-owned
 * properties file and never in this table. The DHDR endpoint value has no default: Ontario Health
 * supplies it at onboarding, and DHDR cannot be enabled while it is blank.</p>
 *
 * <p>{@code version} is the optimistic-lock column: a save from a settings page rendered before
 * another administrator's save is refused instead of overwriting it.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "dhdr_config")
public class DhdrConfig extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    /** The id of the one settings row. */
    public static final Integer SINGLETON_ID = 1;

    @Id
    private Integer id;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "service_label", nullable = false, length = 64)
    private String serviceLabel;

    @Column(name = "query_profile", nullable = false, length = 32)
    private String queryProfile;

    @Column(name = "endpoint_value", length = 255)
    private String endpointValue;

    @Column(name = "fhir_issuer_toolbar_key", nullable = false, length = 64)
    private String fhirIssuerToolbarKey;

    @Column(name = "pcoi_toolbar_key", nullable = false, length = 64)
    private String pcoiToolbarKey;

    @Column(name = "cms_toolbar_key", nullable = false, length = 64)
    private String cmsToolbarKey;

    @Column(name = "cms_response_wait_seconds", nullable = false)
    private int cmsResponseWaitSeconds;

    @Column(name = "consent_target", nullable = false, length = 1024)
    private String consentTarget;

    @Column(name = "default_search_mode", nullable = false, length = 16)
    private String defaultSearchMode;

    @Column(name = "default_search_days", nullable = false)
    private int defaultSearchDays;

    @Column(name = "default_range_from_days_ago")
    private Integer defaultRangeFromDaysAgo;

    @Column(name = "default_range_to_days_ago")
    private Integer defaultRangeToDaysAgo;

    @Column(name = "all_events_from_date", nullable = false)
    private LocalDate allEventsFromDate;

    @Column(name = "page_size", nullable = false)
    private int pageSize;

    @Column(name = "max_events", nullable = false)
    private int maxEvents;

    @Column(name = "search_deadline_seconds", nullable = false)
    private int searchDeadlineSeconds;

    @Column(name = "min_token_seconds_for_override", nullable = false)
    private int minTokenSecondsForOverride;

    @Column(name = "disclaimer_info_url", nullable = false, length = 512)
    private String disclaimerInfoUrl;

    @Column(name = "odb_formulary_url", nullable = false, length = 512)
    private String odbFormularyUrl;

    @Column(name = "eap_url", nullable = false, length = 512)
    private String eapUrl;

    @Column(name = "updated_by", length = 6)
    private String updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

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

    public String getServiceLabel() {
        return serviceLabel;
    }

    public void setServiceLabel(String serviceLabel) {
        this.serviceLabel = serviceLabel;
    }

    public String getQueryProfile() {
        return queryProfile;
    }

    public void setQueryProfile(String queryProfile) {
        this.queryProfile = queryProfile;
    }

    public String getEndpointValue() {
        return endpointValue;
    }

    public void setEndpointValue(String endpointValue) {
        this.endpointValue = endpointValue;
    }

    public String getFhirIssuerToolbarKey() {
        return fhirIssuerToolbarKey;
    }

    public void setFhirIssuerToolbarKey(String fhirIssuerToolbarKey) {
        this.fhirIssuerToolbarKey = fhirIssuerToolbarKey;
    }

    public String getPcoiToolbarKey() {
        return pcoiToolbarKey;
    }

    public void setPcoiToolbarKey(String pcoiToolbarKey) {
        this.pcoiToolbarKey = pcoiToolbarKey;
    }

    public String getCmsToolbarKey() {
        return cmsToolbarKey;
    }

    public void setCmsToolbarKey(String cmsToolbarKey) {
        this.cmsToolbarKey = cmsToolbarKey;
    }

    public int getCmsResponseWaitSeconds() {
        return cmsResponseWaitSeconds;
    }

    public void setCmsResponseWaitSeconds(int cmsResponseWaitSeconds) {
        this.cmsResponseWaitSeconds = cmsResponseWaitSeconds;
    }

    public String getConsentTarget() {
        return consentTarget;
    }

    public void setConsentTarget(String consentTarget) {
        this.consentTarget = consentTarget;
    }

    public String getDefaultSearchMode() {
        return defaultSearchMode;
    }

    public void setDefaultSearchMode(String defaultSearchMode) {
        this.defaultSearchMode = defaultSearchMode;
    }

    public int getDefaultSearchDays() {
        return defaultSearchDays;
    }

    public void setDefaultSearchDays(int defaultSearchDays) {
        this.defaultSearchDays = defaultSearchDays;
    }

    public Integer getDefaultRangeFromDaysAgo() {
        return defaultRangeFromDaysAgo;
    }

    public void setDefaultRangeFromDaysAgo(Integer defaultRangeFromDaysAgo) {
        this.defaultRangeFromDaysAgo = defaultRangeFromDaysAgo;
    }

    public Integer getDefaultRangeToDaysAgo() {
        return defaultRangeToDaysAgo;
    }

    public void setDefaultRangeToDaysAgo(Integer defaultRangeToDaysAgo) {
        this.defaultRangeToDaysAgo = defaultRangeToDaysAgo;
    }

    public LocalDate getAllEventsFromDate() {
        return allEventsFromDate;
    }

    public void setAllEventsFromDate(LocalDate allEventsFromDate) {
        this.allEventsFromDate = allEventsFromDate;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }

    public int getMaxEvents() {
        return maxEvents;
    }

    public void setMaxEvents(int maxEvents) {
        this.maxEvents = maxEvents;
    }

    public int getSearchDeadlineSeconds() {
        return searchDeadlineSeconds;
    }

    public void setSearchDeadlineSeconds(int searchDeadlineSeconds) {
        this.searchDeadlineSeconds = searchDeadlineSeconds;
    }

    public int getMinTokenSecondsForOverride() {
        return minTokenSecondsForOverride;
    }

    public void setMinTokenSecondsForOverride(int minTokenSecondsForOverride) {
        this.minTokenSecondsForOverride = minTokenSecondsForOverride;
    }

    public String getDisclaimerInfoUrl() {
        return disclaimerInfoUrl;
    }

    public void setDisclaimerInfoUrl(String disclaimerInfoUrl) {
        this.disclaimerInfoUrl = disclaimerInfoUrl;
    }

    public String getOdbFormularyUrl() {
        return odbFormularyUrl;
    }

    public void setOdbFormularyUrl(String odbFormularyUrl) {
        this.odbFormularyUrl = odbFormularyUrl;
    }

    public String getEapUrl() {
        return eapUrl;
    }

    public void setEapUrl(String eapUrl) {
        this.eapUrl = eapUrl;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }
}
