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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan;
import io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsLogicalProfile;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportFieldAssessmentDto.Outcome;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportFieldAssessmentDto.Presence;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportMappingReviewException;
import io.github.carlos_emr.carlos.demographic.cdsexport.validator.CdsExportXmlValidator;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsInputLimitsDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsRecordDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsFieldParser;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsXmlParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A chart with every value the demographic add and edit screens can write is exported, never
 * held: values with a CDS element map to it, the patient alert becomes an AlertsAndSpecialNeeds
 * occurrence and every other value travels exactly in the native demographic NewCategory record.
 */
@Tag("unit")
@Tag("cds-export")
class CdsExportDemographicSupportingMapperUnitTest {
    private static final String HASH = "a".repeat(64);
    private static final String ALERT = "Latex allergy\r\nUses a wheelchair  (call ahead)";
    private static final Set<CdsCategory> ALL =
            Set.of(
                    CdsCategory.DEMOGRAPHICS,
                    CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                    CdsCategory.NEW_CATEGORY);

    /** Every base-row column with no Demographics element, as the forms can write it. */
    static final Map<String, String> ANCILLARY = ancillary();

    /** Extension properties the Master Record form writes, populated. */
    static final Map<String, String> PROPERTIES = properties();

    @TempDir Path root;
    private Map<String, List<CdsExportCapturedTextRowDto>> rows;

    @BeforeEach
    void setup() {
        rows = new LinkedHashMap<>();
        for (String table :
                List.of(
                        "demographic",
                        "demographicExt",
                        "demographiccust",
                        "demographicArchive",
                        "provider",
                        "Contact",
                        "DemographicContact",
                        "pharmacyInfo",
                        "demographicPharmacy")) rows.put(table, new ArrayList<>());
        var values = new LinkedHashMap<String, String>();
        CdsExportDemographicRowDto.COLUMNS.forEach(column -> values.put(column, null));
        values.put("demographic_no", "27");
        values.putAll(
                Map.ofEntries(
                        Map.entry("title", "MS"),
                        Map.entry("first_name", "Élodie😀"),
                        Map.entry("last_name", "D’Arcy"),
                        Map.entry("middleNames", "Anne"),
                        Map.entry("year_of_birth", "2000"),
                        Map.entry("month_of_birth", "02"),
                        Map.entry("date_of_birth", "29"),
                        Map.entry("sex", "F"),
                        Map.entry("patient_status", "AC"),
                        Map.entry("patient_status_date", "2024-01-02"),
                        Map.entry("hin", "1234567890"),
                        Map.entry("ver", "AB"),
                        Map.entry("hc_type", "ON"),
                        Map.entry("hc_renew_date", "2030-02-03"),
                        Map.entry("chart_no", "C-17"),
                        Map.entry("address", "12 Main St"),
                        Map.entry("city", "Ottawa"),
                        Map.entry("province", "ON"),
                        Map.entry("postal", "K1A 0B1"),
                        Map.entry("residentialProvince", "ON"),
                        Map.entry("phone", "613-555-0101"),
                        Map.entry("phone2", "613-555-0102"),
                        Map.entry("email", "patient@example.org"),
                        Map.entry("official_lang", "English"),
                        Map.entry("spoken_lang", "English"),
                        Map.entry("sin", "046454286"),
                        Map.entry("date_joined", "2009-04-01"),
                        Map.entry("eff_date", "2024-01-15"),
                        Map.entry("lastUpdateUser", "999998"),
                        Map.entry("lastUpdateDate", "2024-01-15 10:11:12")));
        values.putAll(ANCILLARY);
        rows.get("demographic")
                .add(new CdsExportCapturedTextRowDto("demographic", "0000000027", values));
        long id = 0;
        for (var property : PROPERTIES.entrySet())
            rows.get("demographicExt")
                    .add(
                            CdsExportDemographicPhonesMapperUnitTest.property(
                                    ++id, property.getKey(), property.getValue()));
        custom("101", "102", "103", ALERT, true);
        rows.get("provider").add(provider("101", "Nora", "Nurse"));
        rows.get("provider").add(provider("102", "Rex", "Resident"));
    }

    private void custom(String nurse, String resident, String midwife, String alert, boolean alerts) {
        var values = new LinkedHashMap<String, String>();
        (alerts ? Plan.DEMOGRAPHIC_CUST : Plan.DEMOGRAPHIC_CUST_DEMOGRAPHICS)
                .columns()
                .forEach(column -> values.put(column, null));
        values.put("demographic_no", "27");
        values.put("content", "<unotes>Native note</unotes>");
        values.put("cust1", nurse);
        values.put("cust2", resident);
        values.put("cust4", midwife);
        if (alerts) values.put("cust3", alert);
        rows.get("demographiccust").clear();
        rows.get("demographiccust")
                .add(
                        new CdsExportCapturedTextRowDto(
                                "demographiccust",
                                CdsExportPatientTableSourceReader.key(27),
                                values));
    }

    static CdsExportCapturedTextRowDto provider(String id, String first, String last) {
        return new CdsExportCapturedTextRowDto(
                "provider",
                CdsExportPublicProviderSourceReader.key(id),
                Map.of(
                        "provider_no",
                        id,
                        "first_name",
                        first,
                        "last_name",
                        last,
                        "ohip_no",
                        "",
                        "practitionerNoType",
                        "",
                        "practitionerNo",
                        ""));
    }

    private void set(String column, String value) {
        var row = rows.get("demographic").getFirst();
        var values = new LinkedHashMap<>(row.fields());
        values.put(column, value);
        rows.get("demographic")
                .set(0, new CdsExportCapturedTextRowDto(row.table(), row.recordKey(), values));
    }

    private CdsExportNativeDemographicAssembler.Result assemble(Set<CdsCategory> categories)
            throws IOException {
        return new CdsExportNativeDemographicAssembler()
                .assemble(27, categories, HASH, rows, () -> {});
    }

    private CdsExportDemographicSupportingMapper.Rows supportingRows() {
        var custom = rows.get("demographiccust");
        var providers = new LinkedHashMap<String, CdsExportCapturedTextRowDto>();
        var references =
                CdsExportDemographicSupportingMapper.references(
                        rows.get("demographic").getFirst(),
                        custom.isEmpty() ? null : custom.getFirst());
        for (var provider : rows.get("provider"))
            if (references.contains(provider.fields().get("provider_no")))
                providers.put(provider.fields().get("provider_no"), provider);
        var related = new LinkedHashMap<String, List<CdsExportCapturedTextRowDto>>();
        for (String table : CdsExportDemographicSupportingMapper.Rows.RELATED)
            related.put(table, rows.get(table));
        return new CdsExportDemographicSupportingMapper.Rows(
                27,
                rows.get("demographic").getFirst(),
                custom.isEmpty() ? null : custom.getFirst(),
                rows.get("demographicExt"),
                providers,
                related);
    }

    private static CdsExportNativeFieldKeyDto key(String table, String recordKey, String column) {
        return new CdsExportNativeFieldKeyDto(table, recordKey, column);
    }

    @Test
    void shouldNeverHoldAChart_whenEveryFieldTheDemographicScreensWriteIsFilled() throws Exception {
        var result = assemble(ALL);
        assertThat(result.fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        for (String column : ANCILLARY.keySet())
            assertThat(result.fields().get(key("demographic", "0000000027", column)))
                    .isEqualTo(
                            new CdsExportFieldAssessmentDto(
                                    Presence.VALUE,
                                    Outcome.MAPPED,
                                    CdsExportDemographicSupportingMapper.DESTINATION,
                                    CdsExportDemographicSupportingMapper.CARRIED_RULE));
        String custom = CdsExportPatientTableSourceReader.key(27);
        for (String column : List.of("cust1", "cust2", "cust4"))
            assertThat(result.fields().get(key("demographiccust", custom, column)).destination())
                    .isEqualTo(CdsExportDemographicSupportingMapper.DESTINATION);
        assertThat(result.fields().get(key("demographiccust", custom, "cust3")).destination())
                .isEqualTo(CdsExportDemographicSupportingMapper.ALERT_DESTINATION);
        // The care-team providers' public rows are accounted for by the record that names them.
        assertThat(
                        result.fields()
                                .get(
                                        key(
                                                "provider",
                                                CdsExportPublicProviderSourceReader.key("101"),
                                                "last_name"))
                                .destination())
                .isEqualTo(CdsExportDemographicSupportingMapper.DESTINATION);
        for (var row : rows.get("demographicExt"))
            if (!Set.of("hPhoneExt", "demo_cell").contains(row.fields().get("key_val")))
                assertThat(result.fields().get(key(row.table(), row.recordKey(), "value")).destination())
                        .isEqualTo(CdsExportDemographicSupportingMapper.DESTINATION);
        // The record carries exactly the values the Demographics receipt sends to it.
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        var sent = new HashSet<CdsExportNativeFieldKeyDto>();
        result.fields()
                .forEach(
                        (field, decision) -> {
                            if (CdsExportDemographicSupportingMapper.carries(decision))
                                sent.add(field);
                        });
        assertThat(record.fields().keySet()).isEqualTo(sent);
    }

    @Test
    void shouldCarryEveryValueExactly_inAFixedOrderVersionedJsonRecord() throws Exception {
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        String content = CdsExportScreeningMapper.tokenSafe(record.json());
        assertThat(content).doesNotContain(" ", "\t", "\n", "\r");
        var decoded = JsonMapper.builder().build().readTree(content);
        assertThat(decoded.get("version").asInt()).isEqualTo(1);
        var names = new ArrayList<String>();
        decoded.fieldNames().forEachRemaining(names::add);
        assertThat(names)
                .containsExactly(
                        "version", "demographic", "roster", "careTeam", "properties", "related");
        var demographic = new LinkedHashMap<String, String>();
        decoded.get("demographic")
                .fields()
                .forEachRemaining(entry -> demographic.put(entry.getKey(), entry.getValue().textValue()));
        // The practice-administrative dates travel here too (they used to be not exported), and
        // so do the form's title code MS, written in the schema's spelling (Ms), the postal
        // code K1A 0B1, written without its display space, and the residential province the
        // form preselects, stored with no residential address.
        var expectedDemographic = new LinkedHashMap<String, String>();
        var base = rows.get("demographic").getFirst().fields();
        for (String column : CdsExportDemographicRowDto.COLUMNS)
            if (ANCILLARY.containsKey(column)
                    || Set.of("date_joined", "eff_date", "title", "postal", "residentialProvince")
                            .contains(column))
                expectedDemographic.put(column, base.get(column));
        assertThat(demographic).containsExactlyEntriesOf(expectedDemographic);
        assertThat(demographic).containsEntry("date_joined", "2009-04-01");
        assertThat(demographic).containsEntry("eff_date", "2024-01-15");
        var team = decoded.get("careTeam");
        assertThat(team).hasSize(3);
        assertThat(team.get(0).get("role").textValue()).isEqualTo("Nurse");
        assertThat(team.get(0).get("providerNo").textValue()).isEqualTo("101");
        assertThat(team.get(0).get("publicProvider").get("last_name").textValue()).isEqualTo("Nurse");
        assertThat(team.get(1).get("role").textValue()).isEqualTo("Resident");
        assertThat(team.get(1).get("publicProvider").get("first_name").textValue()).isEqualTo("Rex");
        // A number with no captured provider row still travels; no name is invented.
        assertThat(team.get(2).get("role").textValue()).isEqualTo("Midwife");
        assertThat(team.get(2).get("providerNo").textValue()).isEqualTo("103");
        assertThat(team.get(2).get("publicProvider").isNull()).isTrue();
        var carried = new LinkedHashMap<String, String>();
        decoded.get("properties")
                .forEach(entry -> carried.put(entry.get("key").textValue(), entry.get("value").textValue()));
        var expected = new LinkedHashMap<>(PROPERTIES);
        // The home extension and mobile number map to PhoneNumber; the rest travel here, among
        // them a work extension longer than the CDS five-character extension.
        expected.remove("hPhoneExt");
        expected.remove("demo_cell");
        assertThat(carried).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    void shouldAccountForCarriedValuesAsNotSelected_whenNewCategoryIsNotSelected() throws Exception {
        var result =
                assemble(Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.ALERTS_AND_SPECIAL_NEEDS));
        assertThat(result.fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW)
                .noneMatch(
                        field ->
                                CdsExportDemographicSupportingMapper.DESTINATION.equals(
                                        field.destination()));
        assertThat(result.fields().get(key("demographic", "0000000027", "pronoun")))
                .isEqualTo(
                        new CdsExportFieldAssessmentDto(
                                Presence.VALUE,
                                Outcome.OPERATIONAL,
                                "",
                                CdsExportDemographicSupportingMapper.NOT_SELECTED_RULE));
        assertThat(
                        result.fields()
                                .get(
                                        key(
                                                "provider",
                                                CdsExportPublicProviderSourceReader.key("102"),
                                                "first_name"))
                                .rule())
                .isEqualTo(CdsExportDemographicSupportingMapper.NOT_SELECTED_RULE);
    }

    @Test
    void shouldKeepNullAndEmptyDistinct_andCarryTheFormDefaults() throws Exception {
        set("alias", null);
        set("pref_name", "");
        set("newsletter", "Unknown");
        set("country_of_origin", "-1");
        set("family_doctor", "<rdohip></rdohip><rd></rd>");
        var result = assemble(ALL);
        assertThat(result.fields().get(key("demographic", "0000000027", "alias")))
                .extracting(CdsExportFieldAssessmentDto::presence, CdsExportFieldAssessmentDto::outcome)
                .containsExactly(Presence.SQL_NULL, Outcome.ABSENT);
        assertThat(result.fields().get(key("demographic", "0000000027", "pref_name")))
                .extracting(CdsExportFieldAssessmentDto::presence, CdsExportFieldAssessmentDto::outcome)
                .containsExactly(Presence.EMPTY, Outcome.ABSENT);
        // What the forms write when nobody chooses anything is what the chart stores: it was
        // OPERATIONAL and left out, and the receiving CARLOS lost it.
        for (String column : List.of("newsletter", "country_of_origin", "family_doctor"))
            assertThat(result.fields().get(key("demographic", "0000000027", column)))
                    .isEqualTo(
                            new CdsExportFieldAssessmentDto(
                                    Presence.VALUE,
                                    Outcome.MAPPED,
                                    CdsExportDemographicSupportingMapper.DESTINATION,
                                    CdsExportDemographicSupportingMapper.CARRIED_RULE));
        var json =
                JsonMapper.builder()
                        .build()
                        .readTree(CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {}).json());
        assertThat(json.get("demographic").has("alias")).isFalse();
        assertThat(json.get("demographic").has("pref_name")).isFalse();
        assertThat(json.get("demographic").get("newsletter").textValue()).isEqualTo("Unknown");
        assertThat(json.get("demographic").get("country_of_origin").textValue()).isEqualTo("-1");
        assertThat(json.get("demographic").get("family_doctor").textValue())
                .isEqualTo("<rdohip></rdohip><rd></rd>");
    }

    @Test
    void shouldCarryTheFormDefaults_forAPatientWithNothingElseToCarry() throws Exception {
        for (String column : ANCILLARY.keySet()) set(column, null);
        // A title already in the schema's spelling, and a postal code without a display space, are
        // written as stored, not carried.
        set("title", "Ms");
        set("postal", "K1A0B1");
        set("date_joined", null);
        set("eff_date", null);
        set("newsletter", "Unknown");
        set("country_of_origin", "-1");
        rows.get("demographicExt").clear();
        rows.get("demographicExt")
                .add(CdsExportDemographicPhonesMapperUnitTest.property(1, "rxInteractionWarningLevel", "0"));
        rows.get("demographicExt").add(CdsExportDemographicPhonesMapperUnitTest.property(2, "ethnicity", ""));
        custom(null, "", null, null, true);
        // No care-team column names a provider, so none is in the demographic provider slice.
        rows.put("provider", new ArrayList<>());
        // The forms' defaults (newsletter "Unknown", country of origin "-1", the residential
        // province preselected without an address, the warning level "0") are what the chart
        // stores, so they travel; an empty extension row states nothing and does not.
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        assertThat(record).isNotNull();
        var json = JsonMapper.builder().build().readTree(record.json());
        assertThat(json.get("demographic").get("newsletter").textValue()).isEqualTo("Unknown");
        assertThat(json.get("demographic").get("country_of_origin").textValue()).isEqualTo("-1");
        assertThat(json.get("demographic").get("residentialProvince").textValue()).isEqualTo("ON");
        assertThat(json.get("properties")).hasSize(1);
        assertThat(json.get("properties").get(0).get("key").textValue())
                .isEqualTo("rxInteractionWarningLevel");
        assertThat(json.get("properties").get(0).get("value").textValue()).isEqualTo("0");
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        // Without them nothing is carried and no record is written.
        set("newsletter", null);
        set("country_of_origin", null);
        set("residentialProvince", null);
        rows.get("demographicExt").removeFirst();
        assertThat(CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {})).isNull();
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW)
                .noneMatch(field -> field.outcome() == Outcome.MAPPED
                        && CdsExportDemographicSupportingMapper.DESTINATION.equals(field.destination()));
    }

    @Test
    void shouldCarryAValueNoXmlDocumentCanCarry_asItsJsonEscape() throws Exception {
        // Before: SUPPORTING_WIRE_TEXT_REQUIRES_REVIEW held the chart for a pasted U+FFFE.
        String typed = "she/her\ufffe";
        set("pronoun", typed);
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        assertThat(record.json()).doesNotContain("\ufffe");
        assertThat(
                        JsonMapper.builder()
                                .build()
                                .readTree(CdsExportScreeningMapper.tokenSafe(record.json()))
                                .get("demographic")
                                .get("pronoun")
                                .asText())
                .isEqualTo(typed);
    }

    @Test
    void shouldCarryThePatientNote_whenNoteAboutPatientCannotHoldIt() throws Exception {
        // Before: a master record note of 64,001 to 65,535 characters held the chart.
        custom("101", "102", "103", ALERT, true);
        String typed = "n".repeat(CdsExportPatientNoteMapper.NOTE_LENGTH + 1);
        var values = new LinkedHashMap<>(rows.get("demographiccust").getFirst().fields());
        values.put("content", "<unotes>" + typed + "</unotes>");
        rows.get("demographiccust")
                .set(
                        0,
                        new CdsExportCapturedTextRowDto(
                                "demographiccust", CdsExportPatientTableSourceReader.key(27), values));
        var result = assemble(ALL);
        var content = key("demographiccust", CdsExportPatientTableSourceReader.key(27), "content");
        assertThat(result.fields().get(content).outcome()).isEqualTo(Outcome.MAPPED);
        // NoteAboutPatient holds the note's shortened form; the record holds the whole column.
        assertThat(result.fields().get(content).destination())
                .isEqualTo("NoteAboutPatient," + CdsExportDemographicSupportingMapper.DESTINATION);
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        assertThat(record.fields()).containsKey(content);
        // The exact stored column, frame included.
        assertThat(
                        JsonMapper.builder()
                                .build()
                                .readTree(CdsExportScreeningMapper.tokenSafe(record.json()))
                                .get("note")
                                .get("content")
                                .asText())
                .isEqualTo("<unotes>" + typed + "</unotes>");
        // A note the element holds exactly is not repeated in the record.
        custom("101", "102", "103", ALERT, true);
        assertThat(CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {}).json())
                .doesNotContain("\"note\"");
    }

    @Test
    void shouldExportAnAlertHoldingACharacterXmlCannotCarry_withItsExactTextInTheResidual()
            throws Exception {
        // A control character pasted into the Alert box held the chart
        // (CDS_EXPORT_PATIENT_ALERT_WIRE_TEXT_REQUIRES_REVIEW). The element now shows U+FFFD in
        // its place and the stored text is exact in the occurrence's own residual.
        custom("101", "102", "103", "bell\u0007", true);
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        var alert = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
        assertThat(alert.element()).isEqualTo("bell\uFFFD");
        assertThat(alert.exact()).isFalse();
        assertThat(
                        CdsExportPatientAlertMapper.fields(alert).values().stream()
                                .map(field -> field.outcome() + " " + field.destination())
                                .toList())
                .contains(
                        "MAPPED AlertsAndSpecialNeeds/AlertDescription;AlertsAndSpecialNeeds/ResidualInfo");
        String xml =
                new String(
                        CdsExportNativeHistoryMapperUnitTest.render(
                                CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                writer -> CdsExportPatientAlertMapper.write(alert, writer)),
                        java.nio.charset.StandardCharsets.UTF_8);
        assertThat(xml)
                .containsSubsequence(
                        "<cdsd:Name>CARLOS.PatientAlert.v1</cdsd:Name>",
                        "{\"version\":1,\"alert\":\"bell\\u0007\"}",
                        "<AlertDescription>bell\uFFFD</AlertDescription>");
        // An alert the element holds exactly has no residual.
        custom("101", "102", "103", ALERT, true);
        var exact = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
        assertThat(exact.exact()).isTrue();
        assertThat(
                        new String(
                                CdsExportNativeHistoryMapperUnitTest.render(
                                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                        writer -> CdsExportPatientAlertMapper.write(exact, writer)),
                                java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain("ResidualInfo");
        // Not selected: the alert column is not captured and there is no occurrence.
        custom("101", "102", "103", null, false);
        assertThat(CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst()))
                .isNull();
        assertThat(assemble(Set.of(CdsCategory.DEMOGRAPHICS)).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
    }

    @Test
    void shouldExportAnAlertLongerThanTheElement_withoutAlertDescriptionAndWithItsWholeTextInTheResidual()
            throws Exception {
        // The alert column holds up to 16,383 characters; AlertDescription (text1K) holds 1,000. An alert of exactly
        // 1,000 characters is exact in the element with no residual; one more leaves the element out and travels
        // whole in ResidualInfo, up to the column's own limit.
        String atTheLimit = "FAKE alert ".repeat(90) + "0123456789";
        assertThat(atTheLimit.length()).isEqualTo(1000);
        custom("101", "102", "103", atTheLimit, true);
        var exact = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
        assertThat(exact.exact()).isTrue();
        assertThat(
                        new String(
                                CdsExportNativeHistoryMapperUnitTest.render(
                                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                        writer -> CdsExportPatientAlertMapper.write(exact, writer)),
                                java.nio.charset.StandardCharsets.UTF_8))
                .contains("<AlertDescription>")
                .doesNotContain("ResidualInfo");
        for (int length : new int[] {1001, 1500, 16383}) {
            String longAlert = ("FAKE alert " + "x".repeat(length)).substring(0, length);
            custom("101", "102", "103", longAlert, true);
            assertThat(assemble(ALL).fields().values())
                    .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
            var alert = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
            assertThat(alert.element()).as("length %d", length).isNull();
            assertThat(alert.exact()).isFalse();
            assertThat(
                            CdsExportPatientAlertMapper.fields(alert).values().stream()
                                    .map(field -> field.outcome() + " " + field.destination())
                                    .toList())
                    .contains(
                            "MAPPED AlertsAndSpecialNeeds/AlertDescription;AlertsAndSpecialNeeds/ResidualInfo");
            String xml =
                    new String(
                            CdsExportNativeHistoryMapperUnitTest.render(
                                    CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                    writer -> CdsExportPatientAlertMapper.write(alert, writer)),
                            java.nio.charset.StandardCharsets.UTF_8);
            assertThat(xml)
                    .as("length %d", length)
                    .containsSubsequence(
                            "<cdsd:Name>CARLOS.PatientAlert.v1</cdsd:Name>",
                            // The residual JSON writes each space as \\u0020 so XML keeps white space exactly.
                            "{\"version\":1,\"alert\":\"" + longAlert.replace(" ", "\\u0020") + "\"}")
                    .doesNotContain("<AlertDescription>");
        }
    }

    @Test
    void shouldCarryAMultibyteAlertAtTheColumnLimit_wholeThroughTheResidual() throws Exception {
        // 16,383 characters of one, two, three and four bytes in UTF-8 (the column limit counts characters, and
        // a supplementary character is one): a surrogate pair must never be split by the element's length rule
        // or by the carrier, and the carrier decodes back to exactly the stored text.
        String unit = "a\u00e9\u6f22\ud83d\ude00";
        StringBuilder built = new StringBuilder();
        int characters = 0;
        while (characters < 16383) {
            int next = unit.codePointAt(unit.offsetByCodePoints(0, characters % 4));
            built.appendCodePoint(next);
            characters++;
        }
        String alertText = built.toString();
        assertThat(alertText.codePointCount(0, alertText.length())).isEqualTo(16383);
        assertThat(alertText.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isLessThanOrEqualTo(65535);
        custom("101", "102", "103", alertText, true);
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        var alert = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
        assertThat(alert.element()).isNull();
        assertThat(alert.exact()).isFalse();
        String xml =
                new String(
                        CdsExportNativeHistoryMapperUnitTest.render(
                                CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                writer -> CdsExportPatientAlertMapper.write(alert, writer)),
                        java.nio.charset.StandardCharsets.UTF_8);
        assertThat(xml).contains("<cdsd:Name>CARLOS.PatientAlert.v1</cdsd:Name>").doesNotContain("<AlertDescription>");
        var carrier = java.util.regex.Pattern.compile("\\{\"version\":1,\"alert\":\"[^\"]*\"\\}").matcher(xml);
        assertThat(carrier.find()).isTrue();
        assertThat(
                        io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract
                                .decodePatientAlert(carrier.group()))
                .isEqualTo(alertText);
    }

    @Test
    void shouldRoundTripEveryCarriedValue_throughThePinnedSchemaAndTheCarlosImporter()
            throws Exception {
        var result = assemble(ALL);
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        var alert = CdsExportPatientAlertMapper.map(27, rows.get("demographiccust").getFirst());
        var wire = new ByteArrayOutputStream();
        new CdsExportXmlComposer()
                .compose(
                        wire,
                        HASH,
                        HASH,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ALL,
                        List.of(
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.DEMOGRAPHICS, HASH),
                                                xml ->
                                                        new CdsExportDemographicXmlWriter()
                                                                .writeWithRelated(
                                                                        result.demographic(),
                                                                        result.pharmacy(),
                                                                        result.contacts(),
                                                                        result.professional(),
                                                                        "C27",
                                                                        xml)),
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH,
                                                        CdsCategory.ALERTS_AND_SPECIAL_NEEDS,
                                                        HASH),
                                                xml -> CdsExportPatientAlertMapper.write(alert, xml)),
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.NEW_CATEGORY, HASH),
                                                xml ->
                                                        CdsExportDemographicSupportingMapper.write(
                                                                record.json(), xml)))
                                .iterator(),
                        ignored -> {},
                        1L << 20,
                        () -> {});
        new CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(wire.toByteArray()),
                        "C27",
                        ALL,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ignored -> {},
                        () -> {});
        Path directory = Files.createTempDirectory(root, "roundtrip-");
        var records = new ArrayList<CdsRecordDto>();
        new CdsXmlParser()
                .parse(
                        Files.write(directory.resolve("patient.xml"), wire.toByteArray()),
                        directory.resolve("parsed"),
                        CdsInputLimitsDto.defaults(),
                        () -> false,
                        records::add);
        var alerts = text(section(records, "AlertsAndSpecialNeeds"));
        // The CARLOS importer files AlertDescription as the alert's Reminders note text.
        assertThat(alerts).containsEntry("AlertDescription[1]", ALERT);
        var supporting = text(section(records, "NewCategory"));
        assertThat(supporting)
                .containsEntry("CategoryName[1]", CdsExportDemographicSupportingMapper.CATEGORY_NAME)
                .containsEntry(
                        "ResidualInfo[1]/DataElement[1]/Name[1]",
                        CdsExportDemographicSupportingMapper.ELEMENT_NAME);
        // The importer keeps the record as source fields; the decoded JSON is the exact record.
        String content = supporting.get("ResidualInfo[1]/DataElement[1]/Content[1]");
        assertThat(JsonMapper.builder().build().readTree(content))
                .isEqualTo(JsonMapper.builder().build().readTree(record.json()));
        var demographics = text(section(records, "Demographics"));
        assertThat(demographics)
                .containsEntry("PhoneNumber[1]/extension[1]", "1234")
                .containsEntry("NoteAboutPatient[1]", "Native note");
    }

    @Test
    void shouldNeverHoldAChart_withOrdinaryRosterWireTextPharmacyAndContactValues()
            throws Exception {
        // Values the demographic, pharmacy and contact screens accept that no CDS element can
        // hold as typed: fee-for-service roster, intersex, "Other" official language, an "OT"
        // province, an untrimmed address, a "+" e-mail, a SIN with spaces, a second pharmacy with
        // Phone 2, and an inactive contact with an address.
        set("roster_status", "FS");
        set("sex", "X");
        set("official_lang", "Other");
        set("province", "OT");
        set("address", "12  Main St ");
        set("postal", "K1A 0B1");
        set("email", "patient+clinic@example.org");
        set("sin", "046 454 286");
        rows.get("demographicPharmacy").add(CdsExportPharmacyMapperUnitTest.link(-1, 9));
        rows.get("demographicPharmacy")
                .add(
                        CdsExportPersonalContactMapperUnitTest.changed(
                                CdsExportPharmacyMapperUnitTest.link(-2, 10), "preferredOrder", "2"));
        rows.get("pharmacyInfo").add(CdsExportPharmacyMapperUnitTest.pharmacy(9));
        rows.get("pharmacyInfo")
                .add(
                        CdsExportPersonalContactMapperUnitTest.changed(
                                CdsExportPharmacyMapperUnitTest.pharmacy(10), "phone2", "613-555-0109"));
        rows.get("DemographicContact")
                .add(
                        CdsExportPersonalContactMapperUnitTest.changed(
                                CdsExportPersonalContactMapperUnitTest.association(-1, 9), "active", "0"));
        rows.get("Contact")
                .add(
                        CdsExportPersonalContactMapperUnitTest.changed(
                                CdsExportPersonalContactMapperUnitTest.changed(
                                        CdsExportPersonalContactMapperUnitTest.contact(9), "address", "1 Side Rd"),
                                "postal", "K1A 0B1"));
        rows.get("DemographicContact")
                .add(CdsExportProfessionalContactMapperUnitTest.association(-3, 10, "Family Doctor"));
        rows.get("Contact")
                .add(CdsExportProfessionalContactMapperUnitTest.changed(
                        CdsExportProfessionalContactMapperUnitTest.contact(10), "postal", "K2A 0B2"));
        var result = assemble(ALL);
        assertThat(result.fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
        assertThat(result.demographic().demographic().administrativeGender()).isEqualTo("O");
        assertThat(result.demographic().demographic().sin()).isEqualTo("046454286");
        assertThat(result.demographic().demographic().email()).isNull();
        assertThat(result.pharmacy().mapping().preferred()).isNotNull();
        var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
        var sent = new HashSet<CdsExportNativeFieldKeyDto>();
        result.fields()
                .forEach(
                        (field, decision) -> {
                            if (CdsExportDemographicSupportingMapper.carries(decision))
                                sent.add(field);
                        });
        assertThat(record.fields().keySet()).isEqualTo(sent);
        var json = JsonMapper.builder().build().readTree(record.json());
        for (var carried :
                Map.of(
                                "sex", "X",
                                "official_lang", "Other",
                                "province", "OT",
                                "address", "12  Main St ",
                                "email", "patient+clinic@example.org",
                                "sin", "046 454 286")
                        .entrySet())
            assertThat(json.get("demographic").get(carried.getKey()).textValue())
                    .isEqualTo(carried.getValue());
        assertThat(json.get("roster").get("roster_status").textValue()).isEqualTo("FS");
        // Contact addresses have no CDS element: both kinds retain the display separator in
        // the exact native carrier, including the physician whose name is projected separately.
        var contactPostal = new TreeMap<String, String>();
        json.get("related").forEach(row -> {
            if ("Contact".equals(row.get("table").textValue()))
                contactPostal.put(row.get("id").textValue(), row.get("fields").get("postal").textValue());
        });
        assertThat(contactPostal).containsExactlyInAnyOrderEntriesOf(Map.of("9", "K1A 0B1", "10", "K2A 0B2"));
        var related = new HashSet<String>();
        json.get("related")
                .forEach(
                        row ->
                                row.get("fields")
                                        .fieldNames()
                                        .forEachRemaining(
                                                column -> related.add(row.get("table").textValue() + "." + column)));
        assertThat(related)
                .contains(
                        "demographicPharmacy.preferredOrder",
                        "pharmacyInfo.name",
                        "pharmacyInfo.phone2",
                        "DemographicContact.active",
                        "Contact.address");
        // Schema-valid as written.
        var wire = new ByteArrayOutputStream();
        new CdsExportXmlComposer()
                .compose(
                        wire,
                        HASH,
                        HASH,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.NEW_CATEGORY),
                        List.of(
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.DEMOGRAPHICS, HASH),
                                                xml ->
                                                        new CdsExportDemographicXmlWriter()
                                                                .writeWithRelated(
                                                                        result.demographic(),
                                                                        result.pharmacy(),
                                                                        result.contacts(),
                                                                        result.professional(),
                                                                        "C27",
                                                                        xml)),
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.NEW_CATEGORY, HASH),
                                                xml ->
                                                        CdsExportDemographicSupportingMapper.write(
                                                                record.json(), xml)))
                                .iterator(),
                        ignored -> {},
                        1L << 20,
                        () -> {});
        new CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(wire.toByteArray()),
                        "C27",
                        Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.NEW_CATEGORY),
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ignored -> {},
                        () -> {});
    }

    /** A demographicPharmacy row as the preferred-pharmacy screen stores it (consent defaults to 1). */
    private static CdsExportCapturedTextRowDto storedLink(
            long id, long pharmacy, String status, String order, String added) {
        var fields = new TreeMap<String, String>();
        fields.put("id", Long.toString(id));
        fields.put("pharmacyID", Long.toString(pharmacy));
        fields.put("demographic_no", "27");
        fields.put("status", status);
        fields.put("addDate", added);
        fields.put("preferredOrder", order);
        fields.put("consentToContact", "1");
        return new CdsExportCapturedTextRowDto(
                "demographicPharmacy", CdsExportPatientTableSourceReader.key(id), fields);
    }

    /** A pharmacyInfo row as Manage Pharmacy stores it (PharmacyInfoDaoImpl.addPharmacy). */
    private static CdsExportCapturedTextRowDto storedPharmacy(long id, Map<String, String> typed) {
        var fields = new TreeMap<String, String>();
        fields.put("recordID", Long.toString(id));
        fields.put("name", "FAKE-C2 First Pharmacy");
        fields.put("address", "1 FAKE Pharmacy Way");
        fields.put("city", "Fixture City");
        fields.put("province", "ON");
        fields.put("postalCode", "K1A 0B1");
        fields.put("phone1", "613-555-0101");
        fields.put("phone2", "");
        fields.put("fax", "613-555-0102");
        fields.put("email", "");
        fields.put("notes", "");
        fields.put("addDate", "2026-10-05 08:10:30");
        fields.put("status", "1");
        fields.put("serviceLocationIdentifier", "");
        fields.put("uid", "0");
        fields.putAll(typed);
        return new CdsExportCapturedTextRowDto(
                "pharmacyInfo", CdsExportPatientTableSourceReader.key(id), fields);
    }

    /** The related rows of one census chart, replacing any earlier ones. */
    private void pharmacies(
            List<CdsExportCapturedTextRowDto> links, List<CdsExportCapturedTextRowDto> stores) {
        rows.get("demographicPharmacy").clear();
        rows.get("demographicPharmacy").addAll(links);
        rows.get("pharmacyInfo").clear();
        rows.get("pharmacyInfo").addAll(stores);
    }

    @Test
    void shouldExportTheCensusPharmacyCharts_fromTheRowsTheScreensStore() throws Exception {
        // Census charts FAKE-C2N-A05, A06 and A07 with their stored rows. A05: two preferred
        // pharmacies and a third removed (status 0). A06: Phone 2, Notes, a service location,
        // the province typed "Ontario", an e-mail and a name and address over 50 characters.
        // A07: the preferred pharmacy later deleted in Manage Pharmacy (pharmacy status 0).
        var charts =
                List.of(
                        List.of(
                                List.of(
                                        storedLink(47, 32, "1", "1", "2026-10-05 08:12:00"),
                                        storedLink(48, 33, "1", "2", "2026-10-05 08:12:30"),
                                        storedLink(49, 34, "0", "3", "2026-10-05 08:13:00")),
                                List.of(
                                        storedPharmacy(32, Map.of()),
                                        storedPharmacy(
                                                33, Map.of("name", "FAKE-C2 Second Pharmacy")),
                                        storedPharmacy(
                                                34, Map.of("name", "FAKE-C2 Removed Pharmacy")))),
                        List.of(
                                List.of(storedLink(50, 35, "1", "1", "2026-10-05 08:14:30")),
                                List.of(
                                        storedPharmacy(
                                                35,
                                                Map.of(
                                                        "name",
                                                        "FAKE-C2 Pharmacy With A Very Long Chain Store Name That Exceeds Fifty Characters",
                                                        "address",
                                                        "1000 FAKE Pharmacy Boulevard, Unit 12, Rear Entrance Off The Parking Lot",
                                                        "province",
                                                        "Ontario",
                                                        "phone2",
                                                        "613-555-0109",
                                                        "email",
                                                        "fake.pharmacy@example.invalid",
                                                        "notes",
                                                        "FAKE notes: delivers on Tuesdays",
                                                        "serviceLocationIdentifier",
                                                        "FAKE-SLI-0001")))),
                        List.of(
                                List.of(storedLink(51, 36, "1", "1", "2026-10-05 08:16:00")),
                                List.of(
                                        storedPharmacy(
                                                36,
                                                Map.of(
                                                        "name",
                                                        "FAKE-C2 Closed Pharmacy",
                                                        "status",
                                                        "0")))));
        var carried =
                List.of(
                        Set.of("demographicPharmacy.preferredOrder", "pharmacyInfo.name"),
                        Set.of(
                                "pharmacyInfo.name",
                                "pharmacyInfo.address",
                                "pharmacyInfo.province",
                                "pharmacyInfo.phone2",
                                "pharmacyInfo.notes",
                                "pharmacyInfo.serviceLocationIdentifier"),
                        Set.of("pharmacyInfo.status"));
        for (int chart = 0; chart < charts.size(); chart++) {
            pharmacies(charts.get(chart).get(0), charts.get(chart).get(1));
            var result = assemble(ALL);
            assertThat(result.fields().values())
                    .as("chart %d", chart)
                    .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
            var record = CdsExportDemographicSupportingMapper.map(supportingRows(), () -> {});
            var related = new HashSet<String>();
            JsonMapper.builder()
                    .build()
                    .readTree(record.json())
                    .get("related")
                    .forEach(
                            row ->
                                    row.get("fields")
                                            .fieldNames()
                                            .forEachRemaining(
                                                    column ->
                                                            related.add(
                                                                    row.get("table").textValue()
                                                                            + "."
                                                                            + column)));
            assertThat(related).as("chart %d", chart).containsAll(carried.get(chart));
            // A removed link and the pharmacy only it names are not in the chart.
            assertThat(record.json()).doesNotContain("FAKE-C2 Removed Pharmacy");
            assertThat(record.fields().keySet())
                    .noneMatch(
                            key ->
                                    key.table().equals("demographicPharmacy")
                                                    && key.recordKey()
                                                            .equals(
                                                                    CdsExportPatientTableSourceReader
                                                                            .key(49))
                                            || key.table().equals("pharmacyInfo")
                                                    && key.recordKey()
                                                            .equals(
                                                                    CdsExportPatientTableSourceReader
                                                                            .key(34)));
            validate(result, record);
        }
        // A07's deleted pharmacy is still what the chart shows, so it is the PreferredPharmacy.
        assertThat(assemble(ALL).pharmacy().mapping().preferred().name())
                .isEqualTo("FAKE-C2 Closed Pharmacy");
    }

    @Test
    void shouldCarryTheDanglingLinks_whenThePreferredPharmacyRowIsGone() throws Exception {
        // The census database after a cleanup script deleted every "FAKE-C2 %" pharmacy row:
        // A05's links remained, pointing at rows that no longer exist. No CARLOS screen does
        // this (Manage Pharmacy only marks a pharmacy deleted). It was a hold
        // (CDS_EXPORT_NATIVE_PHARMACY_LINK_DANGLING); the stored links are now carried.
        pharmacies(
                List.of(
                        storedLink(47, 32, "1", "1", "2026-10-05 08:12:00"),
                        storedLink(48, 33, "1", "2", "2026-10-05 08:12:30"),
                        storedLink(49, 34, "0", "3", "2026-10-05 08:13:00")),
                List.of());
        for (var selected :
                List.of(ALL, Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.ALERTS_AND_SPECIAL_NEEDS))) {
            var result = assemble(selected);
            assertThat(result.fields().values())
                    .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
            assertThat(result.pharmacy().mapping().preferred()).isNull();
        }
        // A removed link is not in the chart, whether or not its pharmacy row still exists.
        pharmacies(List.of(storedLink(49, 34, "0", "3", "2026-10-05 08:13:00")), List.of());
        assertThat(assemble(ALL).fields().values())
                .noneMatch(field -> field.outcome() == Outcome.REQUIRES_REVIEW);
    }

    /** Composes Demographics and the NewCategory record and validates them against the schema. */
    private static void validate(
            CdsExportNativeDemographicAssembler.Result result,
            CdsExportDemographicSupportingMapper.Record record)
            throws IOException {
        var wire = new ByteArrayOutputStream();
        var categories = Set.of(CdsCategory.DEMOGRAPHICS, CdsCategory.NEW_CATEGORY);
        new CdsExportXmlComposer()
                .compose(
                        wire,
                        HASH,
                        HASH,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        categories,
                        List.of(
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.DEMOGRAPHICS, HASH),
                                                xml ->
                                                        new CdsExportDemographicXmlWriter()
                                                                .writeWithRelated(
                                                                        result.demographic(),
                                                                        result.pharmacy(),
                                                                        result.contacts(),
                                                                        result.professional(),
                                                                        "C27",
                                                                        xml)),
                                        new CdsExportXmlComposer.Section(
                                                new CdsExportIdentityDto(
                                                        HASH, CdsCategory.NEW_CATEGORY, HASH),
                                                xml ->
                                                        CdsExportDemographicSupportingMapper.write(
                                                                record.json(), xml)))
                                .iterator(),
                        ignored -> {},
                        1L << 20,
                        () -> {});
        new CdsExportXmlValidator()
                .validate(
                        new ByteArrayInputStream(wire.toByteArray()),
                        "C27",
                        categories,
                        "2026.08.0-test",
                        CdsLogicalProfile.ONTARIO_MD_5_2,
                        ignored -> {},
                        () -> {});
    }

    @Test
    void shouldOwnExactlyTheCareTeamProviders_inTheDemographicProviderSlice() throws Exception {
        rows.get("provider").add(provider("101 ", "Collation", "Candidate"));
        rows.get("provider").add(provider("999", "Another", "Category"));
        var owned = CdsExportDemographicOccurrenceService.demographicRows(rows);
        assertThat(owned.get("provider"))
                .extracting(row -> row.fields().get("provider_no"))
                .containsExactlyInAnyOrder("101", "102");
    }

    private static CdsRecordDto section(List<CdsRecordDto> records, String section) {
        return records.stream()
                .filter(record -> record.section().equals(section))
                .findFirst()
                .orElseThrow();
    }

    private static Map<String, String> text(CdsRecordDto record) throws IOException {
        var parser = new CdsFieldParser();
        var values = new LinkedHashMap<String, String>();
        parser.forEachField(
                record,
                field -> {
                    if (!field.kind().equals("BINARY"))
                        try {
                            values.put(field.path(), parser.readLogicalText(record, field, 1 << 20));
                        } catch (IOException error) {
                            throw new UncheckedIOException(error);
                        }
                });
        return values;
    }

    private static Map<String, String> ancillary() {
        var values = new LinkedHashMap<String, String>();
        values.put("alias", "Bobby  Tables");
        values.put("anonymous", "one-time");
        values.put("children", "Y");
        values.put("citizenship", "Canadian");
        values.put("consentToUseEmailForCare", "1");
        values.put("country_of_origin", "CA");
        values.put("end_date", "2030-01-01");
        values.put(
                "family_doctor",
                "<rdohip>123456</rdohip><rd>Referral,Rita</rd><family_doc>Dr. Family</family_doc>");
        values.put("gender", "Woman");
        values.put("genderId", "3");
        values.put("myOscarUserName", "patient.portal");
        values.put("newsletter", "Paper");
        values.put("pcn_indicator", "PCN");
        values.put("pref_name", "Lodie");
        values.put("previousAddress", "9 Old Road\nApt 2");
        values.put("pronoun", "she/her");
        values.put("pronounId", "2");
        values.put("sourceOfIncome", "E");
        return Collections.unmodifiableMap(values);
    }

    private static Map<String, String> properties() {
        var values = new LinkedHashMap<String, String>();
        values.put("hPhoneExt", "1234");
        values.put("wPhoneExt", "123456");
        values.put("demo_cell", "613-555-0103");
        values.put("aboriginal", "Yes");
        values.put("ethnicity", "Métis");
        values.put("area", "East");
        values.put("cytolNum", "CY-77");
        values.put("given_consent", "1");
        values.put("rxInteractionWarningLevel", "2");
        values.put("primaryEMR", "CARLOS");
        values.put("phoneComment", "call after 5");
        values.put("usSigned", "signed");
        values.put("privacyConsent", "yes");
        values.put("informedConsent", "yes");
        values.put("paper_chart_archived", "true");
        values.put("paper_chart_archived_date", "2020-01-01");
        values.put("paper_chart_archived_program", "Main");
        values.put("HasPrimaryCarePhysician", "Yes");
        values.put("EmploymentStatus", "Employed");
        values.put("PHU", "Ottawa");
        values.put("statusNum", "1234567890");
        values.put("fNationCom", "Akwesasne");
        return Collections.unmodifiableMap(values);
    }
}
