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
    private static final Path PRINT_FLOWSHEET_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp");
    private static final Path UPDATE_FLOWSHEET_JSP = EDIT_FLOWSHEET_JSP.resolveSibling("UpdateFlowsheet.jsp");
    private static final Path CHART_FLOWSHEET_PAGE = PRINT_FLOWSHEET_JSP.resolveSibling("TemplateFlowSheetPage.jspf");
    private static final Path HEALTH_TRACKER_PAGE = PRINT_FLOWSHEET_JSP.resolveSibling("HealthTrackerPage.jspf");
    private static final Path PACKAGED_FAVICON =
            Path.of("src/main/webapp/images/favicon.ico");

    @Test
    @DisplayName("dynamic customization forms should copy the CSRF token before submission")
    void dynamicCustomizationFormsShouldCopyCsrfTokenBeforeSubmission() throws IOException {
        String jsp = Files.readString(EDIT_FLOWSHEET_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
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

        assertThat(form).containsPattern("<select name=\"scope\"[^>]* required[^>]*> <option value=\"\">")
                .containsSubsequence("function saveFlowsheet()", "getElementById('theForm').reportValidity()", "return;",
                        "/admin/FlowsheetAdd'");
    }

    @Test
    void shouldListOnlyDisplayableRows_onTheFlowsheetPageAndItsPrint() throws IOException {
        // The rules decide which rows a patient's flowsheet has, so the list is read after they ran.
        for (Path page : new Path[] {CHART_FLOWSHEET_PAGE, PRINT_FLOWSHEET_JSP}) {
            assertThat(Files.readString(page, StandardCharsets.UTF_8)).as(page.toString())
                    .containsSubsequence("mFlowsheet.getMessages(mi);", "mFlowsheet.getDisplayedItems(mi)", "displayed.id()")
                    .doesNotContain("mFlowsheet.getVisibleMeasurementList()", "getMeasurementDisplayName(", "getEntryType(");
        }
    }

    @Test
    void shouldEscapeHeadingsAndFilterByStableCodes_whileSupportingOlderLabelLinks() throws IOException {
        for (Path page : new Path[] {CHART_FLOWSHEET_PAGE, PRINT_FLOWSHEET_JSP}) {
            assertThat(Files.readString(page)).as(page.toString())
                    .containsSubsequence("String rowHeading = displayed.rowHeading(item);",
                            "<carlos:encode value='<%= rowHeading %>' context=\"html\"/>");
        }
        assertThat(Files.readString(CHART_FLOWSHEET_PAGE))
                .contains("SafeEncode.forHtmlAttribute(rowHeading)")
                .containsSubsequence("&selectedMeasurement=", "encodeURIComponent(elements[i].value)",
                        "getParameterValues(\"selectedMeasurement\")", "getParameter(\"selectedItems\")",
                        "selectedCodes.contains(measure)", "selectedLabels.contains(prevName)",
                        "SafeEncode.forHtmlAttribute(measure)", "prevName.hashCode()");
    }

    @Test
    void shouldWarnAboutAnUnavailableInput_withoutRevealingHiddenRows() throws IOException {
        assertThat(Files.readString(HEALTH_TRACKER_PAGE))
                .containsSubsequence("mType.getEntryType(measure)", "!entry.unavailable() || !hidden.isEmpty()",
                        "continue;", "if (entry.unavailable())", "encounter.healthtracker.entryUnavailable",
                        "entry-controls", "fieldName + \"_definition\"", "mtypeBean.getId()",
                        "if (!entry.unavailable())", "add-box", "history-strip");
    }

    @Test
    void shouldReadPreventions_beforeTheRemindersAreWorkedOut() throws IOException {
        for (Path page : new Path[] {CHART_FLOWSHEET_PAGE, PRINT_FLOWSHEET_JSP, HEALTH_TRACKER_PAGE}) {
            assertThat(Files.readString(page, StandardCharsets.UTF_8)).as(page.toString())
                    .containsSubsequence("mi.getMeasurements(", "mi.getPreventions(", "mFlowsheet.getMessages(mi);");
        }
    }

    @Test
    void shouldOpenTheFlowsheetOfThisChart_onEveryPageForAPatient() throws IOException {
        // A flowsheet made for one patient or provider is not registered under its name alone.
        for (Path page : new Path[] {CHART_FLOWSHEET_PAGE, PRINT_FLOWSHEET_JSP, HEALTH_TRACKER_PAGE,
                EDIT_FLOWSHEET_JSP, UPDATE_FLOWSHEET_JSP}) {
            assertThat(Files.readString(page, StandardCharsets.UTF_8).replaceAll("\\s+", "")).as(page.toString())
                    .containsPattern("mFlowsheet=templateConfig\\.getFlowSheet\\(\\w+,\\w+(\\.getLoggedInProviderNo\\(\\))?,"
                            + "\\w+(\\.\\w+\\(\\w+\\))?,\\w+\\);");
        }
    }

    @Test
    void shouldShowTheSavedChangeNotice_whenCustomFlowsheetRefreshIsPending() throws IOException {
        assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetAdd.jsp")))
                .contains("data.refreshPending", "ViewFlowsheetManager' + pending");
        assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling("FlowsheetManager.jsp")))
                .contains("get('refreshPending')", "!xml.refreshPending", "flowsheet.refreshPending");
    }

    @Test
    void shouldTellTheAdministrator_whenAFlowsheetOrItemCouldNotBeSaved() throws IOException {
        for (String page : new String[] {"FlowsheetAdd.jsp", "FlowsheetItemEditor.jsp"}) {
            assertThat(Files.readString(EDIT_FLOWSHEET_JSP.resolveSibling(page), StandardCharsets.UTF_8)).as(page)
                    .containsSubsequence(".fail(function", "getElementById('save-error').hidden = false",
                            "id=\"save-error\" role=\"alert\" hidden");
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
