/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.InboxReportAccessService;
import io.github.carlos_emr.carlos.managers.InboxManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.to.model.InboxTo1;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("rest")
@Transactional
class InboxHospitalReportIntegrationTest extends CarlosTestBase {
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    @Autowired private HRMDocumentToProviderDao routes;
    @Autowired private HRMDocumentDao documents;
    @Autowired private HRMDocumentToDemographicDao links;

    private HRMDocumentToProvider route(String file) {
        var doc = new HRMDocument();
        doc.setReportType("test");
        doc.setReportStatus("A");
        doc.setReportFile(file);
        doc.setReportDate(Timestamp.valueOf("2026-12-12 12:00:00"));
        doc.setTimeReceived(doc.getReportDate());
        em.persist(doc);
        var route = new HRMDocumentToProvider();
        route.setHrmDocumentId(doc.getId());
        route.setProviderNo("778802");
        route.setSignedOff(0);
        route.setViewed(0);
        em.persist(route);
        em.flush();
        return route;
    }

    @Test
    void shouldPageUnsignedReportsById_whenDatesTie() {
        var first = route("first");
        var second = route("second");
        assertThat(routes.findForInbox("778802", List.of(), null, null, null, 2, 0, true, 0, 1, null))
                .extracting(HRMDocumentToProvider::getId).containsExactly(second.getId());
        assertThat(routes.findForInbox("778802", List.of(), null, null, null, 2, 0, true, 1, 1, null))
                .extracting(HRMDocumentToProvider::getId).containsExactly(first.getId());
    }

    @Test
    void shouldIncludeOlderHospitalReportAndCountItOnce_untilSignOff() {
        var routed = route("incoming");
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("778802");
        var manager = new InboxManagerImpl();
        ReflectionTestUtils.setField(manager, "queueDocumentLinkDAO", mock(QueueDocumentLinkDao.class));
        ReflectionTestUtils.setField(manager, "secUserRoleDao", mock(SecUserRoleDao.class));
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilegeReadOnly(user, "_lab", "r", null)).thenReturn(true);
        var access = new InboxReportAccessService(security, mock(PatientLabRoutingDao.class), links);
        var labRoutes = mock(ProviderLabRoutingDao.class);
        var service = new InboxService(manager, access, labRoutes) {
            @Override protected LoggedInInfo getLoggedInInfo() { return user; }
        };
        var lab = new LabResultData("HL7");
        lab.setSegmentID("701");
        lab.setAcknowledgedStatus("N");
        lab.dateTime = "2026-12-13 12:00:00";
        lab.setLabPatientId("-1");
        lab.patientName = "Synthetic";
        var labs = new ArrayList<>(List.of(lab));
        var labRoute = new ProviderLabRoutingModel();
        labRoute.setLabType("HL7");
        labRoute.setLabNo(701);
        var legacy = new ProviderLabRoutingModel();
        legacy.setLabType("HRM");
        legacy.setLabNo(routed.getHrmDocumentId());
        when(labRoutes.findByProviderNo("778802", "N")).thenReturn(List.of(labRoute, legacy));
        var inbox = mock(InboxResultsDao.class);
        when(inbox.readDocumentResults(eq("778802"), isNull(), eq(""), eq(""), eq(""), eq("N"),
                eq(true), anyInt(), eq(20), eq(true), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(new InboxDocumentResults(List.of(), 0));
        var report = mock(HRMReport.class);
        try (var spring = mockStatic(SpringUtils.class);
             var parser = mockStatic(HRMReportParser.class);
             var readers = mockConstruction(CommonLabResultData.class, (reader, context) ->
                     when(reader.populateLabResultsData(user, "778802", null, "", "", "", "N", "I",
                             true, 0, 20, true, null)).thenReturn(labs))) {
            spring.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(routes);
            spring.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(documents);
            spring.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(links);
            spring.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(mock(SystemPreferencesDao.class));
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            parser.when(() -> HRMReportParser.parseReport(user, "incoming")).thenReturn(report);
            var mixed = service.getMyUnacknowlegedReports(2);
            assertThat(mixed.getContent()).extracting(InboxTo1::getId).containsExactly(701, routed.getHrmDocumentId());
            assertThat(mixed.getTotal()).isEqualTo(2);

            labs.clear();
            when(labRoutes.findByProviderNo("778802", "N")).thenReturn(List.of());
            var onlyReport = service.getMyUnacknowlegedReports(2);
            assertThat(onlyReport.getContent()).extracting(InboxTo1::getId).containsExactly(routed.getHrmDocumentId());
            assertThat(onlyReport.getTotal()).isOne();
            assertThat(service.getMyUnacknowlegedReportsCount()).isOne();

            routed.setSignedOff(1);
            em.flush();
            assertThat(service.getMyUnacknowlegedReports(2).getContent()).isEmpty();
            assertThat(service.getMyUnacknowlegedReportsCount()).isZero();
        }
    }
}
