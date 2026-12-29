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
package io.github.carlos_emr.carlos.integration.cms.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Who the signed-in user is, for {@code OH.userLogin} (CM02.01, CM02.02): the organisation of the
 * ONE ID grant, the practitioner and the identifier their {@code rid} supports, the site when one
 * is sent, and the language the viewlets should use.
 *
 * @param providerNo             String the user's provider number; never sent, only digested into
 *                               the Practitioner's resource id
 * @param organizationUpi        String the UPI of the grant's organisation
 * @param organizationName       String that organisation's name, or {@code null}
 * @param practitionerGivenNames List&lt;String&gt; the user's given names
 * @param practitionerFamilyName String the user's family name, or {@code null}
 * @param practitionerIdentity   CmsRealIdentity the identifier the Practitioner carries, if any
 * @param location               Location the site sent as the Location, or {@code null} when none is
 * @param appLanguage            String {@code en} or {@code fr}
 * @since 2026-12-08
 */
public record CmsUserContext(
        String providerNo,
        String organizationUpi,
        String organizationName,
        List<String> practitionerGivenNames,
        String practitionerFamilyName,
        CmsRealIdentity practitionerIdentity,
        Location location,
        String appLanguage) {

    /** English, the language used unless the user's CARLOS language is French. */
    public static final String ENGLISH = "en";

    /** French. */
    public static final String FRENCH = "fr";

    /** An item {@code OH.userLogin} cannot be sent without (CM08.01). */
    public enum Item {
        /** The organisation's UPI. */
        ORGANIZATION,
        /** The user's first name. */
        PRACTITIONER_GIVEN_NAME,
        /** The user's last name. */
        PRACTITIONER_FAMILY_NAME
    }

    /**
     * The one site the user works at, sent when its address differs from the clinic's.
     *
     * @param siteKey    String what the Location's resource id is made from (the site's number)
     * @param name       String the site's name
     * @param line       String the street address, or {@code null}
     * @param city       String the city, or {@code null}
     * @param province   String the province, or {@code null}
     * @param postalCode String the postal code, or {@code null}
     */
    public record Location(String siteKey, String name, String line, String city, String province,
                           String postalCode) {

        /** Requires the key and the name. */
        public Location {
            Objects.requireNonNull(siteKey, "siteKey");
            Objects.requireNonNull(name, "name");
        }
    }

    /** Copies the names, drops blank ones, and requires the identity and the language. */
    public CmsUserContext {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(practitionerIdentity, "practitionerIdentity");
        if (!ENGLISH.equals(appLanguage) && !FRENCH.equals(appLanguage)) {
            throw new IllegalArgumentException("the viewlets accept en or fr only");
        }
        List<String> names = new ArrayList<>();
        if (practitionerGivenNames != null) {
            for (String name : practitionerGivenNames) {
                if (name != null && !name.isBlank()) {
                    names.add(name.trim());
                }
            }
        }
        practitionerGivenNames = List.copyOf(names);
        organizationUpi = blankToNull(organizationUpi);
        organizationName = blankToNull(organizationName);
        practitionerFamilyName = blankToNull(practitionerFamilyName);
    }

    /**
     * @return List&lt;Item&gt; what is missing, empty when {@code OH.userLogin} can be sent
     */
    public List<Item> missingItems() {
        List<Item> missing = new ArrayList<>();
        if (organizationUpi == null) {
            missing.add(Item.ORGANIZATION);
        }
        if (practitionerGivenNames.isEmpty()) {
            missing.add(Item.PRACTITIONER_GIVEN_NAME);
        }
        if (practitionerFamilyName == null) {
            missing.add(Item.PRACTITIONER_FAMILY_NAME);
        }
        return missing;
    }

    /** Names identify the user: only the shape is printed. */
    @Override
    public String toString() {
        return "CmsUserContext[identity=" + practitionerIdentity + ", location=" + (location != null)
                + ", appLanguage=" + appLanguage + "]";
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
