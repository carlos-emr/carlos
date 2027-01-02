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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the client-side service-selection and fax-gating contracts on the consultation request form.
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
    private static final Path CONSULT_JSP = resolveProjectPath(Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp"));
    private static final Path SPECIALISTS_JS = resolveProjectPath(Path.of(
            "src/main/webapp/js/encounter/carlosConsultationFormSpecialists.js"));
    private static final Path REQUEST_JS = resolveProjectPath(Path.of(
            "src/main/webapp/js/encounter/carlosConsultationFormRequest.js"));
    private static final Path ASSEMBLER_JAVA = resolveProjectPath(Path.of(
            "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationFormRequestViewModelAssembler.java"));
    private static final Path LIST_ASSEMBLER_JAVA = resolveProjectPath(Path.of(
            "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/CarlosConsultationListViewModelAssembler.java"));

    @Test
    @DisplayName("should gate overdue Add Tickler patients on a valid patient after site visibility filtering")
    void shouldGateBulkTicklers_whenConsultationPatientsAreMissing() throws Exception {
        String assembler = Files.readString(LIST_ASSEMBLER_JAVA, StandardCharsets.UTF_8);
        String jsp = Files.readString(resolveProjectPath(Path.of(
                "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp")), StandardCharsets.UTF_8);
        int siteFilter = assembler.indexOf("if (multisites && restrictToSiteOrTeam && !mgrSite.contains(siteName)) {");
        int patientGate = assembler.indexOf("if (EctViewConsultationRequestsUtil.isTicklerDemographic(demoStr)");
        // The collection that feeds the per-patient Add Tickler links (#4999); it used to be a bulk list.
        int addPatient = assembler.indexOf("overdueTicklerPatients.putIfAbsent(demoStr,");
        assertThat(siteFilter).isGreaterThanOrEqualTo(0);
        assertThat(patientGate).isGreaterThan(siteFilter);
        assertThat(addPatient).isGreaterThan(patientGate);
        assertThat(assembler.substring(patientGate, addPatient)).contains("dateGreaterThan(refDate, Calendar.WEEK_OF_YEAR, -1)");
        assertThat(jsp).contains("items=\"${page.overdueTicklers}\"");
    }

    @Test
    @DisplayName("should require consultation write and fax read/write for both fax buttons")
    void shouldGateBothFaxButtons_whenConsultWriteAndFaxReadWriteAreRequired() throws Exception {
        String assembler = Files.readString(ASSEMBLER_JAVA, StandardCharsets.UTF_8);
        String jsp = Files.readString(CONSULT_JSP, StandardCharsets.UTF_8);
        assertThat(assembler)
                .contains("boolean canFaxConsult = canWriteConsult")
                .contains("props.isConsultationFaxEnabled()")
                .contains("parsePositivePatientId(consultSecurityTarget)")
                .contains("catch (NumberFormatException invalid)")
                .contains("HttpStatus.BAD_REQUEST")
                .contains("securityInfoManager.isAllowedAccessToPatientRecord(user, consultPatientId)")
                .contains("List<FaxConfig> faxConfigs = canFaxConsult")
                .contains(".filter(account -> account.isActive() && account.getFaxNumber() != null)")
                .contains("securityInfoManager.hasPrivilege(user, \"_fax\", SecurityInfoManager.WRITE, null)")
                .contains("securityInfoManager.hasPrivilege(user, \"_fax\", SecurityInfoManager.READ, null)");
        assertThat(jsp)
                .doesNotContain("props.isConsultationFaxEnabled()")
                .contains("<c:if test=\"${page.canFaxConsult}\">")
                .contains("<div class=\"consult-section-heading\">Fax Account</div>");
    }

    @Test
    @DisplayName("Editing the visible service text should re-resolve the hidden service id")
    void shouldResyncHiddenServiceId_whenVisibleServiceTextChanges() throws Exception {
        String js = Files.readString(SPECIALISTS_JS, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("serviceInput.on('input', function () {")
                .contains("const typed = jQuery(this).val().trim().toLowerCase();")
                .contains("const description = (allServicesData[i].serviceDesc || '').trim().toLowerCase();")
                .contains("if (description === typed) {")
                .contains("matchedId = allServicesData[i].serviceId;")
                .contains("jQuery('#service').val(matchedId);");
    }

    @Test
    @DisplayName("The normal interactive form should block a blank posted service value")
    void shouldBlockSubmission_whenPostedServiceValueIsBlank() throws Exception {
        String js = Files.readString(REQUEST_JS, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("const serviceElement = formEl.elements.service;")
                .contains("if (serviceElement && !isEReferral) {")
                .contains("if (serviceValue === '') {")
                .doesNotContain("if (serviceOptionsElement && serviceOptionsElement.selectedIndex == 0) {");
    }

    @Test
    @DisplayName("An eReferral should allow its service metadata to be blank")
    void shouldAllowBlankService_whenConsultationIsEReferral() throws Exception {
        String js = Files.readString(REQUEST_JS, StandardCharsets.UTF_8);

        assertThat(js)
                .contains("const isEReferral = document.getElementById('isOceanEReferral') !== null;")
                .contains("if (!isEReferral && settings.healthCareTeamEnabled) {")
                .contains("if (serviceElement && !isEReferral) {");
    }

    @Test
    @DisplayName("Service text entered while lookups load should be resolved before saved state is restored")
    void shouldResolveServiceText_whenEnteredBeforeAutocompleteInitialization() throws Exception {
        String js = Files.readString(SPECIALISTS_JS, StandardCharsets.UTF_8);

        int wiringStart = js.indexOf("loadServicesAndSpecialists().then(() => {");
        assertThat(wiringStart).as("the autocomplete wiring block must exist").isGreaterThan(-1);

        String wiring = js.substring(wiringStart, js.indexOf("});", wiringStart));
        int autocompleteInitialization = wiring.indexOf("initServiceAutocomplete();");
        // A handler answers trigger() only through the copy of jQuery it was bound with, and Ocean's
        // toolbar may have replaced the global one by the time the lookups are answered.
        int initialResolution = wiring.indexOf("pageJQuery('#serviceInput').trigger('input');");
        int savedStateInitialization = wiring.indexOf("initializeConsultation(");

        assertThat(autocompleteInitialization).isGreaterThan(-1);
        assertThat(initialResolution).isGreaterThan(autocompleteInitialization);
        assertThat(savedStateInitialization).isGreaterThan(initialResolution);
    }

    @Test
    @DisplayName("Typing a different exact service should clear consultant-dependent fields")
    void shouldClearSpecialistFields_whenTypedServiceResolvesToDifferentId() throws Exception {
        String js = Files.readString(SPECIALISTS_JS, StandardCharsets.UTF_8);

        int handlerStart = js.indexOf("serviceInput.on('input', function () {");
        assertThat(handlerStart).as("the input handler must exist").isGreaterThan(-1);

        String handlerBody = js.substring(handlerStart, js.indexOf("});", handlerStart));

        assertThat(handlerBody)
                .contains("const previousServiceId = lastResolvedServiceId;")
                .contains("if (matchedId !== '') {")
                .contains("if (String(matchedId) !== String(previousServiceId || '')) {")
                .contains("onServiceSelected(matchedId);")
                .doesNotContain("lastResolvedServiceId = String(matchedId);");

        assertThat(js)
                .contains("function onServiceSelected(serviceId) {")
                .contains("lastResolvedServiceId = String(serviceId || '');");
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
