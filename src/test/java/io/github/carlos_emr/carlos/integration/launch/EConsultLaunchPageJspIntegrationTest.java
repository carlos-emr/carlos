/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.launch;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the page on the way to eConsult: it names the patient, and gives its script what the
 * window must remember while it is away at ONE ID.
 *
 * @since 2026-12-25
 */
@DisplayName("eConsult launch page")
@Tag("integration")
@ExtendWith(MockInvocationReleaseExtension.class)
class EConsultLaunchPageJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/launch/econsultResume.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"STEP_UP_REQUIRED, , form[action$=/oneId/connect]",
            "AUTHORITY_PENDING, , a[href$=/oneId/uaoSelect]",
            "UNAVAILABLE, PATIENT_CONTEXT_NOT_CONFIRMED, form[action$=/oneId/connect]"})
    @DisplayName("should name the patient and give the window what it must remember before it leaves for ONE ID")
    void shouldNamePatient_beforeOneId(String status, String category, String wayToOneId) throws Exception {
        Document html = page(Locale.ENGLISH, request -> {
            patient(request);
            request.setAttribute("econsultResumeStatus", status);
            request.setAttribute("econsultErrorCategory", category);
        });

        assertThat(html.select("#econsult-patient").text()).contains("FAKE-Gamma, <Pat>");
        assertThat(html.select("main#econsultLaunch[data-demographic-no=1003][data-encounter-id=FAKE-e1]"
                + "[data-service-request-id=FAKE-s1]")).hasSize(1);
        assertThat(html.select("#econsultLaunch " + wayToOneId + "[data-econsult-leave]")).hasSize(1);
        assertThat(html.select("script[src*=/share/javascript/econsult-resume.js]")).hasSize(1);
        assertThat(html.text()).doesNotContain("???");
    }

    @Test
    @DisplayName("should name the patient beside the button that opens eConsult")
    void shouldNamePatient_besideContinueButton() throws Exception {
        Document html = page(Locale.ENGLISH, request -> {
            patient(request);
            request.setAttribute("econsultEncounterId", "FAKE e&1");
            request.setAttribute("econsultResumeStatus", "CONTINUE");
        });

        assertThat(html.select("#econsult-patient").text()).contains("FAKE-Gamma, <Pat>");
        // The button asks CARLOS for this patient's launch; the page holds no launch made earlier.
        assertThat(html.select("#continue-launch").attr("href"))
                .endsWith("/econsult?demographicNo=1003&encounterId=FAKE+e%261&serviceRequestId=FAKE-s1");
    }

    @ParameterizedTest
    @CsvSource({"CONTEXT_SERVICE_NOT_SET_UP, ADDRESS_INVALID ORIGIN_NOT_ALLOWED GATEWAY_SETTINGS",
            "USER_CONTEXT_INCOMPLETE, ORGANIZATION PRACTITIONER_GIVEN_NAME PRACTITIONER_FAMILY_NAME"})
    @DisplayName("should send the user to the administrator, not to ONE ID, when connecting again cannot help")
    void shouldNameCauseWithoutConnectButton_whenOnlyAdministratorCanHelp(String category, String items)
            throws Exception {
        for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
            Document html = page(Locale.forLanguageTag(language), request -> {
                patient(request);
                request.setAttribute("econsultResumeStatus", "UNAVAILABLE");
                request.setAttribute("econsultErrorCategory", category);
                request.setAttribute("econsultMissingItems", List.of(items.split(" ")));
            });

            assertThat(html.select(".alert-warning li").eachText()).as(language).hasSize(3).doesNotHaveDuplicates();
            assertThat(html.select(".alert-warning").text()).as(language).contains("eConsult", "CARLOS")
                    .doesNotContain("???", "_");
            assertThat(html.select("form, [data-econsult-leave]")).as(language).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    @DisplayName("should send the window that comes back from ONE ID to its own patient")
    void shouldLeaveTheWayToTheWindow_afterOneId(String language) throws Exception {
        Locale locale = Locale.forLanguageTag(language);

        Document html = page(locale, request -> request.setAttribute("econsultResumeStatus", "CONNECTED"));

        assertThat(html.select("#econsultResume[data-econsult-path$=/econsultContinue][data-max-age-minutes=15]")).hasSize(1);
        assertThat(html.select("#econsultResumeWaiting").text()).isEqualTo(text(locale, "smart.launch.resume.returning"));
        assertThat(html.select("#econsultResumeNothing[hidden]").text())
                .isEqualTo(text(locale, "smart.launch.resume.connected"));
        assertThat(html.select("#econsult-patient, #continue-launch, form")).isEmpty();
        assertThat(html.text()).doesNotContain("???");
    }

    private static void patient(HttpServletRequest request) {
        request.setAttribute("econsultPatientName", "FAKE-Gamma, <Pat>");
        request.setAttribute("econsultDemographicNo", 1003);
        request.setAttribute("econsultEncounterId", "FAKE-e1");
        request.setAttribute("econsultServiceRequestId", "FAKE-s1");
    }

    private static Document page(Locale locale, JspRenderServer.RequestSetup setup) throws Exception {
        return server.render(PAGE, (HttpServletRequest request) -> {
            request.setAttribute("econsultResumeLocale", locale);
            setup.prepare(request);
        }).assertOk().document();
    }

    private static String text(Locale locale, String key) {
        return ResourceBundle.getBundle("oscarResources", locale).getString(key);
    }
}
