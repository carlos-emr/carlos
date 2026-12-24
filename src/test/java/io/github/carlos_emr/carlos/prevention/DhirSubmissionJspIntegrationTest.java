/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prevention;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Renders the actual result page with synthetic outcomes and no registry connection. */
@Tag("integration")
@Tag("prevention")
class DhirSubmissionJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/prevention/dhirSubmission.jsp";
    private static final String PREFIX = "prevention.dhir.submission.";
    private static JspRenderServer server;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x").start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @CsvSource({
            "retry,           true,  false, false, false",
            "rejected,        false, true,  false, false",
            "acceptedPending, false, false, true,  true",
            "unknown,         false, false, true,  false",
            "submitted,       false, false, false, true",
            "unconfirmed,     false, false, false, false"
    })
    void shouldRenderOnlyTheAppropriateAdvice_whenSubmissionStateChanges(
            String outcome, boolean retry, boolean rejected, boolean pending, boolean submitted) throws Exception {
        for (String tag : List.of("en-CA", "fr-CA", "es", "pl", "pt-BR")) {
            Locale locale = Locale.forLanguageTag(tag);
            ResourceBundle labels = ResourceBundle.getBundle("oscarResources", locale);
            var page = server.request(PAGE).header("Accept-Language", tag).render(request -> {
                var session = request.getSession();
                session.setAttribute("userrole", "doctor");
                session.setAttribute("user", "999998");
                var clinician = new LoggedInInfo();
                clinician.setLoggedInProvider(new Provider("999998"));
                LoggedInInfo.setLoggedInInfoIntoSession(session, clinician);
                request.setAttribute("dhirRetry", retry);
                request.setAttribute("dhirRejected", rejected);
                request.setAttribute("dhirPending", pending);
                request.setAttribute("dhirSubmitted", submitted);
            }).assertOk().document();
            assertThat(page.select("html").attr("lang")).isEqualTo(locale.getLanguage());
            assertThat(page.title()).isEqualTo(labels.getString(PREFIX + "title"));
            assertThat(page.select("main h1").text()).isEqualTo(page.title());
            assertThat(page.select("main p").eachText()).as("%s %s", tag, outcome)
                    .containsExactly(labels.getString(PREFIX + outcome));
            assertThat(page.select("main button").text()).isEqualTo(labels.getString("global.btnClose"));
        }
    }
}
