/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Real Hibernate 7 + H2 JPA verification of Spec-Authorized Fix {@code #6928 / W2B-D10-06}:
 * removing the last provider routing via {@link HrmReportMutationService#removeProvider}
 * while {@link HRMDocument#getMatchedProviders()} eager collection is managed in the
 * persistence context executes bulk JPQL delete and preserves an unclaimed {@code "-1"}
 * placeholder row without Hibernate re-persistence or {@code EntityNotFoundException}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("HRM removeProvider Hibernate 7 JPA integration test (W2B-D10-06)")
class HrmRemoveProviderJpaUnitTest {

    private EntityManagerFactory emf;
    private EntityManager em;
    private HRMDocumentDao documentDao;
    private HRMDocumentToProviderDao providerDao;
    private HRMDocumentToDemographicDao demographicDao;
    private HRMDocumentCommentDao commentDao;
    private HRMCategoryDao categoryDao;
    private HrmReportMutationService mutationService;

    @BeforeEach
    void setUp() {
        Configuration cfg = new Configuration();
        cfg.setProperty("hibernate.connection.driver_class", "org.h2.Driver");
        cfg.setProperty("hibernate.connection.url",
                "jdbc:h2:mem:hrm_remove_provider_" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        cfg.setProperty("hibernate.connection.username", "sa");
        cfg.setProperty("hibernate.connection.password", "");
        cfg.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
        cfg.setProperty("hibernate.hbm2ddl.auto", "create-drop");
        cfg.setProperty("hibernate.show_sql", "false");
        cfg.addAnnotatedClass(HRMCategory.class);
        cfg.addAnnotatedClass(HRMDocument.class);
        cfg.addAnnotatedClass(HRMDocumentComment.class);
        cfg.addAnnotatedClass(HRMDocumentSubClass.class);
        cfg.addAnnotatedClass(HRMDocumentToDemographic.class);
        cfg.addAnnotatedClass(HRMDocumentToProvider.class);
        cfg.addAnnotatedClass(HrmFacilitySubClassRule.class);

        emf = cfg.buildSessionFactory();
        em = emf.createEntityManager();

        documentDao = new HRMDocumentDao();
        providerDao = new HRMDocumentToProviderDao();
        demographicDao = new HRMDocumentToDemographicDao();
        commentDao = new HRMDocumentCommentDao();
        categoryDao = new HRMCategoryDao();
        ReflectionTestUtils.setField(documentDao, "entityManager", em);
        ReflectionTestUtils.setField(providerDao, "entityManager", em);
        ReflectionTestUtils.setField(demographicDao, "entityManager", em);
        ReflectionTestUtils.setField(commentDao, "entityManager", em);
        ReflectionTestUtils.setField(categoryDao, "entityManager", em);

        PlatformTransactionManager txManager = new EntityManagerTransactionManager(em);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        mutationService = new HrmReportMutationService(
                security, documentDao, demographicDao, providerDao, commentDao, categoryDao,
                null, null, null, null, null, txManager);
    }

    @AfterEach
    void tearDown() {
        if (em != null && em.isOpen()) {
            em.close();
        }
        if (emf != null && emf.isOpen()) {
            emf.close();
        }
    }

    @Test
    void shouldDeleteLastProviderViaBulkJpqlAndInsertUnclaimedPlaceholder_withEagerMatchedProvidersLoaded() {
        EntityTransaction seedTx = em.getTransaction();
        seedTx.begin();
        HRMDocument doc = new HRMDocument();
        doc.setReportFile("sample-hrm.xml");
        doc.setReportStatus("F");
        doc.setTimeReceived(new Date());
        documentDao.persist(doc);
        em.flush();

        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        mapping.setHrmDocumentId(doc.getId());
        mapping.setProviderNo("999998");
        mapping.setSignedOff(0);
        mapping.setViewed(0);
        providerDao.persist(mapping);
        seedTx.commit();
        em.clear();

        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");

        HrmReportMutationService.MutationOutcome outcome =
                mutationService.removeProvider(user, mapping.getId());

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.httpStatus()).isEqualTo(200);

        em.clear();
        List<HRMDocumentToProvider> remaining = providerDao.findByHrmDocumentId(doc.getId());
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).getProviderNo()).isEqualTo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
        assertThat(remaining.get(0).getSignedOff()).isEqualTo(0);
        assertThat(remaining.get(0).getViewed()).isEqualTo(0);
    }

    private static final class EntityManagerTransactionManager extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private final transient EntityManager entityManager;

        EntityManagerTransactionManager(EntityManager entityManager) {
            this.entityManager = entityManager;
        }

        @Override
        protected Object doGetTransaction() {
            return entityManager.getTransaction();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            ((EntityTransaction) transaction).begin();
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            ((EntityTransaction) status.getTransaction()).commit();
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            EntityTransaction tx = (EntityTransaction) status.getTransaction();
            if (tx.isActive()) {
                tx.rollback();
            }
        }
    }
}
