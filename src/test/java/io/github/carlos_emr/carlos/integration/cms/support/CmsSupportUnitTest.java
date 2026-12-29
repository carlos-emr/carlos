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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The fixed names of the CMS client: profile addresses, identifier systems, resource ids and the
 * redaction of returned text.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsSupportUnitTest {

    @Test
    @DisplayName("should give each profile in the guide's form with its version")
    void shouldGiveProfileAddress_forEachResource() {
        assertThat(CmsProfiles.of("Patient"))
                .isEqualTo("http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-Patient|1.0.0");
        assertThat(CmsProfiles.of("Parameters")).endsWith("ca-on-cms-profile-Parameters|1.0.0");
        assertThatThrownBy(() -> CmsProfiles.of("Observation")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should map licensing authorities and provider record types to college systems")
    void shouldMapAuthorities_toCollegeSystems() {
        assertThat(CmsIdentifierSystems.forAuthority("cpso")).contains(CmsIdentifierSystems.PHYSICIAN);
        assertThat(CmsIdentifierSystems.forAuthority("CNO")).contains(CmsIdentifierSystems.NURSE);
        assertThat(CmsIdentifierSystems.forAuthority("XYZ")).isEmpty();
        assertThat(CmsIdentifierSystems.forAuthority(null)).isEmpty();

        assertThat(CmsIdentifierSystems.forProviderRecordType("CPSO")).contains(CmsIdentifierSystems.PHYSICIAN);
        assertThat(CmsIdentifierSystems.forProviderRecordType("OCP")).contains(CmsIdentifierSystems.PHARMACIST);
        assertThat(CmsIdentifierSystems.forProviderRecordType("CNORNP")).contains(CmsIdentifierSystems.NURSE);
        assertThat(CmsIdentifierSystems.forProviderRecordType("CNORN")).contains(CmsIdentifierSystems.NURSE);
        assertThat(CmsIdentifierSystems.forProviderRecordType("CNORPN")).contains(CmsIdentifierSystems.NURSE);
        assertThat(CmsIdentifierSystems.forProviderRecordType("CMO")).contains(CmsIdentifierSystems.MIDWIFE);
        assertThat(CmsIdentifierSystems.forProviderRecordType("BCMSP")).isEmpty();
        assertThat(CmsIdentifierSystems.PHYSICIAN)
                .isEqualTo("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician");
    }

    @Test
    @DisplayName("should make the same opaque id from the same values and another from others")
    void shouldMakeStableOpaqueIds_forSameValues() {
        String first = CmsResourceIds.of("patient", "1234");
        assertThat(first).hasSize(32).matches("[0-9a-f]{32}").doesNotContain("1234");
        assertThat(CmsResourceIds.of("patient", "1234")).isEqualTo(first);
        assertThat(CmsResourceIds.of("patient", "1235")).isNotEqualTo(first);
        assertThat(CmsResourceIds.of("practitioner", "1234")).isNotEqualTo(first);
    }

    @Test
    @DisplayName("should remove long digit runs and control characters and cut to the column")
    void shouldRedactMessage_withDigitsAndControls() {
        assertThat(CmsLogRedaction.message("Patient 1234-567-890 rejected\nnow", 100))
                .isEqualTo("Patient [removed] rejected now");
        assertThat(CmsLogRedaction.message("code 12345 kept", 100)).isEqualTo("code 12345 kept");
        assertThat(CmsLogRedaction.message("abcdef", 3)).isEqualTo("abc");
        assertThat(CmsLogRedaction.message("   ", 10)).isNull();
        assertThat(CmsLogRedaction.message(null, 10)).isNull();
        assertThat(CmsLogRedaction.identifier("TOPIC\t1 ", 64)).isEqualTo("TOPIC 1");
        assertThat(CmsLogRedaction.identifier("a😀b", 2)).isEqualTo("a");
    }

    @Test
    @DisplayName("should remove a digit run of any length without overflowing the stack")
    void shouldRedactDigitRun_whenItIsVeryLong() {
        // A greedy group repetition recurses once per digit in Java's matcher; a run of about
        // 2,000 digits was enough to overflow a 1 MB thread stack.
        String run = "1 2-3".repeat(200_000);

        assertThat(CmsLogRedaction.message("before " + run + " after", 1024)).isEqualTo("before [removed] after");
    }
}
