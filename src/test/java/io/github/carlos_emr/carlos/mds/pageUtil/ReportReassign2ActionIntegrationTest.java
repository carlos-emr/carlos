/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.mds.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Lab Forward against the real routing code and H2 (issue #4558): {@code ReportReassign2Action}
 * with the real {@code CommonLabResultData.updateLabRouting}, {@code ProviderLabRouting} and
 * {@code ProviderLabRoutingFavoritesDao}. Only the servlet context, the session lookup and the
 * privilege decision are stubbed.
 *
 * <p>It pins what the unit test cannot: that a lab page's post in the fixed contract really writes
 * the recipient's {@code providerLabRouting} row (status N) while the sender's stays as it was, that
 * the request the pages sent before the fix writes nothing, and that the sender's stored
 * favourites follow the posted list and survive a post that carries none.
 */
@Tag("integration")
@Tag("lab")
@DisplayName("ReportReassign2Action (lab Forward) against H2")
class ReportReassign2ActionIntegrationTest extends CarlosTestBase {

    private static final int MDS_LAB = 9845581;
    private static final int DOCUMENT = 9845582;
    private static final String SENDER = "984551";
    private static final String RECIPIENT = "984552";
    private static final String FAVORITE = "984553";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager em;
    @Autowired
    private ProviderLabRoutingDao routes;
    @Autowired
    private PatientLabRoutingDao patientRoutes;
    @Autowired
    private QueueDocumentLinkDao documentQueues;
    @Autowired
    private ProviderLabRoutingFavoritesDao favoritesDao;
    @Autowired
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao hrmPatientLinks;
    @Autowired
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao hrmDocuments;
    @Autowired
    private io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao hrmRoutes;
    @Autowired
    private io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao providerDao;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;
    private Object previousRoutingDao;
    private Object previousPatientRoutes;
    private Object previousDocumentQueues;
    private Object previousSecurity;

    @BeforeEach
    void setUpForward() {
        // A unit test in this fork can load CommonLabResultData under a mocked Spring context.
        // Bind all routing and ownership checks to this transaction, including the document queue.
        previousRoutingDao = ReflectionTestUtils.getField(CommonLabResultData.class, "providerLabRoutingDao");
        previousPatientRoutes = ReflectionTestUtils.getField(CommonLabResultData.class, "patientLabRoutingDao");
        previousDocumentQueues = ReflectionTestUtils.getField(CommonLabResultData.class, "queueDocumentLinkDao");
        previousSecurity = ReflectionTestUtils.getField(CommonLabResultData.class, "securityInfoManager");
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", routes);
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", patientRoutes);
        ReflectionTestUtils.setField(CommonLabResultData.class, "queueDocumentLinkDao", documentQueues);
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", security);
        em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
        for (String providerNo : new String[]{SENDER, RECIPIENT, FAVORITE}) {
            Provider provider = new Provider(providerNo, "Synthetic", "doctor", "F", "", "Forward" + providerNo);
            provider.setStatus("1");
            em.persist(provider);
        }
        em.persist(new ProviderLabRoutingModel(SENDER, MDS_LAB, "N", "", new Date(), "MDS"));
        em.persist(new ProviderLabRoutingModel(SENDER, DOCUMENT, "N", "", new Date(), "DOC"));
        em.flush();

        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(info);
        when(info.getLoggedInProviderNo()).thenReturn(SENDER);
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setContextPath("/carlos");
    }

    @AfterEach
    void releaseStatics() {
        if (sessions != null) sessions.close();
        if (servlet != null) servlet.close();
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", previousRoutingDao);
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", previousPatientRoutes);
        ReflectionTestUtils.setField(CommonLabResultData.class, "queueDocumentLinkDao", previousDocumentQueues);
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", previousSecurity);
    }

    private String forward(String route, String files, String providers, String favorites) {
        request.setRequestURI("/carlos" + route);
        if (files != null) request.setParameter("flaggedLabs", files);
        if (providers != null) request.setParameter("selectedProviders", providers);
        if (favorites != null) request.setParameter("selectedFavorites", favorites);
        String result = new ReportReassign2Action(security, favoritesDao, hrmPatientLinks, providerDao).execute();
        em.flush();
        em.clear();
        return result;
    }

    private String statusOf(int lab, String type, String providerNo) {
        return routes.findAllLabRoutingByIdandType(lab, type).stream()
                .filter(row -> providerNo.equals(row.getProviderNo()))
                .map(ProviderLabRoutingModel::getStatus)
                .reduce((a, b) -> a + "," + b).orElse(null);
    }

    private void favorite(String to) {
        ProviderLabRoutingFavorite favorite = new ProviderLabRoutingFavorite();
        favorite.setProvider_no(SENDER);
        favorite.setRoute_to_provider_no(to);
        favoritesDao.persist(favorite);
    }

    @Test
    @DisplayName("an MDS page's post routes the lab to the recipient as New and leaves the sender's row")
    void shouldRouteMdsLabToRecipient_whenMdsPagePostsSelection() {
        String result = forward("/oscarMDS/Forward", "{\"files\":[\"" + MDS_LAB + ":MDS\"]}",
                "{\"providers\":[\"" + RECIPIENT + "\"]}", "{\"favorites\":[]}");

        assertThat(result).isEqualTo("none");
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", SENDER)).isEqualTo("N");
        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/oscarMDS/ViewSegmentDisplay?segmentID=" + MDS_LAB + "&providerNo=" + SENDER);
    }

    @Test
    @DisplayName("a recipient no provider has routes nothing and leaves an unassigned lab unassigned")
    void shouldLeaveUnassignedLabUnassigned_whenARecipientIsNotAProvider() {
        // Routing removes a lab's unassigned ("0") row once it reaches anyone, so a number no
        // provider has would take the lab out of the unassigned queue into no inbox at all.
        em.persist(new ProviderLabRoutingModel("0", MDS_LAB, "N", "", new Date(), "MDS"));
        em.flush();
        request.setParameter("ajax", "yes");

        forward("/oscarMDS/ReportReassign", "{\"files\":[\"" + MDS_LAB + ":MDS\"]}",
                "{\"providers\":[\"" + RECIPIENT + "\",\"984559\"]}", null);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(statusOf(MDS_LAB, "MDS", "0")).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isNull();
        assertThat(statusOf(MDS_LAB, "MDS", "984559")).isNull();
    }

    @Test
    @DisplayName("forwarding an unassigned lab to a provider routes it and takes it out of the unassigned queue")
    void shouldRemoveUnassignedRow_whenAnUnassignedLabIsForwardedToAProvider() {
        // The counterpart of the refusal above: once a real provider has the lab, its unassigned
        // ("0") row is removed in the same transaction, so it no longer waits in the shared queue.
        em.persist(new ProviderLabRoutingModel("0", MDS_LAB, "N", "", new Date(), "MDS"));
        em.flush();
        request.setParameter("ajax", "yes");

        forward("/oscarMDS/ReportReassign", "{\"files\":[\"" + MDS_LAB + ":MDS\"]}",
                "{\"providers\":[\"" + RECIPIENT + "\"]}", null);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", "0")).isNull();
        assertThat(statusOf(MDS_LAB, "MDS", SENDER)).isEqualTo("N");
    }

    @Test
    @DisplayName("a selection of a lab and a hospital report routes each in its own table (issue #6990)")
    void shouldRouteLabAndHospitalReportInTheirOwnTables_whenInboxPostsBoth() {
        var report = new io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument();
        report.setDescription("Issue 6990 synthetic hospital report");
        hrmDocuments.persist(report);
        em.flush();
        int reportId = report.getId();
        when(security.hasPrivilege(info, "_hrm", "w", null)).thenReturn(true);
        request.setParameter("ajax", "yes");

        forward("/oscarMDS/ReportReassign", "{\"files\":[\"" + MDS_LAB + ":MDS\",\"" + reportId + ":HRM\"]}",
                "{\"providers\":[\"" + RECIPIENT + "\"]}", null);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(hrmRoutes.findByHrmDocumentIdAndProviderNoList(reportId, RECIPIENT))
                .singleElement().satisfies(row -> assertThat(row.getSignedOff()).isZero());
        // The hospital report's number is not a lab number: no lab routing row may carry it.
        assertThat(routes.findAllLabRoutingByIdandType(reportId, "HRM")).isEmpty();
    }

    @Test
    @DisplayName("the pre-fix page form (bare id lists) writes no routing row and keeps every favourite")
    void shouldWriteNothing_whenPagePostsBareIdLists() {
        favorite(FAVORITE);
        em.flush();

        forward("/oscarMDS/Forward", String.valueOf(MDS_LAB), RECIPIENT, null);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isNull();
        // Before #4558 this post deleted every favourite, because it carried no selectedFavorites.
        assertThat(favoritesDao.findFavorites(SENDER)).extracting(ProviderLabRoutingFavorite::getRoute_to_provider_no)
                .containsExactly(FAVORITE);
    }

    @Test
    @DisplayName("the Inbox's AJAX post of a document routes it and makes the stored favourites match the list")
    void shouldRouteDocumentAndSyncFavorites_whenInboxPostsFavoritesList() {
        em.createNativeQuery("INSERT INTO document (document_no, program_id, public1, status, abnormal, "
                        + "contenttype, doccreator, docdesc, docfilename, responsible) "
                        + "VALUES (?, -1, 0, 'A', 0, 'application/pdf', '984551', 'FAKE', 'fake.pdf', '984551')")
                .setParameter(1, DOCUMENT).executeUpdate();
        when(security.hasPrivilege(info, "_edoc", "w", null)).thenReturn(true);
        favorite(FAVORITE);
        em.flush();
        request.setParameter("ajax", "yes");

        forward("/oscarMDS/ReportReassign", "{\"files\":[\"" + DOCUMENT + ":DOC\"]}",
                "{\"providers\":[\"" + RECIPIENT + "\"]}", "{\"favorites\":[\"" + RECIPIENT + "\"]}");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(statusOf(DOCUMENT, "DOC", RECIPIENT)).isEqualTo("N");
        assertThat(favoritesDao.findFavorites(SENDER)).extracting(ProviderLabRoutingFavorite::getRoute_to_provider_no)
                .containsExactly(RECIPIENT);
    }

    @Test
    @DisplayName("a post without a favourites list routes and leaves the stored favourites as they were")
    void shouldKeepFavorites_whenPostCarriesNoFavoritesList() {
        favorite(FAVORITE);
        em.flush();

        forward("/oscarMDS/Forward", "{\"files\":[\"" + MDS_LAB + ":MDS\"]}", "{\"providers\":[\"" + RECIPIENT + "\"]}", null);

        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(favoritesDao.findFavorites(SENDER)).extracting(ProviderLabRoutingFavorite::getRoute_to_provider_no)
                .containsExactly(FAVORITE);
    }
}
