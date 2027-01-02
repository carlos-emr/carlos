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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.Choice;
import io.github.carlos_emr.carlos.report.reportByTemplate.Parameter;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for Report by Template view models and access resolution helpers.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("fast")
@Tag("report")
@DisplayName("Report by Template view models and access helpers")
class ReportTemplateViewModelsUnitTest {

    @Test
    @DisplayName("should fail closed when security manager or user is missing")
    void shouldFailClosed_whenSecurityOrUserIsMissing() {
        ReportTemplateAccess access = ReportTemplateAccess.resolve(null, null);
        assertThat(access.canAuthor()).isFalse();
        assertThat(access.canViewGroups()).isFalse();
        assertThat(access.canRun()).isFalse();
        assertThat(access.editorOnly()).isFalse();

        ExtendedModelMap model = new ExtendedModelMap();
        access.applyTo(model);
        assertThat(model)
                .containsEntry("rbtCanAuthor", false)
                .containsEntry("rbtCanViewGroups", false)
                .containsEntry("rbtCanRun", false)
                .containsEntry("rbtEditorOnly", false);
    }

    @Test
    @DisplayName("should mark delegated author without report read as editor only")
    void shouldMarkEditorOnly_forDelegatedAuthorWithoutReportRead() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilegeReadOnly(user, "_admin.reporting", SecurityInfoManager.WRITE, null))
                .thenReturn(true);

        ReportTemplateAccess access = ReportTemplateAccess.resolve(security, user);
        assertThat(access.canAuthor()).isTrue();
        assertThat(access.canViewGroups()).isFalse();
        assertThat(access.canRun()).isFalse();
        assertThat(access.editorOnly()).isTrue();
    }

    @Test
    @DisplayName("should exclude group marker row zero and sort list items by title")
    void shouldBuildLibraryAndSortedList_withoutGroupMarkerRow() {
        RBTGroupManager groups = mock(RBTGroupManager.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        RBTGroup marker = new RBTGroup();
        marker.setGroupName("FAKE Group");
        marker.setTemplateId(0);
        RBTGroup member = new RBTGroup();
        member.setGroupName("FAKE Group");
        member.setTemplateId(7);
        when(groups.getTemplateGroups(user)).thenReturn(List.of("FAKE Group"));
        when(groups.getGroup(user, "FAKE Group")).thenReturn(List.of(marker, member));

        List<ReportObjectGeneric> raw = List.of(
                new ReportObjectGeneric("9", "Zeta", "FAKE desc Z"),
                new ReportObjectGeneric("7", "Alpha", "FAKE desc A"));

        ReportTemplateLibraryViewModel library =
                ReportTemplateLibraryViewModel.forLibrary(raw, groups, true, user);
        assertThat(library.groupOptions()).containsExactly(
                new ReportTemplateLibraryViewModel.GroupOption("FAKE Group", "7"));
        assertThat(library.templates()).extracting(ReportTemplateLibraryViewModel.TemplateRow::templateId)
                .containsExactly("9", "7");

        ReportTemplateLibraryViewModel list = ReportTemplateLibraryViewModel.forList(raw, "7");
        assertThat(list.groupOptions()).isEmpty();
        assertThat(list.templates()).extracting(ReportTemplateLibraryViewModel.TemplateRow::title)
                .containsExactly("Alpha", "Zeta");
        assertThat(list.templates()).extracting(ReportTemplateLibraryViewModel.TemplateRow::chosen)
                .containsExactly(true, false);
    }

    @Test
    @DisplayName("should build config view model with null-safe parameters and step numbers")
    void shouldBuildConfigViewModel_fromReportOrNull() {
        assertThat(ReportTemplateConfigViewModel.from(null).parameters()).isEmpty();
        assertThat(ReportTemplateConfigViewModel.from(null).runStepNumber()).isEqualTo(1);

        ArrayList<Choice> choices = new ArrayList<>(List.of(new Choice("F", "Female")));
        Parameter listParam = new Parameter("sex", Parameter.LIST, "Sex", choices);
        Parameter dateParam = new Parameter("since", Parameter.DATE, "Since", null);
        ReportObjectGeneric report = new ReportObjectGeneric(
                "42", "FAKE Title", "FAKE Desc", "sql", new ArrayList<>(List.of(listParam, dateParam)));

        ReportTemplateConfigViewModel vm = ReportTemplateConfigViewModel.from(report);
        assertThat(vm.templateId()).isEqualTo("42");
        assertThat(vm.templateType()).isEqualTo("sql");
        assertThat(vm.runStepNumber()).isEqualTo(3);
        assertThat(vm.parameters()).hasSize(2);
        assertThat(vm.parameters().get(0).choices()).containsExactly(
                new ReportTemplateConfigViewModel.ChoiceItem("F", "Female", "sexF"));
        assertThat(vm.parameters().get(1).dateFieldId()).isEqualTo("datefield1");
        assertThat(vm.parameters().get(1).calendarButtonId()).isEqualTo("obsdate1");
    }

    @Test
    @DisplayName("should build detail view model safely when report or xml is null")
    void shouldBuildDetailViewModel_safelyWhenNull() {
        ReportTemplateDetailViewModel empty = ReportTemplateDetailViewModel.from(null, null, null);
        assertThat(empty.templateId()).isEmpty();
        assertThat(empty.title()).isEmpty();
        assertThat(empty.description()).isEmpty();
        assertThat(empty.xml()).isEmpty();
    }

    @Test
    @DisplayName("should map sequenced results, withheld flags, and downloadable exports")
    void shouldBuildResultViewModel_forSequencedReport() {
        ReportObjectGeneric report = new ReportObjectGeneric("7", "FAKE Seq", "FAKE Desc");
        report.setSequence(true);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute("reportobject", report);
        request.setAttribute("sequenceLength", 2);
        request.setAttribute("sql-0", "  SELECT 1  ");
        request.setAttribute("resultsethtml-0", "<table class=\"reportTable\"></table>");
        request.setAttribute("csvWithheld-0", Boolean.FALSE);
        request.setAttribute("sql-1", "SELECT 2");
        request.setAttribute("resultsethtml-1", "Error text");
        request.setAttribute("csvWithheld-1", Boolean.TRUE);
        request.setAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE, "FAKE-token");
        request.setAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE, List.of(Boolean.TRUE, Boolean.FALSE));
        request.setAttribute("csvWithheldMb", 5);
        request.setAttribute("csvWithheldSetting", "report_by_template.max_csv_mb");

        ReportTemplateResultViewModel vm = ReportTemplateResultViewModel.from(request);
        assertThat(vm.sequenced()).isTrue();
        assertThat(vm.queries()).hasSize(2);
        assertThat(vm.queries().get(0).tableResult()).isTrue();
        assertThat(vm.queries().get(0).table()).isNotNull();
        assertThat(vm.queries().get(0).table().tableClass()).isEqualTo("reportTable");
        assertThat(vm.queries().get(0).table().rows()).isEmpty();
        assertThat(vm.queries().get(0).table().getHeaderRows()).isEmpty();
        assertThat(vm.queries().get(0).table().getBodyRows()).isEmpty();
        assertThat(vm.queries().get(0).csvWithheld()).isFalse();
        assertThat(vm.queries().get(1).tableResult()).isFalse();
        assertThat(vm.queries().get(1).table()).isNull();
        assertThat(vm.queries().get(1).csvWithheld()).isTrue();
        assertThat(vm.exports()).containsExactly(new ReportTemplateResultViewModel.ExportItem(0, 1));
        assertThat(vm.sqlLines()).containsExactly(
                new ReportTemplateResultViewModel.SqlLine(1, "SELECT 1"),
                new ReportTemplateResultViewModel.SqlLine(2, "SELECT 2"));
        assertThat(vm.csvWithheldMb()).isEqualTo(5);
        assertThat(vm.csvWithheldSetting()).isEqualTo("report_by_template.max_csv_mb");
    }

    @Test
    @DisplayName("should parse bare th headers, preserve classes, strip raw scripts, and retain trailing text")
    void shouldParseStructuredTable_fromReporterHtml() {
        String bareHeaderHtml = "<table class=\"reportTable\">\n"
                + "<th class=\"reportHeader\">Request Date</th><th class=\"reportHeader\">Note</th>"
                + "<tr class=\"reportRow1\"><td>2027-01-01</td>"
                + "<td>&lt;b&gt;FAKE&lt;/b&gt;<script>alert(1)</script><img src=x onerror=alert(2)></td></tr>"
                + "</table>\n";

        ReportTemplateResultViewModel.ResultTable bareTable =
                ReportTemplateResultViewModel.ResultTable.fromHtml(bareHeaderHtml);
        assertThat(bareTable.tableClass()).isEqualTo("reportTable");
        assertThat(bareTable.getHeaderRows()).containsExactly(
                new ReportTemplateResultViewModel.TableRow("", List.of(
                        new ReportTemplateResultViewModel.TableCell(true, "reportHeader", "Request Date"),
                        new ReportTemplateResultViewModel.TableCell(true, "reportHeader", "Note"))));
        assertThat(bareTable.getBodyRows()).containsExactly(
                new ReportTemplateResultViewModel.TableRow("reportRow1", List.of(
                        new ReportTemplateResultViewModel.TableCell(false, "", "2027-01-01"),
                        new ReportTemplateResultViewModel.TableCell(false, "", "<b>FAKE</b>"))));

        ReportTemplateResultViewModel.ResultTable budgetTable =
                ReportTemplateResultViewModel.ResultTable.fromHtml(
                        "<table id=\"report2\" class=\"reportTable display compact\">"
                                + "<thead><tr><th class=\"reportHeader\">Col</th></tr></thead>"
                                + "<tbody><tr><td>Val</td></tr></tbody></table>");
        assertThat(budgetTable.tableClass()).isEqualTo("reportTable display compact");
        assertThat(budgetTable.getHeaderRows()).hasSize(1);
        assertThat(budgetTable.getBodyRows()).hasSize(1);

        ReportTemplateResultViewModel.QueryResultItem emptyInr =
                new ReportTemplateResultViewModel.QueryResultItem(
                        0,
                        1,
                        "<table class=\"reportTable\">\n</table><center><font color=\"red\">No Results</font></center>",
                        true,
                        false,
                        ReportTemplateResultViewModel.ResultTable.fromHtml("<table class=\"reportTable\"></table>"));
        assertThat(emptyInr.getTrailingText()).isEqualTo("No Results");
    }

    @Test
    @DisplayName("should apply null-safe defaults for ResultTable, TableRow, TableCell, and QueryResultItem")
    void shouldApplyNullSafeDefaults_forResultTableRecords() {
        assertThat(ReportTemplateResultViewModel.ResultTable.fromHtml(null)).isNull();

        ReportTemplateResultViewModel.ResultTable defaulted =
                new ReportTemplateResultViewModel.ResultTable("   ", null);
        assertThat(defaulted.tableClass()).isEqualTo("reportTable");
        assertThat(defaulted.rows()).isEmpty();

        ReportTemplateResultViewModel.ResultTable noTable =
                ReportTemplateResultViewModel.ResultTable.fromHtml("not a table");
        assertThat(noTable.tableClass()).isEqualTo("reportTable");
        assertThat(noTable.rows()).isEmpty();

        ReportTemplateResultViewModel.TableRow row = new ReportTemplateResultViewModel.TableRow(null, null);
        assertThat(row.cssClass()).isEmpty();
        assertThat(row.cells()).isEmpty();
        assertThat(row.isHeaderRow()).isFalse();

        ReportTemplateResultViewModel.TableCell cell = new ReportTemplateResultViewModel.TableCell(true, null, null);
        assertThat(cell.cssClass()).isEmpty();
        assertThat(cell.text()).isEmpty();

        ReportTemplateResultViewModel.QueryResultItem item =
                new ReportTemplateResultViewModel.QueryResultItem(0, 1, null, false, false, null);
        assertThat(item.html()).isEmpty();
        assertThat(item.getTrailingText()).isEmpty();
    }
}
