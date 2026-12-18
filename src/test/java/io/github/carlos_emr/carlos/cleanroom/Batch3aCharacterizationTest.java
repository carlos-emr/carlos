/**
 * Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
 *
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
 */
package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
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
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
    private List<String> capturedJpql;
    private List<Object> capturedParamValues;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUpEntityManager() {
        mockEntityManager = mock(EntityManager.class);
        mockQuery = mock(TypedQuery.class);
        capturedJpql = new ArrayList<>();
        capturedParamValues = new ArrayList<>();

        when(mockEntityManager.createQuery(anyString())).thenAnswer(inv -> {
            capturedJpql.add(inv.getArgument(0));
            return mockQuery;
        });
        when(mockEntityManager.createQuery(anyString(), any(Class.class))).thenAnswer(inv -> {
            capturedJpql.add(inv.getArgument(0));
            return mockQuery;
        });
        when(mockEntityManager.createNativeQuery(anyString(), any(Class.class))).thenReturn(mockQuery);
        when(mockEntityManager.createNativeQuery(anyString())).thenReturn(mockQuery);

        when(mockQuery.setParameter(anyInt(), any())).thenAnswer(inv -> {
            capturedParamValues.add(inv.getArgument(1));
            return mockQuery;
        });
        when(mockQuery.setParameter(anyString(), any())).thenAnswer(inv -> {
            capturedParamValues.add(inv.getArgument(1));
            return mockQuery;
        });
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
        void shouldAcceptNullEmptyAnd255CodePoints_whenCheckingDescriptionFits() {
            assertThat(HRMDocument.DESCRIPTION_MAX_LENGTH).isEqualTo(255);
            assertThat(HRMDocument.descriptionFits(null)).isTrue();
            assertThat(HRMDocument.descriptionFits("")).isTrue();
            assertThat(HRMDocument.descriptionFits("a".repeat(255))).isTrue();
            assertThat(HRMDocument.descriptionFits("a".repeat(256))).isFalse();

            // 255 supplementary-plane Unicode characters (510 UTF-16 code units, 255 code points)
            String emoji255 = "\uD83D\uDE00".repeat(255);
            String emoji256 = "\uD83D\uDE00".repeat(256);
            assertThat(emoji255.length()).isEqualTo(510);
            assertThat(HRMDocument.descriptionFits(emoji255)).isTrue();
            assertThat(HRMDocument.descriptionFits(emoji256)).isFalse();
        }

        @Test
        void shouldInitializeDefaultsAndComparators_whenConstructingHrmDocument() {
            HRMDocument doc1 = new HRMDocument();
            HRMDocument doc2 = new HRMDocument();

            assertThat(doc1.getDescription()).isEqualTo("");
            assertThat(doc1.getMatchedDemographics()).isNotNull().isEmpty();
            assertThat(doc1.getMatchedProviders()).isNotNull().isEmpty();
            assertThat(doc1.getAccompanyingSubClasses()).isNotNull().isEmpty();

            doc1.setTimeReceived(new Date(1000L));
            doc2.setTimeReceived(new Date(2000L));
            doc1.setReportDate(new Date(3000L));
            doc2.setReportDate(new Date(4000L));
            doc1.setReportType("Cardio Respiratory Report");
            doc2.setReportType("Diagnostic Imaging Report");

            assertThat(HRMDocument.HRM_DATE_COMPARATOR.compare(doc1, doc2)).isNegative();
            assertThat(HRMDocument.REPORT_DATE_COMPARATOR.compare(doc1, doc2)).isNegative();
            assertThat(HRMDocument.HRM_TYPE_COMPARATOR.compare(doc1, doc2)).isNegative();
        }

        @Test
        void shouldPreserveDefaultFieldValues_whenConstructingSiblingEntities() {
            HRMDocumentComment comment = new HRMDocumentComment();
            assertThat(comment.isDeleted()).isFalse();

            HRMDocumentToProvider providerLink = new HRMDocumentToProvider();
            assertThat(providerLink.getSignedOff()).isEqualTo(0);
            assertThat(providerLink.getViewed()).isEqualTo(0);
            assertThat(providerLink.getMrpDemographicNo()).isNull();

            HRMDocumentSubClass subClass = new HRMDocumentSubClass();
            assertThat(subClass.isActive()).isFalse();
            subClass.setActive(true);
            assertThat(subClass.isActive()).isTrue();

            HRMCategory category = new HRMCategory();
            category.setCategoryName("Radiology");
            category.setSubClassNameMnemonic("RAD:CXR");
            category.setSendingFacilityId("FAC1");
            assertThat(category.getCategoryName()).isEqualTo("Radiology");
            assertThat(category.getSubClassNameMnemonic()).isEqualTo("RAD:CXR");
            assertThat(category.getSendingFacilityId()).isEqualTo("FAC1");

            HRMDocumentToDemographic demoLink = new HRMDocumentToDemographic();
            demoLink.setDemographicNo(42);
            demoLink.setHrmDocumentId(100);
            assertThat(demoLink.getDemographicNo()).isEqualTo(42);
            assertThat(demoLink.getHrmDocumentId()).isEqualTo(100);
        }
    }

    @Nested
    @DisplayName("HRMDocumentDao Contracts")
    class DocumentDaoContractTests {

        @Test
        void shouldAcquirePessimisticWriteLock_whenFindingForUpdate() {
            HRMDocument expected = new HRMDocument();
            when(mockEntityManager.find(HRMDocument.class, 77, LockModeType.PESSIMISTIC_WRITE))
                    .thenReturn(expected);

            HRMDocumentDao dao = createDocumentDao();
            assertThat(dao.findForUpdate(77)).isSameAs(expected);
            verify(mockEntityManager).find(HRMDocument.class, 77, LockModeType.PESSIMISTIC_WRITE);
        }

        @Test
        void shouldBypassCacheAndSetTimeout_whenExecutingRepairAdmissionAndFileQueries() {
            when(mockQuery.getResultList()).thenReturn(List.of("fake-report.xml"));

            HRMDocumentDao dao = createDocumentDao();
            String reportFile = dao.reportFileForRepair(12);
            dao.requireRepairAdmission();

            assertThat(reportFile).isEqualTo("fake-report.xml");
            verify(mockQuery, atLeast(2)).setHint("org.hibernate.cacheable", false);
            verify(mockQuery, atLeast(2)).setHint("jakarta.persistence.query.timeout", 3000);
        }

        @Test
        void shouldReturnNull_whenReportFileForRepairFindsNoRow() {
            when(mockQuery.getResultList()).thenReturn(Collections.emptyList());

            HRMDocumentDao dao = createDocumentDao();
            assertThat(dao.reportFileForRepair(999)).isNull();
        }

        @Test
        void shouldApplyAllowlistedOrderByAndRejectInjection_whenQueryingDocuments() {
            HRMDocumentDao dao = createDocumentDao();

            dao.query("100", false, true, false, 0, 25, "reportDate", "DESC");
            dao.query("100", false, false, false, 0, 25, "reportDate; DROP TABLE HRMDocument--", "ASC");
            dao.query("100", false, false, false, 0, 25, "formattedName", "ASC; DROP TABLE HRMDocument");

            assertThat(capturedJpql).hasSize(3);
            assertThat(capturedJpql.get(0)).containsIgnoringCase("ORDER BY").contains("reportDate").contains("DESC");
            assertThat(capturedJpql.get(1)).doesNotContainIgnoringCase("ORDER BY").doesNotContain("DROP TABLE");
            assertThat(capturedJpql.get(2)).doesNotContainIgnoringCase("ORDER BY").doesNotContain("DROP TABLE");
        }

        @SuppressWarnings("unchecked")
        @Test
        void shouldFallbackToDocumentIds_whenParentReportHashLookupReturnsSingleNull() {
            TypedQuery<Object> firstQuery = mock(TypedQuery.class);
            TypedQuery<Object> secondQuery = mock(TypedQuery.class);
            when(firstQuery.setParameter(anyInt(), any())).thenReturn(firstQuery);
            when(firstQuery.setParameter(anyString(), any())).thenReturn(firstQuery);
            when(secondQuery.setParameter(anyInt(), any())).thenReturn(secondQuery);
            when(secondQuery.setParameter(anyString(), any())).thenReturn(secondQuery);
            when(firstQuery.getResultList()).thenReturn(Collections.singletonList(null));
            when(secondQuery.getResultList()).thenReturn(List.of(10, 20));
            when(mockEntityManager.createQuery(anyString())).thenReturn(firstQuery, secondQuery);
            when(mockEntityManager.createQuery(anyString(), any(Class.class))).thenReturn(firstQuery, secondQuery);

            HRMDocumentDao dao = createDocumentDao();
            assertThat(dao.findAllWithSameNoDemographicInfoHash("abc123")).containsExactly(10, 20);
        }
    }

    @Nested
    @DisplayName("HRMDocumentToDemographicDao & HRMDocumentToProviderDao Bulk Delete and Guard Contracts")
    class LinkDaoContractTests {

        @Test
        void shouldExecuteBulkJpqlDelete_whenDeletingDemographicLinksByDocumentId() {
            when(mockQuery.executeUpdate()).thenReturn(2);

            HRMDocumentToDemographicDao dao = createToDemographicDao();
            int deleted = dao.deleteByHrmDocumentId(55);

            assertThat(deleted).isEqualTo(2);
            assertThat(capturedJpql).hasSize(1);
            assertThat(capturedJpql.get(0).toLowerCase()).startsWith("delete from");
            verify(mockEntityManager, never()).remove(any());
        }

        @Test
        void shouldFailClosedWithoutQuerying_whenFindHrmIdsForDemographicReceivesNullOrEmptyInputs() {
            HRMDocumentToDemographicDao dao = createToDemographicDao();

            assertThat(dao.findHrmIdsForDemographic(null, List.of(1))).isEmpty();
            assertThat(dao.findHrmIdsForDemographic(10, null)).isEmpty();
            assertThat(dao.findHrmIdsForDemographic(10, List.of())).isEmpty();
            assertThat(capturedJpql).isEmpty();
        }

        @Test
        void shouldReturnEmptyListWithoutQuerying_whenEFormIdIsInvalid() {
            HRMDocumentToDemographicDao dao = createToDemographicDao();

            assertThat(dao.findHRMDocumentsAttachedToEForm(null)).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("")).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("null")).isEmpty();
            assertThat(dao.findHRMDocumentsAttachedToEForm("not-an-int")).isEmpty();

            assertThat(capturedJpql).isEmpty();
        }

        @Test
        void shouldExecuteBulkJpqlDelete_whenDeletingProviderRoutingOrAutomaticMrpRouting() {
            when(mockQuery.executeUpdate()).thenReturn(1);

            HRMDocumentToProviderDao dao = createToProviderDao();
            assertThat(dao.deleteByHrmDocumentIdAndProviderNo(88, "-1")).isEqualTo(1);
            assertThat(dao.deleteAutomaticRouting(99)).isEqualTo(1);

            assertThat(capturedJpql).hasSize(2);
            assertThat(capturedJpql.get(0).toLowerCase()).startsWith("delete from");
            assertThat(capturedJpql.get(1).toLowerCase())
                    .startsWith("delete from")
                    .contains("mrpdemographicno is not null");
            verify(mockEntityManager, never()).remove(any());
        }

        @Test
        void shouldNormalizePatientSearchFields_whenCreatingPatientSearch() {
            assertThat(PatientSearch.from(null, "  ", "")).isNull();
            PatientSearch search = PatientSearch.from(" FAKE-Jane ", null, " 0000000000 ");
            assertThat(search).isNotNull();
            assertThat(search.firstName()).isEqualTo("FAKE-Jane");
            assertThat(search.lastName()).isNull();
            assertThat(search.hin()).isEqualTo("0000000000");
        }

        @Test
        void shouldSoftDeleteCommentAndSearchCategory_whenCallingCommentAndCategoryDaos() {
            HRMDocumentComment comment = new HRMDocumentComment();
            when(mockEntityManager.find(HRMDocumentComment.class, 15)).thenReturn(comment);
            when(mockEntityManager.find(HRMDocumentComment.class, 16)).thenReturn(null);

            HRMDocumentCommentDao commentDao = createCommentDao();
            commentDao.deleteComment(15);
            commentDao.deleteComment(16);

            assertThat(comment.isDeleted()).isTrue();
            verify(mockEntityManager).merge(comment);

            HRMCategoryDao categoryDao = createCategoryDao();
            categoryDao.search("RAD");
            assertThat(capturedParamValues).contains("RAD%");
        }
    }

    @Nested
    @Tag("spec-fix")
    @DisplayName("Spec-Authorized Fixes (#6928 W2B-D10-07)")
    class SpecAuthorizedFixTests {

        @Test
        void shouldAppendDeterministicOrderBy_whenFindForInboxIsPaged() {
            SystemPreferencesDao mockPrefsDao = mock(SystemPreferencesDao.class);
            when(mockPrefsDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                    .thenReturn(null);
            registerMock(SystemPreferencesDao.class, mockPrefsDao);

            HRMDocumentToProviderDao dao = createToProviderDao();
            try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext()) {
                ctx.registerBean(SystemPreferencesDao.class, () -> mockPrefsDao);
                ctx.refresh();
                ctx.getAutowireCapableBeanFactory().autowireBean(dao);

                dao.findForInbox("%", Collections.emptyList(), null, null, null, 2, 0, true, 0, 20, null);
            }

            assertThat(capturedJpql).isNotEmpty();
            assertThat(capturedJpql.get(0))
                    .as("Spec-Authorized Fix #6928 (W2B-D10-07): paged findForInbox must declare deterministic ORDER BY")
                    .containsIgnoringCase("ORDER BY");
        }
    }
}
