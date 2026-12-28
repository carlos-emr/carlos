/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.conversion;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicTo1;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DemographicTransfer;

/**
 * Unit tests for the {@code rosterEnrolledTo} mapping on the demographic REST/SOAP transfer
 * objects (issue #3899). The value is the raw provider number stored in
 * {@code demographic.roster_enrolled_to}; the converters must carry it both ways so a REST
 * GET-then-PUT round trip no longer silently clears it.
 *
 * @since 2026-09-24
 */
@Tag("unit")
@Tag("converter")
@Tag("rest")
@DisplayName("DemographicConverter rosterEnrolledTo mapping")
class DemographicConverterUnitTest {

    private static final String PROVIDER_NO = "999998";

    private final DemographicConverter converter = new DemographicConverter();

    private static Demographic demographicWithValidBirthDate() {
        Demographic d = new Demographic();
        d.setDemographicNo(1);
        d.setYearOfBirth("1980");
        d.setMonthOfBirth("01");
        d.setDateOfBirth("15");
        return d;
    }

    @Test
    @DisplayName("should give the patient's provider by number, name and type and hold nothing else of that record")
    void shouldGiveNumberNameAndTypeOnly_forThePatientsProvider() throws Exception {
        Provider provider = new Provider();
        provider.setProviderNo("FAKE-41");
        provider.setFirstName("FAKE-Ada");
        provider.setLastName("FAKE-Nguyen");
        provider.setStatus("1");
        provider.setProviderType("doctor");
        // The provider pages always store this column empty; it is not the type.
        provider.setProviderActivity("");
        provider.setOhipNo("WITHHELD-ohip");
        provider.setBillingNo("WITHHELD-billing");
        provider.setRmaNo("WITHHELD-rma");
        provider.setHsoNo("WITHHELD-hso");
        provider.setPractitionerNo("WITHHELD-practitioner");
        provider.setAddress("WITHHELD-address");
        provider.setPhone("WITHHELD-phone");
        provider.setWorkPhone("WITHHELD-workPhone");
        provider.setEmail("WITHHELD-email");
        provider.setComments("WITHHELD-comments");
        provider.setLastUpdateUser("WITHHELD-lastUpdateUser");
        provider.setSex("F");
        provider.setDob(new java.util.Date(0));
        Demographic patient = demographicWithValidBirthDate();
        patient.setProvider(provider);

        ObjectMapper mapper = new ObjectMapper();
        JsonNode shown = mapper.readTree(mapper.writeValueAsBytes(converter.getAsTransferObject(null, patient)))
                .path("provider");

        assertThat(shown.path("providerNo").asText()).isEqualTo("FAKE-41");
        assertThat(shown.path("firstName").asText()).isEqualTo("FAKE-Ada");
        assertThat(shown.path("lastName").asText()).isEqualTo("FAKE-Nguyen");
        assertThat(shown.path("name").asText()).isEqualTo("FAKE-Nguyen, FAKE-Ada");
        assertThat(shown.path("providerType").asText()).isEqualTo("doctor");
        // A flag that cannot be left out: false would call an active provider inactive.
        assertThat(shown.path("enabled").asBoolean()).isTrue();
        assertThat(shown.toString()).doesNotContain("WITHHELD");
        assertThat(shown.path("sex").isNull()).isTrue();
        assertThat(shown.path("dob").isNull()).isTrue();
    }

    @Test
    void shouldReportAnUnusableBirthDateWithoutLoggingPatientData() {
        Demographic patient = demographicWithValidBirthDate();
        patient.setYearOfBirth("SYNTHETIC-INVALID-YEAR");
        try (LogCapture log = LogCapture.forLogger(DemographicConverter.class)) {
            DemographicTo1 result = converter.getAsTransferObject(null, patient);
            assertThat(result.getDateOfBirth()).isNull();
            assertThat(result.getAge()).isNull();
            assertThat(result.getDobYear()).isEqualTo(patient.getYearOfBirth());
            assertThat(log.messages()).contains("Unable to parse demographic birth date")
                    .allSatisfy(message -> assertThat(message).doesNotContain(patient.getYearOfBirth()));
            assertThat(log.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test
    void shouldOmitAgeAndDateWhenAnImportedChartHasOnlyAYearOfBirth() {
        Demographic patient = demographicWithValidBirthDate();
        patient.setMonthOfBirth(null);
        patient.setDateOfBirth(null);
        DemographicTo1 result = converter.getAsTransferObject(null, patient);
        assertThat(result.getDobYear()).isEqualTo("1980");
        assertThat(result.getDateOfBirth()).isNull();
        assertThat(result.getAge()).isNull();
    }

    @Test
    @DisplayName("should copy rosterEnrolledTo from the domain object to the transfer object")
    void shouldCopyRosterEnrolledTo_fromDomainToTransferObject() {
        Demographic d = demographicWithValidBirthDate();
        d.setRosterEnrolledTo(PROVIDER_NO);

        DemographicTo1 t = converter.getAsTransferObject(null, d);

        assertThat(t.getDateOfBirth()).hasYear(1980).hasMonth(1).hasDayOfMonth(15);
        assertThat(t.getAge()).isNotNull();
        assertThat(t.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
    }

    @Test
    @DisplayName("should leave rosterEnrolledTo null on the transfer object when the domain value is null")
    void shouldLeaveRosterEnrolledToNull_whenDomainValueIsNull() {
        Demographic d = demographicWithValidBirthDate();

        DemographicTo1 t = converter.getAsTransferObject(null, d);

        assertThat(t.getRosterEnrolledTo()).isNull();
    }

    @Test
    @DisplayName("should copy rosterEnrolledTo from the transfer object to the domain object")
    void shouldCopyRosterEnrolledTo_fromTransferToDomainObject() {
        DemographicTo1 t = new DemographicTo1();
        t.setRosterEnrolledTo(PROVIDER_NO);

        Demographic d = converter.getAsDomainObject(null, t);

        assertThat(d.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
    }

    @Test
    @DisplayName("should leave rosterEnrolledTo null on the domain object when the transfer value is null")
    void shouldLeaveRosterEnrolledToNull_whenTransferValueIsNull() {
        DemographicTo1 t = new DemographicTo1();

        Demographic d = converter.getAsDomainObject(null, t);

        assertThat(d.getRosterEnrolledTo()).isNull();
    }

    @Test
    @DisplayName("should preserve rosterEnrolledTo across a domain to transfer to domain round trip")
    void shouldPreserveRosterEnrolledTo_acrossRoundTrip() {
        Demographic original = demographicWithValidBirthDate();
        original.setRosterEnrolledTo(PROVIDER_NO);

        Demographic roundTripped = converter.getAsDomainObject(null, converter.getAsTransferObject(null, original));

        assertThat(roundTripped.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
    }

    @Test
    @DisplayName("should serialize and deserialize rosterEnrolledTo as a JSON string property")
    void shouldRoundTripRosterEnrolledTo_throughJson() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        DemographicTo1 t = new DemographicTo1();
        t.setRosterEnrolledTo(PROVIDER_NO);

        String json = mapper.writeValueAsString(t);
        JsonNode node = mapper.readTree(json);
        DemographicTo1 parsed = mapper.readValue(json, DemographicTo1.class);

        assertThat(node.get("rosterEnrolledTo").isTextual()).isTrue();
        assertThat(node.get("rosterEnrolledTo").asText()).isEqualTo(PROVIDER_NO);
        assertThat(parsed.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
    }

    @Test
    @DisplayName("should copy rosterEnrolledTo into the SOAP DemographicTransfer and honour the field filter")
    void shouldExposeRosterEnrolledTo_inSoapDemographicTransfer() {
        Demographic d = demographicWithValidBirthDate();
        d.setRosterEnrolledTo(PROVIDER_NO);

        DemographicTransfer transfer = DemographicTransfer.toTransfer(d);
        DemographicTransfer filtered = transfer.filter(new String[]{"rosterEnrolledTo"});

        assertThat(transfer.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
        assertThat(filtered.getRosterEnrolledTo()).isEqualTo(PROVIDER_NO);
        assertThat(filtered.getDemographicNo()).isNull();
    }

    @Test
    @DisplayName("should store an empty pref_name when the transfer object has no alias")
    void shouldStoreEmptyPrefName_whenTransferObjectHasNoAlias() {
        DemographicTo1 t = new DemographicTo1();
        t.setAlias(null);

        Demographic d = converter.getAsDomainObject(null, t);

        // pref_name is NOT NULL: a null here made REST create and update fail with HTTP 500.
        assertThat(ReflectionTestUtils.getField(d, "prefName")).isEqualTo("");
    }

    @Test
    @DisplayName("should copy the alias into pref_name when it fits the column")
    void shouldCopyAliasIntoPrefName_whenItFitsTheColumn() {
        DemographicTo1 t = new DemographicTo1();
        t.setAlias("Sam");

        Demographic d = converter.getAsDomainObject(null, t);

        assertThat(ReflectionTestUtils.getField(d, "prefName")).isEqualTo("Sam");
    }

    @Test
    @DisplayName("should cut a long alias to the pref_name column width")
    void shouldCutLongAlias_toThePrefNameColumnWidth() {
        DemographicTo1 t = new DemographicTo1();
        t.setAlias("A".repeat(Demographic.PREF_NAME_MAX_LENGTH + 20));

        Demographic d = converter.getAsDomainObject(null, t);

        assertThat((String) ReflectionTestUtils.getField(d, "prefName"))
            .hasSize(Demographic.PREF_NAME_MAX_LENGTH);
    }
    @Test
    @DisplayName("should keep the health card number and omit the SIN in detail and list conversions")
    void shouldKeepHealthCardAndOmitSin_inDetailAndListConversions() {
        Demographic patient = demographicWithValidBirthDate();
        patient.setSin("FAKE-SIN"); patient.setHin("FAKE-HIN");
        var detail = converter.getAsTransferObject(null, patient);
        assertThat(detail.getSin()).isNull();
        assertThat(detail.getHin()).isEqualTo("FAKE-HIN");
        // GET /demographics and every other list built from this converter: the HIN identifies the
        // patient for existing clients and is part of the published list contract.
        var list = converter.getAllAsTransferObjects(null, java.util.List.of(patient));
        assertThat(list).singleElement().satisfies(value -> {
            assertThat(value.getSin()).isNull(); assertThat(value.getHin()).isEqualTo("FAKE-HIN");
            assertThat(value.getDemographicNo()).isEqualTo(patient.getDemographicNo());
        });
        var soap = io.github.carlos_emr.carlos.webserv.transfer_objects.DemographicTransfer.toTransfer(patient);
        assertThat(soap.getSin()).isNull(); assertThat(soap.getHin()).isEqualTo("FAKE-HIN");
        var soap2 = io.github.carlos_emr.carlos.webserv.transfer_objects.DemographicTransfer2.toTransfer(patient);
        assertThat(soap2.getSin()).isNull(); assertThat(soap2.getHin()).isEqualTo("FAKE-HIN");
        assertThat(patient.getSin()).isEqualTo("FAKE-SIN");
        assertThat(patient.getHin()).isEqualTo("FAKE-HIN");
    }

}
