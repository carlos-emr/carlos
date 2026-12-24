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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import java.time.LocalDate;
import java.util.List;

/**
 * The DHDR settings as one immutable value, read from the single {@code dhdr_config} row.
 *
 * @param enabled                     boolean whether DHDR is switched on
 * @param serviceLabel                String the service's name in messages and in the transaction log
 * @param queryProfile                DhdrQueryProfile the search shape, or {@code null} when the stored
 *                                    name is one this release does not know
 * @param endpointValue               String the path after the toolbar's FHIR issuer, or {@code null}
 * @param fhirIssuerToolbarKey        String toolbar key of the FHIR issuer address
 * @param pcoiToolbarKey              String toolbar key of the consent viewlet address
 * @param cmsToolbarKey               String toolbar key of the Context Management hub address
 * @param consentTargets              List&lt;String&gt; the consent target values, in the order entered
 * @param defaultPeriod               DhdrSearchDefault the clinic's default search period
 * @param allEventsFromDate           LocalDate lower date of an "all available events" search
 * @param pageSize                    int page size requested from DHDR
 * @param maxEvents                   int most dispense events one search collects
 * @param searchDeadlineSeconds       int time one search may take
 * @param minTokenSecondsForOverride  int usable connection time a consent override needs to start
 * @param disclaimerInfoUrl           String address behind the disclaimer's link
 * @param odbFormularyUrl             String address of the formulary search
 * @param eapUrl                      String address of the Exceptional Access Program page
 * @param version                     long the row's version, for safe concurrent editing
 * @since 2026-12-08
 */
public record DhdrSettings(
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
        String eapUrl,
        long version) implements PcoiViewletSettings {

    /** Copies the list so the value stays immutable. */
    public DhdrSettings {
        consentTargets = consentTargets == null ? List.of() : List.copyOf(consentTargets);
    }

    /**
     * @return boolean whether an endpoint value has been entered
     */
    public boolean hasEndpointValue() {
        return endpointValue != null && !endpointValue.isBlank();
    }
}
