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
package io.github.carlos_emr.carlos.integration.ereferral.analytics;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Optional Ontario Health Referral Event Contributor emitting strictly redacted
 * {@code eReferral MDS} analytics events for Central Waitlist Management (CWM).
 *
 * <p>Disabled by default ({@code ereferral_config.cwm_analytics_enabled = 0}) and performs
 * ZERO database queries outside Ontario ({@code billregion=ON}). Serialized JSON payloads
 * are checked against a forbidden-field denylist so patient name, HIN, DOB, address, telecom,
 * and clinical free text can NEVER be emitted.</p>
 *
 * @since 2026-12-21
 */
public class CwmAnalyticsContributorService {

    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private static final Set<String> FORBIDDEN_PHI_KEYS = Set.of(
            "name", "patientname", "firstname", "lastname", "given", "family",
            "hin", "hcn", "healthcard", "ohip", "dob", "birthdate",
            "address", "street", "postalcode", "phone", "telecom", "email",
            "clinicalnote", "reasonforreferral", "messagetext", "payloadjson",
            "responsejson", "narrativehtml", "demographicno");

    private final SmartFeatureAvailability availability;
    private final SmartPlatformConfigDao configDao;
    private final Clock clock;

    public CwmAnalyticsContributorService(
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            Clock clock) {
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Checks whether CWM analytics emission is enabled (zero SQL outside Ontario).
     */
    public boolean isEnabled() {
        if (!availability.isOntarioBillingRegion()) {
            return false;
        }
        return configDao.findSingleton()
                .map(c -> c.isEnabled() && c.isCwmAnalyticsEnabled())
                .orElse(false);
    }

    /**
     * Projects an {@link EReferralRequest} into a strictly redacted {@link CwmAnalyticsEvent}
     * when CWM analytics is enabled; returns {@link Optional#empty()} when disabled.
     */
    public Optional<CwmAnalyticsEvent> buildRedactedEventIfEnabled(
            EReferralRequest request,
            String eventCode,
            String priorityCode,
            String serviceCategoryCode,
            String requesterFacilityOid,
            String targetFacilityOid,
            boolean convertedFromEconsult) {
        if (!isEnabled() || request == null) {
            return Optional.empty();
        }
        return Optional.of(new CwmAnalyticsEvent(
                UUID.randomUUID().toString(),
                clock.instant(),
                safeToken(eventCode, 64),
                safeToken(request.getWorkflowKind(), 32),
                safeToken(request.getStatus(), 32),
                safeToken(request.getTaskStatus(), 32),
                safeToken(priorityCode, 32),
                safeToken(serviceCategoryCode, 64),
                safeToken(requesterFacilityOid, 64),
                safeToken(targetFacilityOid, 64),
                request.getCentralIntakeRoutingId() != null && !request.getCentralIntakeRoutingId().isBlank(),
                convertedFromEconsult));
    }

    /**
     * Serializes a {@link CwmAnalyticsEvent} to redacted JSON, asserting zero forbidden PHI keys.
     */
    public String serializeRedactedEvent(CwmAnalyticsEvent event) {
        Objects.requireNonNull(event, "event");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventId", event.eventId());
        body.put("eventTimestamp", event.eventTimestamp().toString());
        body.put("eventCode", event.eventCode());
        body.put("workflowKind", event.workflowKind());
        body.put("referralStatus", event.referralStatus());
        body.put("taskStatus", event.taskStatus());
        body.put("priorityCode", event.priorityCode());
        body.put("serviceCategoryCode", event.serviceCategoryCode());
        body.put("requesterFacilityOid", event.requesterFacilityOid());
        body.put("targetFacilityOid", event.targetFacilityOid());
        body.put("centralIntakeRouted", event.centralIntakeRouted());
        body.put("convertedFromEconsult", event.convertedFromEconsult());

        for (String key : body.keySet()) {
            if (FORBIDDEN_PHI_KEYS.contains(key.toLowerCase(Locale.ROOT))) {
                throw new IllegalStateException("Refused to emit forbidden PHI key in CWM analytics payload");
            }
        }
        try {
            return JSON.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Unable to serialize CWM analytics event", ex);
        }
    }

    private static String safeToken(String raw, int maxLen) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().replaceAll("[^A-Za-z0-9._:-]", "");
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
