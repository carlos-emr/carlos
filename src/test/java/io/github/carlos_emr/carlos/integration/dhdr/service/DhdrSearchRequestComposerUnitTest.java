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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrQueryProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The query of a DHDR search for each published shape, the percent-encoding of every value, and
 * the rules for following a {@code next} link. The patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrSearchRequestComposerUnitTest {

    private static final DhdrEndpoint ENDPOINT =
            DhdrEndpoint.of("https://fhir.example.test", "/api/v1/dhdr/Bundle");

    private final DhdrSearchRequestComposer composer = new DhdrSearchRequestComposer();

    private static DhdrPatientIdentity patient(String gender) {
        return new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Tester", "9999999999", gender,
                LocalDate.of(1980, 2, 29));
    }

    @Test
    @DisplayName("should send the current shape's parameters with every value encoded")
    void shouldComposeCurrentShape_withEncodedValues() {
        String query = composer.compose(DhdrQueryProfile.DOCUMENT_BUNDLE_2025, patient("female"),
                LocalDate.of(2026, 8, 10), null, 50);

        assertThat(query).isEqualTo(
                "composition.patient.identifier=https%3A%2F%2Ffhir.infoway-inforoute.ca%2FNamingSystem%2Fca-on-patient-hcn%7C9999999999"
                        + "&composition.patient.birthdate=1980-02-29"
                        + "&composition.patient.gender=female"
                        + "&composition.type=http%3A%2F%2Floinc.org%7C29550-1"
                        + "&composition.medicationdispense.whenprepared=ge2026-08-10"
                        + "&_sort=-whenprepared"
                        + "&_count=50");
        assertThat(query).doesNotContain("|");
    }

    @Test
    @DisplayName("should send both bounds of a range and spell birthDate as the older shapes do")
    void shouldComposeOlderShapes_withRangeAndOwnSpelling() {
        LocalDate from = LocalDate.of(2026, 1, 1);
        LocalDate to = LocalDate.of(2026, 3, 31);

        String shape2023 = composer.compose(DhdrQueryProfile.DOCUMENT_BUNDLE_2023, patient("male"), from, to, 50);
        String legacy = composer.compose(DhdrQueryProfile.MEDICATION_DISPENSE_LEGACY, patient("male"), from, to, 50);

        assertThat(shape2023).contains("patient.birthDate=1980-02-29", "patient.gender=male",
                "whenprepared=ge2026-01-01", "whenprepared=le2026-03-31", "composition-type=")
                .doesNotContain("_count");
        assertThat(legacy).contains("patient.identifier=", "patient.birthDate=1980-02-29",
                "whenprepared=ge2026-01-01&whenprepared=le2026-03-31")
                .doesNotContain("composition");
    }

    @Test
    @DisplayName("should leave gender out when the record holds anything but male or female")
    void shouldOmitGender_forOtherValues() {
        for (String gender : new String[] {"other", "unknown", null}) {
            String query = composer.compose(DhdrQueryProfile.DOCUMENT_BUNDLE_2025, patient(gender),
                    LocalDate.of(2026, 1, 1), null, 50);
            assertThat(query).doesNotContain("gender");
        }
    }

    @Test
    @DisplayName("should refuse to compose without the health card number or the date of birth")
    void shouldRefuseCompose_withoutMandatoryItems() {
        DhdrPatientIdentity noCard = new DhdrPatientIdentity(List.of("FAKE-Ada"), "FAKE-Tester", null, "female",
                LocalDate.of(1980, 2, 29));

        assertThatThrownBy(() -> composer.compose(DhdrQueryProfile.DOCUMENT_BUNDLE_2025, noCard,
                LocalDate.of(2026, 1, 1), null, 50)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should follow an absolute, a relative and a query-only next link and encode the query again")
    void shouldComposeNextPage_forEachAcceptedForm() {
        String expected = "composition.patient.identifier=sys%7C1&_getpagesoffset=50&_count=50";

        assertThat(composer.composeNextPage(ENDPOINT,
                "https://fhir.example.test/api/v1/dhdr/Bundle?composition.patient.identifier=sys|1&_getpagesoffset=50&_count=50"))
                .contains(expected);
        assertThat(composer.composeNextPage(ENDPOINT,
                "/api/v1/dhdr/Bundle?composition.patient.identifier=sys%7C1&_getpagesoffset=50&_count=50"))
                .contains(expected);
        assertThat(composer.composeNextPage(ENDPOINT,
                "?composition.patient.identifier=sys%7c1&_getpagesoffset=50&_count=50"))
                .contains(expected);
    }

    @Test
    @DisplayName("should not follow a next link to another origin, path or scheme")
    void shouldRefuseNextPage_forAnotherPlace() {
        assertThat(composer.composeNextPage(ENDPOINT, "https://evil.example.test/api/v1/dhdr/Bundle?a=1")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/other?a=1")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "http://fhir.example.test/api/v1/dhdr/Bundle?a=1")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "//evil.example.test/api/v1/dhdr/Bundle?a=1")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test:8443/api/v1/dhdr/Bundle?a=1")).isEmpty();
    }

    @Test
    @DisplayName("should not follow a next link with user information, a fragment or no query")
    void shouldRefuseNextPage_forUnsafeParts() {
        assertThat(composer.composeNextPage(ENDPOINT, "https://user@fhir.example.test/api/v1/dhdr/Bundle?a=1")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/dhdr/Bundle?a=1#top")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/dhdr/Bundle")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/dhdr/Bundle?a=1 b")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/dhdr/Bundle?a=%0A")).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, "https://fhir.example.test/api/v1/dhdr/Bundle?a=%G1")).isEmpty();
    }

    @Test
    @DisplayName("should not follow a next link past its length or parameter limits")
    void shouldRefuseNextPage_pastLimits() {
        StringBuilder many = new StringBuilder("?p0=0");
        for (int i = 1; i <= DhdrSearchRequestComposer.MAX_NEXT_LINK_PARAMETERS; i++) {
            many.append("&p").append(i).append('=').append(i);
        }
        String atLimit = "?a=" + "x".repeat(DhdrSearchRequestComposer.MAX_NEXT_LINK_LENGTH - 3);
        String pastLimit = atLimit + "x";

        assertThat(composer.composeNextPage(ENDPOINT, many.toString())).isEmpty();
        assertThat(composer.composeNextPage(ENDPOINT, atLimit)).isPresent();
        assertThat(composer.composeNextPage(ENDPOINT, pastLimit)).isEmpty();
    }

    @Test
    @DisplayName("should encode a raw ampersand or equals sign inside a decoded value")
    void shouldReencodeDecodedValues_whenFollowing() {
        Optional<String> query = composer.composeNextPage(ENDPOINT, "?a=x%26y%3Dz&b=one+two");

        assertThat(query).contains("a=x%26y%3Dz&b=one%20two");
    }
}
