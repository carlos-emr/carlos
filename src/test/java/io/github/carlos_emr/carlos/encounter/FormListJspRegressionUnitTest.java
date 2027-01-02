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
package io.github.carlos_emr.carlos.encounter;

import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosFormListViewModel;
import io.github.carlos_emr.carlos.encounter.pageUtil.CarlosFormListViewModelAssembler;
import io.github.carlos_emr.carlos.form.engine.history.ChartForms;
import io.github.carlos_emr.carlos.form.engine.history.FormHistory;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Locks how the chart Forms list ({@code encounter/formlist.jsp} and
 * {@link CarlosFormListViewModelAssembler}) applies its page window (issue #5684): rows are
 * counted across every form type, a row skipped for being off the page still advances the count
 * and the "(current)" highlight, and one Previous/Next row follows the table with encoded links.
 *
 * @since 2026-11-05
 */
@DisplayName("Chart Forms list JSP paging regressions")
@Tag("unit")
@Tag("encounter")
class FormListJspRegressionUnitTest {

    private static final Path FORM_LIST_JSP = Path.of("src/main/webapp/WEB-INF/jsp/encounter/formlist.jsp");

    private String jsp;
    private FormHistory formHistory;
    private CarlosFormListViewModelAssembler assembler;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() throws IOException {
        jsp = Files.readString(FORM_LIST_JSP, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        formHistory = mock(FormHistory.class);
        assembler = new CarlosFormListViewModelAssembler(formHistory);
        user = mock(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should page over the whole list's row count with the request's limits")
    void shouldCalculatePageFromRequestLimits_overEveryFormType() {
        List<HistoryEntry> entries = new ArrayList<>();
        LocalDateTime day = LocalDateTime.of(2026, 1, 10, 9, 0);
        for (int i = 0; i < 6; i++) {
            entries.add(entry("formA", "Alpha", i + 1, day.minusMinutes(i)));
        }
        for (int i = 0; i < 6; i++) {
            entries.add(entry("formB", "Beta", i + 1, day.minusDays(1).minusMinutes(i)));
        }
        when(formHistory.chart(user, 1001)).thenReturn(new ChartForms(List.of(), entries, List.of()));

        CarlosFormListViewModel page = assembler.assemble(user, "/carlos", "1001", "999998", "bad", "5");
        assertThat(page.rows()).hasSize(5);
        assertThat(page.hasPrevious()).isFalse();
        assertThat(page.hasNext()).isTrue();
        assertThat(page.nextUrl()).isEqualTo("/carlos/encounter/ViewFormlist?demographic_no=1001&provider_no=999998&limit1=5&limit2=5");
    }

    @Test
    @DisplayName("should advance the row count and track current highlight across page boundaries")
    void shouldTrackCurrentHighlight_beforeSkippingOffPageRows() {
        LocalDateTime sameDay = LocalDateTime.of(2026, 2, 1, 10, 0);
        List<HistoryEntry> entries = List.of(
                entry("formA", "Alpha", 1, sameDay),
                entry("formA", "Alpha", 2, sameDay.minusMinutes(5)),
                entry("formB", "Beta", 3, sameDay.minusDays(2)));
        when(formHistory.chart(user, 1001)).thenReturn(new ChartForms(List.of(), entries, List.of()));

        CarlosFormListViewModel pageTwo = assembler.assemble(user, "/carlos", "1001", "999 998", "1", "2");
        assertThat(pageTwo.rows()).hasSize(2);
        // Second row of Alpha shares the creation date with row 1 (on page 1), so it is not current.
        assertThat(pageTwo.rows().get(0).formName()).isEqualTo("Alpha");
        assertThat(pageTwo.rows().get(0).currentRow()).isFalse();
        assertThat(pageTwo.rows().get(0).rowClass()).isEqualTo("formlist-row-deep");
        // First row of Beta starts a new form type, so it is current.
        assertThat(pageTwo.rows().get(1).formName()).isEqualTo("Beta");
        assertThat(pageTwo.rows().get(1).currentRow()).isTrue();
        assertThat(pageTwo.rows().get(1).rowClass()).isEqualTo("formlist-row-current");
        assertThat(pageTwo.hasPrevious()).isTrue();
        assertThat(pageTwo.hasNext()).isFalse();
        assertThat(pageTwo.previousUrl()).isEqualTo("/carlos/encounter/ViewFormlist?demographic_no=1001&provider_no=999+998&limit1=0&limit2=2");
        assertThat(pageTwo.rows().get(0).formUrl()).contains("&provNo=999+998");
    }

    @Test
    @DisplayName("should render one encoded Previous/Next row after every form row in a pure view")
    void shouldRenderOnePagingRow_afterEveryFormType() {
        String withoutComments = jsp.replaceAll("<%--.*?--%>", "");
        assertThat(withoutComments.replaceAll("<%@.*?%>", "")).doesNotContain("<%");
        assertThat(withoutComments).doesNotContain("<c:out");
        int rowsLoop = withoutComments.indexOf("items=\"${page.rows}\"");
        int paging = withoutComments.indexOf("${page.hasPrevious or page.hasNext}");
        assertThat(rowsLoop).isGreaterThanOrEqualTo(0);
        assertThat(paging).isGreaterThan(rowsLoop);
        assertThat(occurrences(withoutComments, "encounter.formlist.formLastpage")).isEqualTo(1);
        assertThat(occurrences(withoutComments, "encounter.formlist.formNextPage")).isEqualTo(1);
        assertThat(withoutComments)
                .contains("<a href=\"${carlos:forHtmlAttribute(page.previousUrl)}\">")
                .contains("<a href=\"${carlos:forHtmlAttribute(page.nextUrl)}\">");
    }

    private static HistoryEntry entry(String formId, String label, int id, LocalDateTime timestamp) {
        return new HistoryEntry(new RecordRef(formId, id), 1001, formId, label, timestamp, timestamp,
                "999998", id == 1, Boolean.TRUE, null, "/form/native?form=" + formId + "&demographic_no=1001&formId=" + id);
    }

    private static int occurrences(String source, String needle) {
        int count = 0;
        for (int at = source.indexOf(needle); at >= 0; at = source.indexOf(needle, at + needle.length())) {
            count++;
        }
        return count;
    }
}
