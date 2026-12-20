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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsEvents;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The body of each CMS event, compared field by field with the guide's samples.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsEventComposerUnitTest {

    private static final Instant AT = Instant.parse("2026-12-08T15:04:05.140Z");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final CmsEventComposer composer = new CmsEventComposer();

    private static CmsUserContext user(CmsRealIdentity identity, CmsUserContext.Location location) {
        return new CmsUserContext("999998", "1234567890123", "FAKE Family Clinic", List.of("FAKE-Jo"), "FAKE-Doc",
                identity, location, "fr");
    }

    private static CmsPatientContext patient() {
        return new CmsPatientContext("abc123", "9876543210", List.of("FAKE-Ann"), "FAKE-Patient", "female",
                LocalDate.of(1970, 1, 2));
    }

    private static JsonNode read(String body) throws Exception {
        return JSON.readTree(body);
    }

    @Test
    @DisplayName("should build OH.userLogin with organisation, practitioner and language")
    void shouldBuildUserLogin_withEveryResource() throws Exception {
        CmsRealIdentity licence = new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, CmsIdentifierSystems.PHYSICIAN,
                "12345");
        JsonNode message = read(composer.userLogin("evt-1", AT, "TOPIC1", user(licence, null)));

        assertThat(message.get("timestamp").asText()).isEqualTo("2026-12-08T15:04:05.140Z");
        assertThat(message.get("id").asText()).isEqualTo("evt-1");
        JsonNode event = message.get("event");
        assertThat(event.get("hub.topic").asText()).isEqualTo("TOPIC1");
        assertThat(event.get("hub.event").asText()).isEqualTo(CmsEvents.USER_LOGIN);
        JsonNode context = event.get("context");
        assertThat(context).hasSize(3);

        JsonNode organization = context.get(0).get("resource");
        assertThat(context.get(0).get("key").asText()).isEqualTo("organization");
        assertThat(organization.get("resourceType").asText()).isEqualTo("Organization");
        assertThat(organization.at("/meta/profile/0").asText())
                .isEqualTo("http://ehealthontario.ca/fhir/StructureDefinition/ca-on-cms-profile-Organization|1.0.0");
        assertThat(organization.at("/identifier/0/system").asText()).isEqualTo(CmsIdentifierSystems.ORGANIZATION_UPI);
        assertThat(organization.at("/identifier/0/value").asText()).isEqualTo("1234567890123");
        assertThat(organization.get("name").asText()).isEqualTo("FAKE Family Clinic");
        assertThat(organization.get("id").asText()).matches("[0-9a-f]{32}");

        JsonNode practitioner = context.get(1).get("resource");
        assertThat(context.get(1).get("key").asText()).isEqualTo("practitioner");
        assertThat(practitioner.at("/identifier/0/type/coding/0/system").asText())
                .isEqualTo("http://terminology.hl7.org/CodeSystem/v2-0203");
        assertThat(practitioner.at("/identifier/0/type/coding/0/code").asText()).isEqualTo("LN");
        assertThat(practitioner.at("/identifier/0/system").asText()).isEqualTo(CmsIdentifierSystems.PHYSICIAN);
        assertThat(practitioner.at("/identifier/0/value").asText()).isEqualTo("12345");
        assertThat(practitioner.at("/name/0/use").asText()).isEqualTo("official");
        assertThat(practitioner.at("/name/0/family").asText()).isEqualTo("FAKE-Doc");
        assertThat(practitioner.at("/name/0/given/0").asText()).isEqualTo("FAKE-Jo");
        assertThat(practitioner.get("id").asText()).doesNotContain("999998");

        JsonNode parameters = context.get(2).get("resource");
        assertThat(context.get(2).get("key").asText()).isEqualTo("parameters");
        assertThat(parameters.get("parameter")).hasSize(1);
        assertThat(parameters.at("/parameter/0/name").asText()).isEqualTo("appLanguage");
        assertThat(parameters.at("/parameter/0/valueCoding/system").asText()).isEqualTo("urn:ietf:bcp:47");
        assertThat(parameters.at("/parameter/0/valueCoding/code").asText()).isEqualTo("fr");
    }

    @Test
    @DisplayName("should leave out the practitioner identifier for a user without one, and add a location")
    void shouldOmitIdentifier_forUnregulatedUser() throws Exception {
        CmsUserContext.Location site = new CmsUserContext.Location("3", "FAKE North Site", "1 Fake St", "Faketown",
                "ON", "A1A 1A1");
        JsonNode context = read(composer.userLogin("evt-1", AT, "TOPIC1",
                user(CmsRealIdentity.without(CmsRealIdentity.Kind.NOT_REGULATED), site))).at("/event/context");

        assertThat(context).hasSize(4);
        assertThat(context.get(1).get("resource").has("identifier")).isFalse();
        JsonNode location = context.get(2).get("resource");
        assertThat(context.get(2).get("key").asText()).isEqualTo("location");
        assertThat(location.get("name").asText()).isEqualTo("FAKE North Site");
        assertThat(location.at("/address/line/0").asText()).isEqualTo("1 Fake St");
        assertThat(location.at("/address/state").asText()).isEqualTo("ON");
        assertThat(location.at("/address/country").asText()).isEqualTo("CAN");
        assertThat(location.at("/meta/profile/0").asText()).endsWith("ca-on-cms-profile-Location|1.0.0");
    }

    @Test
    @DisplayName("should describe the same patient with the same id when it is opened and closed")
    void shouldDescribeSamePatient_forOpenAndClose() throws Exception {
        JsonNode open = read(composer.patient("evt-1", AT, "TOPIC1", CmsEvents.PATIENT_OPEN, patient()));
        JsonNode close = read(composer.patient("evt-2", AT, "TOPIC1", CmsEvents.PATIENT_CLOSE, patient()));

        assertThat(open.at("/event/hub.event").asText()).isEqualTo("Patient-open");
        assertThat(close.at("/event/hub.event").asText()).isEqualTo("Patient-close");
        JsonNode resource = open.at("/event/context/0/resource");
        assertThat(open.at("/event/context/0/key").asText()).isEqualTo("patient");
        assertThat(resource.get("id").asText()).isEqualTo("abc123");
        assertThat(resource.at("/identifier/0/system").asText()).isEqualTo(CmsIdentifierSystems.PATIENT_HCN);
        assertThat(resource.at("/identifier/0/value").asText()).isEqualTo("9876543210");
        assertThat(resource.get("identifier")).hasSize(1);
        assertThat(resource.at("/name/0/family").asText()).isEqualTo("FAKE-Patient");
        assertThat(resource.get("gender").asText()).isEqualTo("female");
        assertThat(resource.get("birthDate").asText()).isEqualTo("1970-01-02");
        assertThat(close.at("/event/context/0/resource")).isEqualTo(resource);
    }

    @Test
    @DisplayName("should carry only the consent target in OH.consentTargetChange and only the language in a change")
    void shouldCarryOnlyChangedParameter_forParameterEvents() throws Exception {
        JsonNode consent = read(composer.consentTargetChange("evt-1", AT, "TOPIC1", " http://x.test/A,http://x.test/B "));
        assertThat(consent.at("/event/hub.event").asText()).isEqualTo("OH.consentTargetChange");
        assertThat(consent.at("/event/context/0/resource/parameter")).hasSize(1);
        assertThat(consent.at("/event/context/0/resource/parameter/0/name").asText()).isEqualTo("consentTarget");
        assertThat(consent.at("/event/context/0/resource/parameter/0/valueString").asText())
                .isEqualTo("http://x.test/A,http://x.test/B");

        JsonNode language = read(composer.languageChange("evt-2", AT, "TOPIC1", "en"));
        assertThat(language.at("/event/hub.event").asText()).isEqualTo("OH.languageChange");
        assertThat(language.at("/event/context/0/resource/parameter/0/valueCoding/code").asText()).isEqualTo("en");
    }

    @Test
    @DisplayName("should keep a value that looks like JSON as plain text")
    void shouldKeepValues_asPlainStrings() throws Exception {
        CmsPatientContext odd = new CmsPatientContext("abc", "9876543210", List.of("\",\"x\":\"y"), "A}B", "male",
                LocalDate.of(1970, 1, 2));
        JsonNode resource = read(composer.patient("e", AT, "T", CmsEvents.PATIENT_OPEN, odd))
                .at("/event/context/0/resource");
        assertThat(resource.at("/name/0/given/0").asText()).isEqualTo("\",\"x\":\"y");
        assertThat(resource.has("x")).isFalse();
    }

    @Test
    @DisplayName("should refuse to build an event that lacks a required item or topic")
    void shouldRefuseEvent_whenItemMissing() {
        CmsPatientContext incomplete = new CmsPatientContext("abc", null, List.of("A"), "B", "male", null);
        assertThatThrownBy(() -> composer.patient("e", AT, "T", CmsEvents.PATIENT_OPEN, incomplete))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> composer.patient("e", AT, "T", CmsEvents.USER_LOGIN, patient()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> composer.languageChange("e", AT, " ", "en"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> composer.consentTargetChange("e", AT, "T", " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> composer.languageChange("e", AT, "T", "de"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should always write milliseconds in the timestamp")
    void shouldWriteMilliseconds_inTimestamp() {
        assertThat(CmsEventComposer.timestamp(Instant.parse("2026-01-02T03:04:05Z")))
                .isEqualTo("2026-01-02T03:04:05.000Z");
    }
}
