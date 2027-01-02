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

package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins how the scriptlet-free Clinical Reports page encodes every dynamic value it renders from
 * {@link ClinicalReportsViewModel}.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("fast")
@Tag("security")
class ClinicalReportsJspEncodingRegressionTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {

    private static final Path JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "report", "ClinicalReports.jsp");
    private static final Pattern SCRIPTLET = Pattern.compile("<%(?!@|--).*?%>", Pattern.DOTALL);

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "page.primaryNumeratorValue",
            "page.primaryNumeratorStartDate",
            "page.primaryNumeratorEndDate",
            "extra.criteriaValue",
            "extra.startDate",
            "extra.endDate"
    })
    @DisplayName("should encode each posted criterion it puts back into its input box")
    void shouldEncodePostedCriterion_whenEchoedIntoItsInputValue(String field) throws Exception {
        String jsp = read();

        assertThat(jsp).contains("value=\"${carlos:forHtmlAttribute(" + field + ")}\"");
        assertThat(jsp).doesNotContain("value=\"${" + field + "}\"");
    }

    @Test
    @DisplayName("should encode the result headings, cells, CSV box and stored names")
    void shouldEncodeResultsAndStoredNames_forTheirContext() throws Exception {
        String jsp = read();

        assertThat(jsp)
                .contains("<th scope=\"col\"><span data-table-sort><carlos:encode value=\"${colHeader}\"/></span></th>")
                .contains("data-sort-type=\"${carlos:forHtmlAttribute(cell.sortType)}\"")
                .contains("data-sort-value=\"${carlos:forHtmlAttribute(cell.sortValue)}\"")
                .contains("<carlos:encode value=\"${cell.text}\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(page.summaryCsv)}\"")
                .contains("<carlos:encode value=\"${page.reportName}\"/>")
                .contains("title=\"${carlos:forHtmlAttribute(historyItem.name)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(historyItem.key)}\"")
                .contains("href=\"${pageContext.request.contextPath}/report/ViewReportExport?key=${carlos:forUriComponent(historyItem.key)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(opt.value)}\"")
                .contains("<carlos:encode value=\"${opt.label}\"/>")
                .contains("data-clinical-config=\"${carlos:forJsonAttribute(page.clientConfig)}\"");
    }

    @Test
    @DisplayName("should contain no Java scriptlets or inline scripts")
    void shouldContainNoScriptletsOrInlineScripts() throws Exception {
        String jsp = read();
        Matcher matcher = SCRIPTLET.matcher(jsp);

        assertThat(matcher.find()).as("unexpected Java scriptlet in ClinicalReports.jsp").isFalse();
        assertThat(jsp).contains("<carlos:scriptPolicy/>");
        assertThat(jsp).doesNotContain("javascript:void(0)");
    }

    @Test
    @DisplayName("should encode the context-path base for its href attribute")
    void shouldEncodeBaseUrl_whenPrintedIntoHref() throws Exception {
        assertThat(read()).contains("<base href=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/\">");
    }

    private static String read() throws Exception {
        return Files.readString(JSP, StandardCharsets.UTF_8);
    }
}
