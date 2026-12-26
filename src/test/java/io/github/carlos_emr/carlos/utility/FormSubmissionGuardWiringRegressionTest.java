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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.appointment.pageUtil.AppointmentGroupSubmission;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static wiring of the issue #4225 write-integrity controls: each guarded form renders its
 * submission token, each guarded action maps the refusal page, and the Master Record edit form
 * carries its record version. A form that silently loses its hidden field still saves, but saves
 * twice again, which no unit test of the actions would notice.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("security")
@DisplayName("Write-integrity wiring (issue #4225)")
class FormSubmissionGuardWiringRegressionTest {

    private static final Path WEBAPP = Path.of("src", "main", "webapp");
    private static final Path CLASSES = WEBAPP.resolve(Path.of("WEB-INF", "classes"));
    private static final Path JSP = WEBAPP.resolve(Path.of("WEB-INF", "jsp"));

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /** The {@code <action>} element of {@code name} in a Struts module file. */
    private static String actionElement(String strutsFile, String name) throws IOException {
        Matcher matcher = Pattern.compile("<action\\s+name=\"" + Pattern.quote(name) + "\".*?</action>", Pattern.DOTALL)
                .matcher(read(CLASSES.resolve(strutsFile)));
        assertThat(matcher.find()).as("struts action %s in %s", name, strutsFile).isTrue();
        return matcher.group();
    }

    @ParameterizedTest(name = "{0} renders a {1} token")
    @CsvSource({
            "appointment/addappointment.jsp, APPOINTMENT_ADD",
            "appointment/appointmentgrouprecords.jsp, APPOINTMENT_GROUP",
            "demographic/add.jsp, DEMOGRAPHIC_ADD",
            "admin/provideraddarecordhtm.jsp, PROVIDER_ADD",
            "encounter/oscarConsultationRequest/config/AddService.jsp, CONSULTATION_SERVICE_ADD"
    })
    void shouldRenderTheSubmissionToken_inEachGuardedScriptletForm(String jsp, String scope) throws IOException {
        String page = read(JSP.resolve(jsp));

        assertThat(page).contains("name=\"<%= FormSubmissionGuard.PARAMETER %>\"");
        assertThat(page).contains("FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope." + scope);
    }

    /** Only a new request carries the token: an update is guarded by its record version instead. */
    @Test
    void shouldRenderTheSubmissionToken_inTheFormOfANewConsultation() throws IOException {
        String page = read(JSP.resolve(Path.of("encounter", "oscarConsultationRequest", "ConsultationFormRequest.jsp")));
        String form = page.substring(page.indexOf("<form id=\"EctConsultationFormRequest2Form\""));

        assertThat(form.substring(0, form.indexOf("</form>"))).containsSubsequence("<% if (requestId != null) { %>",
                "name=\"consultationVersion\"", "<% } else { %>", "name=\"" + FormSubmissionGuard.PARAMETER + "\" value=\"<carlos:encode",
                "FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_CREATE, demo)", "<% } %>");
    }

    @Test
    void shouldRenderTheActionIssuedToken_inTheOntarioBillReview() throws IOException {
        String review = read(JSP.resolve(Path.of("billing", "CA", "ON", "billingONReview.jsp")));
        String action = read(Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "billings", "ca",
                "on", "web", "ViewBillingOnReview2Action.java"));

        assertThat(review).contains("name=\"" + FormSubmissionGuard.PARAMETER + "\" value=\"<carlos:encode value='${formSubmissionToken}'");
        assertThat(action).contains("request.setAttribute(\"formSubmissionToken\", FormSubmissionGuard.issue(");
    }

    @ParameterizedTest(name = "{1} maps the refusal page")
    @CsvSource({
            "struts-scheduling.xml, appointment/AddRecord",
            "struts-scheduling.xml, appointment/appointmentgrouprecords",
            "struts-billing.xml, billing/CA/ON/BillingONSave",
            "struts-billing.xml, billing/CA/ON/Add3rdPartyPayment",
            "struts-demographic.xml, demographic/DemographicAddRecord",
            "struts-admin.xml, admin/ProviderAddARecord",
            "struts-encounter.xml, encounter/AddService",
            "struts-encounter.xml, encounter/RequestConsultation",
            "struts-clinical.xml, Pregnancy"
    })
    void shouldMapTheRefusalPage_forEachGuardedAction(String strutsFile, String action) throws IOException {
        assertThat(actionElement(strutsFile, action)).contains("<result name=\"" + FormSubmissionGuard.REFUSED_RESULT
                + "\">/WEB-INF/jsp/common/formSubmissionRefused.jsp</result>");
        assertThat(JSP.resolve(Path.of("common", "formSubmissionRefused.jsp"))).exists();
    }

    @Test
    void shouldReportTheGroupPagesWritesToItsClaim_onTheGroupAppointmentPage() throws IOException {
        String page = read(JSP.resolve(Path.of("appointment", "appointmentgrouprecords.jsp")));
        String action = actionElement("struts-scheduling.xml", "appointment/appointmentgrouprecords");

        // The gate runs the page itself for a claimed submission: the page it forwards to is the route's view.
        assertThat(action).contains("<result name=\"success\">" + AppointmentGroupSubmission.VIEW + "</result>");
        assertThat(action).contains("<result name=\"" + AppointmentGroupSubmission.SAVED_RESULT
                + "\">/WEB-INF/jsp/appointment/appointmentGroupSaved.jsp</result>");
        // The page echoes the request into its form; a token posted by the Add Appointment form must
        // not ride along beside the page's own.
        assertThat(page).contains("temp.equals(FormSubmissionGuard.PARAMETER)");
        // Add Group Appointment books one appointment at a time: the claim learns before the first booking.
        assertThat(page).containsSubsequence("AppointmentGroupSubmission.storageStarted(request);",
                "appointmentDao.persist(a);", "rowsAffected = 1;");
        // The group edits run in one transaction: the claim learns before it commits whether it did.
        assertThat(page).containsSubsequence("if (bSucc) AppointmentGroupSubmission.storageStarted(request);",
                "groupTxManager.commit(groupTx);");
        // The save is recorded after both branches' writes are durable and before the result page.
        assertThat(page).containsSubsequence("groupTxManager.commit(groupTx);",
                "if (bSucc) {", "AppointmentGroupSubmission.saved(request);",
                "appointment.appointmentgrouprecords.msgAddSuccess");
    }

    @Test
    void shouldEndOnTheFirstSavesResultPage_forARepeatedGroupAction() throws IOException {
        String page = read(JSP.resolve(Path.of("appointment", "appointmentgrouprecords.jsp")));
        String saved = read(JSP.resolve(Path.of("appointment", "appointmentGroupSaved.jsp")));
        String close = read(JSP.resolve(Path.of("appointment", "refreshScheduleAndClose.jspf")));
        String include = "<%@ include file=\"refreshScheduleAndClose.jspf\" %>";
        String success = "<h1><fmt:message key=\"appointment.appointmentgrouprecords.msgAddSuccess\"/></h1>";

        assertThat(page).contains(success, include);
        assertThat(saved).contains(success, include);
        assertThat(close).containsSubsequence("document.addEventListener('DOMContentLoaded'",
                "self.opener.refresh();", "self.close();", "once: true");
        // The answer to a repeat echoes nothing the repeat posted, and writes nothing.
        assertThat(saved + close).doesNotContain("<%=", "request.getParameter", "Dao");
    }

    @Test
    void shouldRenderTheActionIssuedToken_inThePregnancyCreateForm() throws IOException {
        String page = read(JSP.resolve(Path.of("pregnancy", "form.jsp")));
        assertThat(page).contains("name=\"<%= FormSubmissionGuard.PARAMETER %>\"");
        assertThat(page).contains("request.getAttribute(\"formSubmissionToken\")");
    }

    @Test
    void shouldCarryTheRecordVersion_inTheMasterRecordEditForm() throws IOException {
        String edit = read(JSP.resolve(Path.of("demographic", "edit.jsp")));
        int form = edit.indexOf("name=\"updatedelete\"");
        int version = edit.indexOf("name=\"demographicVersion\"");

        assertThat(form).isPositive();
        assertThat(version).as("the version field is inside the Update Record form").isGreaterThan(form);
        assertThat(edit.substring(version)).contains("value=\"<carlos:encode value='${demographicEditVersion}' context=\"htmlAttribute\"/>\"");
        assertThat(actionElement("struts-demographic.xml", "demographic/DemographicUpdate"))
                .contains("<result name=\"conflict\">/WEB-INF/jsp/demographic/demographicUpdateConflict.jsp</result>");
    }

    @Test
    void shouldEncodeEveryValue_onTheConflictPage() throws IOException {
        String conflict = read(JSP.resolve(Path.of("demographic", "demographicUpdateConflict.jsp")));

        // Every request-derived value goes through the CARLOS null-safe encoder for its context.
        Matcher value = Pattern.compile("\\$\\{(entry\\[[01]]|difference\\.(yours|current|name)|conflictVersion|demographicNo)")
                .matcher(conflict);
        int values = 0;
        while (value.find()) {
            values++;
            String before = conflict.substring(Math.max(0, value.start() - 30), value.start());
            assertThat(before).as("the value %s is rendered through a carlos encoder", value.group()).contains("carlos:");
        }
        assertThat(values).isGreaterThanOrEqualTo(6);
        assertThat(conflict).doesNotContain("<%=");
        assertThat(conflict).contains("<carlos:encode value='${entry[0]}' context='htmlAttribute'/>",
                "<carlos:encode value='${entry[1]}' context='htmlAttribute'/>",
                "<carlos:encode value=\"${difference.yours}\"/>", "<carlos:encode value=\"${difference.current}\"/>");
    }
}
