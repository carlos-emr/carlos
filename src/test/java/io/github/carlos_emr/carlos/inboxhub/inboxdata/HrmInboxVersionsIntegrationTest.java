/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.inboxhub.inboxdata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.inboxhub.inboxdata.InboxResultsLoader.InboxPage;
import io.github.carlos_emr.carlos.inboxhub.query.InboxhubQuery;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The Inbox Hub's rows, pages and sidebar counts for hospital reports with several versions.
 *
 * <p>Runs the hub's own list and count code against H2 with real report files. The only change to a
 * statement drops the MariaDB-only {@code HIGH_PRIORITY} hint, which H2 rejects.</p>
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("hrm")
@Tag("lab")
@Transactional
@DisplayName("Hospital report versions in the Inbox Hub list and counts")
class HrmInboxVersionsIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "984661";
    private static final String COLLEAGUE = "984662";
    private static final String UNCLAIMED = "-1";
    private static final String UNCLAIMED_SEARCH = "0";
    private static final String NEW = "N";
    private static final String ACKNOWLEDGED = "A";
    private static final String ANY_STATUS = "";

    @Autowired private HRMDocumentDao documents;
    @Autowired private HRMDocumentToProviderDao routes;
    @Autowired private HRMDocumentToDemographicDao patientLinks;
    @Autowired private InboxCategoryDao categoryDao;
    @Autowired private SystemPreferencesDao preferences;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @TempDir private Path documentDirectory;

    private String previousDocumentDirectory;
    private Object previousCategoryEntityManager;
    private Integer patient;

    @BeforeEach
    void storeReportsInATemporaryDirectory() {
        previousDocumentDirectory = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDirectory.toString());
        previousCategoryEntityManager = ReflectionTestUtils.getField(categoryDao, "entityManager");
        ReflectionTestUtils.setField(categoryDao, "entityManager", withoutHighPriorityHint(em));

        Demographic demographic = new Demographic();
        demographic.setFirstName("FAKE-Alice");
        demographic.setLastName("FAKE-Patient");
        demographic.setSex("F");
        demographic.setYearOfBirth("1980");
        demographic.setMonthOfBirth("04");
        demographic.setDateOfBirth("15");
        em.persist(demographic);
        patient = demographic.getDemographicNo();
    }

    @AfterEach
    void restoreSharedState() {
        ReflectionTestUtils.setField(categoryDao, "entityManager", previousCategoryEntityManager);
        if (previousDocumentDirectory == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDirectory);
        }
    }

    @Test
    void shouldNotBringBackTheOriginal_whenTheCancellationIsFiled() throws Exception {
        int original = report("FAKE-1", "20261201080000", "S", 1);
        int cancellation = report("FAKE-1", "20261202080000", "C", 2);
        route(original, PROVIDER, 0);
        HRMDocumentToProvider newest = route(cancellation, PROVIDER, 0);
        assertThat(rows(PROVIDER, NEW)).containsExactly(cancellation);

        newest.setSignedOff(1);
        routes.merge(newest);
        em.flush();

        assertThat(rows(PROVIDER, NEW)).isEmpty();
        assertThat(count(PROVIDER, NEW)).isZero();
        assertThat(rows(PROVIDER, ACKNOWLEDGED)).containsExactly(cancellation);
        assertThat(count(PROVIDER, ACKNOWLEDGED)).isEqualTo(1);
        assertThat(rows(PROVIDER, ANY_STATUS)).containsExactly(cancellation);
        assertThat(count(PROVIDER, ANY_STATUS)).isEqualTo(1);
    }

    @Test
    void shouldListAReportOnceAcrossPages_whenItsVersionsAreFarApart() throws Exception {
        // The second version was stored last, as happens when a failed download is fetched again.
        int first = report("FAKE-1", "20261201080000", "S", 1);
        int third = report("FAKE-1", "20261209080000", "S", 9);
        int second = report("FAKE-1", "20261205080000", "S", 5);
        int newer = report("FAKE-2", "20261207080000", "S", 7);
        int older = report("FAKE-3", "20261203080000", "S", 3);
        for (int id : new int[] {first, second, third, newer, older}) {
            route(id, PROVIDER, 0);
        }

        for (int pageSize : new int[] {1, 2, 20}) {
            assertThat(rows(PROVIDER, NEW, pageSize)).as("page size %d", pageSize)
                    .containsExactly(third, newer, older);
        }
        assertThat(count(PROVIDER, NEW)).isEqualTo(3);
        LabResultData row = page(PROVIDER, NEW, 1, 1).results().get(0);
        assertThat(row.getSegmentID()).isEqualTo(String.valueOf(third));
        assertThat(row.getDuplicateLabIds()).as("the earlier versions the viewer can open")
                .containsExactly(second, first);
    }

    @Test
    void shouldLoadOnToTheReadableReport_whenAPageHoldsOnlyHiddenOnes() throws Exception {
        int readable = report("FAKE-1", "20261201080000", "S", 1);
        route(readable, PROVIDER, 0);
        for (int day : new int[] {5, 6}) {
            int hidden = report("FAKE-" + day, "2026120" + day + "080000", "S", day);
            HRMDocumentToDemographic link = patientLinks.findByHrmDocumentId(hidden).get(0);
            link.setDemographicNo(patient + 1);
            patientLinks.merge(link);
            route(hidden, PROVIDER, 0);
        }
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilegeReadOnly(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(patient))).thenReturn(true);

        List<Integer> listed = new ArrayList<>();
        List<Object> onlyHidden = new ArrayList<>();
        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            for (int number = 1; number <= 3; number++) {
                InboxPage page = page(PROVIDER, NEW, number, 2);
                page.results().forEach(row -> listed.add(Integer.valueOf(row.getSegmentID())));
                onlyHidden.add(page.filtered());
            }
        }

        assertThat(listed).containsExactly(readable);
        assertThat(onlyHidden).as("only the first page was full of hidden reports; the third is the end")
                .containsExactly(true, false, false);
    }

    @Test
    void shouldKeepAnOlderVersionListed_whenTheProviderNeverReceivedTheNewerOne() throws Exception {
        int original = report("FAKE-1", "20261201080000", "S", 1);
        int correction = report("FAKE-1", "20261202080000", "S", 2);
        route(original, PROVIDER, 0);
        route(original, COLLEAGUE, 0);
        route(correction, COLLEAGUE, 1);

        assertThat(rows(PROVIDER, NEW)).containsExactly(original);
        assertThat(count(PROVIDER, NEW)).isEqualTo(1);
        assertThat(rows(COLLEAGUE, NEW)).isEmpty();
        assertThat(count(COLLEAGUE, NEW)).isZero();
    }

    @Test
    void shouldNotOfferAnOlderVersionForClaiming_whenANewerOneHasAProvider() throws Exception {
        int original = report("FAKE-1", "20261201080000", "S", 1);
        int correction = report("FAKE-1", "20261202080000", "S", 2);
        int unrelated = report("FAKE-2", "20261201080000", "S", 1);
        route(original, UNCLAIMED, 0);
        route(correction, PROVIDER, 0);
        route(unrelated, UNCLAIMED, 0);

        assertThat(rows(UNCLAIMED_SEARCH, NEW)).containsExactly(unrelated);
        assertThat(count(UNCLAIMED_SEARCH, NEW)).isEqualTo(1);
    }

    @Test
    void shouldKeepTheOriginalOut_whenTheNewVersionWasStoredFromAnotherRecipientsCopy() throws Exception {
        // One file is kept per version, from whichever recipient's copy arrives first. The others are routed to it.
        int original = report("FAKE-1", "20261201080000", "S", 1, "D123456", null);
        int cancellation = report("FAKE-1", "20261202080000", "C", 2, "D654321", original);
        int unlinked = report("FAKE-1", "20261203080000", "S", 3, "D777777", null);
        HRMDocumentToProvider newest = route(cancellation, PROVIDER, 0);
        route(original, PROVIDER, 0);
        route(original, COLLEAGUE, 0);
        route(cancellation, COLLEAGUE, 0);
        route(unlinked, COLLEAGUE, 0);
        LabResultData row = page(PROVIDER, NEW, 1, 20).results().get(0);
        assertThat(rows(PROVIDER, NEW)).containsExactly(cancellation);
        assertThat(row.getDuplicateLabIds()).as("the original the viewer can open").containsExactly(original);

        newest.setSignedOff(1);
        routes.merge(newest);
        em.flush();

        assertThat(rows(PROVIDER, NEW)).isEmpty();
        assertThat(count(PROVIDER, NEW)).isZero();
        assertThat(rows(PROVIDER, ACKNOWLEDGED)).containsExactly(cancellation);
        assertThat(rows(COLLEAGUE, NEW)).as("a report with no link to the others stays")
                .containsExactly(unlinked, cancellation);
        assertThat(count(COLLEAGUE, NEW)).isEqualTo(2);
    }

    @ParameterizedTest(name = "reports that cannot be read are listed: {0}")
    @ValueSource(booleans = {false, true})
    void shouldListTheNewestVersionInTheChart_whenItWasStoredFromAnotherRecipientsCopy(boolean withUnreadable)
            throws Exception {
        int original = report("FAKE-1", "20261201080000", "S", 1, "D123456", null);
        int cancellation = report("FAKE-1", "20261202080000", "C", 2, "D654321", original);
        int unlinked = report("FAKE-1", "20261203080000", "S", 3, "D777777", null);
        int alsoInAnotherChart = report("FAKE-1", "20261204080000", "S", 4, "D888888", original);
        fileTo(patient + 1, alsoInAnotherChart);
        int damaged = report("FAKE-1", "20261205080000", "S", 5, "D999999", original);
        Files.writeString(documentDirectory.resolve(documents.find(damaged).getReportFile()), "<OmdCds");
        em.flush();

        List<String> expected = new ArrayList<>(
                List.of(alsoInAnotherChart + " ", unlinked + " ", cancellation + " " + original));
        if (withUnreadable) {
            expected.addFirst(damaged + " ");
        }
        assertThat(chartList(withUnreadable)).as("each report with its earlier versions")
                .containsExactlyElementsOf(expected);
    }

    @Test
    void shouldListBothReports_whenOneIsMarkedAsIndependent() throws Exception {
        int first = report("FAKE-1", "20261201080000", "S", 1);
        int second = report("FAKE-1", "20261205080000", "S", 5, "D123456", first);
        route(first, PROVIDER, 0);
        route(second, PROVIDER, 0);
        assertThat(rows(PROVIDER, NEW)).containsExactly(second);
        assertThat(chartList()).containsExactly(second + " " + first);

        assertThat(new HrmReportMutationService(permissive(), documents, patientLinks, routes, null, null, null, null,
                null, null, null, null, transactions).makeIndependent(new LoggedInInfo(), String.valueOf(second)).success())
                .isTrue();
        em.flush();
        em.clear();

        assertThat(rows(PROVIDER, NEW)).containsExactly(second, first);
        assertThat(count(PROVIDER, NEW)).isEqualTo(2);
        assertThat(chartList()).containsExactly(second + " ", first + " ");

        int correction = report("FAKE-1", "20261206080000", "S", 6, "D123456", second);
        documents.find(correction).setIndependent(true);
        route(correction, PROVIDER, 0);

        assertThat(rows(PROVIDER, NEW)).containsExactly(correction, first);
        assertThat(chartList()).containsExactly(correction + " " + second, first + " ");
    }

    @Test
    void shouldListTheCancellation_whenTheHospitalSentNoMessageDate() throws Exception {
        int original = report("FAKE-1", "", "S", 1);
        int cancellation = report("FAKE-1", "", "C", 2);
        route(original, PROVIDER, 0);
        route(cancellation, PROVIDER, 0);

        LabResultData row = page(PROVIDER, NEW, 1, 20).results().get(0);

        assertThat(rows(PROVIDER, NEW)).containsExactly(cancellation);
        assertThat(row.isReportCancelled()).isTrue();
        assertThat(row.getLabel()).as("the row already says that it is cancelled").doesNotContain("(");
        assertThat(row.getDuplicateLabIds()).containsExactly(original);
    }

    @Test
    void shouldSayThatAVersionWasCancelled_whenNoDateTellsWhichIsNewer() throws Exception {
        for (String messageDate : new String[] {"", "20261202080000"}) {
            String number = "FAKE-1" + messageDate;
            int cancellation = report(number, messageDate, "C", 1);
            int reissued = report(number, messageDate, "S", 2);
            route(cancellation, PROVIDER, 0);
            route(reissued, PROVIDER, 0);
        }
        int cancelledEarlier = report("FAKE-2", "20261201080000", "C", 3);
        int dated = report("FAKE-2", "20261202080000", "S", 4);
        route(cancelledEarlier, PROVIDER, 0);
        route(dated, PROVIDER, 0);

        assertThat(page(PROVIDER, NEW, 1, 20).results()).extracting(row -> row.getLabel().startsWith("(A version was cancelled) "))
                .as("the dates show that the last report was sent after the cancellation")
                .containsExactly(false, true, true);
    }

    @Test
    void shouldCountAndDateTheReportsItLists_whenAReportArrivesLongAfterItsDate() throws Exception {
        try (var _ = DaoCacheSupport.openRequestScope()) {
            // Warm the default in a committed transaction without affecting later tests.
            var earlierLookup = new TransactionTemplate(transactions);
            earlierLookup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            earlierLookup.setReadOnly(true);
            earlierLookup.executeWithoutResult(_ -> preferences.findPreferenceByName(
                    SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType));

            int late = report("FAKE-1", "20261201080000", "S", 1);
            int prompt = report("FAKE-2", "20261209080000", "S", 9);
            dates(late, "2026-12-01 08:30:00", "2026-12-20 23:45:00");
            dates(prompt, "2026-12-09 08:30:00", "2026-12-09 10:00:00");
            route(late, PROVIDER, 0);
            route(prompt, PROVIDER, 0);

            assertDatedRows("2026-12-01", "2026-12-01", late + " 2026-12-01 08:30:00");
            assertDatedRows("2026-12-20", "2026-12-20");
            assertDatedRows("", "", prompt + " 2026-12-09 08:30:00", late + " 2026-12-01 08:30:00");

            searchByDateReceived();

            assertDatedRows("2026-12-01", "2026-12-01");
            assertDatedRows("2026-12-20", "2026-12-20", late + " 2026-12-20 23:45:00");
            assertDatedRows("", "", late + " 2026-12-20 23:45:00", prompt + " 2026-12-09 10:00:00");
        }
    }

    @Test
    void shouldShowTheDateInTheFile_whenTheDateSearchedOnIsMissing() throws Exception {
        int undated = report("FAKE-1", "20261201080000", "S", 1);
        dates(undated, null, "2026-12-20 23:45:00");
        route(undated, PROVIDER, 0);

        assertDatedRows("", "", undated + " 2026-12-05 00:00:00");
        assertDatedRows("2026-12-20", "2026-12-20");
    }

    /** The rows of a date range with the dates shown, which are also the dates sorted by, and the count beside them. */
    private void assertDatedRows(String start, String end, String... expected) {
        InboxhubQuery query = query(PROVIDER, NEW);
        query.setPage(1);
        query.setPageSize(20);
        query.setStartDate(start);
        query.setEndDate(end);

        List<LabResultData> rows = loader().loadPage(new LoggedInInfo(), query).results();

        assertThat(rows).extracting(row -> row.getSegmentID() + " " + row.getDateTime())
                .as("list from %s to %s", start, end).containsExactly(expected);
        assertThat(rows).allSatisfy(row ->
                assertThat(row.getDateObj()).hasSameTimeAs(Timestamp.valueOf(row.getDateTime())));
        var counts = loader().loadPatients(null, query);
        assertThat(counts.getMatchedHRMCount()).as("count from %s to %s", start, end).isEqualTo(expected.length);
    }

    private void dates(int id, String reported, String received) {
        HRMDocument document = documents.find(id);
        document.setReportDate(reported == null ? null : Timestamp.valueOf(reported));
        document.setTimeReceived(Timestamp.valueOf(received));
        em.flush();
    }

    private void searchByDateReceived() {
        // Change the mode through the clinic's normal cache-evicting preference write.
        var key = SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType;
        preferences.upsertPreference(key, "receivedCreated");
        em.flush();
        em.clear();
        assertThat(preferences.findPreferenceByName(key).getValue()).isEqualTo("receivedCreated");
    }

    private List<String> chartList() {
        return chartList(false);
    }

    /** The patient's chart list, newest first: each report shown with the IDs of its earlier versions. */
    private List<String> chartList(boolean withUnreadable) {
        String region = CarlosProperties.getInstance().getProperty("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        SecurityInfoManager security = permissive();
        try (var beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS)) {
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            String chart = String.valueOf(patient);
            return (withUnreadable
                    ? HRMUtil.listHRMDocumentsWithUnreadable(new LoggedInInfo(), "time_received", false, chart)
                    : HRMUtil.listHRMDocuments(new LoggedInInfo(), "time_received", false, chart, true))
                    .stream().map(row -> row.get("id") + " " + row.get("duplicateLabIds")).toList();
        } finally {
            if (region == null) {
                CarlosProperties.getInstance().remove("billregion");
            } else {
                CarlosProperties.getInstance().setProperty("billregion", region);
            }
        }
    }

    private SecurityInfoManager permissive() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.hasPrivilegeReadOnly(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        return security;
    }

    private List<Integer> rows(String provider, String status) {
        return rows(provider, status, 20);
    }

    /** Every row the hub loads, page after page, until a page is empty. */
    private List<Integer> rows(String provider, String status, int pageSize) {
        List<Integer> ids = new ArrayList<>();
        for (int number = 1; number <= 20; number++) {
            List<LabResultData> page = page(provider, status, number, pageSize).results();
            if (page.isEmpty()) {
                return ids;
            }
            page.forEach(row -> ids.add(Integer.valueOf(row.getSegmentID())));
        }
        throw new AssertionError("The Inbox never reached an empty page");
    }

    private static InboxResultsLoader loader() {
        InboxResultsLoader loader = new InboxResultsLoader(SpringUtils.getBean(InboxResultsDao.class),
                SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(HrmVersionService.class));
        ReflectionTestUtils.setField(loader, "demographicManager",
                SpringUtils.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class));
        ReflectionTestUtils.setField(loader, "hrmDocumentToProviderDao",
                SpringUtils.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class));
        ReflectionTestUtils.setField(loader, "hrmDocumentToDemographicDao",
                SpringUtils.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class));
        ReflectionTestUtils.setField(loader, "hrmDocumentDao",
                SpringUtils.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class));
        ReflectionTestUtils.setField(loader, "inboxDateSearchTypeResolver",
                SpringUtils.getBean(io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver.class));
        return loader;
    }

    private InboxPage page(String provider, String status, int number, int pageSize) {
        InboxhubQuery query = query(provider, status);
        query.setPage(number);
        query.setPageSize(pageSize);
        return loader().loadPage(new LoggedInInfo(), query);
    }

    private int count(String provider, String status) {
        var counts = loader().loadPatients(null, query(provider, status));
        return counts.getMatchedHRMCount() + counts.getUnmatchedHRMCount();
    }

    private static InboxhubQuery query(String provider, String status) {
        InboxhubQuery query = new InboxhubQuery();
        query.setHrm(true);
        query.setSearchProviderNo(provider);
        query.setStatus(status);
        return query;
    }

    private int report(String reportNumber, String messageDate, String status, int day) throws Exception {
        return report(reportNumber, messageDate, status, day, "D123456", null);
    }

    private int report(String reportNumber, String messageDate, String status, int day, String recipient,
            Integer original) throws Exception {
        String xml = Files.readString(Path.of("src/test/resources/hrm/conformance/fake-hrm-version-initial.xml"))
                .replace("FAKE-VER-8001", reportNumber)
                .replace("D123456", recipient)
                .replace("<ResultStatus>P<", "<ResultStatus>" + status + "<")
                .replace("FAKE-MSG-VER-8001-V1", messageDate + "^^FAKE^^^" + messageDate);
        String file = reportNumber + "-" + day + ".xml";
        Files.writeString(documentDirectory.resolve(file), xml);
        Date received = new Date(1_796_000_000_000L + day * 86_400_000L);
        HRMDocument document = new HRMDocument();
        document.setSourceFacility("F007");
        document.setSourceFacilityReportNo(reportNumber);
        document.setReportFile(file);
        document.setReportStatus(status);
        document.setReportDate(received);
        document.setTimeReceived(received);
        document.setParentReport(original);
        documents.persist(document);
        fileTo(patient, document.getId());
        em.flush();
        return document.getId();
    }

    private void fileTo(int chart, int document) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(document);
        link.setDemographicNo(chart);
        patientLinks.persist(link);
    }

    private HRMDocumentToProvider route(int document, String provider, int signedOff) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(document);
        route.setProviderNo(provider);
        route.setSignedOff(signedOff);
        route.setViewed(0);
        routes.persist(route);
        em.flush();
        return route;
    }

    private static EntityManager withoutHighPriorityHint(EntityManager manager) {
        return (EntityManager) Proxy.newProxyInstance(EntityManager.class.getClassLoader(),
                new Class<?>[] {EntityManager.class}, (proxy, method, arguments) -> {
                    if ("createNativeQuery".equals(method.getName())) {
                        arguments[0] = ((String) arguments[0]).replace("SELECT HIGH_PRIORITY ", "SELECT ");
                    }
                    try {
                        return method.invoke(manager, arguments);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });
    }
}
