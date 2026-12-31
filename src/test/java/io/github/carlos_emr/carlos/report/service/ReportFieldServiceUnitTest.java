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
package io.github.carlos_emr.carlos.report.service;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTableFieldCaptionDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportTableFieldCaption;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.service.ReportFieldService.Field;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Caption fallback remains compatible; field-discovery failures must not become empty exports. */
@Tag("unit")
@Tag("report")
class ReportFieldServiceUnitTest {

    private static final String COLUMNS_OF_FORM_ALPHA = "select * from formAlpha where 1=0";

    private final EncounterFormDao forms = mock(EncounterFormDao.class);
    private final ReportTableFieldCaptionDao captions = mock(ReportTableFieldCaptionDao.class);
    private final ReportFieldService fields = new ReportFieldService(forms, captions);

    @Test
    void shouldRetainEmptyCaptions_whenDatabaseReadFails() {
        when(captions.findByTableName("formAlpha")).thenThrow(new DataAccessResourceFailureException("synthetic failure"));

        try (var logs = LogCapture.forLogger(ReportFieldService.class)) {
            assertThat(fields.captions("formAlpha")).isEmpty();
            assertThat(logs.events()).singleElement().satisfies(event -> assertThat(event.getMessage().getFormattedMessage())
                    .contains("DataAccessResourceFailureException").doesNotContain("synthetic failure"));
        }
    }

    @Test
    void shouldSurfaceProgrammingErrors_whenCaptionReadIsMisconfigured() {
        when(captions.findByTableName("formAlpha")).thenThrow(new IllegalStateException("synthetic wiring failure"));

        assertThatThrownBy(() -> fields.captions("formAlpha")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldDiscoverColumnsWithoutSelectingPatientRows_forAllowlistedForms() {
        allowlist("formAlpha");
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA)).thenReturn(List.of("demographic_no", "large_value"));

            assertThat(fields.columns("formAlpha")).containsExactly("demographic_no", "large_value");
        }
    }

    @Test
    void shouldAbortFieldDiscovery_whenMetadataQueryFails() {
        allowlist("formAlpha");
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA)).thenThrow(new SQLException("synthetic metadata failure"));

            assertThatThrownBy(() -> fields.fields("formAlpha"))
                    .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(SQLException.class);
        }
    }

    @Test
    void shouldReadATableOnce_forAllItsFields() {
        allowlist("formAlpha");
        when(captions.findByTableName("formAlpha")).thenReturn(List.of(caption(" large_value ", " Large | value "),
                caption("gone", "Column of an older form")));
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA))
                    .thenReturn(List.of("ID", "demographic_no", "provider_no", "formCreated", "formEdited", "c_lastVisited", "large_value", "x"));

            assertThat(fields.fields("formAlpha")).containsExactly(new Field("large_value", "Large | value"), new Field("x", ""));
            queries.verify(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA));
        }
    }

    @Test
    void shouldAskAgain_afterAColumnReadFails() {
        allowlist("formAlpha");
        try (var queries = mockStatic(ConfiguredReportQuery.class); var logs = LogCapture.forLogger(ReportFieldService.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA))
                    .thenThrow(new SQLException("synthetic metadata failure")).thenReturn(List.of("demographic_no"));

            assertThatThrownBy(() -> fields.columns("formAlpha")).isInstanceOf(IllegalStateException.class);
            assertThat(logs.events()).singleElement().extracting(event -> event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(fields.columns("formAlpha")).containsExactly("demographic_no");
        }
    }

    @Test
    void shouldKeepColumnsApart_whenReadingTwoTables() {
        allowlist("formAlpha", "formBeta");
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA)).thenReturn(List.of("alpha_value"));
            queries.when(() -> ConfiguredReportQuery.columnNames("select * from formBeta where 1=0")).thenReturn(List.of("beta_value"));

            assertThat(fields.columns("formAlpha")).containsExactly("alpha_value");
            assertThat(fields.columns("formBeta")).containsExactly("beta_value");
        }
    }

    @Test
    void shouldNotLogAnError_whenEveryReportSessionIsInUse() {
        allowlist("formAlpha");
        try (var queries = mockStatic(ConfiguredReportQuery.class); var logs = LogCapture.forLogger(ReportFieldService.class)) {
            queries.when(() -> ConfiguredReportQuery.columnNames(COLUMNS_OF_FORM_ALPHA)).thenThrow(new ReportCapacityException());

            assertThatThrownBy(() -> fields.columns("formAlpha"))
                    .satisfies(failure -> assertThat(ReportBusyNotice.causedBy(failure)).isTrue());
            assertThat(logs.events()).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"demographic,true", "formAlpha,true", "security,false", "mysql.user,false",
            "'formAlpha;drop',false", "'',false", "null,false"})
    void shouldAllowTheTable_ofThePatientOrOfAForm(String table, boolean allowed) {
        allowlist("formAlpha");

        assertThat(fields.isReportTable(table)).isEqualTo(allowed);
    }

    @Test
    void shouldRejectUnregisteredTables_withoutMetadataQueries() {
        allowlist();
        try (var queries = mockStatic(ConfiguredReportQuery.class)) {
            assertThat(fields.fields("formUnknown")).isEmpty();
            queries.verifyNoInteractions();
        }
    }

    private void allowlist(String... tables) {
        when(forms.findAll()).thenReturn(Arrays.stream(tables).map(table -> {
            var form = new EncounterForm();
            form.setFormTable(table);
            return form;
        }).toList());
    }

    private static ReportTableFieldCaption caption(String name, String text) {
        var caption = new ReportTableFieldCaption();
        caption.setName(name);
        caption.setCaption(text);
        return caption;
    }
}
