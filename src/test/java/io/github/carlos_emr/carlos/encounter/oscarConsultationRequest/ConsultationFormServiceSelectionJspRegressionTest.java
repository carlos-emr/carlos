/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the client-side service-selection contract on the consultation request form.
 *
 * <p>The posted service is the hidden {@code #service} input, not the visible
 * {@code #serviceInput} autocomplete the clinician actually reads. Keeping those two in step is
 * what makes the blank-service submit guard trustworthy, so the wiring is asserted here rather
 * than left to a browser-only check. See issue #2241.</p>
 *
 * @since 2026-08-13
 */
@DisplayName("Consultation form service selection JSP regressions")
@Tag("unit")
@Tag("consultation")
class ConsultationFormServiceSelectionJspRegressionTest {

    private static final int MAX_PARENT_SEARCH_DEPTH = 5;
    private static final Path CONSULT_JSP_RELATIVE = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
    private static final Path CONSULT_JSP = resolveProjectPath(CONSULT_JSP_RELATIVE);

    @Test
    @DisplayName("should gate overdue Add Tickler patients on a valid patient after site visibility filtering")
    void shouldGateBulkTicklers_whenConsultationPatientsAreMissing() throws Exception {
        String jsp = Files.readString(resolveProjectPath(Path.of(
                "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp")), StandardCharsets.UTF_8);
        int siteFilter = jsp.indexOf("if (!mgrSite.contains(siteName)) continue;");
        int patientGate = jsp.indexOf("if (EctViewConsultationRequestsUtil.isTicklerDemographic(demo)");
        // The collection that feeds the per-patient Add Tickler links (#4999); it used to be a bulk list.
        int addPatient = jsp.indexOf("overdueTicklerPatients.putIfAbsent(demo,");
        assertThat(siteFilter).isGreaterThanOrEqualTo(0);
        assertThat(patientGate).isGreaterThan(siteFilter);
        assertThat(addPatient).isGreaterThan(patientGate);
        assertThat(jsp.substring(patientGate, addPatient)).contains("dateGreaterThan(date, Calendar.WEEK_OF_YEAR, -1)");
    }

    @Test
    @DisplayName("should require consultation write and fax read/write for both fax buttons")
    void shouldGateBothFaxButtons_whenConsultWriteAndFaxReadWriteAreRequired() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);
        assertThat(jsp).contains("boolean canFaxConsult = canWriteConsult && CarlosProperties.getInstance().isConsultationFaxEnabled()")
                .contains("consultPatientId = Integer.valueOf(consultSecurityTarget)")
                .contains("catch (NumberFormatException invalidPatientId)")
                .contains("response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST)")
                .contains("isAllowedAccessToPatientRecord(loggedInInfo, consultPatientId)")
                .contains("List<FaxConfig> faxConfigs = canFaxConsult")
                .contains(".filter(account -> account.isActive() && account.getFaxNumber() != null).toList()")
                .contains("for (FaxConfig faxConfig : faxConfigs)")
                .contains("hasPrivilege(loggedInInfo, \"_fax\", SecurityInfoManager.WRITE, null)")
                .contains("hasPrivilege(loggedInInfo, \"_fax\", SecurityInfoManager.READ, null)");
        assertThat(jsp).doesNotContain("props.isConsultationFaxEnabled()")
                .contains("<% if (canFaxConsult) { %>\n                        <div class=\"consult-section-heading\">Fax Account</div>");
    }

    @Test
    @DisplayName("Editing the visible service text should re-resolve the hidden service id")
    void shouldResyncHiddenServiceId_whenVisibleServiceTextChanges() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("jQuery('#serviceInput').on('input', function() {")
                .contains("var typed = jQuery(this).val().trim().toLowerCase();")
                .contains("var description = (allServicesData[i].serviceDesc || '').trim().toLowerCase();")
                .contains("if (description === typed) {")
                .contains("matchedId = allServicesData[i].serviceId;")
                .contains("jQuery('#service').val(matchedId);");
    }

    @Test
    @DisplayName("The normal interactive form should block a blank posted service value")
    void shouldBlockSubmission_whenPostedServiceValueIsBlank() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("var serviceElement = document.EctConsultationFormRequest2Form.service;")
                .contains("if (serviceElement && !isEReferral) {")
                .contains("if (serviceValue === '') {")
                .doesNotContain("if (serviceOptionsElement && serviceOptionsElement.selectedIndex == 0) {");
    }

    @Test
    @DisplayName("An eReferral should allow its service metadata to be blank")
    void shouldAllowBlankService_whenConsultationIsEReferral() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);

        assertThat(jsp)
                .contains("var isEReferral = document.getElementById('isOceanEReferral') !== null;")
                .contains("if (!isEReferral && typeof checkFormHCT === \"function\") {")
                .contains("if (serviceElement && !isEReferral) {");
    }

    @Test
    @DisplayName("Service text entered while lookups load should be resolved before saved state is restored")
    void shouldResolveServiceText_whenEnteredBeforeAutocompleteInitialization() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);

        int wiringStart = jsp.indexOf("// Load services and all-specialists data, then wire autocompletes");
        assertThat(wiringStart).as("the autocomplete wiring block must exist").isGreaterThan(-1);

        String wiring = jsp.substring(wiringStart, jsp.indexOf("//-->", wiringStart));
        int autocompleteInitialization = wiring.indexOf("initServiceAutocomplete();");
        int initialResolution = wiring.indexOf("jQuery('#serviceInput').trigger('input');");
        int savedStateInitialization = wiring.indexOf("initializeConsultation(");

        assertThat(autocompleteInitialization).isGreaterThan(-1);
        assertThat(initialResolution).isGreaterThan(autocompleteInitialization);
        assertThat(savedStateInitialization).isGreaterThan(initialResolution);
    }

    @Test
    @DisplayName("Typing a different exact service should clear consultant-dependent fields")
    void shouldClearSpecialistFields_whenTypedServiceResolvesToDifferentId() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);

        int handlerStart = jsp.indexOf("jQuery('#serviceInput').on('input', function() {");
        assertThat(handlerStart).as("the input handler must exist").isGreaterThan(-1);

        String handlerBody = jsp.substring(handlerStart, jsp.indexOf("});", handlerStart));

        // Partial/unknown text leaves matchedId blank, so dependent fields survive intermediate
        // keystrokes. A different exact service is a real selection change and must clear them.
        assertThat(handlerBody)
                .contains("var previousServiceId = lastResolvedServiceId;")
                .contains("if (matchedId !== '') {")
                .contains("if (String(matchedId) !== String(previousServiceId || '')) {")
                .contains("onServiceSelected(matchedId);")
                .doesNotContain("lastResolvedServiceId = String(matchedId);");

        assertThat(jsp)
                .contains("function onServiceSelected(serviceId) {")
                .contains("lastResolvedServiceId = String(serviceId || '');");
    }

    @Test
    @DisplayName("should take a rejected form's lost-capture decision from the service and alert on it")
    void shouldAlertOnALostCapture_whenTheServiceReportsIt() throws Exception {
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);
        int decision = jsp.indexOf("consultationSignatureService.retryManualSignature(session, signatureRequestId, signatureImgValue)");
        int lost = jsp.indexOf("signatureCaptureLost = signatureRetryState.captureLost();");
        int field = jsp.indexOf("signatureImgValue = signatureRetryState.signatureImg();");
        // The flag reaches the script through the JavaScript encoder, like every other server value on the page.
        String condition = "if (<%= SafeEncode.forJavaScript(String.valueOf(signatureCaptureLost)) %>) {";
        int alert = jsp.indexOf(condition);

        // The scriptlet holds no decision of its own; ConsultationSignatureServiceUnitTest covers it.
        assertThat(decision).isGreaterThanOrEqualTo(0);
        assertThat(lost).isGreaterThan(decision);
        assertThat(field).isGreaterThan(decision);
        assertThat(alert).isGreaterThan(field);
        // The alert is the statement right inside that if (the message's ${...} has a brace of its own).
        String body = jsp.substring(alert + condition.length()).stripLeading();
        assertThat(body).startsWith(
                "alert('<carlos:encode value=\"${signatureCaptureLostMessage}\" context=\"javaScriptBlock\"/>');");
        assertThat(jsp).contains("<fmt:message key=\"tabletSignature.msgCaptureLost\" var=\"signatureCaptureLostMessage\"/>");
        // The encoder must leave the flag a bare JavaScript boolean. A quoted "false" would be a non-empty string, which a
        // script treats as true, and the alert would show on every rejected form.
        assertThat(SafeEncode.forJavaScript(String.valueOf(true))).isEqualTo("true");
        assertThat(SafeEncode.forJavaScript(String.valueOf(false))).isEqualTo("false");
    }

    /**
     * Resolves a project fixture from the compiled test location. This remains stable when an IDE
     * or a direct Surefire invocation uses a working directory outside the repository.
     */
    private static Path resolveProjectPath(Path relativePath) {
        try {
            Path location = Path.of(ConsultationFormServiceSelectionJspRegressionTest.class
                    .getProtectionDomain()
                    .getCodeSource()
                    .getLocation()
                    .toURI());
            Path current = Files.isRegularFile(location) ? location.getParent() : location;
            for (int depth = 0; depth <= MAX_PARENT_SEARCH_DEPTH && current != null; depth++) {
                Path candidate = current.resolve(relativePath);
                if (Files.isRegularFile(candidate)) {
                    return candidate;
                }
                current = current.getParent();
            }
        } catch (java.net.URISyntaxException e) {
            throw new IllegalStateException("Unable to resolve consultation test class location", e);
        }
        throw new IllegalStateException("Unable to locate project file: " + relativePath);
    }
}
