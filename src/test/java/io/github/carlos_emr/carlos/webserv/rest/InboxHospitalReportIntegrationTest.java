/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.dao.InboxDocumentResults;
import io.github.carlos_emr.carlos.commn.dao.InboxResultsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
        doc.setTimeReceived(Timestamp.valueOf("2026-12-14 12:00:00"));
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

    @ParameterizedTest
    @CsvSource({"serviceObservation,true", "receivedCreated,true", "serviceObservation,false", "receivedCreated,false"})
    void shouldSortAndCountUnmatchedReportsUntilSignOff_evenWithoutAHealthCard(
            String dateMode, boolean hasCard, @TempDir Path directory) throws Exception {
        String xml = Files.readString(Path.of(".devcontainer/db/db_data/hrm/demo-hrm-diagnostic-imaging.xml"));
        if (!hasCard) {
            xml = xml.replaceFirst("(?s)<HealthCard>.*?</HealthCard>", "");
            assertThat(xml).doesNotContain("<HealthCard>");
        }
        Files.writeString(directory.resolve("incoming.xml"), xml);
        var routed = route("incoming.xml");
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
        var preferences = mock(SystemPreferencesDao.class);
        var preference = new SystemPreferences();
        preference.setValue(dateMode);
        when(preferences.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(preference);
        var properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(directory.toString());
        try (var spring = mockStatic(SpringUtils.class);
             var configuration = mockStatic(CarlosProperties.class);
             var readers = mockConstruction(CommonLabResultData.class, (reader, context) ->
                     when(reader.populateLabResultsData(user, "778802", null, "", "", "", "N", "I",
                             true, 0, 20, true, null)).thenReturn(labs))) {
            spring.when(() -> SpringUtils.getBean(HRMDocumentToProviderDao.class)).thenReturn(routes);
            spring.when(() -> SpringUtils.getBean(HRMDocumentDao.class)).thenReturn(documents);
            spring.when(() -> SpringUtils.getBean(HRMDocumentToDemographicDao.class)).thenReturn(links);
            spring.when(() -> SpringUtils.getBean(InboxDateSearchTypeResolver.class))
                    .thenReturn(new InboxDateSearchTypeResolver(preferences));
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            spring.when(() -> SpringUtils.getBean(InboxResultsDao.class)).thenReturn(inbox);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            Integer reportId = routed.getHrmDocumentId();
            List<Integer> expected = "receivedCreated".equals(dateMode) ? List.of(reportId, 701) : List.of(701, reportId);
            var first = service.getMyUnacknowlegedReports(1);
            assertThat(first.getContent()).extracting(InboxTo1::getId).containsExactly(expected.getFirst());
            assertThat(first.getTotal()).isEqualTo(2);
            assertThat(service.getMyUnacknowlegedReportsCount()).isEqualTo(2);
            var mixed = service.getMyUnacknowlegedReports(2);
            assertThat(mixed.getContent()).extracting(InboxTo1::getId).containsExactlyElementsOf(expected);
            assertThat(mixed.getTotal()).isEqualTo(2);

            labs.clear();
            when(labRoutes.findByProviderNo("778802", "N")).thenReturn(List.of());
            var onlyReport = service.getMyUnacknowlegedReports(2);
            assertThat(onlyReport.getContent()).extracting(InboxTo1::getId).containsExactly(routed.getHrmDocumentId());
            assertThat(onlyReport.getContent().getFirst().getHin()).isEqualTo(hasCard ? "0000000000" : null);
            assertThat(onlyReport.getTotal()).isOne();
            assertThat(service.getMyUnacknowlegedReportsCount()).isOne();

            routed.setSignedOff(1);
            em.flush();
            assertThat(service.getMyUnacknowlegedReports(2).getContent()).isEmpty();
            assertThat(service.getMyUnacknowlegedReportsCount()).isZero();
        }
    }
}
