/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Real JPA/Hibernate 7 + H2 integration test verifying spec-authorized fix
 * {@code #6928 W2B-D10-06}: {@link HrmReportMutationService#removeProvider} deletes the
 * target {@link HRMDocumentToProvider} row via bulk JPQL while {@link HRMDocument}'s
 * {@code matchedProviders} collection is managed in the persistence context, and inserts
 * the {@code "-1"} unclaimed placeholder row when the last provider is removed.
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("hrm")
@DisplayName("Batch 7 removeProvider bulk JPQL & -1 placeholder H2 integration test")
class HrmBatch7RemoveProviderH2IntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private HRMDocumentDao hrmDocumentDao;

    @Autowired
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;

    @Autowired
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;

    @Autowired
    private HRMDocumentCommentDao hrmDocumentCommentDao;

    @Autowired
    private HRMCategoryDao hrmCategoryDao;

    @Autowired
    private HrmReportSubClassAssignmentRepository subClassAssignmentRepository;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private HrmProviderRoutingService hrmProviderRoutingService;

    @Autowired
    private MrpRoutingService mrpRoutingService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("removeProvider deletes only the targeted provider with matchedProviders loaded and inserts -1 when last provider is removed")
    void shouldDeleteViaBulkJpqlAndPreserveUnclaimedPlaceholderOnLastRemoval() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        int[] ids = tx.execute(status -> {
            HRMDocument doc = new HRMDocument();
            doc.setTimeReceived(new Date());
            doc.setReportType("Diagnostic Imaging");
            doc.setReportHash("fake-w2b-d10-06-hash");
            doc.setReportStatus("S");
            doc.setReportFile("fake-w2b-d10-06.xml");
            doc.setSourceFacility("DEMO");
            doc.setReportDate(new Date());
            hrmDocumentDao.persist(doc);

            HRMDocumentToProvider first = new HRMDocumentToProvider();
            first.setHrmDocumentId(doc.getId());
            first.setProviderNo("999998");
            first.setSignedOff(0);
            first.setViewed(0);
            hrmDocumentToProviderDao.persist(first);

            HRMDocumentToProvider second = new HRMDocumentToProvider();
            second.setHrmDocumentId(doc.getId());
            second.setProviderNo("999999");
            second.setSignedOff(0);
            second.setViewed(0);
            hrmDocumentToProviderDao.persist(second);

            entityManager.flush();
            return new int[] {doc.getId(), first.getId(), second.getId()};
        });
        assertThat(ids).isNotNull();
        int docId = ids[0];
        int firstMappingId = ids[1];
        int secondMappingId = ids[2];

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn("999998");

        HrmReportMutationService service = new HrmReportMutationService(
                security,
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentCommentDao,
                hrmCategoryDao,
                subClassAssignmentRepository,
                null,
                demographicDao,
                providerDao,
                hrmProviderRoutingService,
                mrpRoutingService,
                transactionManager);

        try {
            // Exercise the bulk delete with routes already loaded in the caller's transaction.
            entityManager.clear();
            assertThat(hrmDocumentDao.find(docId).getMatchedProviders()).hasSize(2);
            HrmReportMutationOutcome firstRemoval = service.removeProvider(caller, String.valueOf(secondMappingId));
            assertThat(firstRemoval.httpStatus()).isEqualTo(200);
            assertThat(firstRemoval.success()).isTrue();
            assertThat(firstRemoval.message()).isEqualTo("Success");

            List<HRMDocumentToProvider> afterFirst = tx.execute(status -> {
                entityManager.clear();
                return hrmDocumentToProviderDao.findByHrmDocumentId(docId);
            });
            assertThat(afterFirst).extracting(HRMDocumentToProvider::getProviderNo).containsExactly("999998");

            // 2. Remove the last remaining provider -> bulk JPQL delete + automatic "-1" unclaimed placeholder
            HrmReportMutationOutcome lastRemoval = service.removeProvider(caller, String.valueOf(firstMappingId));
            assertThat(lastRemoval.httpStatus()).isEqualTo(200);
            assertThat(lastRemoval.success()).isTrue();
            assertThat(lastRemoval.message()).isEqualTo("Success");

            List<HRMDocumentToProvider> afterLast = tx.execute(status -> {
                entityManager.clear();
                return hrmDocumentToProviderDao.findByHrmDocumentId(docId);
            });
            assertThat(afterLast).hasSize(1);
            assertThat(afterLast.get(0).getProviderNo()).isEqualTo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
            assertThat(afterLast.get(0).getSignedOff()).isEqualTo(0);
            assertThat(afterLast.get(0).getViewed()).isEqualTo(0);
        } finally {
            tx.executeWithoutResult(status -> {
                entityManager.createQuery("DELETE FROM HRMDocumentToProvider p WHERE p.hrmDocumentId = :docId")
                        .setParameter("docId", docId)
                        .executeUpdate();
                entityManager.createQuery("DELETE FROM HRMDocument d WHERE d.id = :docId")
                        .setParameter("docId", docId)
                        .executeUpdate();
            });
        }
    }
}
