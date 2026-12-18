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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Clean-room JPA integration tests for the Batch 3a HRM data layer (entities, DAOs,
 * Hibernate 7 bulk deletes under {@code findForUpdate}, and {@code #6928} inbox paging).
 *
 * @since 2026-12-18
 */
@DisplayName("HRM Data Layer Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class HrmDataLayerIntegrationTest extends CarlosTestBase {

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private HRMDocumentDao documentDao;

    @Autowired
    private HRMCategoryDao categoryDao;

    @Autowired
    private HRMDocumentCommentDao commentDao;

    @Autowired
    private HRMDocumentToDemographicDao toDemographicDao;

    @Autowired
    private HRMDocumentToProviderDao toProviderDao;

    @Autowired
    private HrmDocumentSubClassDao documentSubClassDao;

    @Autowired
    private HrmSubClassMappingDao subClassMappingDao;

    @Test
    void shouldSupportRepairQueriesParentChildRelationshipsAndAllowlistedSorting() {
        HRMDocument parent = new HRMDocument();
        parent.setReportFile("root-report.xml");
        parent.setReportHash("hash-root");
        parent.setReportLessDemographicInfoHash("nodemo-hash");
        parent.setFormattedName("Alpha, Alice");
        parent.setReportDate(Date.from(Instant.parse("2026-05-01T00:00:00Z")));
        parent.setTimeReceived(Date.from(Instant.parse("2026-05-01T01:00:00Z")));
        documentDao.persist(parent);

        HRMDocument child = new HRMDocument();
        child.setReportFile("child-report.xml");
        child.setReportHash("hash-child");
        child.setReportLessDemographicInfoHash("nodemo-hash");
        child.setParentReport(parent.getId());
        child.setFormattedName("Alpha, Alice");
        child.setReportDate(Date.from(Instant.parse("2026-05-02T00:00:00Z")));
        child.setTimeReceived(Date.from(Instant.parse("2026-05-02T01:00:00Z")));
        documentDao.persist(child);

        HRMDocumentToProvider link = new HRMDocumentToProvider();
        link.setHrmDocumentId(parent.getId());
        link.setProviderNo("777001");
        link.setSignedOff(0);
        toProviderDao.persist(link);
        entityManager.flush();
        entityManager.clear();

        documentDao.requireRepairAdmission();
        assertThat(documentDao.reportFileForRepair(parent.getId())).isEqualTo("root-report.xml");
        assertThat(documentDao.findByHash("hash-root")).containsExactly(parent.getId());
        assertThat(documentDao.getAllChildrenOf(parent.getId()))
                .extracting(HRMDocument::getId)
                .containsExactly(child.getId());
        assertThat(documentDao.findAllDocumentsWithRelationship(child.getId()))
                .extracting(HRMDocument::getId)
                .containsExactly(parent.getId(), child.getId());

        List<HRMDocument> queried = documentDao.query("777001", false, true, true, 0, 10, "reportDate", "DESC");
        assertThat(queried).extracting(HRMDocument::getId).containsExactly(parent.getId());
        assertThat(documentDao.queryForCount("777001", false, true, true, 0, 10, "reportDate", "DESC"))
                .isEqualTo(1L);
        assertThat(documentDao.query("777001", false, false, false, 0, 10, "bad; DROP TABLE HRMDocument", "ASC"))
                .extracting(HRMDocument::getId)
                .containsExactly(parent.getId());
    }

    @Test
    void shouldExecuteBulkDeletesSafelyUnderFindForUpdateAndProtectManualMrpRows() {
        HRMDocument doc = new HRMDocument();
        doc.setReportFile("bulk-test.xml");
        documentDao.persist(doc);

        HRMDocumentToDemographic demoLink = new HRMDocumentToDemographic();
        demoLink.setHrmDocumentId(doc.getId());
        demoLink.setDemographicNo(5001);
        demoLink.setTimeAssigned(new Date());
        toDemographicDao.persist(demoLink);

        HRMDocumentToProvider autoMrp = new HRMDocumentToProvider();
        autoMrp.setHrmDocumentId(doc.getId());
        autoMrp.setProviderNo("888001");
        autoMrp.setMrpDemographicNo(5001);
        toProviderDao.persist(autoMrp);

        HRMDocumentToProvider manual = new HRMDocumentToProvider();
        manual.setHrmDocumentId(doc.getId());
        manual.setProviderNo("888002");
        manual.setMrpDemographicNo(null);
        toProviderDao.persist(manual);

        entityManager.flush();
        entityManager.clear();

        HRMDocument locked = documentDao.findForUpdate(doc.getId());
        assertThat(locked.getMatchedDemographics()).hasSize(1);
        assertThat(locked.getMatchedProviders()).hasSize(2);

        assertThat(toDemographicDao.findHrmIdsForDemographic(5001, List.of(doc.getId())))
                .containsExactly(doc.getId());
        assertThat(toDemographicDao.deleteByHrmDocumentId(doc.getId())).isEqualTo(1);
        assertThat(toProviderDao.deleteAutomaticRouting(manual.getId())).isZero();
        assertThat(toProviderDao.deleteAutomaticRouting(autoMrp.getId())).isEqualTo(1);
        assertThat(toProviderDao.deleteByHrmDocumentIdAndProviderNo(doc.getId(), "888002")).isEqualTo(1);
        entityManager.flush();
    }

    @Test
    void shouldDeduplicateAnyProviderAndOrderDeterministicallyAcrossInboxPages() {
        Date t1 = Date.from(Instant.parse("2026-06-01T00:00:00Z"));
        Date t2 = Date.from(Instant.parse("2026-06-02T00:00:00Z"));
        Date t3 = Date.from(Instant.parse("2026-06-03T00:00:00Z"));

        HRMDocument d1 = persistDocWithDate("p1.xml", t1);
        HRMDocument d2 = persistDocWithDate("p2.xml", t2);
        HRMDocument d3 = persistDocWithDate("p3.xml", t3);

        // Route d2 to two distinct providers so ANY_PROVIDER ("%") must deduplicate it to one canonical row
        persistRoute(d1.getId(), "900001", 0, 0);
        persistRoute(d2.getId(), "900001", 0, 0);
        persistRoute(d2.getId(), "900002", 0, 0);
        persistRoute(d3.getId(), "900002", 0, 0);
        entityManager.flush();

        List<HRMDocumentToProvider> page0 = toProviderDao.findForInbox(
                "%", null, null, t3, t1, 2, 0, true, 0, 2, null);
        List<HRMDocumentToProvider> page1 = toProviderDao.findForInbox(
                "%", null, null, t3, t1, 2, 0, true, 1, 2, null);

        assertThat(page0).hasSize(2);
        assertThat(page1).hasSize(1);
        assertThat(page0).extracting(HRMDocumentToProvider::getHrmDocumentId)
                .containsExactly(d3.getId(), d2.getId());
        assertThat(page1).extracting(HRMDocumentToProvider::getHrmDocumentId)
                .containsExactly(d1.getId());

        Set<Integer> allDocIds = List.of(page0, page1).stream()
                .flatMap(List::stream)
                .map(HRMDocumentToProvider::getHrmDocumentId)
                .collect(Collectors.toSet());
        assertThat(allDocIds).containsExactlyInAnyOrder(d1.getId(), d2.getId(), d3.getId());
    }

    @Test
    void shouldPersistAndQuerySubClassMappingsCommentsAndCategories() {
        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("Diagnostic Imaging");
        cat.setSubClassNameMnemonic("DI:XR");
        cat.setSendingFacilityId("FAC-A");
        categoryDao.persist(cat);

        HrmSubClassMapping generic = new HrmSubClassMapping();
        generic.setClassName("Medical Records Report");
        generic.setSubClassName("XR Chest");
        generic.setSubClassMnemonic("DI:XR");
        generic.setSendingFacilityId("FAC-GENERIC");
        generic.setHrmCategory(cat);
        subClassMappingDao.persist(generic);

        HrmSubClassMapping exact = new HrmSubClassMapping();
        exact.setClassName("Medical Records Report");
        exact.setSubClassName("XR Chest");
        exact.setSubClassMnemonic("DI:XR");
        exact.setSendingFacilityId("FAC-A");
        exact.setHrmCategory(cat);
        subClassMappingDao.persist(exact);

        HRMDocument doc = persistDocWithDate("sub.xml", new Date());
        HRMDocumentSubClass sub1 = new HRMDocumentSubClass();
        sub1.setHrmDocumentId(doc.getId());
        sub1.setSubClass("XR Chest");
        sub1.setActive(true);
        documentSubClassDao.persist(sub1);

        HRMDocumentComment c1 = new HRMDocumentComment();
        c1.setHrmDocumentId(doc.getId());
        c1.setProviderNo("900001");
        c1.setComment("Reviewed");
        c1.setCommentTime(new Date());
        commentDao.persist(c1);
        entityManager.flush();

        assertThat(categoryDao.findBySubClassNameMnemonic("FAC-A", "DI:XR")).isNotNull();
        assertThat(categoryDao.search("Diag")).extracting(HRMCategory::getId).contains(cat.getId());

        assertThat(subClassMappingDao.findExact("Medical Records Report", "XR Chest", "DI:XR", "FAC-A"))
                .extracting(HrmSubClassMapping::getId).isEqualTo(exact.getId());
        assertThat(subClassMappingDao.findApplicable("Medical Records Report", "XR Chest", "DI:XR", "FAC-UNKNOWN"))
                .extracting(HrmSubClassMapping::getId).isEqualTo(generic.getId());

        assertThat(documentSubClassDao.findActiveByHrmDocumentId(doc.getId())).hasSize(1);
        assertThat(documentSubClassDao.deactivateAllForDocument(doc.getId())).isTrue();
        entityManager.clear();
        assertThat(documentSubClassDao.findActiveByHrmDocumentId(doc.getId())).isEmpty();

        assertThat(commentDao.getCommentsForDocument(doc.getId())).hasSize(1);
        commentDao.deleteComment(c1.getId());
        entityManager.flush();
        assertThat(commentDao.getCommentsForDocument(doc.getId())).isEmpty();
    }

    private HRMDocument persistDocWithDate(String file, Date reportDate) {
        HRMDocument doc = new HRMDocument();
        doc.setReportFile(file);
        doc.setReportDate(reportDate);
        doc.setTimeReceived(reportDate);
        documentDao.persist(doc);
        return doc;
    }

    private void persistRoute(Integer docId, String providerNo, int viewed, int signedOff) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(docId);
        route.setProviderNo(providerNo);
        route.setViewed(viewed);
        route.setSignedOff(signedOff);
        toProviderDao.persist(route);
    }
}
