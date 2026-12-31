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
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingFavorite;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Where a forwarded report is afterwards, with the real routing code and H2. Only the rights are stubbed. */
@Tag("integration")
@Tag("lab")
@DisplayName("Forwarding reports against H2")
class ReportForwardingServiceIntegrationTest extends CarlosTestBase {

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
    private HRMDocumentToDemographicDao hrmPatientLinks;
    @Autowired
    private HRMDocumentDao hrmDocuments;
    @Autowired
    private HRMDocumentToProviderDao hrmRoutes;
    @Autowired
    private ProviderDao providerDao;

    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private ReportForwardingService forwarding;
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

        when(info.getLoggedInProviderNo()).thenReturn(SENDER);
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(true);
        forwarding = new ReportForwardingService(security, hrmPatientLinks, providerDao, favoritesDao);
    }

    @AfterEach
    void releaseStatics() {
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", previousRoutingDao);
        ReflectionTestUtils.setField(CommonLabResultData.class, "patientLabRoutingDao", previousPatientRoutes);
        ReflectionTestUtils.setField(CommonLabResultData.class, "queueDocumentLinkDao", previousDocumentQueues);
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", previousSecurity);
    }

    private void forward(String report, String type, String... recipients) {
        forwarding.forward(List.<String[]>of(new String[]{report, type}), Arrays.asList(recipients), info);
        em.flush();
        em.clear();
    }

    private String statusOf(int lab, String type, String providerNo) {
        return routes.findAllLabRoutingByIdandType(lab, type).stream()
                .filter(row -> providerNo.equals(row.getProviderNo()))
                .map(ProviderLabRoutingModel::getStatus)
                .reduce((a, b) -> a + "," + b).orElse(null);
    }

    @Test
    void shouldGiveTheRecipientANewReport_andLeaveTheSenderHis() {
        forward(String.valueOf(MDS_LAB), "MDS", RECIPIENT);

        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", SENDER)).isEqualTo("N");
    }

    @Test
    void shouldLeaveAnUnclaimedReportUnclaimed_whenOneRecipientIsNotAProvider() {
        em.persist(new ProviderLabRoutingModel("0", MDS_LAB, "N", "", new Date(), "MDS"));
        em.flush();

        assertThatIllegalArgumentException()
                .isThrownBy(() -> forward(String.valueOf(MDS_LAB), "MDS", RECIPIENT, "984559"));

        assertThat(statusOf(MDS_LAB, "MDS", "0")).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isNull();
        assertThat(statusOf(MDS_LAB, "MDS", "984559")).isNull();
    }

    @Test
    void shouldTakeAReportOutOfTheUnclaimedOnes_whenAProviderGetsIt() {
        em.persist(new ProviderLabRoutingModel("0", MDS_LAB, "N", "", new Date(), "MDS"));
        em.flush();

        forward(String.valueOf(MDS_LAB), "MDS", RECIPIENT);

        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(statusOf(MDS_LAB, "MDS", "0")).isNull();
        assertThat(statusOf(MDS_LAB, "MDS", SENDER)).isEqualTo("N");
    }

    @Test
    void shouldRouteAHospitalReportInItsOwnTable_besideALaboratoryReport() {
        HRMDocument report = new HRMDocument();
        report.setDescription("FAKE hospital report");
        hrmDocuments.persist(report);
        em.flush();
        int reportId = report.getId();
        when(security.hasPrivilege(info, "_hrm", "w", null)).thenReturn(true);

        forwarding.forward(List.of(new String[]{String.valueOf(MDS_LAB), "MDS"},
                new String[]{String.valueOf(reportId), "HRM"}),
                List.of(RECIPIENT), info);

        assertThat(statusOf(MDS_LAB, "MDS", RECIPIENT)).isEqualTo("N");
        assertThat(hrmRoutes.findByHrmDocumentIdAndProviderNoList(reportId, RECIPIENT))
                .singleElement().satisfies(row -> assertThat(row.getSignedOff()).isZero());
        assertThat(routes.findAllLabRoutingByIdandType(reportId, "HRM")).isEmpty();
    }

    @Test
    void shouldRouteADocument_forAUserWhoMayChangeIt() {
        em.createNativeQuery("INSERT INTO document (document_no, program_id, public1, status, abnormal, "
                        + "contenttype, doccreator, docdesc, docfilename, responsible) "
                        + "VALUES (?, -1, 0, 'A', 0, 'application/pdf', '984551', 'FAKE', 'fake.pdf', '984551')")
                .setParameter(1, DOCUMENT).executeUpdate();
        when(security.hasPrivilege(info, "_edoc", "w", null)).thenReturn(true);

        forward(String.valueOf(DOCUMENT), "DOC", RECIPIENT);

        assertThat(statusOf(DOCUMENT, "DOC", RECIPIENT)).isEqualTo("N");
    }

    @Test
    void shouldOfferExactlyTheseRecipients_afterReplacingTheFavourites() {
        favorite(SENDER, FAVORITE);
        favorite(SENDER, "984554");
        favorite(RECIPIENT, FAVORITE);

        forwarding.replaceFavorites(SENDER, List.of("984554", RECIPIENT, RECIPIENT));
        assertThat(favoritesOf(SENDER)).containsExactlyInAnyOrder("984554", RECIPIENT);

        forwarding.replaceFavorites(SENDER, List.of());
        assertThat(favoritesOf(SENDER)).isEmpty();
        assertThat(favoritesOf(RECIPIENT)).containsExactly(FAVORITE);
    }

    private void favorite(String owner, String recipient) {
        ProviderLabRoutingFavorite favorite = new ProviderLabRoutingFavorite();
        favorite.setProvider_no(owner);
        favorite.setRoute_to_provider_no(recipient);
        favoritesDao.persist(favorite);
    }

    private List<String> favoritesOf(String owner) {
        em.flush();
        em.clear();
        return favoritesDao.findFavorites(owner).stream().map(ProviderLabRoutingFavorite::getRoute_to_provider_no)
                .toList();
    }
}
