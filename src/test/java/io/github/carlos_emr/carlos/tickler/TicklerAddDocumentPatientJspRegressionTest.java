/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.tickler;

import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerWindowController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * When {@code TicklerWindowController} drops a patient because the forwarding document is not
 * theirs (#4839), {@code TicklerAddViewModelAssembler} must leave the patient empty and
 * {@code ticklerAdd.jsp} must say plainly that a patient has to be chosen.
 */
@DisplayName("ticklerAdd.jsp dropped document patient regressions")
@Tag("unit")
@Tag("tickler")
class TicklerAddDocumentPatientJspRegressionTest {

    private static final Path TICKLER_ADD_JSP = Path.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp");
    private static final Path WINDOW_CONTROLLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerWindowController.java");
    private static final Path ADD_ASSEMBLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerAddViewModelAssembler.java");
    private static final String KEY = "tickler.ticklerAdd.msgChoosePatientForDocument";

    @Test
    @DisplayName("should read the patient parameter only through the dropped-patient guard")
    void shouldReadPatientParameter_onlyThroughDroppedPatientGuard() throws IOException {
        String controller = Files.readString(WINDOW_CONTROLLER, StandardCharsets.UTF_8);
        String assembler = Files.readString(ADD_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(TICKLER_ADD_JSP, StandardCharsets.UTF_8);

        assertThat(controller)
                .contains("PATIENT_DROPPED_FOR_DOCUMENT")
                .contains("if (patientDropped)")
                .contains("PatientReadAccess.authorizedOptionalPatient(request, security, user,");
        assertThat(assembler)
                .contains("String requestDemographicNo = patientDroppedForDocument ? null : authorizedDemographicNo;")
                .contains("demographicDao.getDemographic(requestDemographicNo)")
                .contains("String broadcastDemoNo = requestDemographicNo != null ? requestDemographicNo : \"0\";")
                .doesNotContain("demographic_no");
        assertThat(jsp).doesNotContain("request.getParameter(\"demographic_no\")");
    }

    @Test
    @DisplayName("should tell the user to choose a patient when the document's patient was dropped")
    void shouldShowChoosePatientMessage_whenPatientWasDropped() throws IOException {
        String source = Files.readString(TICKLER_ADD_JSP, StandardCharsets.UTF_8);

        assertThat(source).containsPattern("<c:if test=\"\\$\\{page\\.patientDroppedForDocument\\}\">\\s*<tr>\\s*<td colspan=\"2\">\\s*"
                + "<div id=\"choosePatientForDocument\" class=\"alert alert-warning\" role=\"alert\">"
                + "<fmt:message key=\"" + KEY.replace(".", "\\.") + "\"/></div>");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt_BR", "pl"})
    @DisplayName("should translate the choose-patient message in every shipped locale")
    void shouldTranslateChoosePatientMessage_forEveryLocale(String locale) throws IOException {
        String english = bundle("en").getProperty(KEY);
        String value = bundle(locale).getProperty(KEY);

        assertThat(english).isEqualTo("No patient was filled in from this document. Choose the patient this tickler is for.");
        assertThat(value).isNotBlank();
        if (!"en".equals(locale)) {
            assertThat(value).isNotEqualTo(english);
        }
        assertThat(TicklerWindowController.PATIENT_DROPPED_FOR_DOCUMENT).isEqualTo("ticklerPatientDroppedForDocument");
    }

    private static Properties bundle(String locale) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(
                Path.of("src/main/resources/oscarResources_" + locale + ".properties"))) {
            properties.load(in);
        }
        return properties;
    }
}
