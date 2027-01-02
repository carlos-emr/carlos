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
package io.github.carlos_emr.carlos.waitinglist;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Source-level guards for issue #4229: the Master Record pages must take waiting-list
 * availability from {@code DemographicEditController} (and so from
 * {@link WaitingListAvailabilityService}) instead of re-deriving it, and the
 * waiting-list pages must encode list names, notes and dates they print.
 *
 * <p>The installed-browser check {@code scripts/waiting-list-playwright-checks.js}
 * proves the rendered behaviour; this test fails fast in CI if the inverted switch
 * or an unencoded value comes back.</p>
 *
 * @since 2026-10-15
 */
@DisplayName("Waiting-list Master Record JSP regressions (#4229)")
@Tag("unit")
@Tag("waitinglist")
class WaitingListMasterRecordJspRegressionTest {

    private static final Path DEMOGRAPHIC_JSP_DIR = Path.of("src/main/webapp/WEB-INF/jsp/demographic");
    private static final Path EDIT_JSP = DEMOGRAPHIC_JSP_DIR.resolve("edit.jsp");
    private static final Path EDIT_FORM_CLINICAL_JSP = DEMOGRAPHIC_JSP_DIR.resolve("edit-form-clinical.jsp");
    private static final Path DEMOGRAPHIC_EDIT_CONTROLLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicEditController.java");
    private static final Path DEMOGRAPHIC_EDIT_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicEditPageViewModelAssembler.java");
    private static final Path REPORT_INDEX_JSP = Path.of("src/main/webapp/WEB-INF/jsp/report/reportindex.jsp");
    private static final Path DISPLAY_WAITING_LIST_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp");
    private static final Path EDIT_WAITING_LIST_NAME_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp");

    /** The shape of the inverted switch: read-only whenever the feature is ON. */
    private static final Pattern INVERTED_SWITCH = Pattern.compile(
            "\"true\"\\.equals\\(oscarProps\\.getProperty\\(\"DEMOGRAPHIC_WAITING_LIST\"\\)\\)\\)\\s*\\{\\s*wLReadonly\\s*=\\s*\"readonly\"");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"edit.jsp", "edit-form-clinical.jsp", "edit-form-personal.jsp", "edit-view.jsp"})
    @DisplayName("should never make the waiting list read-only because the feature is switched on")
    void shouldNotInvertTheFeatureSwitch_inMasterRecordPages(String page) throws IOException {
        String jsp = read(DEMOGRAPHIC_JSP_DIR.resolve(page));

        assertThat(INVERTED_SWITCH.matcher(jsp).find()).as(page).isFalse();
    }

    @Test
    @DisplayName("should show the Waiting List link as the controller decided")
    void shouldGateTheWaitingListLink_onTheControllersAttribute() throws IOException {
        String jsp = read(EDIT_JSP);
        String controller = read(DEMOGRAPHIC_EDIT_CONTROLLER);

        assertThat(jsp).contains("<c:if test=\"${requestScope.waitingListLinkVisible}\">")
                .contains("/waitinglist/SetupDisplayPatientWaitingList?demographic_no=${carlos:forUriComponent(editPage.demographicNo)}")
                .doesNotContain("WaitingList.getInstance()");
        assertThat(controller)
                .contains("model.addAttribute(\"waitingListLinkVisible\", waitingListAvailabilityService.hasCurrentLists());");
    }

    @Test
    @DisplayName("should offer and enable exactly the lists the controller supplies")
    void shouldOfferTheSuppliedLists_inTheEditForm() throws IOException {
        String jsp = read(EDIT_FORM_CLINICAL_JSP);
        String controller = read(DEMOGRAPHIC_EDIT_CONTROLLER);
        String assembler = read(DEMOGRAPHIC_EDIT_ASSEMBLER);

        assertThat(jsp).contains("<c:forEach items=\"${requestScope.selectableWaitingLists}\" var=\"wln\">")
                .contains("${editPage.waitingListEditable ? '' : 'readonly'}")
                // The controller looks up the group. Reading it in the page would throw a
                // NullPointerException for a session without a provider preference.
                .doesNotContain("waitingListNameDao.findCurrentByGroup(");
        assertThat(controller)
                .contains("model.addAttribute(\"selectableWaitingLists\", waitingListAvailabilityService.findSelectableLists(")
                .contains("selectableWaitingLists(model),");
        assertThat(assembler).contains("selectableWaitingLists != null && !selectableWaitingLists.isEmpty(),");
    }

    @Test
    @DisplayName("should encode the list name, note and date the edit form prints")
    void shouldEncodeWaitingListValues_inTheEditForm() throws IOException {
        String jsp = read(EDIT_FORM_CLINICAL_JSP);

        assertThat(jsp).contains("<carlos:encode value=\"${wln.name}\" context=\"html\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(wln.id)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.waitingListNote)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(editPage.waitingListReferralDate)}\"")
                .doesNotContain(">${wln.name}")
                .doesNotContain("<%=wln.getName()%>")
                .doesNotContain("value=\"${wln.id}\"")
                .doesNotContain("value=\"${editPage.waitingListNote}\"")
                .doesNotContain("value=\"${editPage.waitingListReferralDate}\"")
                .doesNotContain("value=\"<%=wlnote%>\"")
                .doesNotContain("value=\"<%=wlReferralDate%>\"");
    }

    private static final Path REPORT_INDEX_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/report/gate/ReportIndexViewModelAssembler.java");

    @Test
    @DisplayName("should give the waiting-list management page a Report menu entry while the feature is on")
    void shouldLinkWaitingListManagement_fromTheReportIndex() throws IOException {
        String jsp = read(REPORT_INDEX_JSP);
        String assembler = read(REPORT_INDEX_ASSEMBLER);
        int gate = jsp.indexOf("<c:if test=\"${page.showWaitingList}\">");
        int link = jsp.indexOf("/waitinglist/SetupDisplayWaitingList");

        assertThat(gate).isNotNegative();
        assertThat(link).isGreaterThan(gate);
        assertThat(jsp).contains("<fmt:message key=\"report.reportindex.btnWaiting\"/>");
        assertThat(assembler)
                .contains("properties.getProperty(\"DEMOGRAPHIC_WAITING_LIST\")")
                .contains("\"_demographic\", SecurityInfoManager.READ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DisplayWaitingList.jsp", "EditWaitingListName.jsp"})
    @DisplayName("should encode list names on the waiting-list management pages")
    void shouldEncodeListNames_onManagementPages(String page) throws IOException {
        Path path = "DisplayWaitingList.jsp".equals(page) ? DISPLAY_WAITING_LIST_JSP : EDIT_WAITING_LIST_NAME_JSP;
        String jsp = read(path);

        assertThat(jsp).contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>")
                .contains("<carlos:encode value=\"${list.name}\"/>")
                .doesNotContain(">${list.name}", "name %>", "<%=name");
    }
}
