/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportController;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the lists say when they cannot be sure of a hospital report: a report whose file is damaged or gone stays
 * visible with what the database knows of it, and one that may have been cancelled says so.
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Uncertain HRM reports in the lists")
class HrmUnreadableReportListUnitTest {

    private static final int PATIENT = 4242;

    @TempDir
    Path documentDir;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final HRMDocumentToDemographicDao patients = mock(HRMDocumentToDemographicDao.class);
    private final HRMDocumentToProviderDao providers = mock(HRMDocumentToProviderDao.class);
    private final HRMDocumentDao documents = mock(HRMDocumentDao.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final List<HRMDocumentToDemographic> patientLinks = new ArrayList<>();
    private final List<HRMDocumentToProvider> inbox = new ArrayList<>();
    private MockedStatic<SpringUtils> beans;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() {
        CarlosProperties configured = mock(CarlosProperties.class);
        when(configured.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        when(configured.isOntarioBillingRegion()).thenReturn(true);
        properties = Mockito.mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(configured);
        beans = Mockito.mockStatic(SpringUtils.class);
        beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        beans.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(patients);
        beans.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(providers);
        beans.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(documents);
        beans.when(() -> SpringUtils.getBean(HRMCategoryDao.class)).thenReturn(mock(HRMCategoryDao.class));
        beans.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);
        beans.when(() -> SpringUtils.getBean(HrmVersionService.class))
                .thenReturn(new HrmVersionService(documents, patients, security));
        beans.when(() -> SpringUtils.getBean(InboxDateSearchTypeResolver.class))
                .thenReturn(new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class)));
        when(user.getLocale()).thenReturn(Locale.ENGLISH);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
        when(patients.findByDemographicNo(String.valueOf(PATIENT))).thenReturn(patientLinks);
        when(patients.findByHrmDocumentIds(any())).thenAnswer(call -> {
            Collection<Integer> ids = call.getArgument(0);
            return patientLinks.stream().filter(link -> ids.contains(link.getHrmDocumentId())).toList();
        });
        when(documents.findByIds(any())).thenAnswer(call -> {
            Collection<Integer> ids = call.getArgument(0);
            return ids.stream().map(id -> documents.find(id.intValue())).toList();
        });
        when(providers.findForInbox(any(), any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any(), any(), any()))
                .thenReturn(inbox);
    }

    @AfterEach
    void tearDown() {
        beans.close();
        properties.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldListReportAsUnreadable_forChart(boolean fileExists) throws Exception {
        report(11, "FAKE discharge", PATIENT, fileExists);

        try (LogCapture log = LogCapture.forLogger(HRMUtil.class)) {
            List<HashMap<String, ? extends Object>> rows =
                    HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT));

            assertThat(rows).hasSize(1);
            Map<String, ? extends Object> row = rows.get(0);
            assertThat(row.get("id")).isEqualTo(11);
            assertThat(row.get("unreadable")).isEqualTo(true);
            assertThat(row.get("name")).isEqualTo("(Could not be read) FAKE discharge");
            assertThat(row.get("report_type")).isEqualTo("Medical Records Report");
            assertThat(row.get("report_date")).isEqualTo("2026-03-01 00:00:00");
            assertThat(log.messages()).singleElement().asString().contains("11").doesNotContain("FAKE");
        }
    }

    @Test
    void shouldSayTooLarge_whenTheReportExceedsTheLimit() throws Exception {
        report(11, "FAKE scan", PATIENT, true);
        report(12, "FAKE damaged", PATIENT, true);
        try (var file = new RandomAccessFile(documentDir.resolve("report-11.xml").toFile(), "rw")) {
            file.setLength(64 * 1024 * 1024 + 1L);
        }

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .extracting(row -> row.get("name"), row -> row.get("unreadable"), row -> row.get("tooLarge"))
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("(Too large to open) FAKE scan", true, true),
                        org.assertj.core.groups.Tuple.tuple("(Could not be read) FAKE damaged", true, false));
        assertThat(inboxRows()).extracting(LabResultData::getLabel)
                .containsExactly("(Too large to open) FAKE scan", "(Could not be read) FAKE damaged");
        assertThat(openedAsTooLarge(11)).isTrue();
        assertThat(openedAsTooLarge(12)).isFalse();
    }

    private boolean openedAsTooLarge(int id) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/hospitalReportManager/Display");
        request.setParameter("id", String.valueOf(id));
        ExtendedModelMap model = new ExtendedModelMap();
        new HrmReportController(security, documents, patients, null, null, null)
                .show(request, new MockHttpServletResponse(), user, model);
        assertThat(((HrmReportDisplayViewModel) model.get("hrmReportViewModel")).reportUnparseable()).isTrue();
        return Boolean.TRUE.equals(model.get("hrmReportTooLarge"));
    }

    @Test
    void shouldKeepUnreadableReportsApart_whenListingVersions() throws Exception {
        report(11, null, PATIENT, true);
        report(12, null, PATIENT, true);

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .extracting(row -> row.get("id"), row -> row.get("name"), row -> row.get("duplicateLabIds"))
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(11, "(Could not be read) Medical Records Report", ""),
                        org.assertj.core.groups.Tuple.tuple(12, "(Could not be read) Medical Records Report", ""));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLeaveOutUnreadableReport_forAttachments(boolean newestVersionsOnly) throws Exception {
        report(11, "FAKE discharge", PATIENT, true);

        // Packets print every listed report, and one that cannot be printed would stop the whole packet.
        assertThat(HRMUtil.listHRMDocuments(user, "report_date", false, String.valueOf(PATIENT), newestVersionsOnly))
                .isEmpty();
    }

    /** The versions are given in the order they were stored: message date and status of each. */
    @ParameterizedTest(name = "{0}")
    @CsvSource({"' S, C', 22, 21, (Cancelled) FAKE Consult", "' C, S', 22, 21, (A version was cancelled) FAKE Consult",
            "'2026120208 C,2026120209 S', 22, 21, FAKE Consult",
            "'2026120209 C,2026120208 S', 21, 22, (Cancelled) FAKE Consult", "' S, S', 22, 21, FAKE Consult"})
    void shouldNameACancelledVersion_whenNoDateTellsWhichIsNewer(String stored, int shown, String earlier, String name)
            throws Exception {
        int id = 20;
        for (String version : stored.split(",")) {
            String[] dateAndStatus = version.split(" ");
            report(++id, null, PATIENT, false);
            Files.writeString(documentDir.resolve("report-" + id + ".xml"),
                    Files.readString(Path.of("src/test/resources/hrm/conformance/fake-hrm-version-initial.xml"))
                            .replace("<SubClass>Discharge Summary<", "<SubClass>FAKE Consult<")
                            .replace("<ResultStatus>P<", "<ResultStatus>" + dateAndStatus[1] + "<")
                            .replace("FAKE-MSG-VER-8001-V1", "^FAKE^F007^MR^1^" + dateAndStatus[0] + "^P"));
        }

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .extracting(row -> row.get("id"), row -> row.get("duplicateLabIds"), row -> row.get("name"),
                        row -> row.get("versionCancelled"))
                .containsExactly(org.assertj.core.groups.Tuple.tuple(shown, earlier, name, name.startsWith("(A version")));
    }

    @Test
    void shouldWithholdReports_whenBatchLinkLookupIsUnavailable() throws Exception {
        report(11, "FAKE discharge", PATIENT, true);
        Mockito.doReturn(null).when(patients).findByHrmDocumentIds(any());

        assertWithheldAndLogged("HRM patient links unavailable");
        Mockito.verify(documents, Mockito.never()).findByIds(any());
    }

    @Test
    void shouldWithholdReportsAndLogTheFailure_whenBatchDocumentLookupIsUnavailable() throws Exception {
        report(11, "FAKE discharge", PATIENT, true);
        Mockito.doReturn(null).when(documents).findByIds(any());

        assertWithheldAndLogged("HRM document lookup unavailable");
    }

    private void assertWithheldAndLogged(String message) {
        try (LogCapture inboxLog = LogCapture.forLogger(HRMResultsData.class);
             LogCapture chartLog = LogCapture.forLogger(HRMUtil.class)) {
            assertThat(inboxRows()).isEmpty();
            assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                    .isEmpty();
            assertThat(inboxLog.messages()).contains(message + ", withholding reports");
            assertThat(chartLog.messages()).contains(message + ", withholding reports");
        }
        Mockito.verifyNoInteractions(demographics);
    }

    @Test
    void shouldLeaveOutReport_whenPatientIsLocked() throws Exception {
        report(11, "FAKE discharge", PATIENT, true);
        report(12, "FAKE other", 4343, true);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(false);

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .isEmpty();
        assertThat(inboxRows()).isEmpty();
        Mockito.verify(documents, Mockito.never()).findByIds(any());
        Mockito.verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldListReportAsUnreadable_forInbox(boolean fileExists) throws Exception {
        report(11, "FAKE discharge", PATIENT, fileExists);
        report(12, null, null, fileExists);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("FAKE-Alice");
        when(demographics.getDemographics(user, List.of(PATIENT))).thenReturn(List.of(patient));

        try (LogCapture log = LogCapture.forLogger(HRMResultsData.class)) {
            List<LabResultData> rows = new ArrayList<>(inboxRows());

            assertThat(rows).hasSize(2);
            LabResultData filed = rows.get(0);
            assertThat(filed.segmentID).isEqualTo("11");
            assertThat(filed.getLabel()).isEqualTo("(Could not be read) FAKE discharge");
            assertThat(filed.patientName).isEqualTo("FAKE-Patient, FAKE-Alice");
            assertThat(filed.reportStatus).isEqualTo("S");
            assertThat(filed.acknowledgedStatus).isEqualTo("N");
            assertThat(filed.getDateTime()).isEqualTo("2026-03-01 00:00:00");
            LabResultData unfiled = rows.get(1);
            assertThat(unfiled.segmentID).isEqualTo("12");
            assertThat(unfiled.getLabel()).isEqualTo("(Could not be read) Medical Records Report");
            // The patient name is the link that opens the row.
            assertThat(unfiled.patientName).isEqualTo("Not, Assigned");
            assertThat(unfiled.isMatchedToPatient()).isFalse();
            assertThat(log.messages()).hasSize(2).noneMatch(message -> message.contains("FAKE"));
        }
    }

    /**
     * The stored date is always a full one, so that the report keeps its place in the lists and in searches by date:
     * the first day of the year or month, or the time of receipt when the hospital gave no date.
     */
    @ParameterizedTest(name = "event date {0}, stored as {1}")
    @CsvSource(textBlock = """
            <cdsd:YearOnly>2018</cdsd:YearOnly>,       2018-01-01 00:00:00, 2018
            <cdsd:YearMonth>2018-07</cdsd:YearMonth>,  2018-07-01 00:00:00, 2018-07
            <cdsd:FullDate>2018-01-01</cdsd:FullDate>, 2018-01-01 00:00:00, 2018-01-01 00:00:00
            '',                                        2026-12-05 08:00:00, Unknown date
            '',                                        2026-12-23 20:46:18, Unknown date
            """)
    void shouldListTheDateTheHospitalGave_whenItIsPartialOrMissing(String event, String stored, String shown)
            throws Exception {
        reportDated(11, "FAKE dated", event, stored);
        reportDated(12, "FAKE older", "<cdsd:FullDate>2016-05-05</cdsd:FullDate>", "2016-05-05 00:00:00");
        reportDated(13, "FAKE newer", "<cdsd:FullDate>2026-12-24</cdsd:FullDate>", "2026-12-24 00:00:00");

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .extracting(row -> row.get("id"), row -> row.get("report_date"))
                .containsExactly(tuple(13, "2026-12-24 00:00:00"), tuple(11, shown), tuple(12, "2016-05-05 00:00:00"));
        assertThat(inboxRows()).filteredOn(row -> "11".equals(row.segmentID)).singleElement().satisfies(row -> {
            assertThat(row.getDateTime()).isEqualTo(shown);
            assertThat(row.getDateTimeOrder()).isEqualTo(stored);
            assertThat(row.getDateObj()).isEqualTo(Timestamp.valueOf(stored));
        });
    }

    @Test
    @DisplayName("should not date a report by its receipt when neither the database nor the file has a date")
    void shouldSayThatTheDateIsUnknown_whenNoDateIsStored() throws Exception {
        reportDated(11, "FAKE undated", "", "2026-12-23 20:46:18");
        documents.find(11).setReportDate(null);

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .singleElement().satisfies(row -> assertThat(row.get("report_date")).isEqualTo("Unknown date"));
        assertThat(inboxRows()).singleElement().satisfies(row -> {
            assertThat(row.getDateTime()).isEqualTo("Unknown date");
            assertThat(row.getDateObj()).isEqualTo(Timestamp.valueOf("2026-12-23 20:46:18"));
        });
    }

    /** Without its file, only a stored date that is the time of receipt shows that the hospital gave none. */
    @ParameterizedTest(name = "stored as {0}")
    @CsvSource({"2026-03-02 09:30:15, Unknown date", "2026-03-02 09:30:16, 2026-03-02 09:30:16"})
    void shouldNotShowTheTimeOfReceiptAsTheReportDate_whenTheFileIsGone(String stored, String shown) throws Exception {
        report(11, "FAKE discharge", PATIENT, false);
        HRMDocument document = documents.find(11);
        document.setTimeReceived(Timestamp.valueOf("2026-03-02 09:30:15"));
        document.setReportDate(Timestamp.valueOf(stored));

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .singleElement().satisfies(row -> assertThat(row.get("report_date")).isEqualTo(shown));
        assertThat(inboxRows()).extracting(LabResultData::getDateTime).containsExactly(shown);
    }

    @Test
    @DisplayName("should not date an earlier version by the time it was received")
    void shouldNameTheEarlierVersionWithoutADate_whenTheHospitalGaveNone() throws Exception {
        reportDated(11, null, "", "2026-12-23 20:46:18");
        reportDated(12, null, "<cdsd:YearOnly>2018</cdsd:YearOnly>", "2018-01-01 00:00:00");
        reportDated(13, null, "<cdsd:FullDate>2026-12-24</cdsd:FullDate>", "2026-12-24 00:00:00");
        for (int id : List.of(11, 12, 13)) {
            Path file = documentDir.resolve("report-" + id + ".xml");
            Files.writeString(file, Files.readString(file).replace("FAKE-VER-8001-" + id, "FAKE-VER-8001"));
        }

        assertThat(HRMUtil.listHRMDocumentsWithUnreadable(user, "report_date", false, String.valueOf(PATIENT)))
                .singleElement().satisfies(row -> assertThat((List<HrmVersionService.Version>) row.get("versions"))
                        .extracting(HrmVersionService.Version::id, HrmVersionService.Version::reportDate)
                        .containsExactly(tuple(11, "Unknown date"), tuple(12, "2018")));
    }

    /** Files a readable report of its own whose event date is {@code event}, an element or nothing. */
    private void reportDated(int id, String description, String event, String stored) throws Exception {
        report(id, description, PATIENT, false);
        documents.find(id).setReportDate(Timestamp.valueOf(stored));
        documents.find(id).setTimeReceived(Timestamp.valueOf("2026-12-23 20:46:18"));
        String xml = Files.readString(Path.of("src/test/resources/hrm/conformance/fake-hrm-version-initial.xml"))
                .replace("<cdsd:FullDate>2026-12-05</cdsd:FullDate>", event)
                .replace("<EventDateTime></EventDateTime>", "")
                .replace("FAKE-VER-8001<", "FAKE-VER-8001-" + id + "<");
        Files.writeString(documentDir.resolve("report-" + id + ".xml"), xml);
    }

    private Collection<LabResultData> inboxRows() {
        return new HRMResultsData(new HRMResultsData.Collaborators(
                demographics, providers, patients, documents, security,
                new HrmVersionService(documents, patients, security),
                new InboxDateSearchTypeResolver(mock(SystemPreferencesDao.class))))
                .populateHRMdocumentsResultsData(user, "999998", "N", null, null, false, 0, 20);
    }

    private void report(int id, String description, Integer patient, boolean fileExists) throws Exception {
        HRMDocument document = new HRMDocument();
        document.setId(id);
        document.setReportFile("report-" + id + ".xml");
        document.setReportType("Medical Records Report");
        document.setReportStatus("S");
        document.setDescription(description);
        document.setReportDate(new GregorianCalendar(2026, 2, 1).getTime());
        document.setTimeReceived(new GregorianCalendar(2026, 2, 2).getTime());
        when(documents.find(id)).thenReturn(document);
        when(documents.findById(id)).thenReturn(List.of(document));
        if (fileExists) {
            Files.writeString(documentDir.resolve(document.getReportFile()), "<OmdCds xmlns=\"cds\"><Patient");
        }
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(id);
        link.setDemographicNo(patient);
        if (patient != null) {
            patientLinks.add(link);
        }
        when(patients.findByHrmDocumentId(id)).thenReturn(patient == null ? List.of() : List.of(link));
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(id);
        route.setProviderNo("999998");
        route.setSignedOff(0);
        inbox.add(route);
    }
}
