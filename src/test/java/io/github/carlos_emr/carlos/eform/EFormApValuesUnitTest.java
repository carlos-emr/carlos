/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.eform;

import java.util.List;
import java.util.LinkedHashMap;
import io.github.carlos_emr.carlos.commn.dao.ClinicalDataRow;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class EFormApValuesUnitTest extends CarlosUnitTestBase {
    private final EFormValueDao dao = mock(EFormValueDao.class);
    private final ParameterizedSql query = new ParameterizedSql("SELECT notes FROM eform_values WHERE demographic_no=?", List.of(101));

    @BeforeEach
    void configureDao() { registerMock(EFormValueDao.class, dao); }

    private ClinicalDataRow row(String text) {
        var columns = new LinkedHashMap<String, String>();
        columns.put("notes", text);
        columns.put("nullable", null);
        return new ClinicalDataRow(columns);
    }

    @Test
    void shouldUseLastScalarRowAndEveryJsonRow_whenQueryReturnsMultipleRows() {
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(row("first"), row("  last  ")));
        assertThat(EFormUtil.getValuesOrNull(List.of("NOTES", "nullable"), query)).containsExactly("last", "");
        var json = EFormUtil.getJsonValuesOrNull(List.of("notes"), query);
        assertThat(json).hasSize(2);
        assertThat(json.get(0).get("notes").asText()).isEqualTo("first");
        assertThat(json.get(1).get("notes").asText()).isEqualTo("last");
    }

    @Test
    void shouldDistinguishEmptyFromFailure_whenStrictClinicalRenderingNeedsCompleteValues() {
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of());
        assertThat(EFormUtil.getValuesOrNull(List.of("notes"), query)).isEmpty();
        assertThat(EFormUtil.getJsonValuesOrNull(List.of("notes"), query)).isEmpty();
        when(dao.findDatabaseApValues(eq(query), anyList())).thenThrow(new jakarta.persistence.PersistenceException("synthetic failure"));
        assertThat(EFormUtil.getValuesOrNull(List.of("notes"), query)).isNull();
        assertThat(EFormUtil.getJsonValuesOrNull(List.of("notes"), query)).isNull();
        assertThat(EFormUtil.getValues(List.of("notes"), query)).isEmpty();
        assertThat(EFormUtil.getJsonValues(List.of("notes"), query)).isEmpty();
    }

    @Test
    void shouldFormatEverySitePhoneBeforeJoining_theBundledList() {
        String alias = "carlos_phone_list_json";
        var row = new ClinicalDataRow(java.util.Map.of(alias, "[\"+14165550100;ext=22\",\"416-555-0101\",null]"));
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(row));
        assertThat(EFormUtil.getValuesOrNull(List.of(alias), query))
                .containsExactly("416-555-0100 ext. 22;416-555-0101");
        assertThat(EFormUtil.getJsonValuesOrNull(List.of(alias), query).get(0).get(alias).asText())
                .isEqualTo("416-555-0100 ext. 22;416-555-0101");
    }

    @Test
    void shouldPreserveEmptyFaxPositions_whenRenderingBundledNumbers() {
        var columns = new ClinicalDataRow(java.util.Map.of(
                "carlos_contact_fax", "+14165550100",
                "carlos_delimited_fax", "|+14165550101||",
                "carlos_fax_list_json", "[null,\"+14165550102;ext=33\"]",
                "carlos_phone_list_json", "null"));
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(columns));
        assertThat(EFormUtil.getValuesOrNull(List.of("carlos_contact_fax", "carlos_delimited_fax",
                "carlos_fax_list_json", "carlos_phone_list_json"), query))
                .containsExactly("416-555-0100", "|416-555-0101||", "416-555-0102 ext. 33", "");
    }

    @Test
    void shouldRefuseIncompleteClinicalOutput_whenPhoneProjectionIsMalformed() {
        for (String alias : List.of("carlos_preferred_phone_json", "carlos_fax_list_json", "carlos_phone_list_json")) {
            for (String invalid : List.of("{", "42", "[123]")) {
                var columns = new ClinicalDataRow(java.util.Map.of("notes", "FAKE", alias, invalid));
                when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(columns));
                var names = List.of("notes", alias);
                assertThat(EFormUtil.getValuesOrNull(names, query)).isNull();
                assertThat(EFormUtil.getJsonValuesOrNull(names, query)).isNull();
                assertThat(EFormUtil.getValues(names, query)).containsExactly("FAKE", "<(" + alias + ")NotFound>");
            }
        }
    }

    @Test
    void shouldIgnoreAmbiguousMarks_whenSelectingAPreferredNumber() {
        String alias = "carlos_preferred_phone_json";
        for (String raw : List.of("*+14165550101*", "416*5550101")) {
            var columns = new ClinicalDataRow(java.util.Map.of(alias, """
                    {"home":"+14165550100","work":"%s","preference":null}
                    """.formatted(raw), "carlos_fax_list_json", ""));
            when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(columns));
            assertThat(EFormUtil.getValuesOrNull(List.of(alias, "carlos_fax_list_json"), query))
                    .containsExactly("416-555-0100", "");
        }
    }

    @Test
    void shouldKeepLegacyPlaceholderAndStrictFailure_whenRequestedColumnIsMissing() {
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(row("present")));
        assertThat(EFormUtil.getValues(List.of("missing"), query)).containsExactly("<(missing)NotFound>");
        assertThat(EFormUtil.getValuesOrNull(List.of("missing"), query)).isNull();
        assertThat(EFormUtil.getJsonValuesOrNull(List.of("missing"), query)).isNull();
        assertThat(EFormUtil.getJsonValues(List.of("missing"), query).get(0).get("missing").asText()).isEqualTo("<(missing)NotFound>");
    }
    @Test
    void shouldFormatBundledSinglePhones_withoutChangingCustomOutputs() {
        var raw = "+14165550100;ext=22";
        var row = new ClinicalDataRow(java.util.Map.of("carlos_patient_phone", raw,
                "carlos_contact_phone", raw, "custom_phone", raw));
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(row));
        assertThat(EFormUtil.getValuesOrNull(List.of("carlos_patient_phone", "carlos_contact_phone", "custom_phone"), query))
                .containsExactly("416-555-0100 ext. 22", "416-555-0100 ext. 22", raw);
    }

    @Test
    void shouldUseOnlyAnUnambiguousLegacyMark_whenNoSettingExists() {
        String alias = "carlos_preferred_phone_json";
        for (String work : List.of("*+14165550101;ext=22", "+14165550101;ext=22*")) {
            var columns = new ClinicalDataRow(java.util.Map.of(alias,
                    """
                    {"home":"416-555-0100","work":"%s","preference":null}
                    """.formatted(work)));
            when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(columns));
            assertThat(EFormUtil.getValuesOrNull(List.of(alias), query)).containsExactly("416-555-0101 ext. 22");
            assertThat(EFormUtil.getJsonValuesOrNull(List.of(alias), query).get(0).get(alias).asText())
                    .isEqualTo("416-555-0101 ext. 22");
        }
    }

    @Test
    void shouldHonorExplicitAndClearedSettings_beforeCheckingLegacyMarks() {
        String alias = "carlos_preferred_phone_json";
        List<ClinicalDataRow> rows = List.of(
                """
                {"home":"416-555-0100","work":"*416-555-0101","cell":"+14165550102","preference":"cell"}
                """,
                """
                {"home":"416-555-0100","work":"416-555-0101*","preference":""}
                """,
                """
                {"home":"416-555-0100","work":"*416-555-0101","cell":"416-555-0102*","preference":null}
                """,
                """
                {"home":null,"work":"416-555-0101","cell":"+14165550102","preference":null}
                """).stream().map(text -> new ClinicalDataRow(java.util.Map.of(alias, text))).toList();
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(rows);
        var json = EFormUtil.getJsonValuesOrNull(List.of(alias), query);
        assertThat(json.get(0).get(alias).asText()).isEqualTo("416-555-0102");
        assertThat(json.get(1).get(alias).asText()).isEqualTo("416-555-0100");
        assertThat(json.get(2).get(alias).asText()).isEqualTo("416-555-0100");
        assertThat(json.get(3).get(alias).asText()).isEqualTo("416-555-0102");
    }

    @Test
    void shouldFormatBundledLabelAndPipeLists_preservingCustomAndEmptyPositions() {
        String raw = "+14165550100;ext=22";
        var columns = new ClinicalDataRow(java.util.Map.of(
                "carlos_label_home_phone", raw, "carlos_label_work_phone", "+14165550101",
                "carlos_delimited_phone", "|" + raw + "||+14165550101|", "phone", raw));
        when(dao.findDatabaseApValues(eq(query), anyList())).thenReturn(List.of(columns));
        assertThat(EFormUtil.getValuesOrNull(List.of("carlos_label_home_phone", "carlos_label_work_phone",
                "carlos_delimited_phone", "phone"), query))
                .containsExactly("416-555-0100 ext. 22", "416-555-0101",
                        "|416-555-0100 ext. 22||416-555-0101|", raw);
    }
}
