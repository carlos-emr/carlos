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
package io.github.carlos_emr.carlos.report.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ManageLetters}.
 *
 * @since 2026-12-04
 */
@DisplayName("ManageLetters")
@Tag("unit")
@Tag("report")
class ManageLettersUnitTest extends CarlosUnitTestBase {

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

    private static byte[] resource(String path) throws IOException {
        try (var stream = ManageLettersUnitTest.class.getResourceAsStream("/patient-letter-templates/" + path)) {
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
        ReportLettersDao reportLettersDao = mock(ReportLettersDao.class);
        PatientLetterTokenLoader tokenLoader = mock(PatientLetterTokenLoader.class);
        when(tokenLoader.knownTokens()).thenReturn(STARTER_TOKENS);
        registerMock(ReportLettersDao.class, reportLettersDao);
        registerMock(LogLettersDao.class, mock(LogLettersDao.class));
        registerMock(PatientLetterTokenLoader.class, tokenLoader);

        byte[] canonicalStarter = new PatientLetterTemplateParser(STARTER_TOKENS)
                .parse(resource("starter-letter.html"))
                .canonicalHtml()
                .getBytes(StandardCharsets.UTF_8);

        when(reportLettersDao.findCurrent()).thenReturn(List.of(
                row(1, "FAKE Starter", "starter.html", canonicalStarter),
                row(2, "FAKE Legacy", "legacy.jrxml", resource("legacy/java-expression.jrxml")),
                row(3, "FAKE Script", "script.html", resource("refused/script.html")),
                row(4, "FAKE Empty", "null.html", null)
        ));

        List<Hashtable<String, Object>> active = new ManageLetters().getActiveReportList();

        assertThat(active).hasSize(4);
        assertThat(active.get(0).get("usable")).isEqualTo(Boolean.TRUE);
        assertThat(active.get(1).get("usable")).isEqualTo(Boolean.FALSE);
        assertThat(active.get(2).get("usable")).isEqualTo(Boolean.FALSE);
        assertThat(active.get(3).get("usable")).isEqualTo(Boolean.FALSE);
    }
}
