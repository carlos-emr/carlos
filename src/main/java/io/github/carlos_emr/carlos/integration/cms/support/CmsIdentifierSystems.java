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
package io.github.carlos_emr.carlos.integration.cms.support;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The identifier systems CARLOS puts in CMS resources: the organisation's UPI, the patient's
 * Ontario health card number, and the licence systems of the regulated health colleges
 * (ONE ID OAuth2 specification, appendix B; CMS guide, Identifiers page).
 *
 * @since 2026-12-08
 */
public final class CmsIdentifierSystems {

    /** The organisation's UPI. */
    public static final String ORGANIZATION_UPI = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-provider-upi";

    /** The Ontario health card number, as the CMS Patient profile and identifier list spell it. */
    public static final String PATIENT_HCN = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn";

    /** A practitioner's UPI in the provincial provider registry, as the userLogin sample spells it. */
    public static final String PRACTITIONER_UPI = "http://ehealthontario.ca/fhir/NamingSystem/upi";

    /** The code system of identifier types. */
    public static final String IDENTIFIER_TYPE_SYSTEM = "http://terminology.hl7.org/CodeSystem/v2-0203";

    /** Identifier type of a licence or registration number. */
    public static final String TYPE_LICENCE_NUMBER = "LN";

    /** Identifier type of a registry identifier such as the provider UPI. */
    public static final String TYPE_REGISTRY_ID = "RRI";

    /** Start of every college's licence or registration system. */
    public static final String COLLEGE_SYSTEM_BASE = "https://fhir.infoway-inforoute.ca/NamingSystem/";

    /** The physicians' college. */
    public static final String PHYSICIAN = COLLEGE_SYSTEM_BASE + "ca-on-license-physician";
    /** The nurses' college. */
    public static final String NURSE = COLLEGE_SYSTEM_BASE + "ca-on-license-nurse";
    /** The pharmacists' college. */
    public static final String PHARMACIST = COLLEGE_SYSTEM_BASE + "ca-on-license-pharmacist";
    /** The midwives' college. */
    public static final String MIDWIFE = COLLEGE_SYSTEM_BASE + "ca-on-license-midwife";
    /** The dental surgeons' college. */
    public static final String DENTAL_SURGEON = COLLEGE_SYSTEM_BASE + "ca-on-license-dental-surgeon";

    /**
     * The licensing authorities a {@code rid} value can name in its
     * {@code <AUTHORITY>:<number>} spelling. ONE ID publishes only the physicians' example
     * ({@code CPSO:12345}); the others are the colleges' usual abbreviations. An authority not
     * listed is not guessed at.
     */
    private static final Map<String, String> BY_AUTHORITY = Map.of(
            "CPSO", PHYSICIAN,
            "CNO", NURSE,
            "OCP", PHARMACIST,
            "CMO", MIDWIFE,
            "RCDSO", DENTAL_SURGEON);

    /**
     * The licence types of the EMR's provider record, which the provider form offers from its
     * {@code practitionerNoType} list.
     */
    private static final Map<String, String> BY_PROVIDER_RECORD_TYPE = Map.of(
            "CPSO", PHYSICIAN,
            "OCP", PHARMACIST,
            "CNORNP", NURSE,
            "CNORN", NURSE,
            "CNORPN", NURSE,
            "CMO", MIDWIFE);

    private CmsIdentifierSystems() {
    }

    /**
     * @param authority String a licensing authority as a {@code rid} value names it, in any case
     * @return Optional&lt;String&gt; the college's licence system, or empty for an authority this
     *         release does not know
     */
    public static Optional<String> forAuthority(String authority) {
        if (authority == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_AUTHORITY.get(authority.trim().toUpperCase(Locale.ROOT)));
    }

    /**
     * @param practitionerNoType String the provider record's licence type
     * @return Optional&lt;String&gt; the college's licence system, or empty for any other type
     */
    public static Optional<String> forProviderRecordType(String practitionerNoType) {
        if (practitionerNoType == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_PROVIDER_RECORD_TYPE.get(practitionerNoType.trim()));
    }
}
