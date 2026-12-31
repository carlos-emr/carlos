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
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.LogLetters;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService.ListedTemplate;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link PatientLetterTemplateService}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplateService")
@Tag("unit")
@Tag("report")
class PatientLetterTemplateServiceUnitTest {

    private static final Set<String> STARTER_TOKENS = Set.of(
            "clinic_name",
            "clinic_addressLineFull",
            "clinic_phone",
            "today",
            "first_last_name",
            "addressline",
            "patient_nameF",
            "next_appt_date",
            "doctor"
    );

    private final ReportLettersDao rows = mock(ReportLettersDao.class);
    private final LogLettersDao log = mock(LogLettersDao.class);
    private final PatientLetterTokenLoader placeholders = mock(PatientLetterTokenLoader.class);
    private final PatientLetterTemplateService templates = new PatientLetterTemplateService(rows, log, placeholders);

    @BeforeEach
    void setUp() {
        when(placeholders.knownTokens()).thenReturn(STARTER_TOKENS);
    }

    private static byte[] resource(String path) throws IOException {
        try (var stream = PatientLetterTemplateServiceUnitTest.class.getResourceAsStream("/patient-letter-templates/" + path)) {
            assertThat(stream).as("resource %s", path).isNotNull();
            return stream.readAllBytes();
        }
    }

    private static ReportLetters row(int id, String name, String fileName, byte[] fileBytes) {
        ReportLetters row = new ReportLetters();
        row.setId(id);
        row.setProviderNo("999998");
        row.setReportName(name);
        row.setFileName(fileName);
        row.setDateTime(new Date());
        row.setArchive("0");
        row.setReportFile(fileBytes);
        return row;
    }

    @Test
    void shouldMarkStoredTemplateUnusable_whenItDoesNotParse() throws Exception {
        byte[] canonicalStarter = templates.read(resource("starter-letter.html")).canonicalHtml().getBytes(UTF_8);
        when(rows.findCurrent()).thenReturn(List.of(
                row(1, "FAKE Starter", "starter.html", canonicalStarter),
                row(2, "FAKE Legacy", "legacy.jrxml", resource("legacy/java-expression.jrxml")),
                row(3, "FAKE Script", "script.html", resource("refused/script.html")),
                row(4, "FAKE Empty", "null.html", null)
        ));

        assertThat(templates.list()).extracting(ListedTemplate::usable).containsExactly(true, false, false, false);
        assertThat(templates.listUsable()).extracting(ListedTemplate::name).containsExactly("FAKE Starter");
    }

    @Test
    void shouldFindOnlyATemplateInUse_byItsNumber() throws Exception {
        ReportLetters stored = row(1, "FAKE Starter", "starter.html", resource("starter-letter.html"));
        when(rows.find(1)).thenReturn(stored);

        assertThat(templates.find(1)).containsSame(stored);
        assertThat(templates.find(2)).isEmpty();
        // Rows of old installations may hold neither of the two marks: only "1" takes a template away.
        stored.setArchive("");
        assertThat(templates.find(1)).containsSame(stored);
        stored.setArchive("1");
        assertThat(templates.find(1)).isEmpty();
    }

    /** The log holds the numbers of all patients of a batch in one text. */
    @Test
    void shouldRecordThePatients_ofABatch() {
        templates.recordLetters("999998", 7, List.of("1", "2", "3"));

        ArgumentCaptor<LogLetters> entry = ArgumentCaptor.forClass(LogLetters.class);
        verify(log).persist(entry.capture());
        assertThat(entry.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(entry.getValue().getReportId()).isEqualTo(7);
        assertThat(entry.getValue().getLog()).isEqualTo("1,2,3");
        assertThat(entry.getValue().getDateTime()).isNotNull();
    }
}
