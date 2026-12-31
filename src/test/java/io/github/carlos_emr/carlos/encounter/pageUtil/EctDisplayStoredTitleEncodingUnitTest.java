/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.Episode;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBean;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Vector;
import java.util.stream.Stream;
import org.apache.struts2.ServletActionContext;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/** Exercise the actual title producers: the navbar intentionally renders their formatting as HTML. */
@Tag("unit")
@Tag("security")
@Tag("encounter")
class EctDisplayStoredTitleEncodingUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private MockHttpServletRequest request;
    private LoggedInInfo user;
    private EctSessionBean bean;
    private MockedStatic<ServletActionContext> servlet;

    @BeforeEach
    void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(user), anyString(), eq("r"), isNull())).thenReturn(true);
        request = new MockHttpServletRequest();
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        bean = mock(EctSessionBean.class);
        bean.demographicNo = "101";
        bean.appointmentNo = "0";
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
    }

    @AfterEach
    void closeServletContext() {
        servlet.close();
    }

    @Test
    void shouldAcceptOnlyRgbDigits_whenSettingHeadingColours() {
        for (String value : List.of("fff", "750", "3Fa2d1")) {
            assertThat(EctDisplayAction.validHeadingColour(value)).isTrue();
        }
        for (String value : List.of("#fff", "12345", "aaaaaa;", "rgb(1,2,3)", "123'")) {
            assertThat(EctDisplayAction.validHeadingColour(value)).isFalse();
        }
        assertThat(EctDisplayAction.validHeadingColour(null)).isFalse();
    }

    @Test
    void shouldEncodeConsultDescriptions_andRequireConsultReadBeforeLoading() {
        var consultations = mock(io.github.carlos_emr.carlos.managers.ConsultationManager.class);
        var action = new EctDisplayEconsult2Action(security, consultations);
        when(bean.getDemographicNo()).thenReturn("101");
        var panel = new NavBarDisplayDAO();
        assertThat(action.getInfo(bean, request, panel)).isFalse();
        org.mockito.Mockito.verifyNoInteractions(consultations);
        when(security.hasPrivilege(user, "_con", "r", "101")).thenReturn(true);
        assertThat(action.getInfo(bean, request, panel)).isFalse();
        org.mockito.Mockito.verifyNoInteractions(consultations);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        var document = new io.github.carlos_emr.carlos.commn.model.Document();
        document.setDocumentNo(501);
        String description = "Follow-up <i>result</i> & questions";
        document.setDocdesc(description);
        when(consultations.getEconsultDocuments(user, 101)).thenReturn(List.of(document));
        assertThat(action.getInfo(bean, request, panel)).isTrue();
        var rendered = Jsoup.parseBodyFragment(panel.getItem(0).getTitle());
        assertThat(rendered.body().text()).isEqualTo(description);
        assertThat(rendered.body().children()).isEmpty();
        assertThat(panel.getItem(0).getLinkTitle()).contains(description);
    }

    @ParameterizedTest
    @EnumSource(Tickler.PRIORITY.class)
    void shouldEncodeStoredTicklerTextAndKeepPriorityFormatting(Tickler.PRIORITY priority) {
        var manager = createAndRegisterMock(TicklerManager.class);
        var action = spy(new EctDisplayTickler2Action());
        doReturn("Tickler").when(action).getText(anyString());
        for (String message : List.of("<img src=x onerror=alert(1)> &", "Élodie & O'Neil", "literal &lt;b&gt;")) {
            var tickler = new Tickler();
            tickler.setId(123);
            tickler.setMessage(message);
            tickler.setPriority(priority);
            tickler.setServiceDate(new Date(1000));
            when(manager.findActiveByDemographicNo(user, 101)).thenReturn(List.of(tickler));
            var panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();
            var item = panel.getItem(0);
            var rendered = Jsoup.parseBodyFragment(item.getTitle());
            assertThat(rendered.select("img, script, i")).isEmpty();
            assertThat(item.getLinkTitle()).contains(message);
            assertThat(item.getURL()).contains("tickler_no=123");
            if (priority == Tickler.PRIORITY.High) {
                assertThat(rendered.select("b").text()).isEqualTo(message);
                assertThat(rendered.select("span").text()).isEqualTo("⚑");
            } else {
                assertThat(rendered.body().text()).isEqualTo(message);
                assertThat(rendered.select("b, span")).isEmpty();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"<img src=x onerror=alert(1)>", "Élodie & O'Neil", "literal &lt;b&gt;"})
    void shouldEncodeEformNameAndSubjectExactlyOnce(String stored) {
        var action = spy(new EctDisplayEForm2Action());
        doReturn("eForms").when(action).getText(anyString());
        var form = new EFormData();
        form.setId(123);
        form.setFormName(stored);
        form.setSubject("<b>&</b>");
        form.setFormDate(new Date(1000));
        try (var forms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EFormUtil.listEForms(EFormUtil.DATE, EFormUtil.CURRENT, "doctor,999998"))
                    .thenReturn(new ArrayList<>());
            forms.when(() -> EFormUtil.listPatientEformsCurrent(101, true, 0, 100)).thenReturn(List.of(form));
            var panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();
            var item = panel.getItem(0);
            var rendered = Jsoup.parseBodyFragment(item.getTitle());
            assertThat(rendered.body().children()).isEmpty();
            assertThat(rendered.body().text()).isEqualTo(stored + ": <b>&</b>");
            assertThat(item.getLinkTitle()).isEqualTo("<b>&</b>");
            assertThat(item.getURL()).contains("fdid=123");
        }
    }

    /** Stored text that would run as markup, plain text with HTML specials, and text that is already an entity. */
    static Stream<String> storedTexts() {
        return Stream.of("<img src=x onerror=alert(1)>", "Élodie & O'Neil", "literal &lt;b&gt;");
    }

    private static void assertRendersAsText(String title, String expectedText) {
        var rendered = Jsoup.parseBodyFragment(title);
        assertThat(rendered.select("img, script, b, i")).isEmpty();
        assertThat(rendered.body().text()).isEqualTo(expectedText);
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeMessageSubject_forLinkedMessages(String subject) {
        var manager = createAndRegisterMock(MessagingManager.class);
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), eq("_msg"), eq("r"), isNull())).thenReturn(true);
        var message = new MessageTbl();
        message.setId(55);
        message.setSubject(subject);
        message.setDate(new Date(1000));
        when(manager.getMessagesLinkedToDemographic(user, 101)).thenReturn(List.of(message));
        bean.providerNo = "999998";
        bean.userName = "FAKE-User";
        var action = spy(new EctDisplayMsg2Action(security, manager));
        doReturn("Messages").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        assertThat(action.getInfo(bean, request, panel)).isTrue();

        assertRendersAsText(panel.getItem(0).getTitle(), subject);
        assertThat(panel.getItem(0).getLinkTitle()).startsWith(subject + " ");
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeReportName_andKeepUnreadMarkers(String name) {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_hrm", "r", null)).thenReturn(true);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        createAndRegisterMock(OscarLogDao.class);
        var report = new HashMap<String, Object>();
        report.put("id", 31);
        report.put("name", name);
        report.put("report_date", "2026-01-01");
        report.put("report_type", "FAKE-TYPE");
        var reports = new ArrayList<HashMap<String, ? extends Object>>();
        reports.add(report);
        try (var hrm = mockStatic(HRMUtil.class)) {
            hrm.when(() -> HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, "101")).thenReturn(reports);
            var action = spy(new EctDisplayHRM2Action());
            doReturn("Hospital Reports").when(action).getText(anyString());
            var panel = new NavBarDisplayDAO();

            assertThat(action.getInfo(bean, request, panel)).isTrue();

            assertRendersAsText(panel.getItem(0).getTitle(), "*" + name + "*");
            assertThat(panel.getItem(0).getLinkTitle()).isEqualTo(name);
        }
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeEpisodeDescription_forCurrentEpisodes(String description) {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), eq("_newCasemgmt.episode"), eq("r"), eq("101"))).thenReturn(true);
        var episodes = createAndRegisterMock(EpisodeDao.class);
        var episode = new Episode();
        episode.setId(7);
        episode.setDescription(description);
        episode.setStartDate(new Date(1000));
        when(episodes.findAllCurrent(101)).thenReturn(List.of(episode));
        var action = spy(new EctDisplayEpisode2Action());
        doReturn("Episodes").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        assertThat(action.getInfo(bean, request, panel)).isTrue();

        assertRendersAsText(panel.getItem(0).getTitle(), description);
        assertThat(panel.getItem(0).getLinkTitle()).isEqualTo(description);
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeIssueDescription_forUnresolvedIssues(String description) {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        var manager = mock(CaseManagementManager.class);
        var issue = new Issue();
        issue.setId(9L);
        issue.setCode("FAKE-CODE");
        issue.setDescription(description);
        var chartIssue = new CaseManagementIssue();
        chartIssue.setId(3L);
        chartIssue.setIssue(issue);
        chartIssue.setIssue_id(9L);
        chartIssue.setResolved(false);
        when(manager.getIssues(101)).thenReturn(List.of(chartIssue));
        when(manager.filterIssues(eq(user), eq("999998"), anyList(), any())).thenReturn(List.of(chartIssue));
        when(bean.getDemographicNo()).thenReturn("101");
        var action = spy(new EctDisplayIssues2Action());
        action.setCaseManagementManager(manager);
        doReturn("Unresolved Issues").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        assertThat(action.getInfo(bean, request, panel)).isTrue();

        assertRendersAsText(panel.getItem(0).getTitle(), description);
        assertThat(panel.getItem(0).getLinkTitle()).isEqualTo(description);
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeIssueDescription_forResolvedIssues(String description) {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        var manager = mock(CaseManagementManager.class);
        var issue = new Issue();
        issue.setId(9L);
        issue.setCode("FAKE-CODE");
        issue.setDescription(description);
        var chartIssue = new CaseManagementIssue();
        chartIssue.setId(3L);
        chartIssue.setIssue(issue);
        chartIssue.setIssue_id(9L);
        chartIssue.setResolved(true);
        when(manager.getIssues(101)).thenReturn(List.of(chartIssue));
        when(manager.filterIssues(eq(user), eq("999998"), anyList(), any())).thenReturn(List.of(chartIssue));
        when(bean.getDemographicNo()).thenReturn("101");
        var action = spy(new EctDisplayResolvedIssues2Action());
        action.setCaseManagementManager(manager);
        doReturn("Resolved Issues").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        assertThat(action.getInfo(bean, request, panel)).isTrue();

        assertRendersAsText(panel.getItem(0).getTitle(), description);
        assertThat(panel.getItem(0).getLinkTitle()).isEqualTo(description);
    }

    static Stream<Arguments> diseaseRegistryProducers() {
        return storedTexts().flatMap(description -> Stream.of(
                Arguments.of("EctDisplayDx2Action", description),
                Arguments.of("EctDisplayDxAction", description)));
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("diseaseRegistryProducers")
    void shouldEncodeDiagnosisDescription_forActiveRegistryEntries(String producer, String description) {
        var partialDates = createAndRegisterMock(PartialDateDao.class);
        when(partialDates.getDatePartial(eq("2026-01-02"), any(), any(), any())).thenReturn("2026-01-02");
        // dxResearchBean reads its PartialDateDao into a static final field once, when the class
        // loads. In a reused fork another test class may have loaded it first with an unstubbed mock,
        // so the mock registered above is not the one getStart_date() asks: stub the entry itself.
        var entry = spy(new dxResearchBean());
        entry.setDescription(description);
        entry.setDxResearchNo("5");
        entry.setStatus("A");
        entry.setEnd_date("2026-01-03");
        doReturn("2026-01-02").when(entry).getStart_date();
        EctDisplayAction action = "EctDisplayDx2Action".equals(producer)
                ? spy(new EctDisplayDx2Action(security, partialDates))
                : spy(new EctDisplayDxAction(security, partialDates));
        doReturn("Disease Registry").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        try (var registry = mockConstruction(dxResearchBeanHandler.class,
                (handler, context) -> when(handler.getDxResearchBeanVector()).thenReturn(new Vector<>(List.of(entry))))) {
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        assertRendersAsText(panel.getItem(0).getTitle(), description);
        assertThat(panel.getItem(0).getLinkTitle()).startsWith(description + " ");
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeGuidelineTitle_forDecisionSupportWarnings(String title) throws Exception {
        when(security.hasPrivilege(user, "_newCasemgmt.decisionSupportAlerts", "r", "101")).thenReturn(true);
        var consequence = new DSConsequence();
        consequence.setConsequenceType(DSConsequence.ConsequenceType.warning);
        consequence.setConsequenceStrength(DSConsequence.ConsequenceStrength.warning);
        consequence.setText("Review the plan");
        var guideline = mock(DSGuideline.class);
        when(guideline.getTitle()).thenReturn(title);
        when(guideline.getId()).thenReturn(4);
        when(guideline.evaluate(user, "101")).thenReturn(List.of(consequence));
        var guidelines = mock(DSService.class);
        when(guidelines.getDsGuidelinesByProvider(any())).thenReturn(List.of(guideline));
        var context = mock(WebApplicationContext.class);
        when(context.getBean(DSService.class)).thenReturn(guidelines);
        var servletContext = new MockServletContext();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, context);
        servlet.when(ServletActionContext::getServletContext).thenReturn(servletContext);
        var action = spy(new EctDisplayDecisionSupportAlerts2Action());
        doReturn("Decision Support Alerts").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        assertThat(action.getInfo(bean, request, panel)).isTrue();

        assertRendersAsText(panel.getItem(0).getTitle(), title);
        assertThat(panel.getItem(0).getLinkTitle()).isEqualTo(title);
    }

    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeMeasurementTypeName_insideItsColumn(String typeName) {
        registerMock(MeasurementGroupStyleDao.class, mock(MeasurementGroupStyleDao.class));
        var measurementDao = mock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class);
        var latestMeasurement = new io.github.carlos_emr.carlos.commn.model.Measurement();
        latestMeasurement.setType("FAKE");
        latestMeasurement.setDataField("42");
        latestMeasurement.setDateObserved(new Date(1000));
        when(measurementDao.findLatestByDemographicId(101)).thenReturn(Map.of("FAKE", latestMeasurement));
        registerMock(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class, measurementDao);
        var admissions = mock(AdmissionDao.class);
        when(admissions.getCurrentAdmissions(101)).thenReturn(List.of());
        registerMock(AdmissionDao.class, admissions);
        when(bean.getDemographicNo()).thenReturn("101");
        when(security.hasPrivilege(user, "_measurement", "r", "101")).thenReturn(true);
        var type = new EctMeasurementsDataBean();
        type.setType("FAKE");
        type.setTypeDisplayName(typeName);
        var config = mock(MeasurementTemplateFlowSheetConfig.class);
        when(config.getUniveralFlowsheets()).thenReturn(new ArrayList<>());
        when(config.getFlowsheetsFromDxCodes(any())).thenReturn(new ArrayList<>());
        when(config.getFlowsheetsFromPrograms(any())).thenReturn(new ArrayList<>());
        var action = spy(new EctDisplayMeasurements2Action(security,
                mock(FlowsheetDao.class)));
        doReturn("Measurements").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        // The optional Health Tracker would otherwise take the first row in this panel.
        var properties = mock(CarlosProperties.class);
        try (var settings = mockStatic(CarlosProperties.class);
             var flowsheets = mockStatic(MeasurementTemplateFlowSheetConfig.class);
             var registry = mockConstruction(dxResearchBeanHandler.class,
                     (handler, context) -> when(handler.getActiveCodeListWithCodingSystem()).thenReturn(new Vector<>()));
             var measurements = mockConstruction(EctMeasurementsDataBeanHandler.class,
                     (handler, context) -> when(handler.getMeasurementsDataVector()).thenReturn(
                             new Vector<>(List.of(type))))) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            flowsheets.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(config);
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        var rendered = Jsoup.parseBodyFragment(panel.getItem(0).getTitle());
        assertThat(rendered.select("img, script, b, i")).isEmpty();
        assertThat(rendered.select("span.measureCol1").text()).startsWith(typeName);
    }

    static Stream<Arguments> labTitles() {
        return storedTexts().flatMap(label -> Stream.of(
                Arguments.of("EctDisplayLabAction2", label),
                Arguments.of("EctDisplayLabAction22Action", label)));
    }

    /**
     * Both lab panels print the lab message's own label as the title, so it must render as text; the
     * asterisks around an unread result are the panel's own marker and stay outside the encoding.
     */
    @ParameterizedTest
    @MethodSource("labTitles")
    void shouldEncodeLabLabel_andKeepUnreadMarkers(String producer, String label) {
        // CommonLabResultData looks these up in static fields when it first loads; this path never uses them.
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        var readLog = createAndRegisterMock(OscarLogDao.class);
        when(readLog.findReadContentIds(eq("999998"), eq("lab"), org.mockito.ArgumentMatchers.anyCollection()))
                .thenReturn(java.util.Set.of("8"));
        var unread = mdsLab("7", label);
        unread.setDateObj(java.sql.Date.valueOf("2026-10-19"));
        var read = mdsLab("8", label);
        EctDisplayAction action = "EctDisplayLabAction2".equals(producer)
                ? spy(new EctDisplayLabAction2())
                : spy(new EctDisplayLabAction22Action());
        doReturn("Labs").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        try (var results = mockConstruction(CommonLabResultData.class, (labs, context) ->
                when(labs.populateLabResultsData(user, "", "101", "", "", "", "U"))
                        .thenReturn(new ArrayList<>(List.of(unread, read))))) {
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        assertThat(panel.numItems()).isEqualTo(2);
        for (int i = 0; i < panel.numItems(); i++) {
            var item = panel.getItem(i);
            boolean isUnread = item.getURL().contains("segmentID=7&");
            assertThat(isUnread || item.getURL().contains("segmentID=8&")).isTrue();
            assertRendersAsText(item.getTitle(), isUnread ? "*" + label + "*" : label);
            assertThat(item.getLinkTitle()).isEqualTo(isUnread ? label + " 2026-10-19" : label);
        }
    }

    /** The panel names a report whose stored message is missing in the reader's language, as the lab list does. */
    @Test
    void shouldTranslateTheTitle_whenALabReportIsUnavailable() {
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
        createAndRegisterMock(OscarLogDao.class);
        var missing = mdsLab("7", "Lab report unavailable");
        missing.setAttachmentUnavailable(true);
        var action = spy(new EctDisplayLabAction22Action());
        doReturn("Labs").when(action).getText(anyString());
        doReturn("Rapport non disponible").when(action).getText("oscarMDS.index.msgReportUnavailable");
        var panel = new NavBarDisplayDAO();

        try (var results = mockConstruction(CommonLabResultData.class, (labs, context) ->
                when(labs.populateLabResultsData(user, "", "101", "", "", "", "U"))
                        .thenReturn(new ArrayList<>(List.of(missing))))) {
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        assertThat(panel.getItem(0).getLinkTitle()).isEqualTo("Rapport non disponible");
    }

    /**
     * The allergy title is HTML and must be encoded once; the tooltip is attribute-encoded by
     * LeftNavBarDisplay.jsp, so the panel must hand it the plain text or it shows "&amp;" on hover.
     */
    @ParameterizedTest
    @MethodSource("storedTexts")
    void shouldEncodeAllergyTitle_andLeaveTheTooltipPlain(String description) {
        // RxPatientData.Patient looks this up in a static field when it first loads; the stub below replaces it.
        createAndRegisterMock(AllergyDao.class);
        var allergy = new Allergy();
        allergy.setDescription(description);
        allergy.setEntryDate(new Date(1000));
        allergy.setSeverityOfReaction("3");
        var patient = mock(RxPatientData.Patient.class);
        when(patient.getActiveAllergies()).thenReturn(new Allergy[] {allergy});
        var action = spy(new EctDisplayAllergy2Action());
        doReturn("Allergies").when(action).getText(anyString());
        var panel = new NavBarDisplayDAO();

        try (var rx = mockStatic(RxPatientData.class);
             var preferences = mockConstruction(CppPreferencesUIBean.class)) {
            rx.when(() -> RxPatientData.getPatient(user, 101)).thenReturn(patient);
            assertThat(action.getInfo(bean, request, panel)).isTrue();
        }

        var item = panel.getItem(0);
        assertRendersAsText(item.getTitle(), description);
        assertThat(item.getLinkTitle()).isEqualTo(description);
        assertThat(item.getColour()).isEqualTo("red");
    }

    /** An MDS result: its title comes from the stored label and it needs no source lookup. */
    private static LabResultData mdsLab(String segmentId, String label) {
        var lab = new LabResultData(LabResultData.MDS);
        lab.segmentID = segmentId;
        lab.label = label;
        return lab;
    }

    /**
     * Producers whose data sources are awkward to stage in a unit test: each must hand its stored text to
     * the encoder in the line that sets the title, because the navbar prints titles as HTML (#7107).
     */
    static Stream<Arguments> encodedTitleLines() {
        String root = "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/";
        return Stream.of(
                Arguments.of(root + "EctDisplayForm2Action.java",
                        "item.setTitle(warning(form.problem()) + question(unknown) + SafeEncode.forHtmlContent(unknown == null ? title : title + \": \" + unknown));"),
                Arguments.of(root + "EctDisplayForm2Action.java",
                        "item.setTitle(warning(problem) + SafeEncode.forHtmlContent(StringUtils.maxLenString(title, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES)));"),
                Arguments.of(root + "EctDisplayPrevention2Action.java", "item.setTitle(prefix + SafeEncode.forHtmlContent(title));"),
                Arguments.of(root + "EctDisplayDocs2Action.java", "title = SafeEncode.forHtml(StringUtils.maxLenString(rawTitle, MAX_LEN_TITLE, CROP_LEN_TITLE, ELLIPSES));"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp", "out.println(SafeEncode.forHtmlContent(item.getValue()));"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("encodedTitleLines")
    void shouldEncodeStoredText_whereEachRemainingProducerSetsItsTitle(String file, String encodedLine) throws IOException {
        String source = Files.readString(Path.of(file), StandardCharsets.UTF_8);

        assertThat(source).contains(encodedLine);
    }

    @Test
    void shouldNotSetARawFlowsheetName_asAMeasurementsTitle() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayMeasurements2Action.java"),
                StandardCharsets.UTF_8);

        assertThat(source).doesNotContain("item.setTitle(dispname);").contains("item.setTitle(SafeEncode.forHtmlContent(dispname));");
    }

    @ParameterizedTest(name = "Ontario deployment {0}, OLIS switched on {1}")
    @CsvSource(value = {"true,true", "true,false", "true,unset", "false,true"}, nullValues = "unset")
    void shouldKeepBothLabLinksAndEncodedResultTitle_whenOlisAvailabilityChanges(boolean ontario, Boolean enabled) {
        registerLabDependencies();
        // The search link needs both an Ontario deployment and a saved OLIS configuration that is on.
        boolean available = ontario && Boolean.TRUE.equals(enabled);
        var configs = createAndRegisterMock(OlisConfigDao.class);
        when(configs.findSingleton()).thenReturn(Optional.ofNullable(enabled).map(on -> {
            var config = new OlisConfig();
            config.setEnabled(on);
            return config;
        }));
        request.setContextPath("/carlos");
        var result = mock(LabResultData.class);
        result.segmentID = "7";
        result.labType = "MDS";
        when(result.getSegmentID()).thenReturn("7");
        when(result.getLabel()).thenReturn("<b>A</b>");
        when(result.isMDS()).thenReturn(true);
        var action = spy(new EctDisplayLabAction22Action());
        doReturn("Labs").when(action).getText(anyString());
        doReturn("Search OLIS").when(action).getText("olis.encounter.menuSearch");
        doReturn(null).when(action).getServiceDate(user, result);
        var panel = new NavBarDisplayDAO();
        try (var guard = mockConstruction(OlisFeatureAvailability.class,
                     (check, context) -> when(check.isAvailable()).thenReturn(ontario));
             var data = mockConstruction(CommonLabResultData.class, (source, context) ->
                     when(source.populateLabResultsData(user, "", "101", "", "", "", "U"))
                             .thenReturn(new ArrayList<>(List.of(result))))) {
            assertThat(action.getInfo(bean, request, panel)).isTrue();
            assertThat(data.constructed()).hasSize(1);
            assertThat(guard.constructed()).hasSize(1);
        }
        assertThat(panel.numPopUpMenuItems()).isEqualTo(available ? 3 : 2);
        assertThat(panel.getPopUpConfig(0).url()).isEqualTo("/carlos/lab/ViewCumulativeLabValues3?demographic_no=101");
        assertThat(panel.getPopUpConfig(1).url()).isEqualTo("/carlos/lab/ViewCumulativeLabValues?demographic_no=101");
        if (available) {
            assertThat(panel.getPopUpConfig(2)).isEqualTo(new NavBarDisplayDAO.PopupConfig(
                    800, 1100, "OlisSearch101", "/carlos/olis/search?demographicNo=101"));
            assertThat(panel.getPopUpText(2)).isEqualTo("Search OLIS");
        }
        assertThat(panel.numItems()).isOne();
        assertRendersAsText(panel.getItem(0).getTitle(), "*<b>A</b>*");
    }

    @Test
    void shouldSkipLabQueriesAndMenus_whenReadPrivilegeIsMissing() {
        registerLabDependencies();
        when(security.hasPrivilege(user, "_lab", "r", null)).thenReturn(false);
        var panel = new NavBarDisplayDAO();
        try (var data = mockConstruction(CommonLabResultData.class)) {
            assertThat(new EctDisplayLabAction22Action().getInfo(bean, request, panel)).isTrue();
            assertThat(data.constructed()).isEmpty();
        }
        assertThat(panel.numPopUpMenuItems()).isZero();
        assertThat(panel.numItems()).isZero();
    }

    private void registerLabDependencies() {
        createAndRegisterMock(OscarLogDao.class);
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);
    }
}
