/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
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
package io.github.carlos_emr.carlos.appointment;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@DisplayName("Appointment JSP Routing Unit Tests")
@Tag("unit")
@Tag("appointment")
class AppointmentJspRoutingTest {

    private static final Pattern FORCE_WINDOW_PATHS_PATTERN = Pattern.compile(
            "(?:(?:var|let|const)\\s+)?(?:window\\.)?forceWindowPaths\\s*=\\s*(?:(?:window\\.)?forceWindowPaths\\s*\\|\\|\\s*)?\\[(?<body>[\\s\\S]*?)]\\s*;?");
    private static final Pattern POPUP_FOCUS_PAGE_RETURN_PATTERN = Pattern.compile(
            "function\\s+popupFocusPage\\s*\\([^)]*\\)\\s*\\{[\\s\\S]*?return\\s+popup;\\s*}");

    @Test
    void shouldUseTheSavedAppointmentIdAndRefuseStaleEditsOnTheRecordCard() throws Exception {
        String service = readJspContent("src/main/java/io/github/carlos_emr/carlos/appointment/service/AppointmentCardSaveService.java");
        String controller = readJspContent("src/main/java/io/github/carlos_emr/carlos/appointment/gate/ViewAppointmentWriteController.java");
        assertThat(service).containsSubsequence("scheduleManager.addAppointment(", "savedApptId = appointment.getId()",
                "Appointment updated = scheduleManager.updateAppointment(", "savedApptId = updated.getId()",
                "OtherIdManager.saveIdAppointment(savedApptId,", "eventService.appointmentCreated(this, savedApptId.toString()")
                .doesNotContain("search_appt_no(");
        assertThat(controller).containsSubsequence("cardSaveService.saveAndBuildCard(",
                "catch (AppointmentUpdateException", "AppointmentEditConflict.refuse(request, response)",
                "return \"appointment/appointmentEditConflict\"");
    }

    @Test
    void shouldRouteLiveAppointmentCallers_directlyToFinalTargets() throws IOException {
        String editAppointment = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/editappointment.jsp");
        String editAppointmentJs = readJspContent("src/main/webapp/js/appointment/editAppointment.js");
        String addAppointment = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/addappointment.jsp");
        String editRepeat = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/appointmenteditrepeatbooking.jsp");
        String groupRecords = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/appointmentgrouprecords.jsp");
        String addRecord = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/appointmentaddarecord.jsp");
        String updateRecord = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/appointmentupdatearecord.jsp");
        String resultJs = readJspContent("src/main/webapp/js/appointment/appointmentResult.js");
        String providerDay = readJspContent("src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp");
        String demographicApptHistory = readJspContent("src/main/webapp/WEB-INF/jsp/demographic/demographicappthistory.jsp");
        String ticklerAdd = readJspContent("src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp");
        String addAlternateContact = readJspContent("src/main/webapp/WEB-INF/jsp/demographic/AddAlternateContact.jsp");
        String oscarJs = readJspContent("src/main/webapp/share/javascript/Oscar.js");
        String globalJs = readJspContent("src/main/webapp/js/global.js");

        assertThat(editAppointment).contains("/demographic/DemographicSearchChoosePatient\"");
        assertThat(editAppointment).contains("/appointment/UpdateRecord");
        assertThat(editAppointment).contains("/appointment/DeleteRecord");
        assertThat(editAppointment).contains("/appointment/appointmentgrouprecords");
        assertThat(editAppointment).contains("/appointment/CutRecord");
        assertThat(editAppointment).contains("/appointment/appointmentcopyrecord");
        assertThat(editAppointment).contains("/appointment/appointmentviewrecordcard");
        assertThat(editAppointment).doesNotContain("/appointment/appointmentcontrol");
        assertThat(editAppointmentJs).contains("settings.repeatActionUrl");
        assertThat(editAppointment).doesNotContain("appointmenteditrepeatbooking.jsp");
        String printReceiptButton = extractInputElement(editAppointment, "printReceiptButton");
        assertThat(printReceiptButton)
                .as("the receipt update must use the same validated submit path as a normal update")
                .contains(
                        "formaction=\"${pageContext.request.contextPath}/appointment/UpdateRecord\"",
                        "data-on-click=\"appointmentEdit.prepareUpdate\"",
                        "data-print-receipt=\"1\"");
        assertThat(editAppointmentJs)
                .as("the validated submit path must reserve the receipt window and explain a failed handoff")
                .contains(
                        "if (document.EDITAPPT.printReceipt.value === '1')",
                        "reserveAppointmentReceiptWindow()",
                        "popupFocusPage(350, 750, '', 'appointmentReceipt')",
                        "receiptDocument.title = message('receiptTitle')",
                        "receiptDocument.body.textContent = message('receiptPending')");
        assertThat(globalJs)
                .as("popupFocusPage must return the reserved window so callers can manage its lifecycle")
                .containsPattern(POPUP_FOCUS_PAGE_RETURN_PATTERN);

        assertThat(addAppointment).contains("/appointment/AddRecord");
        assertThat(addAppointment).contains("/appointment/appointmentgrouprecords");
        assertThat(addAppointment).contains("/demographic/DemographicSearchChoosePatient\"");
        assertThat(addAppointment).doesNotContain("/appointment/appointmentcontrol");
        assertThat(readJspContent("src/main/java/io/github/carlos_emr/carlos/appointment/web/AddAppointmentViewModelAssembler.java"))
                .contains("/appointment/appointmentrepeatbooking");
        assertThat(addAppointment).contains("id=\"addButton\" class=\"btn btn-primary\"");
        assertThat(addAppointment).contains("formaction=\"${pageContext.request.contextPath}/appointment/AddRecord\"");
        assertThat(addAppointment).doesNotContain("appointmentrepeatbooking.jsp");

        for (String operation : List.of("Add", "Update", "Cancel", "Delete")) {
            assertThat(editRepeat).contains("action=\"${ctx}/appointment/appointmenteditrepeatbooking" + operation + "\"");
            assertThat(groupRecords).contains(
                    "action=\"${pageContext.request.contextPath}/appointment/appointmentgrouprecords" + operation + "\"");
        }

        assertThat(addRecord).contains("/appointment/printappointment?appointment_no=");
        assertThat(addRecord).contains("pageContext.request.contextPath");
        assertThat(addRecord).contains("carlos:forUriComponent(apptId)");
        assertThat(addRecord).doesNotContain("printappointment.jsp?appointment_no=");

        assertThat(updateRecord).contains("/appointment/printappointment?appointment_no=");
        assertThat(updateRecord).contains("pageContext.request.contextPath");
        assertThat(updateRecord).contains("carlos:forUriComponent(appointmentNo)");
        assertThat(resultJs)
                .as("the update result must reuse the dedicated receipt window, not its own attachment window")
                .contains("popupFocusPage(350, 750,", "'appointmentReceipt'");
        assertThat(updateRecord).doesNotContain("printappointment.jsp?appointment_no=");

        String dayAssembler = readJspContent(
                "src/main/java/io/github/carlos_emr/carlos/provider/web/ScheduleDayViewModelAssembler.java");
        String dayScript = readJspContent("src/main/webapp/js/provider/appointmentDay.js");
        assertThat(dayAssembler).contains("/appointment/addappointment?");
        assertThat(dayAssembler).contains("/appointment/editappointment?");
        assertThat(providerDay + dayAssembler + dayScript).doesNotContain("/appointment/appointmentcontrol");
        assertThat(dayScript).contains("return ctx + '/appointment/addappointment'");
        assertThat(providerDay + dayAssembler + dayScript).doesNotContain("/appointment/addappointment.jsp");

        String apptHistoryAssembler = readJspContent(
                "src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicApptHistoryViewModelAssembler.java");
        assertThat(apptHistoryAssembler).containsSubsequence(
                "LocalAddress.of(\"/appointment/editappointment\")",
                ".with(\"demographic_no\", canonicalPatient)");
        assertThat(demographicApptHistory).contains("data-url=\"${carlos:forHtmlAttribute(row.editUrl)}\"");
        assertThat(demographicApptHistory + apptHistoryAssembler).doesNotContain("/appointment/appointmentcontrol");

        assertThat(ticklerAdd).contains("action=\"${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient\"");
        assertThat(ticklerAdd).doesNotContain("/appointment/appointmentcontrol");

        assertThat(addAlternateContact).contains("action=\"${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient\"");
        assertThat(addAlternateContact).doesNotContain("/appointment/appointmentcontrol");

        Matcher forceWindowPathsMatcher = FORCE_WINDOW_PATHS_PATTERN.matcher(oscarJs);
        assertThat(forceWindowPathsMatcher.find())
                .as("Oscar.js should declare the forceWindowPaths list")
                .isTrue();
        String forceWindowPathsBody = forceWindowPathsMatcher.group("body");
        assertThat(forceWindowPathsBody)
                .as("forceWindowPaths should include the 'addappointment' route")
                .contains("'addappointment'");
        assertThat(forceWindowPathsBody)
                .as("forceWindowPaths should include the 'editappointment' route")
                .contains("'editappointment'");
        assertThat(oscarJs).doesNotContain("appointmentcontrol.jsp");

        assertNoRouteToTheDispatcher();
    }

    /**
     * Regression test for the direct-call refactor that removed the
     * appointmentcontrol dispatcher entirely.
     *
     * <p>The original blank-page bug came from routing the edit popup through
     * appointmentcontrol.jsp, which then nested into other pages.
     * Known live callers must now go directly to their final endpoints so the
     * dispatcher route is not part of the flow anymore.</p>
     */
    @Test
    void shouldNotReferenceAppointmentControl_inLiveCallersOrRoutes() throws IOException {
        String editAppointment = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/editappointment.jsp");
        String addAppointment = readJspContent("src/main/webapp/WEB-INF/jsp/appointment/addappointment.jsp");
        String providerDay = readJspContent("src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp");
        String demographicApptHistory = readJspContent("src/main/webapp/WEB-INF/jsp/demographic/demographicappthistory.jsp");
        String ticklerAdd = readJspContent("src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp");
        String addAlternateContact = readJspContent("src/main/webapp/WEB-INF/jsp/demographic/AddAlternateContact.jsp");
        String oscarJs = readJspContent("src/main/webapp/share/javascript/Oscar.js");

        assertThat(editAppointment).doesNotContain("/appointment/appointmentcontrol");
        assertThat(addAppointment).doesNotContain("/appointment/appointmentcontrol");
        assertThat(providerDay).doesNotContain("/appointment/appointmentcontrol");
        assertThat(demographicApptHistory).doesNotContain("/appointment/appointmentcontrol");
        assertThat(ticklerAdd).doesNotContain("/appointment/appointmentcontrol");
        assertThat(addAlternateContact).doesNotContain("/appointment/appointmentcontrol");
        assertNoRouteToTheDispatcher();
        assertThat(oscarJs).doesNotContain("appointmentcontrol.jsp");
    }

    private static void assertNoRouteToTheDispatcher() {
        // The same question finds a route that exists.
        assertThat(PageRoutes.has("/appointment/AddRecord")).isTrue();
        assertThat(PageRoutes.has("/appointment/appointmentcontrol")).isFalse();
    }

    private String readJspContent(String path) throws IOException {
        return Files.readString(Path.of(path), StandardCharsets.UTF_8);
    }

    private String extractInputElement(String pageSource, String id) {
        String idAttribute = "id=\"" + id + "\"";
        int idIndex = pageSource.indexOf(idAttribute);
        assertThat(idIndex)
                .as("the page should contain input %s", id)
                .isNotNegative();

        int inputStart = pageSource.lastIndexOf("<input", idIndex);
        int nextInput = pageSource.indexOf("<input", idIndex + idAttribute.length());
        assertThat(inputStart).isNotNegative();
        assertThat(nextInput).isGreaterThan(inputStart);
        return pageSource.substring(inputStart, nextInput);
    }
}
