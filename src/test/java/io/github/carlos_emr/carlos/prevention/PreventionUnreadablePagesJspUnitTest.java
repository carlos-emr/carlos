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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Source-level checks of two prevention pages that used to lose a record without saying so: the
 * clinic report skipped a row whose patient record was not found, and the record popup failed on
 * an id that no record has. The counting behind the report's notice is tested in
 * {@code PreventionReportControllerUnitTest}; these checks pin what the pages do with it.
 */
@Tag("unit")
@Tag("fast")
@DisplayName("prevention pages that show a missing record instead of losing it")
class PreventionUnreadablePagesJspUnitTest {

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/prevention");
    private static final Path REPORT_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prevention/pageUtil/PreventionReportViewModelAssembler.java");
    private static final Path ADD_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prevention/web/AddPreventionViewModelAssembler.java");

    @Test
    @DisplayName("report page should list a row whose patient record is not found, marked, before moving on")
    void shouldListTheRowAsCouldNotBeRead_whenItsPatientRecordIsNotFound() throws IOException {
        String assembler = Files.readString(REPORT_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(JSP.resolve("PreventionReporting.jsp"), StandardCharsets.UTF_8);

        assertThat(assembler).contains("reportDemographics.get(dis.demographicNo)");
        int missing = assembler.indexOf("if (demo == null) {");
        int skip = assembler.indexOf("continue;", missing);
        assertThat(missing).isPositive();
        String branch = assembler.substring(missing, skip);
        assertThat(branch).contains("true, \"\", \"\", \"\"").doesNotContain("getNameAgeSexHashtable", "demo.get");
        assertThat(jsp).contains("<tr class=\"prevention-report-unreadable\">",
                "<carlos:encode value=\"${row.demographicNo}\"/>",
                "<fmt:message key=\"prevention.reporting.patientUnreadable\"/>",
                "<fmt:message key=\"prevention.reporting.unreadable\"/>");
        assertThat(jsp).doesNotContain("demographic not found for demographicNo");
    }

    @Test
    @DisplayName("record popup should show a message-only page when the record is not found or cannot be read")
    void shouldShowAMessageOnlyPage_whenTheRecordIsNotFoundOrCannotBeRead() throws IOException {
        String assembler = Files.readString(ADD_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(JSP.resolve("AddPreventionData.jsp"), StandardCharsets.UTF_8);

        int read = assembler.indexOf("existingPrevention = PreventionData.getPreventionById(id);");
        int notFound = assembler.indexOf("recordUnavailableKey = \"prevention.unreadable.recordNotFound\";");
        int unreadable = assembler.indexOf("recordUnavailableKey = \"prevention.unreadable.record\";");
        int stop = assembler.indexOf("return AddPreventionViewModel.unavailable(recordUnavailableKey);", unreadable);
        int firstUse = assembler.indexOf("existingPrevention.get(");
        assertThat(read).isPositive();
        assertThat(notFound).isGreaterThan(read);
        assertThat(unreadable).isGreaterThan(notFound);
        assertThat(stop).isGreaterThan(unreadable).isLessThan(firstUse);
        assertThat(jsp).contains("<c:when test=\"${page.isUnavailable()}\">",
                "<fmt:message key=\"${page.unavailableMessageKey}\"/>");
    }
}
