/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.concurrent.TimeUnit;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the modern chart layout ({@code newEncounterLayout.jsp}, the {@code setUpMainEncounterPage}
 * result of {@code CaseManagementEntry}) and follows its reference to the note save script.
 * The page supplies the localized {@code encounter.sessionEndedNotSaved.msg} introduced
 * in #6143. Executing the static script with the rendered labels and invoking its alert helper verifies the message
 * shown in each supported language. The Node tests ({@code echart-note-save-signed-out.test.js},
 * {@code echart-cpp-issue-refresh.test.js}) exercise when a reply from the sign-in page triggers
 * the warning and leaves typed text on screen.
 *
 * <p>The notes panel ({@code newCaseManagementView.jsp}) is the real page: it carries the two
 * messages that {@code cme.js} shows as they stand when there is no Ocean toolbar.
 * {@code chartspace-ocean.test.js} exercises when each of them appears.</p>
 *
 * <p>The three other chart panels the layout includes ({@code newEncounterHeader.jsp},
 * {@code rightColumn.jsp}, {@code newNavigation.jsp}) each need the whole chart's data, so they are
 * replaced by empty stand-ins; everything the layout itself prints runs as in production. The layout loads no class
 * that keeps a {@code SpringUtils} bean in a static field ({@code CppPreferencesUIBean} looks its
 * {@code UserPropertyDAO} up per instance).</p>
 */
@Tag("integration")
@Tag("casemgmt")
@ExtendWith(MockInvocationReleaseExtension.class)
class EncounterLayoutSessionEndedMessageJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp";
    private static final String NOTES_PANEL = "/WEB-INF/jsp/casemgmt/newCaseManagementView.jsp";
    private static final String NOTE_SCRIPT = "/js/newCaseManagementView.js";
    private static final String KEY = "encounter.sessionEndedNotSaved.msg";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final String EVALUATE_WARNING = """
            const fs = require('node:fs');
            const vm = require('node:vm');
            const alerts = [];
            // Jsoup exposes hyphenated data-* names. Browsers use camelCase dataset keys.
            const dataset = {};
            for (const [name, value] of Object.entries(JSON.parse(process.argv[2]))) {
              dataset[name.replace(/-([a-z])/g, (_, letter) => letter.toUpperCase())] = value;
            }
            const chart = {
              document: {currentScript: {dataset}},
              Image: class {},
              addEventListener() {},
              jQuery() {},
              // The chart script starts its note-lock keep-alive timer as it loads (#3423).
              setInterval() { return 0; },
              alert(message) { alerts.push(message); }
            };
            chart.window = chart;
            const script = fs.readFileSync(process.argv[1], 'utf8');
            vm.runInNewContext(script + '\\nalertSessionEndedNotSaved();', chart, { timeout: 1000 });
            if (alerts.length !== 1) throw new Error('Expected one signed-out alert');
            process.stdout.write(alerts[0]);
            """;

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static UserPropertyDAO userProperties;
    private static EchartDisplayPreferenceResolver preferences;

    @BeforeAll
    static void startServer() throws Exception {
        userProperties = mock(UserPropertyDAO.class);
        when(userProperties.getProviderPropertiesAsMap(PROVIDER)).thenReturn(Map.of());
        // The eChart display preferences and the OSCAR 19 window title (#4741) read these.
        preferences = mock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        when(preferences.isOceanShown(any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .file("/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp", "<div id=\"stand-in-header\"></div>\n")
                .file("/WEB-INF/jsp/casemgmt/rightColumn.jsp", "<div id=\"stand-in-right-column\"></div>\n")
                .file("/WEB-INF/jsp/casemgmt/newNavigation.jsp", "<div id=\"stand-in-navigation\"></div>\n")
                .jsp(PAGE, NOTES_PANEL)
                .grantRole("doctor", "x")
                .bean(UserPropertyDAO.class, userProperties)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(EchartDisplayPreferenceResolver.class, preferences)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA", "es", "pt-BR", "pl"})
    void shouldPublishTheLocalizedSessionEndedMessage_forTheSignedOutSave(String language) throws Exception {
        String expected = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language)).getString(KEY);

        String versionedScript = JspRenderServer.CONTEXT_PATH + NOTE_SCRIPT + "?v=" + BuildInfo.assetVersion();
        var scripts = open(PAGE, language).select("script[src=\"%s\"]".formatted(versionedScript));
        assertThat(scripts).singleElement();
        var tag = scripts.getFirst();
        assertThat(tag.attr("type")).isIn("", "text/javascript");
        assertThat(tag.attr("integrity")).startsWith("sha384-");
        assertThat(tag.attr("data-show-family-doctor")).isEqualTo("true");
        assertThat(tag.attr("data-show-referring-doctor")).isEqualTo("false");
        assertThat(expected).isNotBlank();
        assertThat(evaluateWarning(tag.dataset())).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA", "es", "pt-BR", "pl"})
    void shouldCarryTheLocalizedOceanMessages_forAChartWithoutTheToolbar(String language) throws Exception {
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));

        // The panel inside the chart, and the panel on its own (casemgmt/ViewNewCaseManagementView).
        for (String page : List.of(PAGE, NOTES_PANEL)) {
            assertThat(open(page, language).select("#ocean_placeholder")).as(page).singleElement()
                    .satisfies(placeholder -> {
                        assertThat(placeholder.attr("data-unavailable-message"))
                                .isEqualTo(texts.getString("chartspace.chartSpace.oceanUnavailable"));
                        assertThat(placeholder.attr("data-address-refused-message"))
                                .isEqualTo(texts.getString("chartspace.chartSpace.oceanAddressRefused"));
                    });
        }
    }

    private static String evaluateWarning(Map<String, String> settings) throws Exception {
        Path source = Path.of("src/main/webapp" + NOTE_SCRIPT);
        Process node = new ProcessBuilder("node", "--input-type=commonjs", "-e", EVALUATE_WARNING,
                source.toString(), new ObjectMapper().writeValueAsString(settings))
                .redirectErrorStream(true)
                .start();
        if (!node.waitFor(10, TimeUnit.SECONDS)) {
            node.destroyForcibly();
            throw new AssertionError("The rendered chart script did not finish");
        }
        String output = new String(node.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(node.exitValue()).as("rendered chart script output: %s", output).isZero();
        return output;
    }

    private static Document open(String page, String language) throws Exception {
        return server.request(page)
                .header("Accept-Language", language)
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("appointmentNo", "0")
                .render(EncounterLayoutSessionEndedMessageJspIntegrationTest::signIn)
                .assertOk()
                .document();
    }

    /** The chart session: role, provider and the login's LoggedInInfo (a doctor, not a resident). */
    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", PROVIDER);
        Provider provider = new Provider(PROVIDER);
        provider.setProviderType("doctor");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.setAttribute("page", EncounterLayoutViewModel.assemble(
                request, login, null, PATIENT, null, userProperties, preferences, null, null));
    }

}
