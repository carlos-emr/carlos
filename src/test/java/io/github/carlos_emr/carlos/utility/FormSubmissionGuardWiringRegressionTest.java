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
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Static wiring of the issue #4225 write-integrity controls: each guarded form renders its
 * submission token, each guarded controller names the refusal page, and the Master Record edit form
 * carries its record version. A form that silently loses its hidden field still saves, but saves
 * twice again, which no unit test of the controllers would notice.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("security")
@DisplayName("Write-integrity wiring (issue #4225)")
class FormSubmissionGuardWiringRegressionTest {

    private static final Path WEBAPP = Path.of("src", "main", "webapp");
    private static final Path JSP = WEBAPP.resolve(Path.of("WEB-INF", "jsp"));
    private static final String REFUSED_PAGE = "/WEB-INF/jsp/common/formSubmissionRefused.jsp";

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @ParameterizedTest(name = "{0} renders a {1} token")
    @CsvSource({
            "encounter/oscarConsultationRequest/config/AddService.jsp, CONSULTATION_SERVICE_ADD",
            "encounter/oscarConsultationRequest/config/AddSpecialist.jsp, CONSULTATION_SPECIALIST_ADD",
            "encounter/oscarConsultationRequest/config/AddInstitution.jsp, CONSULTATION_INSTITUTION_ADD",
            "encounter/oscarConsultationRequest/config/AddDepartment.jsp, CONSULTATION_DEPARTMENT_ADD"
    })
    void shouldRenderTheSubmissionToken_inEachGuardedScriptletForm(String jsp, String scope) throws IOException {
        String page = read(JSP.resolve(jsp));
        String assembler = read(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/config/pageUtil/CarlosConsultationConfigViewModelAssembler.java"));

        assertThat(page).contains("name=\"${carlos:forHtmlAttribute(page.submissionTokenParameter)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(page.submissionToken)}\"");
        assertThat(assembler).contains("FormSubmissionGuard.issue(session, scope, null)")
                .containsSubsequence(
                        "issueToken(request, FormSubmissionGuard.Scope." + scope + ")",
                        "FormSubmissionGuard.PARAMETER, token");
    }

    @ParameterizedTest(name = "{0} renders a {1} token from {2}")
    @CsvSource({
            "appointment/addappointment.jsp, APPOINTMENT_ADD, src/main/java/io/github/carlos_emr/carlos/appointment/web/AddAppointmentViewModelAssembler.java",
            "appointment/appointmentgrouprecords.jsp, APPOINTMENT_GROUP, src/main/java/io/github/carlos_emr/carlos/appointment/web/AppointmentGroupController.java"
    })
    void shouldRenderTheSubmissionToken_inEachGuardedAppointmentForm(String jsp, String scope, String source)
            throws IOException {
        String page = read(JSP.resolve(jsp));
        String java = read(Path.of(source));

        assertThat(page).contains("name=\"${carlos:forHtmlAttribute(page.submissionParameter)}\"")
                .contains("value=\"${carlos:forHtmlAttribute(page.submissionToken)}\"");
        assertThat(java).contains("FormSubmissionGuard.PARAMETER")
                .contains("FormSubmissionGuard.Scope." + scope)
                .contains("FormSubmissionGuard.issue(");
    }

    @ParameterizedTest(name = "{0} renders a {1} token from {2}")
    @CsvSource({
            "demographic/add.jsp, DEMOGRAPHIC_ADD, src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicAddViewModelAssembler.java, addPage.submissionTokenParam, addPage.submissionToken",
            "admin/provideraddarecordhtm.jsp, PROVIDER_ADD, src/main/java/io/github/carlos_emr/carlos/admin/web/ProviderAddFormViewModelAssembler.java, page.submissionParamName, page.submissionToken"
    })
    void shouldRenderTheSubmissionToken_inEachGuardedViewModelForm(
            String jsp, String scope, String source, String paramExpression, String tokenExpression)
            throws IOException {
        String page = read(JSP.resolve(jsp));
        String java = read(Path.of(source));

        assertThat(page).contains("name=\"${carlos:forHtmlAttribute(" + paramExpression + ")}\"")
                .contains("value=\"${carlos:forHtmlAttribute(" + tokenExpression + ")}\"");
        assertThat(java).contains("FormSubmissionGuard.PARAMETER")
                .contains("FormSubmissionGuard.Scope." + scope)
                .contains("FormSubmissionGuard.issue(");
    }

    /** Only a new request carries the token: an update is guarded by its record version instead. */
    @Test
    void shouldRenderTheSubmissionToken_inTheFormOfANewConsultation() throws IOException {
        String page = read(JSP.resolve(Path.of("encounter", "oscarConsultationRequest", "ConsultationFormRequest.jsp")));
        String form = page.substring(page.indexOf("<form id=\"EctConsultationFormRequest2Form\""));
        String assembler = read(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModelAssembler.java"));

        assertThat(form.substring(0, form.indexOf("</form>"))).containsSubsequence(
                "<c:when test=\"${page.existingRequest}\">",
                "name=\"consultationVersion\" value=\"${carlos:forHtmlAttribute(page.editVersion)}\"",
                "<c:otherwise>",
                "name=\"${carlos:forHtmlAttribute(page.submissionParamName)}\" value=\"${carlos:forHtmlAttribute(page.submissionToken)}\"",
                "</c:otherwise>");
        assertThat(assembler).containsSubsequence(
                "String submissionToken = effectiveRequestId == null",
                "FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.CONSULTATION_CREATE, demo)",
                ": \"\";");
        assertThat(assembler).containsSubsequence(
                "FormSubmissionGuard.PARAMETER,",
                "submissionToken,",
                "effectiveRequestId != null,");
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingONReview.jsp", "billingShortcutPg2.jsp"})
    void shouldSendTheTokenOfTheReview_inEachOntarioBill(String page) throws IOException {
        String review = read(JSP.resolve(Path.of("billing", "CA", "ON", page)));

        assertThat(review).contains("name=\"" + FormSubmissionGuard.PARAMETER + "\" value=\"<carlos:encode value='${formSubmissionToken}'");
    }

    @ParameterizedTest(name = "{0} shows the refusal page")
    @ValueSource(strings = {
            "/appointment/AddRecord",
            "/billing/CA/ON/BillingONSave",
            "/billing/CA/ON/BillingShortcutPg2Save",
            "/billing/CA/ON/BillingShortcutPg2SaveAndBack",
            "/billing/CA/ON/Add3rdPartyPayment",
            "/demographic/DemographicAddRecord",
            "/admin/ProviderAddARecord",
            "/PregnancyCreate"
    })
    void shouldShowTheRefusalPage_forEachGuardedAddress(String address) {
        PageRoutes.Route route = PageRoutes.of(address);
        if (route.outcomes().isEmpty()) {
            // The handler names the page itself; the test of its controller sends a form twice.
            assertThat(route.pages()).contains(REFUSED_PAGE);
        } else {
            assertThat(route.page(FormSubmissionGuard.REFUSED_RESULT)).isEqualTo(REFUSED_PAGE);
        }
        assertThat(JSP.resolve(Path.of("common", "formSubmissionRefused.jsp"))).exists();
    }

    /** The page sends the fields of the form of an appointment again; the token of that form is not one of them. */
    @Test
    void shouldCarryNoTokenOfAnotherForm_onTheGroupAppointmentPage() throws IOException {
        assertThat(read(Path.of("src/main/java/io/github/carlos_emr/carlos/appointment/web/AppointmentGroupController.java")))
                .contains("temp.equals(FormSubmissionGuard.PARAMETER)");
    }

    @Test
    void shouldRefreshTheScheduleOnceAndClose_afterAnAppointmentIsStored() throws IOException {
        assertThat(read(WEBAPP.resolve(Path.of("js", "appointment", "refreshScheduleAndClose.js"))))
                .contains("self.opener.refresh();")
                .contains("self.close();")
                .containsSubsequence("document.addEventListener('DOMContentLoaded'", "once: true");
    }

    @Test
    void shouldRenderTheIssuedToken_inThePregnancyCreateForm() throws IOException {
        String page = read(JSP.resolve(Path.of("pregnancy", "form.jsp")));
        assertThat(page).contains("name=\"${carlos:forHtmlAttribute(page.formSubmissionParameter)}\"");
        assertThat(page).contains("value=\"${carlos:forHtmlAttribute(page.formSubmissionToken)}\"");
    }

    @Test
    void shouldCarryTheRecordVersion_inTheMasterRecordEditForm() throws IOException {
        String edit = read(JSP.resolve(Path.of("demographic", "edit.jsp")));
        int form = edit.indexOf("name=\"updatedelete\"");
        int version = edit.indexOf("name=\"demographicVersion\"");

        assertThat(form).isPositive();
        assertThat(version).as("the version field is inside the Update Record form").isGreaterThan(form);
        assertThat(edit.substring(version)).contains("value=\"${carlos:forHtmlAttribute(demographicEditVersion)}\"");
        assertThat(PageRoutes.of("/demographic/DemographicUpdate").pages())
                .contains("/WEB-INF/jsp/demographic/demographicUpdateConflict.jsp");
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
