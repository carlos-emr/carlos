/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DesAnnualReviewPlanDao;
import io.github.carlos_emr.carlos.commn.dao.DesapriskDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;
import io.github.carlos_emr.carlos.commn.model.Desaprisk;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Opens the two planners and the editors of their lists, ticks, saves and prints, with the real pages and controllers. */
@Tag("integration")
@Tag("decision")
@DisplayName("Planners of care and their lists")
class PlannerPagesJspIntegrationTest {
    private static final int PATIENT = 4711;
    private static final int RECORD = 9;
    private static final String IDS = "?demographic_no=" + PATIENT + "&formId=" + RECORD;
    private static final String ANNUAL = "/decision/annualreview/annualreviewplanner";
    private static final String ANTENATAL = "/decision/antenatal/antenatalplanner";
    private static final String CHECKLIST_EDITOR = "/decision/antenatal/obarchecklistedit_99_12";
    private static final String RISK_EDITOR = "/decision/antenatal/obarriskedit_99_12";

    private static final List<DesAnnualReviewPlan> ANNUAL_PLANS = new ArrayList<>();
    private static final List<Desaprisk> ANTENATAL_PLANS = new ArrayList<>();
    private static final Map<String, String> SETTINGS = new HashMap<>();

    /** A list in the encoding that it names. Its accent is no valid UTF-8. */
    private static final String LATIN_LIST = "<?xml version='1.0' encoding='ISO-8859-1'?><checklist>FAKE \u00e9lan</checklist>";

    @TempDir
    static Path directory;
    private static Path documents;
    private static Object previousLog;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        previousLog = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", mock(OscarLogDao.class));
        documents = Files.createDirectory(directory.resolve("documents"));
        set("DOCUMENT_DIR", documents.toString());
        set("ANNUAL_REVIEW_CONFIG_DIR", directory.resolve("annual").toString());
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        DesAnnualReviewPlanDao annualPlans = mock(DesAnnualReviewPlanDao.class);
        doAnswer(call -> ANNUAL_PLANS.add(call.getArgument(0))).when(annualPlans).persist(any());
        when(annualPlans.search(anyInt(), anyInt())).thenAnswer(call -> ANNUAL_PLANS.reversed().stream()
                .filter(plan -> plan.getFormNo() == call.<Integer>getArgument(0).intValue()
                        && plan.getDemographicNo() == call.<Integer>getArgument(1).intValue()).findFirst().orElse(null));
        DesapriskDao antenatalPlans = mock(DesapriskDao.class);
        doAnswer(call -> ANTENATAL_PLANS.add(call.getArgument(0))).when(antenatalPlans).persist(any());
        when(antenatalPlans.search(anyInt(), anyInt())).thenAnswer(call -> ANTENATAL_PLANS.reversed().stream()
                .filter(plan -> plan.getFormNo() == call.<Integer>getArgument(0).intValue()
                        && plan.getDemographicNo() == call.<Integer>getArgument(1).intValue()).findFirst().orElse(null));
        AntenatalReportDao records = mock(AntenatalReportDao.class);
        when(records.findPlanner(RECORD, PATIENT)).thenReturn(
                new AntenatalReportDao.PlannerRow("2026-10-08", "FAKE-<b>Mother</b>, Ann", "60", "1.65", Set.of()));
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.getDemographic(String.valueOf(PATIENT))).thenReturn(patient());
        PlannerPlanPersister plans = new PlannerPlanPersister(antenatalPlans, annualPlans);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/decision/annualreview/annualreviewplanner.jsp",
                        "/WEB-INF/jsp/decision/annualreview/annualreviewplannerprint.jsp",
                        "/WEB-INF/jsp/decision/annualreview/checklistedit.jsp",
                        "/WEB-INF/jsp/decision/annualreview/riskedit.jsp",
                        "/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp",
                        "/WEB-INF/jsp/decision/antenatal/antenatalplannerprint.jsp",
                        "/WEB-INF/jsp/decision/antenatal/obarchecklistedit_99_12.jsp",
                        "/WEB-INF/jsp/decision/antenatal/obarriskedit_99_12.jsp")
                .file("/close.html", shipped("close.html"))
                .file("/js/carlosPage.js", shipped("js/carlosPage.js"))
                .file("/js/decision/plannerActions.js", shipped("js/decision/plannerActions.js"))
                .file("/js/decision/antenatalplanner.js", shipped("js/decision/antenatalplanner.js"))
                .file("/decision/annualreview/annualreviewplanner.js",
                        shipped("decision/annualreview/annualreviewplanner.js"))
                .file("/decision/antenatal/antenatalrecord.css",
                        shipped("decision/antenatal/antenatalrecord.css"))
                .file("/share/css/extractedFromPages.css",
                        shipped("share/css/extractedFromPages.css"))
                .file("/decision/annualreview/desannualreviewplannerrisk.xml",
                        shipped("decision/annualreview/desannualreviewplannerrisk.xml"))
                .file("/decision/annualreview/desannualreviewplannerriskchecklist.xml",
                        shipped("decision/annualreview/desannualreviewplannerriskchecklist.xml"))
                .file("/decision/antenatal/desantenatalplannerrisks_99_12.xml",
                        shipped("decision/antenatal/desantenatalplannerrisks_99_12.xml"))
                .file("/decision/antenatal/desantenatalplannerchecklist_99_12.xml",
                        shipped("decision/antenatal/desantenatalplannerchecklist_99_12.xml"))
                .bean(SecurityInfoManager.class, rights)
                .bean(DemographicDao.class, patients)
                .bean(DesAnnualReviewPlanDao.class, annualPlans)
                .bean(DesapriskDao.class, antenatalPlans)
                .bean(AntenatalReportDao.class, records)
                .controller(AnnualReviewController.class, () -> new AnnualReviewController(
                        rights, plans, new AnnualReviewViewModelAssembler(patients, annualPlans)))
                .controller(AntenatalPlannerController.class, () -> new AntenatalPlannerController(
                        rights, plans, new AntenatalChecklistConfigService(), new AntenatalRiskConfigService(),
                        new AntenatalPlannerViewModelAssembler(records, antenatalPlans)))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLog);
        SETTINGS.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().setProperty(name, value);
            }
        });
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetPlansAndLists() throws Exception {
        ANNUAL_PLANS.clear();
        ANTENATAL_PLANS.clear();
        Files.deleteIfExists(documents.resolve(AntenatalConfigLocation.CHECKLIST_FILE_NAME));
        Files.deleteIfExists(documents.resolve(AntenatalConfigLocation.RISK_FILE_NAME));
        Files.deleteIfExists(directory.resolve("annual/desannualreviewplannerrisk.xml"));
        Files.deleteIfExists(directory.resolve("annual/desannualreviewplannerriskchecklist.xml"));
    }

    private static void set(String name, String value) {
        SETTINGS.put(name, CarlosProperties.getInstance().getProperty(name));
        CarlosProperties.getInstance().setProperty(name, value);
    }

    private static String shipped(String file) throws Exception {
        return Files.readString(Path.of("src/main/webapp", file));
    }

    private static Demographic patient() {
        Demographic patient = new Demographic(PATIENT);
        patient.setLastName("FAKE-<i>Patient</i>");
        patient.setFirstName("Ann");
        patient.setSex("F");
        patient.setYearOfBirth("1950");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("03");
        return patient;
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(_ -> { }).assertOk().document();
    }

    private static JspRenderServer.RenderedPage press(Document page, String button) throws Exception {
        return server.press(page.expectFirst("input[type=submit][value=" + button + "]")).render(_ -> { });
    }

    /** What the browser shows after a redirect. */
    private static Document follow(JspRenderServer.RenderedPage answer) throws Exception {
        assertThat(answer.status()).as(answer.body()).isEqualTo(302);
        String address = answer.header("Location").orElseThrow().replaceFirst("^https?://[^/]+", "");
        assertThat(address).startsWith(JspRenderServer.CONTEXT_PATH + "/");
        return open(address.substring(JspRenderServer.CONTEXT_PATH.length()));
    }

    private static void tick(Document page, String name) {
        page.expectFirst("input[type=checkbox][name=" + name + "]").attr("checked", "checked");
    }

    @Test
    void shouldStoreTheAnnualPlanOfThePatient_andTickItNextTime() throws Exception {
        Document page = open(ANNUAL + IDS);
        tick(page, "risk_PVD");

        Document next = follow(press(page, "' Save '"));

        assertThat(ANNUAL_PLANS).singleElement().satisfies(plan -> {
            assertThat(plan.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(plan.getFormNo()).isEqualTo(RECORD);
            assertThat(plan.getProviderNo()).isEqualTo("999998");
            assertThat(plan.getRiskContent()).contains("<risk_PVD>checked</risk_PVD>");
            assertThat(plan.getDesDate()).isNotNull();
        });
        assertThat(next.getElementById("checked_fields").attr("data-checked-fields")).contains("\"risk_pvd\"");
        assertThat(open(ANNUAL + "?demographic_no=" + PATIENT + "&formId=10").getElementById("checked_fields")
                .attr("data-checked-fields")).as("the plan of another form").isEqualTo("[]");
    }

    @Test
    void shouldStoreTheAntenatalPlanOfThePatient_andTickItNextTime() throws Exception {
        Document page = open(ANTENATAL + IDS);
        tick(page, "risk_risk101");
        tick(page, "checklist_cl0p1d");

        Document next = follow(press(page, "' Save '"));

        assertThat(ANTENATAL_PLANS).singleElement().satisfies(plan -> {
            assertThat(plan.getDemographicNo()).isEqualTo(PATIENT);
            assertThat(plan.getFormNo()).isEqualTo(RECORD);
            assertThat(plan.getProviderNo()).isEqualTo("999998");
            assertThat(plan.getRiskContent()).contains("<risk_risk101>checked</risk_risk101>");
            assertThat(plan.getChecklistContent()).contains("<checklist_cl0p1d>checked</checklist_cl0p1d>");
            assertThat(plan.getDesapriskDate()).isNotNull();
        });
        assertThat(next.getElementById("checked_fields").attr("data-checked-fields")).contains("risk_risk101", "checklist_cl0p1d");
    }

    @ParameterizedTest
    @ValueSource(strings = {ANNUAL, ANTENATAL})
    void shouldStoreOnceAndClose_whenSavedWithExit(String planner) throws Exception {
        JspRenderServer.RenderedPage answer = press(open(planner + IDS), "Save and Exit").assertOk();

        assertThat(answer.body()).contains("window.close()");
        assertThat(ANNUAL_PLANS.size() + ANTENATAL_PLANS.size()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({ANNUAL + ", FAKE-<i>Patient</i>", ANTENATAL + ", FAKE-<b>Mother</b>"})
    void shouldPrintTheChecklistWithTheName_asText(String planner, String name) throws Exception {
        Document page = open(planner + IDS);
        String print = page.expectFirst("input[value=Print]").attr("data-popup-url");
        assertThat(print).isEqualTo(JspRenderServer.CONTEXT_PATH + planner + "print" + IDS);

        Document printed = open(planner + "print" + IDS);

        assertThat(printed.text()).contains(name);
        assertThat(printed.select("input[type=checkbox][name^=checklist_]")).isNotEmpty();
    }

    @Test
    void shouldSayThatThereIsNoChecklist_withoutAnExpectedDayOfBirth() throws Exception {
        assertThat(open(ANTENATAL + "?demographic_no=" + PATIENT).text()).contains("No EDB, no check list!");
    }

    @ParameterizedTest
    @CsvSource({"/decision/annualreview/riskedit, <section_title>, <section_title>FAKE ",
            "/decision/annualreview/checklistedit, <section_title>, <section_title>FAKE ",
            RISK_EDITOR + ", <section_title>, <section_title>FAKE ",
            CHECKLIST_EDITOR + ", <recommendations>, <recommendations><item>FAKE advice</item>"})
    void shouldStoreTheListOfTheClinic_andOpenItNextTime(String editor, String old, String changed) throws Exception {
        Document page = open(editor);
        Element list = page.expectFirst("textarea[name=checklist]");
        String shipped = list.wholeText();
        assertThat(shipped).contains(old).doesNotContain("FAKE");

        list.text(shipped.replaceFirst(old, changed));
        Document next = follow(press(page, "' Save '"));

        assertThat(next.expectFirst("textarea[name=checklist]").wholeText()).contains("FAKE");
        if (editor.startsWith("/decision/antenatal/")) {
            assertThat(next.expectFirst("output").text()).contains("was saved");
        }
    }

    @Test
    void shouldDrawTheStoredChecklist_onTheAntenatalPlanner() throws Exception {
        Files.writeString(documents.resolve(AntenatalConfigLocation.CHECKLIST_FILE_NAME),
                "<checklist><week number=\"12\"><item name=\"fake\" checkbox=\"yes\">FAKE item</item></week></checklist>");

        Document page = open(ANTENATAL + IDS);

        assertThat(page.text()).contains("- Week 12").contains("FAKE item");
        assertThat(page.select("[name=checklist_faked]")).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {RISK_EDITOR, CHECKLIST_EDITOR})
    void shouldKeepTheRefusedText_andTheListInUse(String editor) throws Exception {
        Document page = open(editor);
        String refused = "<checklist><week number=\"</textarea><b>FAKE</b>";
        page.expectFirst("textarea[name=checklist]").text(refused);

        Document answer = press(page, "' Save '").assertOk().document();

        assertThat(answer.expectFirst("textarea[name=checklist]").wholeText()).isEqualTo(refused);
        assertThat(answer.expectFirst("[role=alert]").text()).contains("well-formed");
        assertThat(answer.select("b:contains(FAKE)")).isEmpty();
        assertThat(documents).isEmptyDirectory();
    }

    @ParameterizedTest
    @CsvSource({RISK_EDITOR + ", desantenatalplannerrisks_99_12.xml",
            CHECKLIST_EDITOR + ", desantenatalplannerchecklist_99_12.xml"})
    void shouldOfferNoSaveButton_whereTheListIsALink(String editor, String file) throws Exception {
        Path linked = Files.writeString(directory.resolve("linked-" + file), "<fake/>");
        Files.createSymbolicLink(documents.resolve(file), linked);

        Document page = open(editor);

        assertThat(page.expectFirst("[role=alert]").text()).contains("symbolic link");
        assertThat(page.select("input[type=submit]")).isEmpty();
        assertThat(page.select("textarea[readonly]")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({RISK_EDITOR + ", desantenatalplannerrisks_99_12.xml",
            CHECKLIST_EDITOR + ", desantenatalplannerchecklist_99_12.xml"})
    void shouldAskForUtf8_whereTheAntenatalListHasAnotherEncoding(String editor, String file) throws Exception {
        Files.writeString(documents.resolve(file), LATIN_LIST, StandardCharsets.ISO_8859_1);

        Document page = open(editor);

        assertThat(page.expectFirst("[role=alert]").text()).contains("UTF-8");
        assertThat(page.select("input[type=submit]")).isEmpty();
        assertThat(page.expectFirst("textarea[readonly]").wholeText()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"/decision/annualreview/riskedit, desannualreviewplannerrisk.xml",
            "/decision/annualreview/checklistedit, desannualreviewplannerriskchecklist.xml"})
    void shouldAskForUtf8_whereTheAnnualListHasAnotherEncoding(String editor, String file) throws Exception {
        Path lists = Files.createDirectories(directory.resolve("annual"));
        Path list = Files.writeString(lists.resolve(file), LATIN_LIST, StandardCharsets.ISO_8859_1);
        try {
            JspRenderServer.RenderedPage page = server.open(editor).render(_ -> { });

            assertThat(page.document().expectFirst("[role=alert]").text()).contains("UTF-8");
            assertThat(page.document().select("textarea, input[type=submit]")).isEmpty();
        } finally {
            Files.delete(list);
        }
    }
}
