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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Clean-room BDD unit tests for Batch 3a HRM DAOs and fresh CARLOS MVC subclass repositories.
 *
 * @since 2026-12-18
 */
@Tag("unit")
class HrmDataLayerUnitTest extends CarlosUnitTestBase {

    private EntityManager em;
    private TypedQuery<Object> query;
    private List<String> jpqlLog;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUpMocks() {
        em = mock(EntityManager.class);
        query = mock(TypedQuery.class);
        jpqlLog = new ArrayList<>();

        when(em.createQuery(anyString())).thenAnswer(inv -> {
            jpqlLog.add(inv.getArgument(0));
            return query;
        });
        when(em.createQuery(anyString(), any(Class.class))).thenAnswer(inv -> {
            jpqlLog.add(inv.getArgument(0));
            return query;
        });
        when(query.setParameter(anyString(), any())).thenReturn(query);
        when(query.setFirstResult(anyInt())).thenReturn(query);
        when(query.setMaxResults(anyInt())).thenReturn(query);
        when(query.getResultList()).thenReturn(Collections.emptyList());
    }

    @Test
    void shouldUseExistsDeduplicationAndRootFilter_whenQueryingDocumentsAndCounts() {
        when(query.getSingleResult()).thenReturn(4L);

        HRMDocumentDao dao = new HRMDocumentDao() {
            {
                this.entityManager = em;
            }
        };

        dao.query("999", false, true, true, 10, 20, "sourceFacility", "asc");
        long count = dao.queryForCount("999", false, true, true, 10, 20, "sourceFacility", "asc");

        assertThat(count).isEqualTo(4L);
        assertThat(jpqlLog).hasSize(2);
        assertThat(jpqlLog.get(0))
                .contains("x.parentReport IS NULL OR x.parentReport <= 0")
                .contains("EXISTS (SELECT 1 FROM HRMDocumentToProvider")
                .contains("p.signedOff = 0")
                .contains("NOT EXISTS (SELECT 1 FROM HRMDocumentToDemographic")
                .contains("ORDER BY x.sourceFacility ASC, x.id ASC");
        assertThat(jpqlLog.get(1))
                .contains("COUNT(DISTINCT x.id)")
                .doesNotContain("ORDER BY");
    }

    @Test
    void shouldDeduplicateAnyProviderAndUseReceivedDatePreference_whenFindingForInbox() {
        SystemPreferences pref = new SystemPreferences();
        pref.setValue("receivedCreated");
        SystemPreferencesDao prefsDao = mock(SystemPreferencesDao.class);
        when(prefsDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType))
                .thenReturn(pref);

        registerMock(SystemPreferencesDao.class, prefsDao);

        HRMDocumentToProviderDao dao = new HRMDocumentToProviderDao() {
            {
                this.entityManager = em;
            }
        };

        PatientSearch search = PatientSearch.from("Jane", "Doe", "123456");
        dao.findForInbox("%", List.of(10, 20), search, new Date(), new Date(), 0, 0, true, 1, 25, new Date());

        assertThat(jpqlLog).hasSize(1);
        assertThat(jpqlLog.get(0))
                .contains("SELECT MAX(p2.id) FROM HRMDocumentToProvider p2")
                .contains("p.signedOff = :signedOff")
                .contains("ORDER BY d.timeReceived DESC, d.id DESC, p.id DESC")
                .contains("LOWER(dem.firstName) LIKE LOWER(:patientFirstName)")
                .contains("LOWER(dem.alias) LIKE LOWER(:patientFirstName)");
    }

    @Test
    void shouldQueryActiveSubClassesAndBulkDeactivate_inReportSubClassAssignmentRepository() {
        when(query.executeUpdate()).thenReturn(3);
        HrmReportSubClassAssignmentRepository repo = new HrmReportSubClassAssignmentRepository() {
            {
                this.entityManager = em;
            }
        };

        List<HRMDocumentSubClass> all = repo.findByDocumentId(10);
        List<HRMDocumentSubClass> active = repo.findActiveByDocumentId(10);
        boolean deactivated = repo.deactivateAllForDocument(10);

        assertThat(all).isEmpty();
        assertThat(active).isEmpty();
        assertThat(deactivated).isTrue();
        assertThat(jpqlLog).hasSize(3);
        assertThat(jpqlLog.get(0)).contains("HRMDocumentSubClass").contains("ORDER BY s.id ASC");
        assertThat(jpqlLog.get(1)).contains("s.isActive = true");
        assertThat(jpqlLog.get(2)).startsWith("UPDATE HRMDocumentSubClass s SET s.isActive = false");
    }

    @Test
    void shouldFallbackToFacilityAgnosticRule_whenExactFacilityRuleMissing() {
        HrmFacilitySubClassRule wildcardRule = new HrmFacilitySubClassRule();
        wildcardRule.setClassName("Medical Records Report");
        wildcardRule.setSubClassName("Discharge Summary");
        wildcardRule.setSendingFacilityId("*");
        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("Hospital");
        wildcardRule.setHrmCategory(cat);

        when(query.getResultList()).thenReturn(Collections.emptyList(), List.of(wildcardRule));

        HrmFacilitySubClassRuleRepository repo = new HrmFacilitySubClassRuleRepository() {
            {
                this.entityManager = em;
            }
        };

        HrmFacilitySubClassRule matched = repo.findApplicableRule(
                "Medical Records Report", "Discharge Summary", "FAC_99", null);

        assertThat(matched).isSameAs(wildcardRule);
        assertThat(matched.getHrmCategory().getCategoryName()).isEqualTo("Hospital");
        assertThat(jpqlLog).hasSize(2);
        assertThat(jpqlLog.get(0)).contains("r.sendingFacilityId = :facility");
        assertThat(jpqlLog.get(1)).contains("r.sendingFacilityId = '*'");
    }

    @Test
    void shouldReturnParentAndChildrenOrdered_whenFindingDocumentsWithRelationship() {
        HRMDocument child = new HRMDocument();
        child.setId(22);
        child.setParentReport(10);
        when(em.find(HRMDocument.class, 22)).thenReturn(child);

        HRMDocumentDao dao = new HRMDocumentDao() {
            {
                this.entityManager = em;
            }
        };

        dao.findAllDocumentsWithRelationship(22);
        assertThat(jpqlLog).hasSize(1);
        assertThat(jpqlLog.get(0)).contains("WHERE x.id = :rootId OR x.parentReport = :rootId ORDER BY x.id ASC");
    }
}
