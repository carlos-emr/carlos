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
package io.github.carlos_emr.carlos.flowsheet;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Flowsheet editor JSP regressions")
@Tag("unit")
@Tag("fast")
@Tag("security")
class FlowSheetEditorJspRegressionTest {

    private static final Path EDIT_FLOWSHEET_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp");
    private static final Path EDIT_FLOWSHEET_JS =
            Path.of("src/main/webapp/js/encounter/flowsheet/carlosEditFlowsheet.js");
    private static final Path PRINT_FLOWSHEET_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp");
    private static final Path CHART_FLOWSHEET_JSP = PRINT_FLOWSHEET_JSP.resolveSibling("TemplateFlowSheet.jsp");
    private static final Path CHART_FLOWSHEET_PAGE = PRINT_FLOWSHEET_JSP.resolveSibling("TemplateFlowSheetPage.jspf");
    private static final Path CHART_FLOWSHEET_JS =
            Path.of("src/main/webapp/js/encounter/flowsheet/carlosTemplateFlowsheet.js");
    private static final Path HEALTH_TRACKER_PAGE = PRINT_FLOWSHEET_JSP.resolveSibling("HealthTrackerPage.jspf");
    private static final Path PAGE_UTIL_DIR =
            Path.of("src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil");
    private static final Path EDIT_FLOWSHEET_ASSEMBLER =
            PAGE_UTIL_DIR.resolve("CarlosEditFlowsheetViewModelAssembler.java");
    private static final Path CHART_FLOWSHEET_ASSEMBLER =
            PAGE_UTIL_DIR.resolve("CarlosTemplateFlowsheetViewModelAssembler.java");
    private static final Path PRINT_FLOWSHEET_ASSEMBLER =
            PAGE_UTIL_DIR.resolve("CarlosTemplateFlowsheetPrintViewModelAssembler.java");
    private static final Path HEALTH_TRACKER_ASSEMBLER =
            PAGE_UTIL_DIR.resolve("CarlosHealthTrackerViewModelAssembler.java");
    private static final Path FLOWSHEET_WINDOW_CONTROLLER =
            PAGE_UTIL_DIR.resolve("FlowsheetWindowController.java");
    private static final Path PACKAGED_FAVICON =
            Path.of("src/main/webapp/images/favicon.ico");

    @Test
    @DisplayName("dynamic customization forms should copy the CSRF token before submission")
    void dynamicCustomizationFormsShouldCopyCsrfTokenBeforeSubmission() throws IOException {
        String jsp = Files.readString(EDIT_FLOWSHEET_JSP, StandardCharsets.UTF_8);
        String script = Files.readString(EDIT_FLOWSHEET_JS, StandardCharsets.UTF_8);
        String assembler = Files.readString(EDIT_FLOWSHEET_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("/js/encounter/flowsheet/carlosEditFlowsheet.js")
                .contains("carlos:forJsonAttribute(page.settings)");
        assertThat(assembler)
                .contains("The security token is unavailable. Reload this page and try again.");
        assertThat(script)
                .contains("input[name=\"CSRF-TOKEN\"]")
                .contains("csrfInput.name = 'CSRF-TOKEN'")
                .contains("csrfInput.value = csrfElement.value")
                .contains("if (!appendCsrfToken(form))")
                .contains("The security token is unavailable. Reload this page and try again.")
                .containsSubsequence("if (!appendCsrfToken(form))", "return;", "form.submit();");
    }

    @Test
    void shouldAskForAMeasurement_beforeAddingOneToAFlowsheet() throws IOException {
        String form = Files.readString(EDIT_FLOWSHEET_JSP, StandardCharsets.UTF_8).replaceAll("\\s+", " ");

        assertThat(form).containsPattern("<select name=\"measurement\"[^>]* required[^>]*> <option value=\"\">");
    }

    @Test
    void shouldAskWhomTheFlowsheetIsFor_beforeSavingANewOne() throws IOException {
        String form = Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetAdd.jsp"), StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        String script = Files.readString(Path.of("src/main/webapp/js/encounter/flowsheet/carlosFlowsheetAdd.js"),
                StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/"
                        + "CarlosFlowsheetEditorViewModelAssembler.java"), StandardCharsets.UTF_8);

        assertThat(form).containsPattern("<select name=\"scope\"[^>]* required[^>]*> <option value=\"\">")
                .contains("data-on-click=\"encounter.flowsheetAdd.save\"");
        assertThat(script).containsSubsequence("function saveFlowsheet()", "reportValidity()", "return;",
                "settings.saveUrl");
        assertThat(assembler).contains("\"/admin/FlowsheetAdd\"");
    }

    @Test
    void shouldListOnlyDisplayableRows_onTheFlowsheetPageAndItsPrint() throws IOException {
        // The rules decide which rows a patient's flowsheet has, so the list is read after they ran.
        for (Path assembler : new Path[] {CHART_FLOWSHEET_ASSEMBLER, PRINT_FLOWSHEET_ASSEMBLER}) {
            assertThat(Files.readString(assembler, StandardCharsets.UTF_8)).as(assembler.toString())
                    .containsSubsequence("mFlowsheet.getMessages(mi);", "mFlowsheet.getDisplayedItems(mi, measurementTypeBeanHandler)", "displayed.id()")
                    .doesNotContain("mFlowsheet.getVisibleMeasurementList()", "getMeasurementDisplayName(", "getEntryType(");
        }
        assertThat(Files.readString(CHART_FLOWSHEET_PAGE, StandardCharsets.UTF_8))
                .contains("items=\"${page.rows}\"");
        assertThat(Files.readString(PRINT_FLOWSHEET_JSP, StandardCharsets.UTF_8))
                .contains("items=\"${page.itemRows}\"");
    }

    @Test
    void shouldEscapeHeadingsAndFilterByStableCodes_whileSupportingOlderLabelLinks() throws IOException {
        assertThat(Files.readString(CHART_FLOWSHEET_ASSEMBLER, StandardCharsets.UTF_8))
                .containsSubsequence("getParameterValues(\"selectedMeasurement\")", "getParameter(\"selectedItems\")",
                        "String rowHeading = displayed.rowHeading(item);",
                        "selectedCodes.contains(measure)", "selectedLabels.contains(prevName)",
                        "rowHeading,", "rowHeading,", "prevName.hashCode()");
        assertThat(Files.readString(PRINT_FLOWSHEET_ASSEMBLER, StandardCharsets.UTF_8))
                .containsSubsequence("String rowHeading = displayed.rowHeading(item);", "rowHeading,");
        assertThat(Files.readString(CHART_FLOWSHEET_PAGE, StandardCharsets.UTF_8))
                .containsSubsequence("id=\"${carlos:forHtmlAttribute(row.itemId)}\"",
                        "data-carlos-tooltip-header=\"${carlos:forHtmlAttribute(row.tooltipHeader)}\"",
                        "value=\"${carlos:forHtmlAttribute(row.itemId)}\"",
                        "<carlos:encode value=\"${row.rowHeading}\"/>");
        assertThat(Files.readString(PRINT_FLOWSHEET_JSP, StandardCharsets.UTF_8))
                .contains("<carlos:encode value=\"${row.heading}\"/>");
        assertThat(Files.readString(CHART_FLOWSHEET_JSP, StandardCharsets.UTF_8))
                .contains("/js/encounter/flowsheet/carlosTemplateFlowsheet.js");
        assertThat(Files.readString(CHART_FLOWSHEET_JS, StandardCharsets.UTF_8))
                .containsSubsequence("&selectedMeasurement=", "encodeURIComponent(elements[i].value)");
    }

    @Test
    void shouldWarnAboutAnUnavailableInput_withoutRevealingHiddenRows() throws IOException {
        assertThat(Files.readString(HEALTH_TRACKER_ASSEMBLER, StandardCharsets.UTF_8))
                .containsSubsequence("mType.getEntryType(measure)", "!entryType.unavailable() || hidden",
                        "continue;", "String.valueOf(mtypeBean.getId())", "entryType.unavailable()");
        assertThat(Files.readString(HEALTH_TRACKER_PAGE, StandardCharsets.UTF_8))
                .containsSubsequence("<c:when test=\"${card.entryUnavailable}\">",
                        "encounter.healthtracker.entryUnavailable",
                        "entry-controls",
                        "name=\"${carlos:forHtmlAttribute(card.fieldName)}_definition\"",
                        "value=\"${carlos:forHtmlAttribute(card.definitionId)}\"",
                        "<c:if test=\"${not card.entryUnavailable and page.canWriteFlowsheetBase}\">",
                        "add-box",
                        "history-strip");
    }

    @Test
    void shouldReadPreventions_beforeTheRemindersAreWorkedOut() throws IOException {
        for (Path assembler : new Path[] {CHART_FLOWSHEET_ASSEMBLER, PRINT_FLOWSHEET_ASSEMBLER, HEALTH_TRACKER_ASSEMBLER}) {
            assertThat(Files.readString(assembler, StandardCharsets.UTF_8)).as(assembler.toString())
                    .containsSubsequence("mi.getMeasurements(", "mi.getPreventions(", "mFlowsheet.getMessages(mi);");
        }
    }

    @Test
    void shouldOpenTheFlowsheetOfThisChart_onEveryPageForAPatient() throws IOException {
        // A flowsheet made for one patient or provider is not registered under its name alone.
        String controller = Files.readString(FLOWSHEET_WINDOW_CONTROLLER, StandardCharsets.UTF_8);
        String[] handlers = {
                "public String flowsheet(",
                "public String healthTracker(",
                "public String print(",
                "public String customization(",
                "public String customizedMeasurement("
        };
        for (String handler : handlers) {
            int start = controller.indexOf(handler);
            assertThat(start).as(handler).isGreaterThanOrEqualTo(0);
            int nextHandler = controller.indexOf("public String ", start + handler.length());
            int nextPrivate = controller.indexOf("private ", start + handler.length());
            int end = controller.length();
            if (nextHandler > start) {
                end = Math.min(end, nextHandler);
            }
            if (nextPrivate > start) {
                end = Math.min(end, nextPrivate);
            }
            String body = controller.substring(start, end).replaceAll("\\s+", "");
            assertThat(body).as(handler)
                    .containsPattern("mFlowsheet=(?:MeasurementTemplateFlowSheetConfig\\.getInstance\\(\\)|templateConfig)"
                            + "\\.getFlowSheet\\(\\w+,\\w+,\\w+,\\w+\\);");
        }
    }

    @Test
    void shouldShowTheSavedChangeNotice_whenCustomFlowsheetRefreshIsPending() throws IOException {
        Path jsDir = Path.of("src/main/webapp/js/encounter/flowsheet");
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/pageUtil/"
                        + "CarlosFlowsheetEditorViewModelAssembler.java"), StandardCharsets.UTF_8);
        assertThat(Files.readString(jsDir.resolve("carlosFlowsheetAdd.js"), StandardCharsets.UTF_8))
                .contains("data.refreshPending", "settings.managerUrl + pending");
        assertThat(assembler).contains("ViewFlowsheetManager");
        assertThat(Files.readString(jsDir.resolve("carlosFlowsheetManager.js"), StandardCharsets.UTF_8))
                .contains("get('refreshPending')", "!xml.refreshPending");
        assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetManager.jsp"), StandardCharsets.UTF_8))
                .contains("flowsheet.refreshPending");
    }

    @Test
    void shouldTellTheAdministrator_whenAFlowsheetOrItemCouldNotBeSaved() throws IOException {
        Path jsDir = Path.of("src/main/webapp/js/encounter/flowsheet");
        assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetAdd.jsp"), StandardCharsets.UTF_8))
                .contains("id=\"save-error\" role=\"alert\" hidden");
        assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetItemEditor.jsp"), StandardCharsets.UTF_8))
                .contains("id=\"save-error\" role=\"alert\" hidden");
        for (String scriptName : new String[] {"carlosFlowsheetAdd.js", "carlosFlowsheetItemEditor.js"}) {
            assertThat(Files.readString(jsDir.resolve(scriptName), StandardCharsets.UTF_8)).as(scriptName)
                    .containsSubsequence(".catch(", "getElementById('save-error').hidden = false");
        }
    }

    @Test
    @DisplayName("flowsheet pages should reference the packaged context-relative favicon")
    void shouldReferencePackagedFavicon_forFlowsheetPages() throws IOException {
        assertThat(PACKAGED_FAVICON).isRegularFile();

        for (Path jspPath : new Path[] {EDIT_FLOWSHEET_JSP, PRINT_FLOWSHEET_JSP}) {
            assertThat(Files.readString(jspPath, StandardCharsets.UTF_8))
                    .as(jspPath.toString())
                    .contains("${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico")
                    .doesNotContain("href=\"ico/");
        }
    }
}
