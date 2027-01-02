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
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The team and patient consultation lists must say what happened when loading fails or rows are withheld (issue #5775).
 */
@DisplayName("Consultation list load outcome on the page (#5775)")
@Tag("unit")
@Tag("consultation")
class ViewConsultationRequestsLoadOutcomeJspRegressionTest {

    private static final Path LIST_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp");
    private static final Path LIST_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/"
                    + "CarlosConsultationListViewModelAssembler.java");
    private static final Path PATIENT_LIST_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp");
    private static final Path PATIENT_LIST_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/"
                    + "CarlosDemographicConsultationsViewModelAssembler.java");
    private static final String KEY_PREFIX = "encounter.oscarConsultationRequest.ViewConsultationRequests.";
    private static final String LOAD_FAILED_KEY = KEY_PREFIX + "msgListLoadFailed";
    private static final String RESTRICTED_ROWS_KEY = KEY_PREFIX + "msgRestrictedRowsOmitted";
    private static final String RESULTS_TABLE = "<table class=\"table table-hover table-sm table-bordered consult-table\">";

    private static String page() throws IOException {
        return Files.readString(LIST_JSP, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should keep the loader's failure outcome instead of presenting an empty list")
    void shouldKeepLoadResult_fromPageLoader() throws IOException {
        String assembler = Files.readString(LIST_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("consultationRequestDao.getConsultationListRows(filter)")
                .contains("loaded = false;")
                .contains("restrictedRows = readableRows.size() != pageRows.size();");
    }

    @Test
    @DisplayName("should report a failed load and withheld rows above the table")
    void shouldReportFailureAndWithheldRows_aboveTheTable() throws IOException {
        String page = page();
        int failed = page.indexOf("<c:when test=\"${not page.loaded}\">");
        int failedMessage = page.indexOf("<fmt:message key=\"" + LOAD_FAILED_KEY + "\"/>");
        int restricted = page.indexOf("<c:when test=\"${page.restrictedRows}\">");
        int restrictedMessage = page.indexOf("<fmt:message key=\"" + RESTRICTED_ROWS_KEY + "\"/>");
        int table = page.indexOf(RESULTS_TABLE);

        assertThat(table).as("results table").isPositive();
        assertThat(new int[] {failed, failedMessage, restricted, restrictedMessage, table})
                .doesNotContain(-1)
                .isSorted();
    }

    @Test
    @DisplayName("should offer the next page from the lookahead row, not from the rows it may show")
    void shouldOfferNextPage_fromLookaheadRow() throws IOException {
        String assembler = Files.readString(LIST_ASSEMBLER, StandardCharsets.UTF_8);
        String page = page();

        assertThat(assembler)
                .contains("limit + 1")
                .contains("hasMoreRows = fetched.size() > limit;");
        assertThat(page).contains("<c:if test=\"${page.hasMoreRows}\">");
    }

    /** The patient's own list is a DataTable: empty, it reads "No data available in table". */
    @Test
    @DisplayName("should report a failed load above the patient's own consultation list too")
    void shouldReportFailure_aboveThePatientList() throws IOException {
        String assembler = Files.readString(PATIENT_LIST_ASSEMBLER, StandardCharsets.UTF_8);
        String page = Files.readString(PATIENT_LIST_JSP, StandardCharsets.UTF_8);
        int failed = page.indexOf("<c:if test=\"${not page.loaded}\">");
        int failedMessage = page.indexOf("<fmt:message key=\"" + LOAD_FAILED_KEY + "\"/>");
        int table = page.indexOf("<table id=\"consultTable\"");

        assertThat(assembler).contains("loaded = false;");
        assertThat(new int[] {failed, failedMessage, table}).doesNotContain(-1).isSorted();
    }

    @ParameterizedTest(name = "oscarResources_{0}.properties")
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
    @DisplayName("should have both notices in every language")
    void shouldTranslateBothNotices_inEveryBundle(String locale) throws IOException {
        Properties bundle = new Properties();
        try (Reader reader = Files.newBufferedReader(
                Path.of("src/main/resources/oscarResources_" + locale + ".properties"), StandardCharsets.ISO_8859_1)) {
            bundle.load(reader);
        }

        assertThat(bundle.getProperty(LOAD_FAILED_KEY)).as(LOAD_FAILED_KEY).isNotBlank();
        assertThat(bundle.getProperty(RESTRICTED_ROWS_KEY)).as(RESTRICTED_ROWS_KEY).isNotBlank();
    }
}
