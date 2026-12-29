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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbNoiCodeDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbBpCode;
import io.github.carlos_emr.carlos.billing.CA.BC.model.WcbNoiCode;
import io.github.carlos_emr.carlos.billing.CA.dao.WcbBpCodeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.FrmLabReqPreSet;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@DisplayName("Code, preset and care team operations")
class LookupOperationsTest {
    private final OperationFixture fixture = new OperationFixture();

    @Nested
    @DisplayName("Codes")
    class Codes {
        private final Icd9Dao icd9 = mock(Icd9Dao.class);
        private final DiagnosticCodeDao diagnoses = mock(DiagnosticCodeDao.class);
        private final BillingServiceDao fees = mock(BillingServiceDao.class);
        private final WcbBpCodeDao bodyParts = mock(WcbBpCodeDao.class);
        private final WcbNoiCodeDao injuries = mock(WcbNoiCodeDao.class);
        private final BillingBCDao sides = mock(BillingBCDao.class);
        private final FormOperation search = new CodeSearchOperation(fixture.security, icd9, diagnoses, fees, bodyParts, injuries, sides);
        private final String region = CarlosProperties.getInstance().getProperty("billregion", "").strip().toUpperCase(java.util.Locale.ROOT);

        private static Icd9 icd9(String code, String description) {
            var one = new Icd9();
            one.setIcd9(code);
            one.setDescription(description);
            return one;
        }

        private DiagnosticCode diagnosis(String code, String description, String province) {
            var one = new DiagnosticCode();
            one.setDiagnosticCode(code);
            one.setDescription(description);
            one.setRegion(province);
            one.setStatus("A");
            return one;
        }

        @Test
        void shouldPutTheExactCodeFirst_andSayWhenThereAreMore() throws Exception {
            when(icd9.searchCode("250")).thenReturn(List.of(icd9("2500", "FAKE diabetes a"), icd9("2501", "FAKE diabetes b"), icd9("250", "FAKE diabetes")));

            assertThat(search.execute(fixture.reading(), Map.of("system", "icd9", "query", " 250% ")).rows())
                    .containsExactly(Map.of("code", "250", "description", "FAKE diabetes"), Map.of("code", "2500", "description", "FAKE diabetes a"),
                            Map.of("code", "2501", "description", "FAKE diabetes b"));
            assertThat(search.execute(fixture.reading(), Map.of("system", "icd9", "query", "250", "limit", new BigDecimal(1))).rows())
                    .containsExactly(Map.of("code", "250", "description", "FAKE diabetes", "more", true));
        }

        @Test
        void shouldDescribeOneStoredCode_whenExact() throws Exception {
            when(icd9.getIcd9Code("401")).thenReturn(List.of(icd9("401", "FAKE pressure"), icd9("4010", "FAKE other")));

            assertThat(search.execute(fixture.reading(), Map.of("system", "icd9", "query", "401", "exact", true)).rows())
                    .containsExactly(Map.of("code", "401", "description", "FAKE pressure"));
            verify(icd9, never()).searchCode(anyString());
        }

        @Test
        void shouldKeepToDiagnosesOfTheProvince() throws Exception {
            when(diagnoses.search("cough")).thenReturn(List.of(diagnosis("786", "FAKE cough", region), diagnosis("787", "FAKE cough", "XX")));
            assertThat(search.execute(fixture.reading(), Map.of("system", "diagnosis", "query", "cough")).rows()).extracting(row -> row.get("code")).containsExactly("786");
        }

        @Test
        void shouldNotOfferInactiveCode_butNameAStoredOne() throws Exception {
            var inactive = diagnosis("785", "FAKE cough, old", region);
            inactive.setStatus("D");
            var unknown = diagnosis("784", "FAKE cough, older", region);
            unknown.setStatus(null);
            when(diagnoses.search("cough")).thenReturn(List.of(unknown, inactive, diagnosis("786", "FAKE cough", region)));
            when(diagnoses.findByDiagnosticCodeAndRegion("785", region)).thenReturn(List.of(inactive));

            // With the limit first, the inactive codes would hide the active one.
            assertThat(search.execute(fixture.reading(), Map.of("system", "diagnosis", "query", "cough", "limit", BigDecimal.ONE)).rows())
                    .containsExactly(Map.of("code", "786", "description", "FAKE cough"));
            assertThat(search.execute(fixture.reading(), Map.of("system", "diagnosis", "query", "785", "exact", true)).rows())
                    .containsExactly(Map.of("code", "785", "description", "FAKE cough, old", "inactive", true));
        }

        @Test
        void shouldFindFeesOfToday_byCodeOrWords() throws Exception {
            var visit = new BillingService();
            visit.setServiceCode("A007A");
            visit.setDescription("FAKE visit");
            when(fees.search(eq("%A00%"), eq(region), eq(Row.stored(OperationFixture.TODAY)))).thenReturn(List.of(visit));
            when(fees.search(eq("A00%"), eq(region), any())).thenReturn(List.of(visit));

            assertThat(search.execute(fixture.reading(), Map.of("system", "fee", "query", "A00")).rows()).containsExactly(Map.of("code", "A007A", "description", "FAKE visit"));
        }

        @Test
        void shouldNameGroupAndNote_ofAnInjuryCode() throws Exception {
            var burn = new WcbNoiCode();
            ReflectionTestUtils.setField(burn, "code", "05100");
            ReflectionTestUtils.setField(burn, "level1", "FAKE Trauma");
            ReflectionTestUtils.setField(burn, "level2", "FAKE Burns");
            ReflectionTestUtils.setField(burn, "level3", "FAKE Heat burn");
            ReflectionTestUtils.setField(burn, "usagenote", "FAKE note".getBytes(StandardCharsets.UTF_8));
            // As the search windows of CARLOS and OSCAR 19: "Heat burn" does not begin with the word.
            when(injuries.findByCodeOrLevel("%burn%")).thenReturn(List.of(burn));
            var nail = new WcbBpCode();
            ReflectionTestUtils.setField(nail, "code", "34000");
            ReflectionTestUtils.setField(nail, "level3", "FAKE FINGER, FINGERNAIL");
            when(bodyParts.findByCodeOrAnyLevel("%nail%")).thenReturn(List.of(nail));
            when(bodyParts.findByCodeOrAnyLevel("34000")).thenReturn(List.of(nail));
            for (var input : List.of(Map.<String, Object>of("system", "bodyPart", "query", "nail"), Map.<String, Object>of("system", "bodyPart", "query", "34000", "exact", true))) {
                assertThat(search.execute(fixture.reading(), input).rows()).containsExactly(Map.of("code", "34000", "description", "FAKE FINGER, FINGERNAIL"));
            }
            when(sides.findInjuryLocations()).thenReturn(List.of(new Object[] {"L", "Left"}, new Object[] {"R", "Right"}));

            assertThat(search.execute(fixture.reading(), Map.of("system", "natureOfInjury", "query", "burn")).rows()).containsExactly(
                    Map.of("code", "05100", "description", "FAKE Heat burn", "group", "FAKE Trauma / FAKE Burns", "note", "FAKE note"));
            assertThat(search.execute(fixture.reading(), Map.of("system", "injurySide")).rows()).extracting(row -> row.get("description")).containsExactly("Left", "Right");
            assertThat(search.execute(fixture.reading(), Map.of("system", "injurySide", "query", "r")).rows()).containsExactly(Map.of("code", "R", "description", "Right"));
        }

        /** Roles with the right of billing alone fill in the claim report, but no other form. */
        @ParameterizedTest
        @CsvSource({"_billing, _billing, OK", "_billing, _form, DENIED", "_form, _form, OK", "_form, _billing, DENIED"})
        void shouldSearch_withTheRightOfTheOpenForm(String held, String opens, OperationResult.State state) throws Exception {
            fixture.allowOnly(held);
            var nail = new WcbBpCode();
            ReflectionTestUtils.setField(nail, "code", "34000");
            ReflectionTestUtils.setField(nail, "level3", "FAKE FINGERNAIL");
            when(bodyParts.findByCodeOrAnyLevel("%nail%")).thenReturn(List.of(nail));
            when(diagnoses.search("cough")).thenReturn(List.of(diagnosis("786", "FAKE cough", region)));

            for (var input : List.of(Map.<String, Object>of("system", "bodyPart", "query", "nail"), Map.<String, Object>of("system", "diagnosis", "query", "cough"))) {
                var found = search.execute(fixture.reading(opens), input);
                assertThat(found.state()).isEqualTo(state);
                assertThat(found.rows()).hasSize(state == OperationResult.State.OK ? 1 : 0);
            }
        }

        @ParameterizedTest
        @CsvSource({"icd9, a", "fee, %", "diagnosis, _%"})
        void shouldSearchNothing_forTooShortWords(String system, String query) throws Exception {
            assertThat(search.execute(fixture.reading(), Map.of("system", system, "query", query)).rows()).isEmpty();
            verifyNoInteractions(icd9, diagnoses, fees);
        }
    }

    @Nested
    @DisplayName("Presets")
    class Presets {
        private final FrmLabReqPreSetDao presets = mock(FrmLabReqPreSetDao.class);
        private final FormOperation operation = new PresetAnswersOperation(fixture.security, presets);

        private static FrmLabReqPreSet preset(String name, String value) {
            var one = new FrmLabReqPreSet();
            ReflectionTestUtils.setField(one, "propertyName", name);
            ReflectionTestUtils.setField(one, "propertyValue", value);
            return one;
        }

        @Test
        void shouldTickTests_ofAYearlyCheckUp() throws Exception {
            when(presets.findActiveByLabType("ANNUAL")).thenReturn(List.of(preset("b_glucose", "checked='checked'"), preset("b_tsh", "off"), preset("diagnosis", " FAKE check-up ")));

            assertThat(operation.execute(fixture.reading(), Map.of("name", "ANNUAL")).rows()).containsExactly(
                    Map.of("question", "b_glucose", "value", "checked='checked'", "checked", true), Map.of("question", "b_tsh", "value", "off", "checked", false),
                    Map.of("question", "diagnosis", "value", "FAKE check-up"));
        }

        /** The rows of one question, as different people of the clinic have written them. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "none", value = {"checked/checked=\"checked\"/on|true|none", "off/0/|false|none", "checked/off|none|conflict", "checked/yes|none|conflict"})
        void shouldCompareWhatTheRowsMean_beforeItReportsAContradiction(String values, Boolean checked, String issue) throws Exception {
            var rows = List.of(values.split("/", -1)).stream().map(value -> preset("b_glucose", value)).toList();
            when(presets.findActiveByLabType("OWN")).thenReturn(rows);

            assertThat(operation.execute(fixture.reading(), Map.of("name", "OWN")).rows()).singleElement().satisfies(row -> {
                assertThat(row.get("checked")).isEqualTo(checked);
                assertThat(row.get("issue")).isEqualTo(issue);
                assertThat(row.containsKey("value")).isEqualTo(issue == null);
            });
        }

        @Test
        void shouldChooseNeitherValue_whenAnExercisePlanContradictsItself() throws Exception {
            when(presets.findActiveByLabType("KNEE")).thenReturn(List.of(preset("repeats", "15"), preset("repeats", "10, slowly\nthen 12"), preset("repeats", "15")));
            assertThat(operation.execute(fixture.reading(), Map.of("name", "KNEE")).rows()).containsExactly(Map.of("question", "repeats", "issue", "conflict", "values", List.of("15", "10, slowly\nthen 12")));
            assertThat(operation.execute(fixture.reading(), Map.of("name", "NONE")).rows()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Care team")
    class CareTeam {
        private final DemographicContactDao team = mock(DemographicContactDao.class);
        private final ContactSpecialtyDao roles = mock(ContactSpecialtyDao.class);
        private final ProviderDao providers = mock(ProviderDao.class);
        private final ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        private final ProfessionalContactDao contacts = mock(ProfessionalContactDao.class);
        private final DemographicCustDao notes = mock(DemographicCustDao.class);
        private final FormOperation member = new CareTeamOperation(fixture.security, team, roles, providers, specialists, contacts, notes);

        private static DemographicContact member(int id, int type, String person, String role) {
            var one = new DemographicContact();
            ReflectionTestUtils.setField(one, "id", id);
            one.setType(type);
            one.setContactId(person);
            one.setRole(role);
            return one;
        }

        private void team(DemographicContact... members) {
            when(team.findByDemographicNoAndCategory(OperationFixture.PATIENT, DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(List.of(members));
        }

        private void note(String text) {
            var note = new DemographicCust();
            note.setNotes(text);
            when(notes.findAllByDemographicNumber(OperationFixture.PATIENT)).thenReturn(List.of(note));
        }

        @Test
        void shouldReadEachKindOfMember_fromItsOwnDirectory() throws Exception {
            var specialty = new ContactSpecialty();
            ReflectionTestUtils.setField(specialty, "id", 4);
            specialty.setSpecialty("Family Physician");
            when(roles.findAll()).thenReturn(List.of(specialty));
            team(member(1, DemographicContact.TYPE_PROVIDER, "7", "4"), member(2, DemographicContact.TYPE_PROFESSIONALSPECIALIST, "7", "family physician"),
                    member(3, DemographicContact.TYPE_CONTACT, "7", "4"), member(4, DemographicContact.TYPE_CONTACT, "8", "Dentist"));
            var provider = OperationFixture.provider("7", "FAKE-Provider", "Pam", null);
            var specialist = new ProfessionalSpecialist();
            specialist.setLastName("FAKE-Specialist");
            specialist.setFirstName("Sam");
            var contact = new ProfessionalContact();
            contact.setLastName("FAKE-Contact");
            contact.setFirstName("Cat");
            when(providers.getProvider("7")).thenReturn(provider);
            when(specialists.find(Integer.valueOf(7))).thenReturn(specialist);
            when(contacts.find(Integer.valueOf(7))).thenReturn(contact);

            assertThat(member.execute(fixture.reading(), Map.of("role", "Family physician")).rows()).extracting(row -> row.get("name"))
                    .containsExactly("FAKE-Contact, Cat", "FAKE-Specialist, Sam", "FAKE-Provider, Pam");
            assertThat(member.execute(fixture.reading(), Map.of("role", "Podiatrist")).rows()).isEmpty();
        }

        /** The original page looks up the number of a CARLOS provider among the external contacts. */
        @Test
        void shouldNotTakeExternalContact_withTheNumberOfAProvider() throws Exception {
            team(member(1, DemographicContact.TYPE_PROVIDER, "7", "Family Physician"));
            var provider = OperationFixture.provider("7", "FAKE-Provider", "Pam", null);
            provider.setWorkPhone("555-0107");
            provider.setComments("<xml_p_fax>555-0108</xml_p_fax>");
            var contact = new ProfessionalContact();
            contact.setLastName("FAKE-Contact");
            contact.setWorkPhone("555-0199");
            when(providers.getProvider("7")).thenReturn(provider);
            when(contacts.find(Integer.valueOf(7))).thenReturn(contact);

            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician")).rows())
                    .containsExactly(Map.of("name", "FAKE-Provider, Pam", "phone", "555-0107", "fax", "555-0108", "source", "team"));
            verifyNoInteractions(contacts);
        }

        @Test
        void shouldReadNumberOfProvider_asText() throws Exception {
            team(member(1, DemographicContact.TYPE_PROVIDER, "007", "Family Physician"));
            var seven = OperationFixture.provider("7", "FAKE-Seven", "Sue", null);
            var padded = OperationFixture.provider("007", "FAKE-Padded", "Pat", null);
            when(providers.getProvider("7")).thenReturn(seven);
            when(providers.getProvider("007")).thenReturn(padded);

            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician")).rows()).extracting(row -> row.get("name")).containsExactly("FAKE-Padded, Pat");
        }

        @Test
        void shouldNameNobody_whenThePersonIsNotFound() throws Exception {
            team(member(1, DemographicContact.TYPE_PROVIDER, "404", "Family Physician"), member(2, DemographicContact.TYPE_PROVIDER, "gone", "Family Physician"),
                    member(3, DemographicContact.TYPE_CONTACT, "404", "Family Physician"), member(4, DemographicContact.TYPE_PROFESSIONALSPECIALIST, "404", "Family Physician"),
                    member(5, DemographicContact.TYPE_PROVIDER, null, "Family Physician"));

            var result = member.execute(fixture.reading(), Map.of("role", "family physician"));
            assertThat(result.state()).isEqualTo(OperationResult.State.OK);
            assertThat(result.rows()).isEmpty();
        }

        @Test
        void shouldReadLabelsOfTheChartNote_whenTheTeamNamesNobody() throws Exception {
            team();
            note("<unotes>Family Physician: Dr. FAKE Note, P: 555-0142, F: , Pharmacy: FAKE Drugs</unotes>");

            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician", "noteName", "familyphysician", "notePhone", "p", "noteFax", "f")).rows())
                    .containsExactly(Map.of("name", "Dr. FAKE Note", "phone", "555-0142", "source", "note"));
            assertThat(member.execute(fixture.reading(), Map.of("role", "pharmacist", "noteName", "Pharmacy")).rows())
                    .containsExactly(Map.of("name", "FAKE Drugs", "source", "note"));
        }

        /** The numbers of somebody else are worse than none. */
        @ParameterizedTest
        @CsvSource(delimiter = '|', nullValues = "none", value = {
                "Family Physician: Dr. FAKE A, P: 1, F: 2;Pharmacy: FAKE Drugs, P: 3, F: 4 | Dr. FAKE A | 1 | 2",
                "Pharmacy: FAKE Drugs, P: 3, F: 4;Family Physician: Dr. FAKE A | Dr. FAKE A | none | none",
                "Family Physician: Dr. FAKE A, P: 1, Pharmacy: FAKE Drugs, P: 3, F: 4 | Dr. FAKE A | 1 | none",
                "Family Physician: Dr. FAKE A;P: 3, F: 4 | Dr. FAKE A | none | none",
                "Family Physician: Dr. FAKE A, P: 1, F: 2;Family Physician: Dr. FAKE B, F: 5 | Dr. FAKE B | none | 5",
                "Family Physician: Dr. FAKE A, new in May, F: 2, P: 1 | Dr. FAKE A | 1 | 2",
                "Pharmacy: FAKE Drugs, P: 3, F: 4 | none | none | none",
                "Family Physician: , P: 3, F: 4 | none | none | none"})
        void shouldGiveNumbers_ofTheNamedPersonOnly(String lines, String name, String phone, String fax) throws Exception {
            team();
            note("<unotes>" + lines.replace(";", "\r\n") + "</unotes>");
            var expected = new HashMap<String, Object>();
            if (name != null) expected.putAll(Map.of("name", name, "source", "note"));
            if (phone != null) expected.put("phone", phone);
            if (fax != null) expected.put("fax", fax);
            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician", "noteName", "familyphysician", "notePhone", "p", "noteFax", "f")).rows())
                    .isEqualTo(expected.isEmpty() ? List.of() : List.of(expected));
        }

        @Test
        void shouldNotReadTheNote_unlessThePackageNamesALabel() throws Exception {
            team();
            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician")).rows()).isEmpty();
            fixture.deny("_demographic", "r");
            assertThat(member.execute(fixture.reading(), Map.of("role", "family physician", "noteName", "x")).state()).isEqualTo(OperationResult.State.DENIED);
            verifyNoInteractions(notes);
        }
    }

    @Test
    void shouldHandTextToTheOpenNote_onlyWhenAFormIsSaved() throws Exception {
        var append = new EncounterAppendOperation(fixture.security);
        assertThat(fixture.write(append, Map.of("text", "FAKE growth chart done\nBMI 21")).rows()).containsExactly(Map.of("text", "FAKE growth chart done\nBMI 21"));
        assertThat(fixture.write(append, Map.of("text", "FAKE vascular visit")).rows()).containsExactly(Map.of("text", "FAKE vascular visit"));
        assertThatThrownBy(() -> append.execute(fixture.saved(), Map.of("text", "x"))).isInstanceOf(IllegalStateException.class);
        assertUnanswered(() -> fixture.write(append, Map.of("text", " ")), "text");
    }
}
