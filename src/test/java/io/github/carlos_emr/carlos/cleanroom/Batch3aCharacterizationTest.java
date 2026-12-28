/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.NoResultException;
import jakarta.persistence.TypedQuery;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.stereotype.Repository;

/**
 * Pure black-box characterization and Spec-Authorized Fix tests for Track 1 Batch 3a
 * (HRM Data Layer — Tier B JPA Entities and DAOs).
 *
 * @since 2026-12-18
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 3a HRM Data Layer Black-Box Characterization Tests")
class Batch3aCharacterizationTest extends CarlosUnitTestBase {

    private EntityManager mockEntityManager;
    private TypedQuery<Object> mockQuery;
    private List<String> capturedQueryStrings;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUpEntityManager() {
        mockEntityManager = mock(EntityManager.class);
        mockQuery = mock(TypedQuery.class);
        capturedQueryStrings = new ArrayList<>();

        when(mockEntityManager.createQuery(anyString())).thenAnswer(inv -> {
            capturedQueryStrings.add(inv.getArgument(0));
            return mockQuery;
        });
        when(mockEntityManager.createQuery(anyString(), any(Class.class))).thenAnswer(inv -> {
            capturedQueryStrings.add(inv.getArgument(0));
            return mockQuery;
        });
        when(mockEntityManager.createNativeQuery(anyString(), any(Class.class))).thenAnswer(inv -> {
            capturedQueryStrings.add(inv.getArgument(0));
            return mockQuery;
        });
        when(mockEntityManager.createNativeQuery(anyString())).thenAnswer(inv -> {
            capturedQueryStrings.add(inv.getArgument(0));
            return mockQuery;
        });

        when(mockQuery.setParameter(anyInt(), any())).thenReturn(mockQuery);
        when(mockQuery.setParameter(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.setHint(anyString(), any())).thenReturn(mockQuery);
        when(mockQuery.setFirstResult(anyInt())).thenReturn(mockQuery);
        when(mockQuery.setMaxResults(anyInt())).thenReturn(mockQuery);
        when(mockQuery.getResultList()).thenReturn(Collections.emptyList());
    }

    private HRMDocumentDao createDocumentDao() {
        return new HRMDocumentDao() {
            {
                this.entityManager = mockEntityManager;
            }
        };
    }

    private HRMDocumentToDemographicDao createToDemographicDao() {
        return new HRMDocumentToDemographicDao() {
            {
                this.entityManager = mockEntityManager;
            }
        };
    }

    private HRMDocumentToProviderDao createToProviderDao() {
        return new HRMDocumentToProviderDao() {
            {
                this.entityManager = mockEntityManager;
            }
        };
    }

    private HRMDocumentCommentDao createCommentDao() {
        return new HRMDocumentCommentDao() {
            {
                this.entityManager = mockEntityManager;
            }
        };
    }

    private HRMCategoryDao createCategoryDao() {
        return new HRMCategoryDao() {
            {
                this.entityManager = mockEntityManager;
            }
        };
    }

    @Nested
    @DisplayName("Tier B Entity Contracts")
    class EntityContractTests {

        @Test
        void shouldInitializeDefaultsAndReportDateComparator_whenConstructingHrmDocument() {
            assertThat(HRMDocument.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMDocument.class)).isTrue();

            HRMDocument doc1 = new HRMDocument();
            HRMDocument doc2 = new HRMDocument();
            HRMDocument nullDateDoc = new HRMDocument();

            assertThat(doc1.getId()).isNull();
            assertThat(doc1.getDescription()).isEqualTo("");
            assertThat(doc1.getAccompanyingSubClasses()).isNotNull().isEmpty();
            assertThat(doc1.getClassName()).isNull();
            assertThat(doc1.getDisplayName()).isNull();
            assertThat(doc1.getDob()).isNull();
            assertThat(doc1.getFormattedName()).isNull();
            assertThat(doc1.getGender()).isNull();
            assertThat(doc1.getHcn()).isNull();
            assertThat(doc1.getRecipientName()).isNull();
            assertThat(doc1.getRecipientProviderNo()).isNull();
            assertThat(doc1.getSourceFacilityReportNo()).isNull();
            assertThat(doc1.getSubClassName()).isNull();

            Date received = new Date(1000L);
            Date earlierReport = new Date(3000L);
            Date laterReport = new Date(4000L);

            doc1.setDescription("FAKE note");
            doc1.setHrmCategoryId(7);
            doc1.setReportFile("fake-report.xml");
            doc1.setSourceFacility("FAKE-FAC");
            doc1.setTimeReceived(received);
            doc1.setReportDate(earlierReport);
            doc2.setReportDate(laterReport);

            assertThat(doc1.getDescription()).isEqualTo("FAKE note");
            assertThat(doc1.getHrmCategoryId()).isEqualTo(7);
            assertThat(doc1.getReportFile()).isEqualTo("fake-report.xml");
            assertThat(doc1.getSourceFacility()).isEqualTo("FAKE-FAC");
            assertThat(doc1.getTimeReceived()).isEqualTo(received);
            assertThat(doc1.getReportDate()).isEqualTo(earlierReport);

            assertThat(HRMDocument.REPORT_DATE_COMPARATOR).isNotNull();
            assertThat(HRMDocument.REPORT_DATE_COMPARATOR.compare(doc1, doc2)).isNegative();
            assertThat(HRMDocument.REPORT_DATE_COMPARATOR.compare(doc2, doc1)).isPositive();
            assertThat(HRMDocument.REPORT_DATE_COMPARATOR.compare(nullDateDoc, nullDateDoc)).isZero();
            assertThatCode(() -> HRMDocument.REPORT_DATE_COMPARATOR.compare(nullDateDoc, doc1))
                    .doesNotThrowAnyException();
            assertThatCode(() -> HRMDocument.REPORT_DATE_COMPARATOR.compare(doc1, nullDateDoc))
                    .doesNotThrowAnyException();
        }

        @Test
        void shouldPreserveLiveContractsAndDefaults_whenConstructingSiblingHrmEntities() {
            assertThat(HRMCategory.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMCategory.class)).isTrue();
            HRMCategory category = new HRMCategory();
            assertThat(category.getId()).isNull();
            assertThat(category.getCategoryName()).isNull();
            assertThat(category.getSubClassNameMnemonic()).isNull();

            assertThat(HRMDocumentComment.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMDocumentComment.class)).isTrue();
            HRMDocumentComment comment = new HRMDocumentComment();
            assertThat(comment.getId()).isNull();
            assertThat(comment.getComment()).isNull();

            assertThat(HRMDocumentSubClass.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMDocumentSubClass.class)).isTrue();
            HRMDocumentSubClass subClass = new HRMDocumentSubClass();
            assertThat(subClass.getId()).isNull();
            assertThat(subClass.isActive()).isFalse();
            assertThat(subClass.getSubClass()).isNull();
            assertThat(subClass.getSubClassDateTime()).isNull();
            assertThat(subClass.getSubClassDescription()).isNull();
            assertThat(subClass.getSubClassMnemonic()).isNull();

            assertThat(HRMDocumentToDemographic.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMDocumentToDemographic.class)).isTrue();
            HRMDocumentToDemographic demoLink = new HRMDocumentToDemographic();
            assertThat(demoLink.getId()).isNull();
            demoLink.setDemographicNo(42);
            demoLink.setHrmDocumentId(100);
            assertThat(demoLink.getDemographicNo()).isEqualTo(42);
            assertThat(demoLink.getHrmDocumentId()).isEqualTo(100);

            assertThat(HRMDocumentToProvider.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(HRMDocumentToProvider.class)).isTrue();
            HRMDocumentToProvider providerLink = new HRMDocumentToProvider();
            assertThat(providerLink.getId()).isNull();
            assertThat(providerLink.getSignedOff()).isEqualTo(0);
            assertThat(providerLink.getMrpDemographicNo()).isNull();

            Date signedTs = new Date(5000L);
            providerLink.setHrmDocumentId(100);
            providerLink.setProviderNo("999998");
            providerLink.setSignedOff(1);
            providerLink.setSignedOffTimestamp(signedTs);
            providerLink.setMrpDemographicNo(42);
            assertThat(providerLink.getHrmDocumentId()).isEqualTo(100);
            assertThat(providerLink.getProviderNo()).isEqualTo("999998");
            assertThat(providerLink.getSignedOff()).isEqualTo(1);
            assertThat(providerLink.getSignedOffTimestamp()).isEqualTo(signedTs);
            assertThat(providerLink.getMrpDemographicNo()).isEqualTo(42);
        }
    }

    @Nested
    @DisplayName("Tier B DAO Spring Repository Contracts")
    class DaoSpringMetadataTests {

        @Test
        void shouldRemainNonFinalSpringRepositories_forAllFiveTierBHrmDaos() throws NoSuchMethodException {
            List<Class<?>> daoClasses = List.of(
                    HRMCategoryDao.class,
                    HRMDocumentCommentDao.class,
                    HRMDocumentDao.class,
                    HRMDocumentToDemographicDao.class,
                    HRMDocumentToProviderDao.class);

            for (Class<?> daoClass : daoClasses) {
                assertThat(Modifier.isFinal(daoClass.getModifiers())).isFalse();
                assertThat(daoClass.isAnnotationPresent(Repository.class)).isTrue();
                assertThat(AbstractDaoImpl.class.isAssignableFrom(daoClass)).isTrue();
                assertThat(daoClass.getConstructor()).isNotNull();
            }

            assertThat(HRMDocumentToDemographicDao.class
                    .getMethod("findByHrmDocumentId", String.class)
                    .isAnnotationPresent(Deprecated.class)).isTrue();
            assertThat(PatientSearch.class.getEnclosingClass()).isEqualTo(HRMDocumentToProviderDao.class);
        }
    }

    @Nested
    @DisplayName("HRMDocumentDao Contracts")
    class DocumentDaoContractTests {

        @Test
        void shouldAcquirePessimisticWriteLock_whenFindingForUpdate() {
            HRMDocument expected = new HRMDocument();
            when(mockEntityManager.find(HRMDocument.class, 77)).thenReturn(expected);
            when(mockQuery.getResultList()).thenReturn(List.of(77));

            HRMDocumentDao dao = createDocumentDao();
            assertThat(dao.findForUpdate(77)).isSameAs(expected);

            // Only the HRMDocument row is locked, and it is locked before the entity is read. Locking through the
            // entity would join its eager children into one multi-table FOR UPDATE.
            assertThat(capturedQueryStrings).containsExactly("SELECT id FROM HRMDocument WHERE id = :id FOR UPDATE");
            InOrder lockThenRead = inOrder(mockQuery, mockEntityManager);
            lockThenRead.verify(mockQuery).setParameter("id", 77);
            lockThenRead.verify(mockQuery).getResultList();
            lockThenRead.verify(mockEntityManager).find(HRMDocument.class, 77);
        }

        @Test
        void shouldReturnNullWithoutReadingTheEntity_whenNoRowCanBeLocked() {
            HRMDocumentDao dao = createDocumentDao();

            assertThat(dao.findForUpdate(77)).isNull();
            verify(mockEntityManager, never()).find(HRMDocument.class, 77);
        }

        @Test
        void shouldReturnReportFileOrNullAndProbeDatabase_whenCallingRepairMethods() {
            when(mockQuery.getResultList()).thenReturn(List.of("fake-report.xml"));
            when(mockQuery.getSingleResult()).thenReturn("fake-report.xml");

            HRMDocumentDao dao = createDocumentDao();
            assertThat(dao.reportFileForRepair(12)).isEqualTo("fake-report.xml");
            assertThatCode(dao::requireRepairAdmission).doesNotThrowAnyException();

            when(mockQuery.getResultList()).thenReturn(Collections.emptyList());
            when(mockQuery.getSingleResult()).thenThrow(new NoResultException());
            assertThat(dao.reportFileForRepair(999)).isNull();
        }

        @Test
        void shouldRejectSqlInjectionPayloadsWithoutInterpolating_whenQueryingDocuments() {
            when(mockQuery.getSingleResult()).thenReturn(0L);
            HRMDocumentDao dao = createDocumentDao();

            assertThat(dao.query("100", false, true, false, 0, 25, "reportDate", "DESC")).isNotNull();
            assertThat(dao.query("100", false, false, false, 0, 25, "reportDate; DROP TABLE HRMDocument--", "ASC"))
                    .isNotNull();
            assertThat(dao.query("100", false, false, false, 0, 25, "formattedName", "ASC; DROP TABLE HRMDocument"))
                    .isNotNull();
            assertThat(dao.queryForCount(
                    "100", false, false, false, 0, 25, "reportDate; DROP TABLE HRMDocument--", "ASC"))
                    .isZero();

            assertThat(capturedQueryStrings).isNotEmpty();
            assertThat(capturedQueryStrings).allSatisfy(q -> assertThat(q).doesNotContain("DROP TABLE"));
        }

        @Test
        void shouldExecuteLiveListingAndHashLookupsCleanly_whenBackedByEntityManager() {
            HRMDocumentDao dao = createDocumentDao();

            assertThat(dao.findAll(0, 10)).isNotNull().isEmpty();
            assertThat(dao.findById(5)).isNotNull().isEmpty();
            assertThat(dao.findByHash("fake-hash")).isNotNull().isEmpty();
        }
    }

    @Nested
    @DisplayName("HRM Link, Comment & Category DAO Contracts")
    class LinkAndCategoryDaoContractTests {

        @Test
        void shouldKeepTheEarliestPatientLink_whenDocumentIdsHaveDifferentTextSpellings() {
            // MariaDB sorts the stored values "012", "12", "2" in this order.
            // Hibernate maps both spellings of report 12 to the same integer.
            var later = patientLink(12, 30, 503);
            var earlier = patientLink(12, 20, 502);
            var other = patientLink(2, 40, 501);
            when(mockQuery.getResultList()).thenReturn(List.of(later, earlier, other));

            assertThat(createToDemographicDao().findByHrmDocumentIds(List.of(12, 2)))
                    .extracting(HRMDocumentToDemographic::getDemographicNo)
                    .containsExactly(501, 502, 503);
        }

        private HRMDocumentToDemographic patientLink(int report, int linkId, int patient) {
            var link = new HRMDocumentToDemographic();
            link.setHrmDocumentId(report);
            link.setId(linkId);
            link.setDemographicNo(patient);
            return link;
        }

        @Test
        void shouldCountEverySignature_whenTextGroupsMapToTheSameDocumentNumber() {
            // The groups for "012" and "12" both contribute to report 12.
            when(mockQuery.getResultList()).thenReturn(List.of(
                    new Object[]{12, 2L}, new Object[]{12, 1L}, new Object[]{2, 4L}));

            assertThat(createToProviderDao().countSignedByHrmDocumentIds(List.of(12, 2)))
                    .containsEntry(12, 3).containsEntry(2, 4).hasSize(2);
        }

        @Test
        void shouldReturnDeletedCountWithoutEntityManagerRemove_whenDeletingDemographicLinksByDocumentId() {
            when(mockQuery.executeUpdate()).thenReturn(2);

            HRMDocumentToDemographicDao dao = createToDemographicDao();
            int deleted = dao.deleteByHrmDocumentId(55);

            assertThat(deleted).isEqualTo(2);
            verify(mockEntityManager, never()).remove(any());
        }

        @Test
        void shouldFailClosedWithoutQuerying_whenFindHrmIdsForDemographicReceivesNullOrEmptyInputs() {
            HRMDocumentToDemographicDao dao = createToDemographicDao();

            assertThat(dao.findHrmIdsForDemographic(null, List.of(1))).isEmpty();
            assertThat(dao.findHrmIdsForDemographic(10, null)).isEmpty();
            assertThat(dao.findHrmIdsForDemographic(10, List.of())).isEmpty();
            verifyNoInteractions(mockEntityManager);
        }

        @SuppressWarnings("deprecation")
        @Test
        void shouldReturnEmptyListWithoutQuerying_whenEFormIdOrLegacyStringDocumentIdIsInvalid() {
            HRMDocumentToDemographicDao dao = createToDemographicDao();

            assertThat(dao.findHRMDocumentsAttachedToEForm(null)).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("")).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("null")).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("not-an-int")).isEmpty();
            assertThat(dao.findByHrmDocumentId((String) null)).isEmpty();
            assertThat(dao.findByHrmDocumentId("")).isEmpty();
            assertThat(dao.findByHrmDocumentId("not-an-int")).isEmpty();

            verifyNoInteractions(mockEntityManager);
        }

        @Test
        void shouldReturnDeletedCountWithoutEntityManagerRemove_whenDeletingProviderRouting() {
            when(mockQuery.executeUpdate()).thenReturn(1);

            HRMDocumentToProviderDao dao = createToProviderDao();
            assertThat(dao.deleteByHrmDocumentIdAndProviderNo(88, "-1")).isEqualTo(1);
            assertThat(dao.deleteAutomaticRouting(99)).isEqualTo(1);
            verify(mockEntityManager, never()).remove(any());
        }

        @Test
        void shouldExecuteLiveLookupsCleanly_whenQueryingProviderCommentAndCategoryDaos() {
            HRMDocumentToProviderDao providerDao = createToProviderDao();
            assertThat(providerDao.findByHrmDocumentId(10)).isNotNull().isEmpty();
            assertThat(providerDao.findByHrmDocumentIdAndProviderNo(10, "999998")).isNull();
            assertThat(providerDao.findByHrmDocumentIdAndProviderNoList(10, "999998")).isNotNull().isEmpty();
            assertThat(providerDao.findSignedByHrmDocumentId(10)).isNotNull().isEmpty();

            HRMDocumentCommentDao commentDao = createCommentDao();
            assertThat(commentDao.getCommentsForDocument(15)).isNotNull().isEmpty();

            HRMCategoryDao categoryDao = createCategoryDao();
            assertThat(categoryDao.search("RAD")).isNotNull().isEmpty();
        }
    }

    @Nested
    @Tag("spec-fix")
    @DisplayName("Spec-Authorized Fixes (#6928 W2B-D10-07)")
    class SpecAuthorizedFixTests {

        @Test
        void shouldExecutePagedFindForInboxWithAutowiredContext_whenSpringDependenciesProvided() {
            SystemPreferencesDao mockPrefsDao = mock(SystemPreferencesDao.class);
            EntityManagerFactory mockEmf = mock(EntityManagerFactory.class);
            when(mockPrefsDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                    .thenReturn(null);
            registerMock(SystemPreferencesDao.class, mockPrefsDao);

            HRMDocumentToProviderDao dao = createToProviderDao();
            PatientSearch noPatientFilter = null;
            List<HRMDocumentToProvider> rows;
            try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
                ctx.registerBean(EntityManagerFactory.class, () -> mockEmf);
                ctx.registerBean(SystemPreferencesDao.class, () -> mockPrefsDao);
                ctx.refresh();
                ctx.getAutowireCapableBeanFactory().autowireBean(dao);

                rows = dao.findForInbox("%", Collections.emptyList(), noPatientFilter, null, null, 2, 0, true, 0, 20, null, null);
            }

            assertThat(rows).isNotNull().isEmpty();
            verify(mockQuery, atLeastOnce()).setFirstResult(0);
            verify(mockQuery, atLeastOnce()).setMaxResults(20);
        }
    }
}
