/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.InboxManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.InboxTo1;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Hospital reports in the REST inbox, read from the database beside a lab. All data is synthetic. */
@Tag("integration")
@Tag("rest")
@Tag("hrm")
@DisplayName("Hospital reports in the REST inbox")
@Transactional
class InboxHospitalReportIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "778802";
    private static final int LAB = 1_900_000_701;
    private static final int LOCKED_PATIENT = 778810;
    private static final LocalDate LAB_DAY = LocalDate.of(2026, 12, 21);

    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private HRMDocumentToDemographicDao links;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final List<LabResultData> labs = new ArrayList<>();
    private MockedStatic<SpringUtils> spring;
    private MockedConstruction<CommonLabResultData> labReader;
    private InboxManagerImpl manager;
    private InboxService service;

    @BeforeEach
    void inboxWithOneLab() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(user.getLocale()).thenReturn(Locale.ENGLISH);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);

        var lab = new LabResultData("HL7");
        lab.setSegmentID(String.valueOf(LAB));
        lab.setAcknowledgedStatus("N");
        lab.dateTime = LAB_DAY + " 12:00:00";
        lab.setLabPatientId("-1");
        lab.patientName = "FAKE-Lab, Synthetic";
        labs.add(lab);
        var labRoute = new ProviderLabRoutingModel();
        labRoute.setLabType("HL7");
        labRoute.setLabNo(LAB);
        var labRoutes = mock(ProviderLabRoutingDao.class);
        // Older versions wrote such rows when a report was forwarded; the inbox lists reports by their own routes.
        var leftover = new ProviderLabRoutingModel();
        leftover.setLabType("HRM");
        leftover.setLabNo(LAB + 1);
        when(labRoutes.findByProviderNo(PROVIDER, "N")).thenReturn(List.of(labRoute, leftover));
        var documents = mock(InboxResultsDao.class);
        when(documents.readDocumentResults(any(), any(), any(), any(), any(), any(), anyBoolean(), anyInt(), anyInt(),
                anyBoolean(), any(), any(), any(), any())).thenReturn(new InboxDocumentResults(List.of(), 0));

        var demographicManager = mock(DemographicManager.class);
        spring = mockStatic(SpringUtils.class, CALLS_REAL_METHODS);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographicManager);
        spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(documents);
        spring.when(() -> SpringUtils.getBean(ProviderLabRoutingDao.class)).thenReturn(labRoutes);
        labReader = mockConstruction(CommonLabResultData.class, (reader, context) ->
                when(reader.populateLabResultsData(eq(user), any(), any(), any(), any(), any(), any(), any(),
                        eq(true), eq(0), eq(20), eq(true), any())).thenReturn(new ArrayList<>(labs)));

        var hrmDocuments = applicationContext.getBean(HRMDocumentDao.class);
        manager = new InboxManagerImpl();
        var access = new InboxReportAccessService(security, mock(PatientLabRoutingDao.class), links);
        ReflectionTestUtils.setField(manager, "reportAccess", access);
        ReflectionTestUtils.setField(manager, "inboxResultsDao", documents);
        ReflectionTestUtils.setField(manager, "demographicManager", demographicManager);
        ReflectionTestUtils.setField(manager, "hrmDocumentToProviderDao",
                applicationContext.getBean(HRMDocumentToProviderDao.class));
        ReflectionTestUtils.setField(manager, "hrmDocumentToDemographicDao", links);
        ReflectionTestUtils.setField(manager, "hrmDocumentDao", hrmDocuments);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        ReflectionTestUtils.setField(manager, "hrmVersionService", new HrmVersionService(hrmDocuments, links, security));
        ReflectionTestUtils.setField(manager, "inboxDateSearchTypeResolver",
                applicationContext.getBean(InboxDateSearchTypeResolver.class));
        service = new InboxService(manager, access, labRoutes) {
            @Override protected LoggedInInfo getLoggedInInfo() {
                return user;
            }
        };
    }

    @AfterEach
    void releaseMocks() {
        labReader.close();
        spring.close();
    }

    /** A report whose file is not on this machine: the inbox lists it all the same. */
    private int report(LocalDate day) {
        var report = new HRMDocument();
        report.setReportType("DI");
        report.setReportDate(Timestamp.valueOf(day.atTime(12, 0)));
        report.setTimeReceived(report.getReportDate());
        em.persist(report);
        var route = new HRMDocumentToProvider();
        route.setHrmDocumentId(report.getId());
        route.setProviderNo(PROVIDER);
        route.setSignedOff(0);
        route.setViewed(0);
        em.persist(route);
        em.flush();
        return report.getId();
    }

    private void fileToALockedChart(int report) {
        var link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(report);
        link.setDemographicNo(LOCKED_PATIENT);
        em.persist(link);
        em.flush();
    }

    @Test
    void shouldListAndCountEveryReport_whenSomeAreOlderThanTheOnlyLab() {
        int newer = report(LAB_DAY.plusDays(2));
        var expected = new ArrayList<>(List.of(newer, LAB));
        for (int daysBefore : new int[] {3, 6, 11, 16, 20}) expected.add(report(LAB_DAY.minusDays(daysBefore)));

        var inbox = service.getMyUnacknowlegedReports(20);

        assertThat(inbox.getContent()).extracting(InboxTo1::getId).containsExactlyElementsOf(expected);
        assertThat(inbox.getTotal()).isEqualTo(7);
        assertThat(service.getMyUnacknowlegedReportsCount()).isEqualTo(7);
    }

    @Test
    void shouldListTheNewestItems_whenThereAreMoreReportsThanOnePageHolds() {
        var expected = new ArrayList<>(List.of(LAB));
        for (int day = 1; day <= 26; day++) expected.add(report(LAB_DAY.minusDays(day)));

        var inbox = service.getMyUnacknowlegedReports(20);

        assertThat(inbox.getContent()).extracting(InboxTo1::getId).containsExactlyElementsOf(expected.subList(0, 20));
        assertThat(inbox.getTotal()).isEqualTo(27);
    }

    @Test
    void shouldReachAReadableReport_behindFullPagesOfLockedCharts() {
        for (int day = 1; day <= 41; day++) fileToALockedChart(report(LAB_DAY.minusDays(day)));
        int readable = report(LAB_DAY.minusDays(60));

        var inbox = service.getMyUnacknowlegedReports(20);

        assertThat(inbox.getContent()).extracting(InboxTo1::getId).containsExactly(LAB, readable);
        assertThat(inbox.getTotal()).isEqualTo(2);
    }

    @Test
    void shouldCountAReportOnce_whenItHasAnEarlierVersion() {
        int earlier = report(LAB_DAY.minusDays(9));
        int newest = report(LAB_DAY.minusDays(1));
        var versions = mock(HrmVersionService.class);
        when(versions.inboxVersions(PROVIDER, 0))
                .thenReturn(new HrmVersionService.InboxVersions(Map.of(newest, List.of(earlier)), Set.of()));
        spring.when(() -> SpringUtils.getBean(HrmVersionService.class)).thenReturn(versions);
        ReflectionTestUtils.setField(manager, "hrmVersionService", versions);

        var inbox = service.getMyUnacknowlegedReports(20);

        assertThat(inbox.getContent()).extracting(InboxTo1::getId).containsExactly(LAB, newest);
        assertThat(inbox.getTotal()).isEqualTo(2);
    }

    @Test
    void shouldLeaveAReportOut_onceItIsSignedOff() {
        int report = report(LAB_DAY.minusDays(1));
        em.createQuery("UPDATE HRMDocumentToProvider SET signedOff = 1 WHERE hrmDocumentId = :id")
                .setParameter("id", report).executeUpdate();
        em.clear();

        assertThat(service.getMyUnacknowlegedReports(20).getContent()).extracting(InboxTo1::getId).containsExactly(LAB);
        assertThat(service.getMyUnacknowlegedReportsCount()).isEqualTo(1);
    }
}
