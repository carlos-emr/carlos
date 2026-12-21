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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * An administrator saving the DHDR settings (plan section 13). Built only by
 * {@code DhdrSettingsValidator}, so every value has already been checked against the rules the
 * settings page states.
 *
 * @param expectedVersion            long the version of the settings the form was rendered from;
 *                                   the save is refused when the stored row has moved on
 * @param enabled                    boolean whether DHDR is switched on
 * @param serviceLabel               String the name the pages give the service
 * @param queryProfile               DhdrQueryProfile the query shape
 * @param endpointValue              String the endpoint value, or {@code null} when none is set
 * @param fhirIssuerToolbarKey       String the toolbar key that names the FHIR issuer
 * @param pcoiToolbarKey             String the toolbar key that names the consent viewlet
 * @param cmsToolbarKey              String the toolbar key that names the context service
 * @param consentTargets             List&lt;String&gt; the consent targets, at least one
 * @param defaultPeriod              DhdrSearchDefault the clinic's default search period
 * @param allEventsFromDate          LocalDate the early date used for "all available events"
 * @param pageSize                   int the page size asked of the service
 * @param maxEvents                  int the most events one search reads
 * @param searchDeadlineSeconds      int the time one search may take
 * @param minTokenSecondsForOverride int the gateway token life a consent override needs
 * @param disclaimerInfoUrl          String the disclaimer link
 * @param odbFormularyUrl            String the formulary link
 * @param eapUrl                     String the Exceptional Access Program link
 * @since 2026-12-08
 */
public record DhdrSettingsUpdateCommand(
        long expectedVersion,
        boolean enabled,
        String serviceLabel,
        DhdrQueryProfile queryProfile,
        String endpointValue,
        String fhirIssuerToolbarKey,
        String pcoiToolbarKey,
        String cmsToolbarKey,
        List<String> consentTargets,
        DhdrSearchDefault defaultPeriod,
        LocalDate allEventsFromDate,
        int pageSize,
        int maxEvents,
        int searchDeadlineSeconds,
        int minTokenSecondsForOverride,
        String disclaimerInfoUrl,
        String odbFormularyUrl,
        String eapUrl) {

    /** Copies the list and requires every value the settings row cannot hold empty. */
    public DhdrSettingsUpdateCommand {
        Objects.requireNonNull(serviceLabel, "serviceLabel");
        Objects.requireNonNull(queryProfile, "queryProfile");
        Objects.requireNonNull(fhirIssuerToolbarKey, "fhirIssuerToolbarKey");
        Objects.requireNonNull(pcoiToolbarKey, "pcoiToolbarKey");
        Objects.requireNonNull(cmsToolbarKey, "cmsToolbarKey");
        Objects.requireNonNull(defaultPeriod, "defaultPeriod");
        Objects.requireNonNull(allEventsFromDate, "allEventsFromDate");
        Objects.requireNonNull(disclaimerInfoUrl, "disclaimerInfoUrl");
        Objects.requireNonNull(odbFormularyUrl, "odbFormularyUrl");
        Objects.requireNonNull(eapUrl, "eapUrl");
        consentTargets = List.copyOf(Objects.requireNonNull(consentTargets, "consentTargets"));
        if (consentTargets.isEmpty()) {
            throw new IllegalArgumentException("DHDR needs at least one consent target");
        }
        if (enabled && (endpointValue == null || endpointValue.isBlank())) {
            throw new IllegalArgumentException("DHDR cannot be switched on without an endpoint value");
        }
    }
}
