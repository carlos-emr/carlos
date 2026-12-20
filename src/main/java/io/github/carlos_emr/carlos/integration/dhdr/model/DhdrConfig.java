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
 * <p>A new instance carries the values the migration seeds, so code that has to create the row
 * (a database restored without it) cannot store zeros or blanks in its place. The defaults are
 * written twice, here and in {@code on/V1.0.84__dhdr_integration.sql};
 * {@code DhdrEntitySchemaContractUnitTest} fails when the two differ.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "dhdr_config")
public class DhdrConfig extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    /** The id of the one settings row. */
    public static final Integer SINGLETON_ID = 1;

    /** Seeded name of the service, shown to users and written to the transaction log. */
    public static final String DEFAULT_SERVICE_LABEL = "DHDR EHR Service";
    /** Seeded query shape: Ontario Health's current document-bundle search. */
    public static final String DEFAULT_QUERY_PROFILE = "DOCUMENT_BUNDLE_2025";
    /** Seeded toolbar key of the FHIR issuer address. */
    public static final String DEFAULT_FHIR_ISSUER_TOOLBAR_KEY = "FHIR_iss";
    /** Seeded toolbar key of the consent viewlet address. */
    public static final String DEFAULT_PCOI_TOOLBAR_KEY = "PCOI_url";
    /** Seeded toolbar key of the Context Management Service hub address. */
    public static final String DEFAULT_CMS_TOOLBAR_KEY = "hub.url";
    /** Seeded consent target: the DHDR MedicationDispense profile. */
    public static final String DEFAULT_CONSENT_TARGET =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-medications-profile-MedicationDispense";
    /** Seeded search mode: a number of days back from today. */
    public static final String DEFAULT_SEARCH_MODE = "DAYS_BACK";
    /** Seeded number of days a default search goes back. */
    public static final int DEFAULT_SEARCH_DAYS = 120;
    /** Seeded lower date of an "all available events" search. */
    public static final LocalDate DEFAULT_ALL_EVENTS_FROM_DATE = LocalDate.of(1900, 1, 1);
    /** Seeded page size requested from DHDR. */
    public static final int DEFAULT_PAGE_SIZE = 50;
    /** Seeded limit on the dispense events one search collects. */
    public static final int DEFAULT_MAX_EVENTS = 1000;
    /** Seeded time one search may take, in seconds. */
    public static final int DEFAULT_SEARCH_DEADLINE_SECONDS = 120;
    /** Seeded token life a consent override needs before it starts, in seconds. */
    public static final int DEFAULT_MIN_TOKEN_SECONDS_FOR_OVERRIDE = 300;
    /** Seeded address of the disclaimer information form. */
    public static final String DEFAULT_DISCLAIMER_INFO_URL = "https://forms.mgcs.gov.on.ca/en/dataset/014-5056-87";
    /** Seeded address of the Ontario Drug Benefit formulary search. */
    public static final String DEFAULT_ODB_FORMULARY_URL = "https://www.ontario.ca/check-medication-coverage/";
    /** Seeded address of the Exceptional Access Program page. */
    public static final String DEFAULT_EAP_URL = "https://www.ontario.ca/SADIE";

    @Id
    private Integer id = SINGLETON_ID;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "service_label", nullable = false, length = 64)
    private String serviceLabel = DEFAULT_SERVICE_LABEL;

    @Column(name = "query_profile", nullable = false, length = 32)
    private String queryProfile = DEFAULT_QUERY_PROFILE;

    @Column(name = "endpoint_value", length = 255)
    private String endpointValue;

    @Column(name = "fhir_issuer_toolbar_key", nullable = false, length = 64)
    private String fhirIssuerToolbarKey = DEFAULT_FHIR_ISSUER_TOOLBAR_KEY;

    @Column(name = "pcoi_toolbar_key", nullable = false, length = 64)
    private String pcoiToolbarKey = DEFAULT_PCOI_TOOLBAR_KEY;

    @Column(name = "cms_toolbar_key", nullable = false, length = 64)
    private String cmsToolbarKey = DEFAULT_CMS_TOOLBAR_KEY;

    @Column(name = "consent_target", nullable = false, length = 1024)
    private String consentTarget = DEFAULT_CONSENT_TARGET;

    @Column(name = "default_search_mode", nullable = false, length = 16)
    private String defaultSearchMode = DEFAULT_SEARCH_MODE;

    @Column(name = "default_search_days", nullable = false)
    private int defaultSearchDays = DEFAULT_SEARCH_DAYS;

    @Column(name = "default_range_from_days_ago")
    private Integer defaultRangeFromDaysAgo;

    @Column(name = "default_range_to_days_ago")
    private Integer defaultRangeToDaysAgo;

    @Column(name = "all_events_from_date", nullable = false)
    private LocalDate allEventsFromDate = DEFAULT_ALL_EVENTS_FROM_DATE;

    @Column(name = "page_size", nullable = false)
    private int pageSize = DEFAULT_PAGE_SIZE;

    @Column(name = "max_events", nullable = false)
    private int maxEvents = DEFAULT_MAX_EVENTS;

    @Column(name = "search_deadline_seconds", nullable = false)
    private int searchDeadlineSeconds = DEFAULT_SEARCH_DEADLINE_SECONDS;

    @Column(name = "min_token_seconds_for_override", nullable = false)
    private int minTokenSecondsForOverride = DEFAULT_MIN_TOKEN_SECONDS_FOR_OVERRIDE;

    @Column(name = "disclaimer_info_url", nullable = false, length = 512)
    private String disclaimerInfoUrl = DEFAULT_DISCLAIMER_INFO_URL;

    @Column(name = "odb_formulary_url", nullable = false, length = 512)
    private String odbFormularyUrl = DEFAULT_ODB_FORMULARY_URL;

    @Column(name = "eap_url", nullable = false, length = 512)
    private String eapUrl = DEFAULT_EAP_URL;

    /** Provider number of the user who last saved the settings; null while only the migration has written the row. */
    @Column(name = "lastUpdateUser", length = 6)
    private String lastUpdateUser;

    /** When this row was last written. */
    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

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
