/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreference;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel.Phone;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModel.PhoneKind;
import io.github.carlos_emr.carlos.encounter.display.EchartHeaderViewModelAssembler;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link ChartSpaceHeaderViewModelAssembler}: only the details the header places,
 * the legacy header's phone and email links, and nothing for what the record does not have.
 */
@Tag("unit")
@DisplayName("ChartSpaceHeaderViewModelAssembler")
class ChartSpaceHeaderViewModelAssemblerUnitTest {

    private EchartHeaderViewModelAssembler legacy;
    private ChartSpaceHeaderViewModelAssembler assembler;
    private Demographic patient;

    @BeforeEach
    void setUp() {
        legacy = mock(EchartHeaderViewModelAssembler.class);
        when(legacy.assemble(any(), any(), any(), any())).thenReturn(new EchartHeaderViewModel("#ccccff", "#000000",
                "#000000", "FAKE-Mrp FAKE-Doctor", "", "FAKE", "F", "", "", true, "1985-01-02", "41 years", "", "",
                List.of(new Phone(PhoneKind.HOME, "555-0100*", null, "")), false, "", false, "2026-12-24 09:00"));
        assembler = new ChartSpaceHeaderViewModelAssembler(legacy);
        patient = new Demographic(2, "FAKE-Given", "FAKE-Family");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setHin("9876543210");
        patient.setVer("AB");
        patient.setCellPhone("555-0199");
        patient.setEmail("fake@example.com");
        patient.setCity("FAKE-Town");
    }

    private static EchartDisplayPreferences telLinks(boolean on) {
        return EchartDisplayPreferences.fromStoredValues(Map.of(EchartDisplayPreference.PHONE_TEL_LINKS.propertyName(),
                String.valueOf(on)));
    }

    @Test
    void shouldIncludeSeparateExtensions_whenDisplayingIndividualPhoneItems() {
        patient.setPhone("905-555-0199");
        patient.setPhone2("416-555-0123");
        patient.setExtras(new DemographicExt[]{
                new DemographicExt("999998", 2, "hPhoneExt", "10"),
                new DemographicExt("999998", 2, "wPhoneExt", "047")});
        var values = assembler.assemble("999998", patient, telLinks(true), Locale.CANADA,
                List.of(List.of("homePhone", "workPhone")));
        assertThat(values.get("homePhone").href()).isEqualTo("tel:9055550199;ext=10");
        assertThat(values.get("workPhone").text()).isEqualTo("416-555-0123 ext. 047");
        assertThat(values.get("workPhone").href()).isEqualTo("tel:4165550123;ext=047");
    }

    @Test
    @DisplayName("should preserve selected identifiers, demographics and contact details as text in the header DTO")
    void shouldPreserveSelectedFields_asHeaderText() throws Exception {
        patient.setSex("F");
        patient.setGender("FAKE-gender");
        patient.setPronoun("she");
        patient.setChartNo("00017");
        patient.setAddress("42 FAKE <Street>");
        patient.setProvince("ON");
        patient.setOfficialLanguage("English");
        patient.setPatientStatus("AC");
        patient.setRosterStatus("RO");
        patient.setPhone("555-0198");
        var fields = List.of("sex", "gender", "pronoun", "chartNo", "address", "province", "language",
                "patientStatus", "rosterStatus", "homePhone", "nextAppointment");
        var values = assembler.assemble("999998", patient, telLinks(false), Locale.CANADA, List.of(fields));

        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var response = mapper.readTree(mapper.writeValueAsBytes(values));
        assertThat(values.keySet()).containsExactlyElementsOf(fields);
        assertThat(response.get("chartNo").get("text").asText()).isEqualTo("00017");
        assertThat(response.get("address").get("text").asText()).isEqualTo("42 FAKE <Street>");
        assertThat(response.get("nextAppointment").get("text").asText()).isEqualTo("2026-12-24 09:00");
        assertThat(response.get("homePhone").get("href").asText()).isEmpty();
        assertThat(response.has("hin")).isFalse();
    }

    @Test
    @DisplayName("should build only the patient details the header places, in header order")
    void shouldBuildPlacedDetailsOnly_inHeaderOrder() {
        Map<String, ChartSpaceHeaderViewModelAssembler.Value> values = assembler.assemble("999998", patient,
                telLinks(false), Locale.CANADA, List.of(List.of("city", "editLayout", "hin"), List.of("search", "mrp")));

        assertThat(values).containsOnlyKeys("city", "hin", "mrp");
        assertThat(values.keySet()).containsExactly("city", "hin", "mrp");
        assertThat(values.get("hin").text()).isEqualTo("9876543210 AB");
        assertThat(values.get("mrp").text()).isEqualTo("FAKE-Mrp FAKE-Doctor");
        assertThat(values.get("city").href()).isEmpty();
    }

    @Test
    @DisplayName("should link phones only with the provider's phone-link setting, and email only with the patient's consent")
    void shouldLinkPhonesAndEmail_asLegacyHeader() {
        List<List<String>> header = List.of(List.of("phone", "cellPhone", "email"));

        Map<String, ChartSpaceHeaderViewModelAssembler.Value> plain = assembler.assemble("999998", patient, telLinks(false),
                Locale.CANADA, header);
        assertThat(plain.get("phone").text()).isEqualTo("555-0100*");
        assertThat(plain.get("phone").href()).isEmpty();
        assertThat(plain.get("cellPhone").href()).isEmpty();
        assertThat(plain.get("email").href()).as("no consent to email").isEmpty();

        patient.setConsentToUseEmailForCare(true);
        Map<String, ChartSpaceHeaderViewModelAssembler.Value> linked = assembler.assemble("999998", patient, telLinks(true),
                Locale.CANADA, header);
        assertThat(linked.get("phone").href()).startsWith("tel:");
        assertThat(linked.get("cellPhone").href()).startsWith("tel:");
        assertThat(linked.get("email").href()).isEqualTo("mailto:fake@example.com");
    }

    @Test
    @DisplayName("should leave out a detail the record does not have, and the age without a year of birth")
    void shouldLeaveOutDetail_whenRecordLacksIt() {
        patient.setYearOfBirth(null);

        Map<String, ChartSpaceHeaderViewModelAssembler.Value> values = assembler.assemble("999998", patient,
                telLinks(false), Locale.CANADA, List.of(List.of("age", "workPhone", "postal", "name")));

        assertThat(values).containsOnlyKeys("name");
    }

    @Test
    @DisplayName("should show the date of birth only when the record has all of it")
    void shouldShowDateOfBirth_onlyWhenRecordHasAllOfIt() {
        List<List<String>> header = List.of(List.of("name", "dob"));
        assertThat(assembler.assemble("999998", patient, telLinks(false), Locale.CANADA, header).get("dob").text())
                .isEqualTo("1985-01-02");

        patient.setMonthOfBirth(null);
        assertThat(assembler.assemble("999998", patient, telLinks(false), Locale.CANADA, header))
                .as("a year alone is not shown as 1985-null-02").containsOnlyKeys("name");
    }

    @Test
    @DisplayName("should not build the legacy header when the header places no patient detail")
    void shouldSkipLegacyHeader_whenNoPatientDetails() {
        assertThat(assembler.assemble("999998", patient, telLinks(false), Locale.CANADA,
                List.of(List.of("editLayout", "search", "spacer")))).isEmpty();
        verifyNoInteractions(legacy);
    }
}
