/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static io.github.carlos_emr.carlos.form.engine.operation.OperationFixture.assertUnanswered;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Directory operations")
class DirectoryOperationsTest {
    private final OperationFixture fixture = new OperationFixture();
    private final ProviderDao providers = mock(ProviderDao.class);

    private static Provider person(String number, String last, String first, String ohip, String type, String status) {
        var person = OperationFixture.provider(number, last, first, ohip);
        person.setProviderType(type);
        person.setStatus(status);
        return person;
    }

    private static List<Object> all(OperationResult result, String field) {
        assertThat(result.state()).isEqualTo(OperationResult.State.OK);
        return result.rows().stream().map(row -> row.get(field)).toList();
    }

    @Nested
    @DisplayName("Providers")
    class Providers {
        private final FormOperation directory = new ProviderDirectoryOperation(fixture.security, providers);

        Providers() {
            var active = List.of(person("202", "FAKE-Doctor", "Dee", "222222", "doctor", "1"), person("-1", "FAKE-System", "", "999", "doctor", "1"),
                    person("101", "fake-doctor", "Ann", "", "doctor", "1"), person("303", "FAKE-Nurse", "Nia", null, "nurse", "1"));
            when(providers.getActiveProviders()).thenReturn(active);
            var everybody = new java.util.ArrayList<>(active);
            everybody.add(person("404", "FAKE-Doctor", "Gone", "444444", "doctor", "0"));
            when(providers.getProviders()).thenReturn(everybody);
        }

        @Test
        void shouldListActivePeopleByName_forAReferralForm() throws Exception {
            assertThat(all(directory.execute(fixture.reading(), Map.of()), "number")).containsExactly("101", "202", "303");
            assertThat(all(directory.execute(fixture.reading(), Map.of("active", false, "type", "doctor")), "number")).containsExactly("101", "202", "404");
        }

        @ParameterizedTest
        @CsvSource({"_billing, _billing, OK", "_billing, _form, DENIED", "_form, _form, OK", "_form, _billing, DENIED"})
        void shouldListPeople_withTheRightOfTheOpenForm(String held, String opens, OperationResult.State state) throws Exception {
            fixture.allowOnly(held);
            var found = directory.execute(fixture.reading(opens), Map.of("type", "nurse"));
            assertThat(found.state()).isEqualTo(state);
            assertThat(found.rows()).hasSize(state == OperationResult.State.OK ? 1 : 0);
        }

        @Test
        void shouldFindPeopleWithBillingNumber_forAnInvoice() throws Exception {
            assertThat(directory.execute(fixture.reading(), Map.of("withNumber", List.of("ohipNumber"))).rows()).containsExactly(Map.of("number", "202", "lastName", "FAKE-Doctor",
                    "firstName", "Dee", "formattedName", "FAKE-Doctor, Dee", "type", "doctor", "ohipNumber", "222222", "active", true));
            assertThat(all(directory.execute(fixture.reading(), Map.of("query", "FAKE-doc, d")), "number")).containsExactly("202");
            assertThat(all(directory.execute(fixture.reading(), Map.of("query", "nobody")), "number")).isEmpty();
        }

        /** The practitioner popup of the antenatal records: OHIP, RMA, billing or HSO number. */
        @Test
        void shouldFindEverybodyWithOneOfTheNumbers_beforeTheLimit() throws Exception {
            var midwife = person("505", "FAKE-Midwife", "Mia", " ", "midwife", "1");
            midwife.setHsoNo("555");
            var assistant = person("506", "FAKE-Midwife", "Ria", "", "midwife", "1");
            assistant.setRmaNo("666");
            var biller = person("507", "FAKE-Midwife", "Zoe", "", "midwife", "1");
            biller.setBillingNo("777");
            var registrar = person("100", "FAKE-Aaa", "Pam", "", "doctor", "1");
            registrar.setPractitionerNo("111");
            when(providers.getActiveProviders()).thenReturn(List.of(biller, registrar, assistant, midwife, person("101", "FAKE-Aaa", "Ann", null, "doctor", "1")));
            var numbers = List.of("ohipNumber", "rmaNumber", "billingNumber", "hsoNumber");

            var found = directory.execute(fixture.reading(), Map.of("withNumber", numbers, "limit", new BigDecimal(3)));
            assertThat(all(found, "number")).containsExactly("505", "506", "507");
            assertThat(found.rows()).noneMatch(row -> row.containsKey("more"));
            assertThat(found.rows().get(0)).containsEntry("hsoNumber", "555").doesNotContainKey("ohipNumber");
            assertThat(found.rows().get(1)).containsEntry("rmaNumber", "666");
            assertThat(found.rows().get(2)).containsEntry("billingNumber", "777");
            assertThat(all(directory.execute(fixture.reading(), Map.of("withNumber", List.of("practitionerNumber"))), "practitionerNumber")).containsExactly("111");
            assertThatThrownBy(() -> directory.checkFixed(Map.of("withNumber", List.of("hsoNumber", "gone")))).hasMessageContaining("withNumber");
        }

        @ParameterizedTest
        @CsvSource(nullValues = "none", value = {"1, true", "0, false", "2, none", "'', none", "none, none"})
        void shouldNotSayWhetherSomebodyWorksHere_whenTheStatusIsUnknown(String status, Boolean active) throws Exception {
            when(providers.getProvider("404")).thenReturn(person("404", "FAKE-Doctor", "Dee", null, "doctor", status));
            assertThat(directory.execute(fixture.reading(), Map.of("number", "404")).rows()).singleElement().satisfies(row -> assertThat(row.get("active")).isEqualTo(active));
        }

        @Test
        void shouldNameSomebodyWhoLeft_byNumber() throws Exception {
            var gone = person("404", "FAKE-Doctor", "Gone", "444444", "doctor", "0");
            when(providers.getProvider("404")).thenReturn(gone);
            assertThat(directory.execute(fixture.reading(), Map.of("number", "404")).rows()).singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("formattedName", "FAKE-Doctor, Gone").containsEntry("active", false));
            assertThat(directory.execute(fixture.reading(), Map.of("number", "405")).rows()).isEmpty();
        }

        @Test
        void shouldSayThatThereAreMore_whenLimited() throws Exception {
            var two = directory.execute(fixture.reading(), Map.of("limit", new BigDecimal(2))).rows();
            assertThat(two).hasSize(2).allMatch(row -> row.get("more").equals(true));
            assertThat(directory.execute(fixture.reading(), Map.of("limit", new BigDecimal(3))).rows()).hasSize(3).noneMatch(row -> row.containsKey("more"));
        }

        @Test
        void shouldNotListEverybody_whenTheSearchHasNoText() {
            var input = new HashMap<String, Object>();
            input.put("query", " ");
            assertUnanswered(() -> directory.execute(fixture.reading(), input), "query");
            fixture.deny("_form", "r");
            verifyNoInteractions(providers);
        }

        @Test
        void shouldHideDirectory_withoutPrivilege() throws Exception {
            fixture.deny("_form", "r");
            assertThat(directory.execute(fixture.reading(), Map.of()).state()).isEqualTo(OperationResult.State.DENIED);
            verifyNoInteractions(providers);
        }
    }

    @Nested
    @DisplayName("Specialists")
    class Specialists {
        private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        private final FormOperation directory = new SpecialistDirectoryOperation(fixture.security, specialists);

        private ProfessionalSpecialist specialist(int id, String last, String first) {
            var one = new ProfessionalSpecialist();
            ReflectionTestUtils.setField(one, "id", id);
            one.setLastName(last);
            one.setFirstName(first);
            one.setReferralNo("012345");
            one.setSpecialtyType("Cardiology");
            return one;
        }

        private ProfessionalSpecialist office(int id, String number, String address, boolean isHidden) {
            var one = specialist(id, "FAKE-Li", "Lea");
            one.setReferralNo(number);
            one.setStreetAddress(address);
            one.setPhoneNumber("555-0100");
            one.setHideFromView(isHidden);
            return one;
        }

        private Map<String, Object> withNumber(ProfessionalSpecialist... found) throws Exception {
            when(specialists.findByReferralNumbers(anyList(), anyInt())).thenReturn(List.of(found));
            return assertThat(directory.execute(fixture.reading(), Map.of("number", "012345")).rows()).singleElement().actual();
        }

        @Test
        void shouldFindSpecialist_byNumberHoweverItIsWritten() throws Exception {
            var found = specialist(9, "FAKE-Heart", null);
            when(specialists.findByReferralNumbers(List.of("12345", "012345", "0012345", "00012345", "000012345", "0000012345"), 200)).thenReturn(List.of(found));

            assertThat(directory.execute(fixture.reading(), Map.of("number", "012345")).rows()).containsExactly(Map.of("id", "9", "number", "012345",
                    "lastName", "FAKE-Heart", "formattedName", "FAKE-Heart", "specialty", "Cardiology"));
        }

        @Test
        void shouldNameNobodyButSayWhy_whenSeveralHaveTheSameNumber() throws Exception {
            when(specialists.findByReferralNumbers(anyList(), anyInt())).thenReturn(List.of(specialist(9, "FAKE-Heart", "Hal"), specialist(10, "FAKE-Heart", "Ida")));
            assertThat(directory.execute(fixture.reading(), Map.of("number", "12345")).rows()).containsExactly(Map.of("number", "12345", "warning", "sharedNumber"));
        }

        @Test
        void shouldGiveNoRow_whenNobodyHasTheNumber() throws Exception {
            when(specialists.findByReferralNumbers(anyList(), anyInt())).thenReturn(List.of());
            assertThat(directory.execute(fixture.reading(), Map.of("number", "12345")).rows()).isEmpty();
        }

        /** An old address that the clinic has hidden must not make the present one ambiguous. */
        @Test
        void shouldTakeHiddenEntry_onlyWhenNoOtherHasTheNumber() throws Exception {
            var hidden = office(9, "012345", "1 Old St", true);
            assertThat(withNumber(hidden, office(10, "012345", "2 New St", false))).containsEntry("id", "10").containsEntry("address", "2 New St").doesNotContainKey("warning");
            assertThat(withNumber(hidden, office(10, "12345", "2 New St", false))).containsEntry("id", "10").doesNotContainKey("warning");
            assertThat(withNumber(hidden)).containsEntry("id", "9").doesNotContainKey("warning");
        }

        @Test
        void shouldPreferExactText_toANumberWithOtherZeros() throws Exception {
            assertThat(withNumber(office(9, "12345", "1 Other St", false), office(10, "012345", "2 New St", false))).containsEntry("id", "10").doesNotContainKey("warning");
        }

        @Test
        void shouldLeaveOnlyTheAddressToChoose_whenTheEntriesAreOnePerson() throws Exception {
            assertThat(withNumber(office(9, "012345", "1 Ville St", false), office(10, "012345", "2 Town St", false))).isEqualTo(Map.of("number", "012345", "lastName", "FAKE-Li",
                    "firstName", "Lea", "formattedName", "FAKE-Li, Lea", "specialty", "Cardiology", "phone", "555-0100", "warning", "severalEntries"));
            assertThat(withNumber(office(9, "012345", "1 Ville St", false), office(10, "012345", null, false))).containsEntry("warning", "severalEntries").doesNotContainKey("address");
            assertThat(withNumber(office(9, "012345", "1 Ville St", false), office(10, "012345", "1 Ville St", false))).as("entered twice").containsEntry("id", "9").doesNotContainKey("warning");
        }

        /** One box for everything: a name as it is written in the directory, or words of the name, the specialty or the number. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "none", value = {"FAKE-H, i|FAKE-H|i|''", "FAKE-H,|FAKE-H|''|''", "cardio  li|''|''|cardio li", "0123|''|''|0123", "none|''|''|''", "' '|''|''|''"})
        void shouldSearchWholeDirectory_byNameOrAnyWord(String query, String last, String first, String words) throws Exception {
            when(specialists.searchDirectory(last, first, "", words.isEmpty() ? List.of() : List.of(words.split(" ")), 201)).thenReturn(List.of(specialist(10, "FAKE-Heart", "Ida")));
            var input = new HashMap<String, Object>();
            input.put("query", query);
            assertThat(directory.execute(fixture.reading(), input).rows()).singleElement().satisfies(row -> assertThat(row).containsEntry("formattedName", "FAKE-Heart, Ida").doesNotContainKey("more"));
        }

        @Test
        void shouldSayThatThereAreMore_whenTheDirectoryIsLonger() throws Exception {
            var many = IntStream.rangeClosed(1, 201).mapToObj(id -> specialist(id, "FAKE-Heart", "Ida")).toList();
            when(specialists.searchDirectory("", "", "Cardiology", List.of(), 201)).thenReturn(many, many.subList(0, 200));
            assertThat(directory.execute(fixture.reading(), Map.of("specialty", "Cardiology")).rows()).hasSize(200).allMatch(row -> Boolean.TRUE.equals(row.get("more")));
            assertThat(directory.execute(fixture.reading(), Map.of("specialty", "Cardiology")).rows()).hasSize(200).noneMatch(row -> row.containsKey("more"));
        }
    }

    @Nested
    @DisplayName("Letterheads")
    class Letterheads {
        private final ClinicDAO clinics = mock(ClinicDAO.class);
        private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
        private final ProgramDao programs = mock(ProgramDao.class);
        private final FormOperation directory = new LetterheadOperation(fixture.security, clinics, providers, preferences, programs);

        Letterheads() {
            var clinic = new Clinic();
            clinic.setClinicName("FAKE Clinic");
            clinic.setClinicAddress("1 Main St");
            clinic.setClinicCity("Faketown");
            clinic.setClinicProvince("ON");
            clinic.setClinicPostal("K0K0K0");
            clinic.setClinicPhone("555-0100");
            clinic.setClinicFax("555-0101");
            when(clinics.getClinic()).thenReturn(clinic);
            var own = person("202", "FAKE-Doctor", "Dee", "222222", "doctor", "1");
            own.setWorkPhone("555-0202");
            own.setComments("<xml_p_fax>555-0203</xml_p_fax>");
            var plain = person("303", "FAKE-Nurse", "Dr. Nia", null, "nurse", "1");
            when(providers.getActiveProviders()).thenReturn(List.of(own, plain));
        }

        private void prefers(String provider, String name, String value) {
            var preference = new UserProperty();
            preference.setProviderNo(provider);
            preference.setName(name);
            preference.setValue(value);
            when(preferences.getAllProperties(eq(name), anyList())).thenReturn(List.of(preference));
        }

        @Test
        void shouldGiveClinicOnly_forARequisition() throws Exception {
            assertThat(directory.execute(fixture.reading(), Map.of("kinds", List.of("clinic"))).rows()).containsExactly(Map.of("code", "-1", "kind", "clinic",
                    "name", "FAKE Clinic", "address", "1 Main St", "city", "Faketown", "province", "ON", "postal", "K0K0K0",
                    "fullAddress", "1 Main St  Faketown   ON  K0K0K0", "phone", "555-0100", "fax", "555-0101"));
            verifyNoInteractions(providers, programs);
        }

        @Test
        void shouldPreferOwnContactData_forALetterOfAPractitioner() throws Exception {
            prefers("202", "rxAddress", "9 Side Rd");
            prefers("202", "rxCity", "Otherville");
            prefers("202", "faxnumber", "555-0299");

            var rows = directory.execute(fixture.reading(), Map.of("kinds", List.of("provider"))).rows();

            assertThat(rows).extracting(row -> row.get("name")).containsExactly("Dr. Dee FAKE-Doctor", "Dr. Nia FAKE-Nurse");
            assertThat(rows.getFirst()).containsEntry("address", "9 Side Rd").containsEntry("city", "Otherville").doesNotContainKeys("province", "postal")
                    .containsEntry("phone", "555-0202").containsEntry("fax", "555-0299");
            assertThat(rows.getLast()).containsEntry("address", "1 Main St").containsEntry("phone", "555-0100").containsEntry("fax", "555-0101");
        }

        @Test
        void shouldOfferPrograms_withTheClinicForMissingParts() throws Exception {
            var program = new Program();
            program.setId(7);
            program.setName("FAKE Rehab");
            program.setPhone("555-0707");
            when(programs.getAllActivePrograms()).thenReturn(List.of(program));

            var input = Map.<String, Object>of("kinds", List.of("program"));
            assertThat(directory.execute(fixture.reading(), input).rows()).as("without the site setting").isEmpty();
            var site = CarlosProperties.getInstance();
            site.setProperty("consultation_program_letterhead_enabled", "true");
            try {
                assertThat(directory.execute(fixture.reading(), input).rows()).containsExactly(Map.of("code", "prog_7", "kind", "program",
                        "name", "FAKE Rehab", "address", "1 Main St  Faketown   ON  K0K0K0", "fullAddress", "1 Main St  Faketown   ON  K0K0K0",
                        "phone", "555-0707", "fax", "555-0101"));
            } finally {
                site.remove("consultation_program_letterhead_enabled");
            }
        }
    }
}
