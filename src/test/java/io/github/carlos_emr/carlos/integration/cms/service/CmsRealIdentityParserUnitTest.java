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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reading ONE ID {@code rid} values in every spelling the OAuth2 specification shows.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsRealIdentityParserUnitTest {

    private final CmsRealIdentityParser parser = new CmsRealIdentityParser();

    @ParameterizedTest
    @ValueSource(strings = {
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345:Unverified",
            "URI:https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician|12345",
            "CPSO:12345",
            "cpso:12345",
            "CPSO:12345:Unverified"})
    @DisplayName("should read a physician's licence in every spelling")
    void shouldReadLicence_inEverySpelling(String value) {
        CmsRealIdentity identity = parser.parse(List.of(value));
        assertThat(identity.kind()).isEqualTo(CmsRealIdentity.Kind.LICENCE);
        assertThat(identity.system()).isEqualTo(CmsIdentifierSystems.PHYSICIAN);
        assertThat(identity.value()).isEqualTo("12345");
    }

    @Test
    @DisplayName("should keep the system address the token spells")
    void shouldKeepSystem_asTokenSpellsIt() {
        CmsRealIdentity identity = parser.parse(
                List.of("http://infoway-inforoute.ca/fhir/NamingSystem/ca-on-license-physician|24"));
        assertThat(identity.system()).isEqualTo("http://infoway-inforoute.ca/fhir/NamingSystem/ca-on-license-physician");
    }

    @Test
    @DisplayName("should read a UPI as a registry id")
    void shouldReadUpi_asRegistryId() {
        CmsRealIdentity identity = parser.parse(List.of("UPI:ABC-123:Verified"));
        assertThat(identity.kind()).isEqualTo(CmsRealIdentity.Kind.REGISTRY_ID);
        assertThat(identity.system()).isEqualTo(CmsIdentifierSystems.PRACTITIONER_UPI);
        assertThat(identity.value()).isEqualTo("ABC-123");
    }

    @Test
    @DisplayName("should report URP as not regulated, and prefer a licence listed with it")
    void shouldReportNotRegulated_forUrp() {
        assertThat(parser.parse(List.of("URP")).kind()).isEqualTo(CmsRealIdentity.Kind.NOT_REGULATED);
        assertThat(parser.parse(List.of("urp")).kind()).isEqualTo(CmsRealIdentity.Kind.NOT_REGULATED);
        assertThat(parser.parse(List.of("URP", "CPSO:1")).kind()).isEqualTo(CmsRealIdentity.Kind.LICENCE);
    }

    @Test
    @DisplayName("should not guess at an authority it does not know or a value it cannot read")
    void shouldReportUnrecognised_forUnknownValues() {
        assertThat(parser.parse(List.of("XYZ:123")).kind()).isEqualTo(CmsRealIdentity.Kind.UNRECOGNISED);
        assertThat(parser.parse(List.of("CPSO:12 34")).kind()).isEqualTo(CmsRealIdentity.Kind.UNRECOGNISED);
        assertThat(parser.parse(List.of("ftp://x|1")).kind()).isEqualTo(CmsRealIdentity.Kind.UNRECOGNISED);
        assertThat(parser.parse(List.of("12345")).kind()).isEqualTo(CmsRealIdentity.Kind.UNRECOGNISED);
        assertThat(parser.parse(List.of("CPSO:" + "1".repeat(600))).kind())
                .isEqualTo(CmsRealIdentity.Kind.UNRECOGNISED);
    }

    @Test
    @DisplayName("should report absent when there is no value at all")
    void shouldReportAbsent_forNoValues() {
        assertThat(parser.parse(null).kind()).isEqualTo(CmsRealIdentity.Kind.ABSENT);
        assertThat(parser.parse(List.of()).kind()).isEqualTo(CmsRealIdentity.Kind.ABSENT);
        assertThat(parser.parse(Arrays.asList(" ", null)).kind()).isEqualTo(CmsRealIdentity.Kind.ABSENT);
    }
}
