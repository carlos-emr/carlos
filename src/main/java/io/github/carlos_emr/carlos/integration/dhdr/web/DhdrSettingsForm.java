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
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrSettingsValidator;
import java.util.HashMap;
import java.util.Map;

/** The DHDR settings as they were entered: a form with a mistake is shown again with every text unchanged. */
public record DhdrSettingsForm(String version, String enabled, String serviceLabel, String queryProfile,
        String endpointValue, String fhirIssuerToolbarKey, String pcoiToolbarKey, String cmsToolbarKey,
        String consentTargets, String defaultSearchMode, String defaultSearchDays, String defaultRangeFromDaysAgo,
        String defaultRangeToDaysAgo, String allEventsFromDate, String pageSize, String maxEvents,
        String searchDeadlineSeconds, String minTokenSecondsForOverride, String disclaimerInfoUrl,
        String odbFormularyUrl, String eapUrl) {

    /** By the names of {@link DhdrSettingsValidator}; {@code null} for a field that was not sent. */
    Map<String, String> values() {
        Map<String, String> values = new HashMap<>();
        values.put(DhdrSettingsValidator.VERSION, version);
        values.put(DhdrSettingsValidator.ENABLED, enabled);
        values.put(DhdrSettingsValidator.SERVICE_LABEL, serviceLabel);
        values.put(DhdrSettingsValidator.QUERY_PROFILE, queryProfile);
        values.put(DhdrSettingsValidator.ENDPOINT_VALUE, endpointValue);
        values.put(DhdrSettingsValidator.FHIR_ISSUER_TOOLBAR_KEY, fhirIssuerToolbarKey);
        values.put(DhdrSettingsValidator.PCOI_TOOLBAR_KEY, pcoiToolbarKey);
        values.put(DhdrSettingsValidator.CMS_TOOLBAR_KEY, cmsToolbarKey);
        values.put(DhdrSettingsValidator.CONSENT_TARGETS, consentTargets);
        values.put(DhdrSettingsValidator.DEFAULT_SEARCH_MODE, defaultSearchMode);
        values.put(DhdrSettingsValidator.DEFAULT_SEARCH_DAYS, defaultSearchDays);
        values.put(DhdrSettingsValidator.DEFAULT_RANGE_FROM_DAYS_AGO, defaultRangeFromDaysAgo);
        values.put(DhdrSettingsValidator.DEFAULT_RANGE_TO_DAYS_AGO, defaultRangeToDaysAgo);
        values.put(DhdrSettingsValidator.ALL_EVENTS_FROM_DATE, allEventsFromDate);
        values.put(DhdrSettingsValidator.PAGE_SIZE, pageSize);
        values.put(DhdrSettingsValidator.MAX_EVENTS, maxEvents);
        values.put(DhdrSettingsValidator.SEARCH_DEADLINE_SECONDS, searchDeadlineSeconds);
        values.put(DhdrSettingsValidator.MIN_TOKEN_SECONDS_FOR_OVERRIDE, minTokenSecondsForOverride);
        values.put(DhdrSettingsValidator.DISCLAIMER_INFO_URL, disclaimerInfoUrl);
        values.put(DhdrSettingsValidator.ODB_FORMULARY_URL, odbFormularyUrl);
        values.put(DhdrSettingsValidator.EAP_URL, eapUrl);
        return values;
    }
}
