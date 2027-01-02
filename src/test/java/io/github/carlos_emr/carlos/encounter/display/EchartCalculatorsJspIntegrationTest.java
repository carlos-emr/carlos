/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.display;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.admin.web.EchartDisplaySettingsController;
import io.github.carlos_emr.carlos.casemgmt.web.ChartNotesViewModel;
import io.github.carlos_emr.carlos.chartspace.ChartSpaceLayoutService;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.ECHART_CALCULATOR_KEYS;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the pages that list the chart's calculators with Tomcat's own JSP engine: the
 * Calculators drop-down beside Filter in the chart ({@code ChartNotes.jsp}), the calculators list
 * page ({@code encounter/calculators.jsp}) and the administrator's switches
 * ({@code admin/echartDisplaySettings.jsp}). All read the clinic's switches through a real
 * {@link EchartCalculatorResolver}; only the {@link SystemPreferencesDao} behind it is a mock.
 *
 * <p>{@code EchartCalculatorUnitTest} and {@code EchartCalculatorResolverUnitTest} cover the list
 * and the switches, and the Node tests read the JSP text. What only a render shows is checked
 * here: the pages translate, find the resolver through {@code SpringUtils}, print one entry per
 * switched-on calculator in menu order, and encode each address for the handler it is written
 * into. A patient's sex and age reach CARLOS's own calculators and never an outside site.</p>
 */
@Tag("integration")
@Tag("encounter")
class EchartCalculatorsJspIntegrationTest {
    private static final String CHART_NOTES = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp";
    private static final String CALCULATORS = "/WEB-INF/jsp/encounter/calculators.jsp";
    private static final String SETTINGS = "/WEB-INF/jsp/admin/echartDisplaySettings.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final ResourceBundle ENGLISH = ResourceBundle.getBundle("oscarResources", Locale.ENGLISH);

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final SystemPreferencesDao switches = mock(SystemPreferencesDao.class);
    private static final DemographicManager demographics = mock(DemographicManager.class);

    @BeforeAll
    static void startServer() throws Exception {
        EchartDisplayPreferenceResolver preferences = mock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        ChartSpaceLayoutService layouts = mock(ChartSpaceLayoutService.class);
        when(layouts.clinicDefault()).thenReturn(
                new ChartSpaceLayoutService.ClinicDefault(ChartSpacePreset.DEFAULT, false, false));
        server = JspRenderServer.builder(directory)
                .jsp(CHART_NOTES, CALCULATORS, SETTINGS)
                .grantRole("doctor", "x", rights)
                .bean(DemographicManager.class, demographics)
                .bean(ProgramManager2.class, mock(ProgramManager2.class))
                .bean(EchartDisplayPreferenceResolver.class, preferences)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(EchartCalculatorResolver.class, new EchartCalculatorResolver(switches))
                .controller(EchartDisplaySettingsController.class, () -> new EchartDisplaySettingsController(switches,
                        layouts, new EchartCalculatorResolver(switches), mock(EchartClinicSettingsPersister.class)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @AfterEach
    void forgetSwitches() {
        reset(switches, demographics);
    }

    @Test
    void shouldOfferEveryCalculator_whenNoSwitchIsStored() throws Exception {
        Demographic patient = patient();
        when(demographics.getDemographic(any(LoggedInInfo.class), anyInt())).thenReturn(patient);

        Document chart = renderChart();

        Element toggle = chart.getElementById("chartCalculatorsToggle");
        assertThat(toggle.tagName()).isEqualTo("button");
        assertThat(toggle.attr("type")).isEqualTo("button");
        assertThat(toggle.attr("aria-expanded")).isEqualTo("false");
        assertThat(toggle.attr("aria-controls")).isEqualTo("chartCalculatorsMenu");
        assertThat(toggle.text()).startsWith(ENGLISH.getString("encounter.calculators.button"));
        // The drop-down sits in the same row as Filter, straight after it.
        assertThat(chart.getElementById("notesFilterToggle").parent()).isSameAs(toggle.parent().parent());

        Element menu = chart.getElementById("chartCalculatorsMenu");
        assertThat(menu.hasAttr("hidden")).isTrue();
        assertThat(menu.attr("role")).isEqualTo("menu");
        Elements entries = menu.select("[role=menuitem]");
        assertThat(entries.eachText()).containsExactlyElementsOf(labels(EchartCalculator.values()));
        assertThat(entries).allSatisfy(entry -> assertThat(entry.tagName()).isEqualTo("button"));
        assertThat(menu.select("a, [href]")).isEmpty();

        String sexAndAge = "?sex=F&age=" + SafeEncode.forUriComponent(patient.getAge());
        assertThat(menu.select("[onclick]")).isEmpty();
        assertThat(entries).extracting(entry -> new CalculatorButton(
                Integer.parseInt(entry.attr("data-height")), Integer.parseInt(entry.attr("data-width")),
                entry.attr("data-url"), entry.attr("data-window"), entry.attr("data-external"))).containsExactly(
                opens(650, 775, "https://www.mcw.edu/calculators/body-mass-index", "BodyMassIndex"),
                opens(525, 775, JspRenderServer.CONTEXT_PATH
                        + "/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction" + sexAndAge,
                        "CoronaryArteryDiseaseRisk"),
                opens(525, 775, "https://cvrisk.mvm.ed.ac.uk/calculator/calc.asp", "CVRisk"),
                opens(525, 775, JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewOsteoporoticFracture"
                        + sexAndAge, "OsteoporoticFracture"),
                opens(650, 775, "https://www.mcw.edu/calculators/pregnancy-date", "PregancyCalculator"),
                opens(400, 500, JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewSimpleCalculator",
                        "SimpleCalc"),
                opens(650, 775, JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewGeneralCalculators",
                        "GeneralConversions"));
    }

    @Test
    void shouldLeaveOutACalculator_whenTheClinicSwitchedItOff() throws Exception {
        store(Map.of(ECHART_CALCULATOR_KEYS.echart_calculator_bmi, false,
                ECHART_CALCULATOR_KEYS.echart_calculator_simple, false,
                ECHART_CALCULATOR_KEYS.echart_calculator_pregnancy, true));

        Elements entries = renderChart().select("#chartCalculatorsMenu [role=menuitem]");

        assertThat(entries.eachText()).containsExactlyElementsOf(labels(
                EchartCalculator.CORONARY_ARTERY_DISEASE, EchartCalculator.CV_RISK,
                EchartCalculator.OSTEOPOROTIC_FRACTURE, EchartCalculator.PREGNANCY,
                EchartCalculator.GENERAL_CONVERSIONS));
    }

    @Test
    void shouldPrintNoDropDown_whenEveryCalculatorIsSwitchedOff() throws Exception {
        storeEverySwitchOff();

        Document chart = renderChart();

        assertThat(chart.getElementById("notesFilterToggle")).isNotNull();
        assertThat(chart.select("#chartCalculatorsToggle, #chartCalculatorsMenu, .chart-calculators")).isEmpty();
    }

    @Test
    void shouldKeepPatientDetailsOutOfOutsideAddresses_onTheCalculatorsPage() throws Exception {
        // A value that would close the handler's string if either encoding were missing.
        String hostileSex = "F');alert(1);//";

        JspRenderServer.RenderedPage page = server.request(CALCULATORS)
                .header("Accept-Language", "en")
                .parameter("sex", hostileSex)
                .parameter("age", "40")
                .render(request -> {
                    signIn(request);
                    request.setAttribute("enabledCalculators", new EchartCalculatorResolver(switches).enabledCalculators());
                    request.setAttribute("patientSex", hostileSex);
                    request.setAttribute("patientAge", "40");
                })
                .assertOk();

        Elements links = page.document().select("td.menuLayer a");
        assertThat(links.eachText()).containsExactlyElementsOf(labels(EchartCalculator.values()));
        String sexAndAge = "?sex=" + SafeEncode.forUriComponent(hostileSex) + "&age=40";
        assertThat(sexAndAge).doesNotContain("'").doesNotContain(")");
        assertThat(links.eachAttr("data-on-click")).containsOnly("encounter.calculator.open");
        assertThat(links.eachAttr("href")).containsExactly(
                "https://www.mcw.edu/calculators/body-mass-index",
                JspRenderServer.CONTEXT_PATH
                        + "/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction" + sexAndAge,
                "https://cvrisk.mvm.ed.ac.uk/calculator/calc.asp",
                JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewOsteoporoticFracture" + sexAndAge,
                "https://www.mcw.edu/calculators/pregnancy-date",
                JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewSimpleCalculator",
                JspRenderServer.CONTEXT_PATH + "/encounter/calculators/ViewGeneralCalculators");
        assertThat(links.eachAttr("data-popup-height")).containsExactly("650", "525", "525", "525", "650", "400", "650");
        assertThat(links.eachAttr("data-popup-width")).containsExactly("775", "775", "775", "775", "775", "500", "775");
        assertThat(links.eachAttr("data-window-name")).containsExactly(
                "BodyMassIndex", "CoronaryArteryDiseaseRisk", "CVRisk", "OsteoporoticFracture",
                "PregancyCalculator", "SimpleCalc", "GeneralConversions");
        assertThat(page.body()).doesNotContain("riskcalc").doesNotContain("alert(1)");
    }

    @Test
    void shouldSayNoCalculatorIsEnabled_whenEveryCalculatorIsSwitchedOff() throws Exception {
        storeEverySwitchOff();

        Document list = server.request(CALCULATORS)
                .header("Accept-Language", "en")
                .render(request -> {
                    signIn(request);
                    request.setAttribute("enabledCalculators", new EchartCalculatorResolver(switches).enabledCalculators());
                })
                .assertOk()
                .document();

        assertThat(list.select("a")).isEmpty();
        assertThat(list.select("p.menuLayer").eachText())
                .containsExactly(ENGLISH.getString("encounter.calculators.noneEnabled"));
    }

    @Test
    void shouldTickTheSwitchedOnCalculators_onTheSettingsPage() throws Exception {
        store(Map.of(ECHART_CALCULATOR_KEYS.echart_calculator_cv_risk, false,
                ECHART_CALCULATOR_KEYS.echart_calculator_simple, false));

        Document settings = server.open("/admin/EchartDisplaySettings")
                .header("Accept-Language", "en")
                .render(_ -> { })
                .assertOk()
                .document();

        Element form = settings.selectFirst("form[name=echartDisplaySettingsForm]");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/admin/EchartDisplaySettingsSave");
        Elements boxes = form.select("input[type=checkbox][name=calculator]");
        assertThat(boxes.eachAttr("value")).containsExactlyElementsOf(
                Arrays.stream(EchartCalculator.values()).map(Enum::name).toList());
        assertThat(boxes.select("[checked]").eachAttr("value")).containsExactly(
                "BODY_MASS_INDEX", "CORONARY_ARTERY_DISEASE", "OSTEOPOROTIC_FRACTURE", "PREGNANCY",
                "GENERAL_CONVERSIONS");
        String external = "(" + ENGLISH.getString("admin.echartDisplaySettings.calculatorExternal") + ")";
        for (EchartCalculator calculator : EchartCalculator.values()) {
            // Each box is labelled, and only an outside site is marked as one.
            String label = form.select("label[for=calculator_" + calculator.name() + "]").text();
            String name = ENGLISH.getString(calculator.getLabelKey());
            assertThat(label).isEqualTo(calculator.isExternal() ? name + " " + external : name);
            assertThat(form.getElementById("calculator_" + calculator.name()).val()).isEqualTo(calculator.name());
        }
    }

    private static Document renderChart() throws Exception {
        Document chart = server.request(CHART_NOTES)
                .header("Accept-Language", "en")
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("page", ChartNotesViewModel.assemble(
                            request, LoggedInInfo.getLoggedInInfoFromSession(request), PATIENT, null,
                            demographics, mock(ProgramManager2.class),
                            new EchartCalculatorResolver(switches),
                            null, switches));
                })
                .assertOk()
                .document();
        assertThat(chart.select("script[src$=/js/chartNotes.js][integrity^=sha384-]")).hasSize(1);
        return chart;
    }

    private record CalculatorButton(int height, int width, String address, String windowName, String external) {
    }

    private static CalculatorButton opens(int height, int width, String address, String windowName) {
        return new CalculatorButton(height, width, address, windowName, String.valueOf(address.startsWith("https://")));
    }

    /** The handler calculators.jsp prints for one list entry, as the browser reads the attribute. */
    private static String pops(int height, int width, String address, String windowName) {
        return "popperup(%d,%d,'%s','%s');".formatted(height, width, script(address), windowName);
    }

    /**
     * An address as it stands inside the handler's string literal once the HTML attribute is
     * decoded: the JavaScript-attribute encoder writes {@code /} as {@code \/} and {@code &} as
     * {@code \x26}, which the script engine reads back as the address itself.
     */
    private static String script(String address) {
        return SafeEncode.forJavaScriptAttribute(address);
    }

    private static List<String> labels(EchartCalculator... calculators) {
        return Arrays.stream(calculators).map(calculator -> ENGLISH.getString(calculator.getLabelKey())).toList();
    }

    private static void store(Map<ECHART_CALCULATOR_KEYS, Boolean> stored) {
        Map<String, Boolean> byName = new HashMap<>();
        stored.forEach((key, on) -> byName.put(key.name(), on));
        when(switches.findByKeysAsMap(ECHART_CALCULATOR_KEYS.class)).thenReturn(byName);
    }

    private static void storeEverySwitchOff() {
        Map<ECHART_CALCULATOR_KEYS, Boolean> off = new HashMap<>();
        for (ECHART_CALCULATOR_KEYS key : ECHART_CALCULATOR_KEYS.values()) {
            off.put(key, false);
        }
        store(off);
    }

    private static Demographic patient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(Integer.valueOf(PATIENT));
        patient.setSex("F");
        patient.setYearOfBirth("1986");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        return patient;
    }

    /** The chart session both pages read: the role, and the login's LoggedInInfo with no facility. */
    private static void signIn(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
    }
}
