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
package io.github.carlos_emr.carlos.integration.fhir.r4;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Infoway identifier namespaces. Do not infer a health card issuer from the clinic location. */
@SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII Canadian jurisdiction and practitioner regulator codes normalized using Locale.ROOT")
public final class CanadianIdentifierSystems {

    private static final String ROOT = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-";
    private static final Set<String> JURISDICTIONS = Set.of(
            "on", "bc", "ab", "mb", "sk", "qc", "ns", "nb", "pe", "nl", "yt", "nt", "nu");

    private CanadianIdentifierSystems() {
    }

    /**
     * Resolves the published Canada Health Infoway FHIR NamingSystem URI for a provincial or
     * territorial health card issuer code (for example {@code ON} or {@code CA-ON}) or the
     * legacy issuer name {@code Ontario}.
     *
     * <p>Never infers an issuer from clinic location: blank or unrecognized codes return empty.</p>
     *
     * @param type String Canadian jurisdiction code from {@code demographic.hc_type}, optionally prefixed with {@code CA-}
     * @return Optional&lt;String&gt; registered NamingSystem URI, or empty when unrecognized
     */
    public static Optional<String> forHealthCardType(String type) {
        String province = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        if ("ontario".equals(province)) {
            province = "on";
        } else if (province.startsWith("ca-")) {
            province = province.substring(3);
        }
        if ("nf".equals(province)) {
            province = "nl";
        }
        if (!JURISDICTIONS.contains(province)) {
            return Optional.empty();
        }
        // https://bcgov.github.io/MOH-HCIM-FHIR/release-branch/identifiers.html
        String suffix = "on".equals(province) ? "-patient-hcn" : "-patient-healthcare-id";
        return Optional.of(ROOT + province + suffix);
    }

    /**
     * Resolves the Canada Health Infoway FHIR NamingSystem URI for a practitioner regulatory or
     * billing identifier type.
     *
     * <p>Province-ambiguous legacy types ({@code MD}, {@code PHYSICIAN}, {@code RN}, {@code NP},
     * {@code RPN}) map to Ontario namespaces only when {@code ontario} is {@code true} and return
     * empty outside Ontario.</p>
     *
     * @param type    String practitioner number type from {@code provider.practitionerNoType}
     * @param ontario boolean {@code true} only for Ontario billing regions
     * @return Optional&lt;String&gt; registered NamingSystem URI, or empty when unmapped
     */
    public static Optional<String> forPractitionerType(String type, boolean ontario) {
        String suffix = switch (type == null ? "" : type.trim().toUpperCase(Locale.ROOT)) {
            case "MINC" -> "minc";
            case "CPSO" -> "on-license-physician";
            case "CNO", "CNORN", "CNORPN", "CNORNP" -> "on-license-nurse";
            case "CPSBC" -> "bc-license-physician";
            case "MSP" -> "bc-provider-msp";
            case "CPSA" -> "ab-license-physician";
            case "CPSM" -> "mb-license-physician";
            case "CPSS" -> "sk-license-physician";
            case "CMQ" -> "qc-license-physician";
            case "CPSNS" -> "ns-license-physician";
            case "CPSNB" -> "nb-license-physician";
            case "CPSPEI" -> "pe-license-physician";
            case "CPSNL" -> "nl-license-physician";
            case "MD", "PHYSICIAN" -> ontario ? "on-license-physician" : null;
            case "RN", "NP", "RPN" -> ontario ? "on-license-nurse" : null;
            default -> null;
        };
        return Optional.ofNullable(suffix).map(value -> ROOT + value);
    }
}
