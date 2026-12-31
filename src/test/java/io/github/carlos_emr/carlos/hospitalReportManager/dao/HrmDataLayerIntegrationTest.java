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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.PatientSearch;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests verifying Batch 3a HRM JPA entities, repositories, pessimistic locking
 * with bulk deletes, DataTables allowlist filtering, and {@code ANY_PROVIDER} inbox paging
 * deduplication (#6928 / W2B-D10-07).
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("dao")
@Tag("hrm")
@Transactional
@DisplayName("HRM Data Layer integration tests")
class HrmDataLayerIntegrationTest extends CarlosTestBase {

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
    private HrmReportSubClassAssignmentRepository reportSubClassRepository;

    @Autowired
    private HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository;

    @Test
    void shouldFilterRootDocumentsWithoutDuplicationAndRejectUnsafeSort_whenQueryingInbox() {
        HRMDocument rootNullParent = persistDocument("FAKE-FAC-A", "fake-a.xml", new Date(10_000L), null);
        HRMDocument rootZeroParent = persistDocument("FAKE-FAC-B", "fake-b.xml", new Date(20_000L), 0);
        HRMDocument childVersion = persistDocument("FAKE-FAC-A", "fake-child.xml", new Date(30_000L), rootNullParent.getId());

        // Multiple provider routes on rootNullParent must NOT duplicate it in query() or queryForCount()
        persistProviderRoute(rootNullParent.getId(), "999001", 0, null);
        persistProviderRoute(rootNullParent.getId(), "999002", 0, null);
        persistProviderRoute(rootZeroParent.getId(), "-1", 0, null);
        persistProviderRoute(childVersion.getId(), "999001", 0, null);
        entityManager.flush();

        long allRootCount = hrmDocumentDao.queryForCount(null, false, false, false, 0, 50, "reportDate", "DESC");
        List<HRMDocument> allRoots = hrmDocumentDao.query(null, false, false, false, 0, 50, "reportDate", "DESC");
        assertThat(allRootCount).isEqualTo(2L);
        assertThat(allRoots).extracting(HRMDocument::getId)
                .containsExactly(rootZeroParent.getId(), rootNullParent.getId());

        List<HRMDocument> unclaimed = hrmDocumentDao.query(null, true, true, false, 0, 50, "sourceFacility", "ASC");
        assertThat(unclaimed).extracting(HRMDocument::getId).containsExactly(rootZeroParent.getId());

        // Disallowed sort key must not throw or interpolate
        List<HRMDocument> safeFallback = hrmDocumentDao.query(
                "999001", false, true, true, 0, 50, "reportDate; DROP TABLE HRMDocument--", "DESC");
        assertThat(safeFallback).extracting(HRMDocument::getId).containsExactly(rootNullParent.getId());
    }

    @Test
    void shouldLoadOnlyDisplaySubclasses_whenReadingADetachedReport() {
        HRMDocument doc = persistDocument("FAKE-A", "event.xml", new Date(), null);
        persistNotification(doc.getId());
        entityManager.flush();
        entityManager.clear();

        HRMDocument metadata = hrmDocumentDao.find(doc.getId());
        assertThat(Hibernate.isInitialized(metadata.getAccompanyingSubClasses())).isFalse();
        assertThat(Hibernate.isInitialized(metadata.getMatchedDemographics())).isFalse();
        assertThat(Hibernate.isInitialized(metadata.getMatchedProviders())).isFalse();

        HRMDocument displayed = hrmDocumentDao.findById(doc.getId()).getFirst();
        entityManager.clear();
        assertThat(HrmENotificationClassifier.classify(displayed, true).eventType())
                .isEqualTo(HrmENotificationClassifier.EventType.ADMISSION);
        assertThat(Hibernate.isInitialized(displayed.getMatchedDemographics())).isFalse();
        assertThat(Hibernate.isInitialized(displayed.getMatchedProviders())).isFalse();
    }

    @Test
    void shouldFetchAllDetachedInboxLinksInFourStatements_whenPagingAcrossMultipleRoutes() {
        persistDocument("FAKE-A", "first.xml", new Date(100_000L), null);
        HRMDocument linked = persistDocument("FAKE-B", "linked.xml", new Date(300_000L), null);
        HRMDocument empty = persistDocument("FAKE-C", "empty.xml", new Date(200_000L), null);
        persistDemographicLink(linked.getId(), 501);
        persistDemographicLink(linked.getId(), 502);
        persistProviderRoute(linked.getId(), "999001", 0, null);
        persistProviderRoute(linked.getId(), "999002", 0, null);
        persistNotification(linked.getId());
        entityManager.flush();
        entityManager.clear();

        var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            var page = hrmDocumentDao.query(null, false, false, false, 1, 2, "reportDate", "ASC");
            entityManager.clear();
            assertThat(page).extracting(HRMDocument::getId).containsExactly(empty.getId(), linked.getId());
            assertThat(page.getLast().getMatchedDemographics()).extracting(HRMDocumentToDemographic::getDemographicNo)
                    .containsExactlyInAnyOrder(501, 502);
            assertThat(page.getLast().getMatchedProviders()).extracting(HRMDocumentToProvider::getProviderNo)
                    .containsExactlyInAnyOrder("999001", "999002");
            assertThat(HrmENotificationClassifier.classify(page.getLast(), true).eNotification()).isTrue();
            assertThat(page.getFirst().getAccompanyingSubClasses()).isEmpty();
            assertThat(page.getFirst().getMatchedDemographics()).isEmpty();
            assertThat(page.getFirst().getMatchedProviders()).isEmpty();
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(4);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    private void persistNotification(Integer documentId) {
        HRMDocumentSubClass event = new HRMDocumentSubClass();
        event.setHrmDocumentId(documentId);
        event.setSubClass("ADT^A01");
        entityManager.persist(event);
    }

    @Test
    void shouldListAReportForReview_whenOnlyItsNewVersionIsUnsigned() {
        HRMDocument original = persistDocument("FAKE-FAC-C", "fake-original.xml", new Date(10_000L), null);
        HRMDocument amended = persistDocument("FAKE-FAC-C", "fake-amended.xml", new Date(20_000L), original.getId());
        HRMDocument reviewed = persistDocument("FAKE-FAC-D", "fake-reviewed.xml", new Date(30_000L), null);
        persistProviderRoute(original.getId(), "999301", 1, null);
        persistProviderRoute(amended.getId(), "999301", 0, null);
        persistProviderRoute(reviewed.getId(), "999301", 1, null);
        entityManager.flush();

        assertThat(hrmDocumentDao.query("999301", false, true, false, 0, 50, "reportDate", "DESC"))
                .extracting(HRMDocument::getId).containsExactly(original.getId());
        assertThat(hrmDocumentDao.queryForCount("999301", false, true, false, 0, 50, "reportDate", "DESC"))
                .isEqualTo(1L);
    }

    @Test
    void shouldExecuteBulkDeletesWithoutTransientPropertyError_whileHoldingPessimisticWriteLock() {
        HRMDocument doc = persistDocument("FAKE-FAC-LOCK", "fake-lock.xml", new Date(50_000L), null);
        persistDemographicLink(doc.getId(), 501);
        HRMDocumentToProvider manualRoute = persistProviderRoute(doc.getId(), "999100", 0, null);
        HRMDocumentToProvider autoRoute = persistProviderRoute(doc.getId(), "999101", 0, 501);
        entityManager.flush();
        entityManager.clear();

        HRMDocument locked = hrmDocumentDao.findForUpdate(doc.getId());
        assertThat(locked).isNotNull();
        assertThat(locked.getMatchedDemographics()).hasSize(1);
        assertThat(locked.getMatchedProviders()).hasSize(2);

        assertThat(hrmDocumentToDemographicDao.deleteByHrmDocumentId(doc.getId())).isEqualTo(1);
        // deleteAutomaticRouting deletes ONLY rows with non-null mrpDemographicNo
        assertThat(hrmDocumentToProviderDao.deleteAutomaticRouting(manualRoute.getId())).isZero();
        assertThat(hrmDocumentToProviderDao.deleteAutomaticRouting(autoRoute.getId())).isEqualTo(1);
        assertThat(hrmDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(doc.getId(), "999100")).isEqualTo(1);

        assertThatCode(() -> entityManager.flush()).doesNotThrowAnyException();
        assertThat(hrmDocumentToDemographicDao.findByHrmDocumentId(doc.getId())).isEmpty();
        assertThat(hrmDocumentToProviderDao.findByHrmDocumentId(doc.getId())).isEmpty();
    }

    @Test
    void shouldDeduplicateDocumentsAcrossPagesWithoutTruncation_whenSearchingAnyProviderInbox() {
        HRMDocument docOld = persistDocument("FAKE-FAC", "old.xml", new Date(100_000L), null);
        HRMDocument docMid = persistDocument("FAKE-FAC", "mid.xml", new Date(200_000L), null);
        HRMDocument docNew = persistDocument("FAKE-FAC", "new.xml", new Date(300_000L), null);

        // Give each document 3 unsigned provider routing rows
        for (HRMDocument doc : List.of(docOld, docMid, docNew)) {
            persistProviderRoute(doc.getId(), "999001", 0, null);
            persistProviderRoute(doc.getId(), "999002", 0, null);
            persistProviderRoute(doc.getId(), "999003", 0, null);
        }
        entityManager.flush();

        // Page size 2 across 3 distinct documents -> page 0 has 2 unique docs, page 1 has 1 unique doc
        List<HRMDocumentToProvider> page0 = hrmDocumentToProviderDao.findForInbox(
                "%", List.of(), null, null, null, 2, 0, true, 0, 2, null, null);
        List<HRMDocumentToProvider> page1 = hrmDocumentToProviderDao.findForInbox(
                "%", List.of(), null, null, null, 2, 0, true, 1, 2, null, null);

        assertThat(page0).hasSize(2);
        assertThat(page1).hasSize(1);
        assertThat(page0).extracting(HRMDocumentToProvider::getHrmDocumentId)
                .containsExactly(docNew.getId(), docMid.getId());
        assertThat(page1).extracting(HRMDocumentToProvider::getHrmDocumentId)
                .containsExactly(docOld.getId());

        Set<Integer> combinedDocIds = List.of(page0, page1).stream()
                .flatMap(List::stream)
                .map(HRMDocumentToProvider::getHrmDocumentId)
                .collect(Collectors.toSet());
        assertThat(combinedDocIds).containsExactlyInAnyOrder(docOld.getId(), docMid.getId(), docNew.getId());
    }

    @Test
    void shouldMatchPatientAliasAndHin_whenFindingInboxWithPatientSearch() {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKEFirst");
        patient.setLastName("FAKELast");
        patient.setAlias("PreferredNick");
        patient.setHin("9876543210");
        patient.setSex("F");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        entityManager.persist(patient);

        HRMDocument doc = persistDocument("FAKE-FAC", "patient-match.xml", new Date(400_000L), null);
        persistDemographicLink(doc.getId(), patient.getDemographicNo());
        persistProviderRoute(doc.getId(), "999200", 0, null);
        entityManager.flush();

        PatientSearch byAlias = PatientSearch.of("preferrednick", "fakelast", "98765");
        List<HRMDocumentToProvider> found = hrmDocumentToProviderDao.findForInbox(
                "999200", List.of(), byAlias, null, null, 2, 0, false, null, null, null, null);
        assertThat(found).hasSize(1);
        assertThat(found.get(0).getHrmDocumentId()).isEqualTo(doc.getId());
    }

    @Test
    void shouldFindAnUnmatchedReportByItsOwnNameAndHealthNumber_whenSearchingThePatient() {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKEAnna");
        patient.setLastName("FAKEFiled");
        patient.setSex("F");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        entityManager.persist(patient);
        HRMDocument unmatched = persistUnmatchedReport("FAKEMartin, FAKEAnna", "1234567897");
        HRMDocument surnameOnly = persistUnmatchedReport("FAKEMartin", null);
        HRMDocument unnamed = persistUnmatchedReport(null, null);
        // Filed under another name: the name of the chart counts, as it does in the row.
        HRMDocument filed = persistUnmatchedReport("FAKEMartin, FAKEAnna", "1234567897");
        persistDemographicLink(filed.getId(), patient.getDemographicNo());
        entityManager.flush();

        assertThat(search(null, "fakemartin", null)).containsExactly(surnameOnly.getId(), unmatched.getId());
        assertThat(search("fakeanna", null, null)).containsExactly(filed.getId(), unmatched.getId());
        assertThat(search("fakeanna", "fakemartin", "1234567")).containsExactly(unmatched.getId());
        assertThat(search(null, null, "1234567897")).containsExactly(unmatched.getId());
        assertThat(search(null, "fakeanna", null)).isEmpty();
        // A single stored name does not say which of the two it is.
        assertThat(search("fakemartin", null, null)).containsExactly(surnameOnly.getId());
        assertThat(search(null, "FAKEUnknown", null)).isEmpty();
        assertThat(search(null, null, null)).contains(unnamed.getId());
    }

    private HRMDocument persistUnmatchedReport(String name, String healthNumber) {
        HRMDocument doc = persistDocument("FAKE-FAC", "fake-unmatched.xml", new Date(400_000L), null);
        doc.setFormattedName(name);
        doc.setHcn(healthNumber);
        persistProviderRoute(doc.getId(), "999201", 0, null);
        return doc;
    }

    private List<Integer> search(String firstName, String lastName, String healthNumber) {
        return hrmDocumentToProviderDao.findForInbox("999201", List.of(), PatientSearch.of(firstName, lastName, healthNumber),
                        null, null, 2, 0, false, null, null, null, null).stream()
                .map(HRMDocumentToProvider::getHrmDocumentId).toList();
    }

    @Test
    void shouldSupportRepairProbesCommentsCategoriesAndFreshSubClassRepositories_againstH2() {
        assertThatCode(() -> hrmDocumentDao.requireRepairAdmission()).doesNotThrowAnyException();

        HRMDocument doc = persistDocument("FAC-1", "repair-target.xml", new Date(500_000L), null);
        entityManager.flush();
        assertThat(hrmDocumentDao.reportFileForRepair(doc.getId())).isEqualTo("repair-target.xml");
        assertThat(hrmDocumentDao.reportFileForRepair(999_999)).isNull();

        HRMCategory cat = new HRMCategory();
        cat.setCategoryName("Radiology Imaging");
        cat.setSubClassNameMnemonic("RAD");
        cat.setSendingFacilityId("FAC-1");
        hrmCategoryDao.persist(cat);

        HRMDocumentComment oldComment = new HRMDocumentComment();
        oldComment.setHrmDocumentId(doc.getId());
        oldComment.setProviderNo("999001");
        oldComment.setComment("First note");
        oldComment.setCommentTime(new Date(10_000L));
        hrmDocumentCommentDao.persist(oldComment);

        HRMDocumentComment newComment = new HRMDocumentComment();
        newComment.setHrmDocumentId(doc.getId());
        newComment.setProviderNo("999001");
        newComment.setComment("Second note");
        newComment.setCommentTime(new Date(20_000L));
        hrmDocumentCommentDao.persist(newComment);

        HRMDocumentSubClass sub1 = new HRMDocumentSubClass();
        sub1.setHrmDocumentId(doc.getId());
        sub1.setSubClass("CT");
        sub1.setSubClassMnemonic("RAD");
        sub1.setActive(true);
        reportSubClassRepository.persist(sub1);

        HrmFacilitySubClassRule wildcardRule = new HrmFacilitySubClassRule();
        wildcardRule.setClassName("Diagnostic Imaging");
        wildcardRule.setSubClassName("CT");
        wildcardRule.setSubClassMnemonic("RAD");
        wildcardRule.setSendingFacilityId("*");
        wildcardRule.setHrmCategory(cat);
        facilitySubClassRuleRepository.persist(wildcardRule);

        HrmFacilitySubClassRule exactRule = new HrmFacilitySubClassRule();
        exactRule.setClassName("Diagnostic Imaging");
        exactRule.setSubClassName("CT");
        exactRule.setSubClassMnemonic("RAD");
        exactRule.setSendingFacilityId("FAC-1");
        exactRule.setHrmCategory(cat);
        facilitySubClassRuleRepository.persist(exactRule);
        entityManager.flush();

        assertThat(hrmCategoryDao.search("RAD")).extracting(HRMCategory::getId).containsExactly(cat.getId());
        assertThat(hrmDocumentCommentDao.getCommentsForDocument(doc.getId()))
                .extracting(HRMDocumentComment::getComment)
                .containsExactly("Second note", "First note");
        hrmDocumentCommentDao.softDeleteComment(newComment.getId());
        entityManager.flush();
        assertThat(hrmDocumentCommentDao.getCommentsForDocument(doc.getId()))
                .extracting(HRMDocumentComment::getComment)
                .containsExactly("First note");

        assertThat(reportSubClassRepository.findActiveByDocumentId(doc.getId())).hasSize(1);
        assertThat(reportSubClassRepository.deactivateAllForDocument(doc.getId())).isTrue();
        entityManager.flush();
        entityManager.clear();
        assertThat(reportSubClassRepository.findActiveByDocumentId(doc.getId())).isEmpty();
        assertThat(reportSubClassRepository.findByDocumentId(doc.getId())).hasSize(1);

        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAC-1", "RAD").getId())
                .isEqualTo(exactRule.getId());
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "OTHER-FAC", "RAD").getId())
                .isEqualTo(wildcardRule.getId());
    }

    @Test
    void shouldNotApplyAnotherHospitalsRule_whenTheSendingHospitalHasNone() {
        persistRule("FAKE-A", "HD", "FAKE rule of A");
        persistRule("FAKE-A", null, "FAKE general rule of A");
        entityManager.flush();

        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-B", "HD")).isNull();
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-B", null)).isNull();
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", null, "HD")).isNull();
    }

    @Test
    void shouldPreferTheHospitalsOwnGeneralRule_overAnyRuleForAllHospitals() {
        persistRule("FAKE-A", "HD", "FAKE rule of A");
        persistRule("*", "HD", "FAKE rule for all with mnemonic");
        persistRule(" ", null, "FAKE general rule for all");
        persistRule("FAKE-B", null, "FAKE general rule of B");
        entityManager.flush();

        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-B", "HD"))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE general rule of B");
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-C", "HD"))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE rule for all with mnemonic");
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", " ", "HD"))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE rule for all with mnemonic");
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-C", "ZZ"))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE general rule for all");
    }

    @Test
    void shouldKeepTheLowestIdExactRule_whenItsDescriptionIsBlank() {
        persistRule("*", "HD", "FAKE wildcard rule");
        persistRule("FAKE-A", null, "FAKE general rule of A");
        persistRule("FAKE-A", "HD", " ");
        persistRule("FAKE-A", "HD", "FAKE later duplicate");
        entityManager.flush();

        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-A", "HD"))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo(" ");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void shouldMatchOnlyGeneralRules_whenMnemonicIsMissing(String mnemonic) {
        persistRule("FAKE-A", "HD", "FAKE specific rule of A");
        persistRule("*", "HD", "FAKE specific rule for all");
        persistRule(" ", "", "FAKE general rule for all");
        persistRule("*", null, "FAKE later general rule for all");
        persistRule("FAKE-A", " ", "FAKE general rule of A");
        entityManager.flush();

        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", "FAKE-A", mnemonic))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE general rule of A");
        assertThat(facilitySubClassRuleRepository.findApplicable("Diagnostic Imaging", "CT", null, mnemonic))
                .extracting(HrmFacilitySubClassRule::getSubClassDescription).isEqualTo("FAKE general rule for all");
    }

    @Test
    void shouldNotBorrowAnotherHospitalsCategory_whenNoHospitalIsNamed() {
        HRMCategory ofOneHospital = persistCategory("FAKE category of A", "FAKE-HD", "FAKE-A");
        entityManager.flush();
        assertThat(hrmCategoryDao.findByFacilityAndMnemonic(null, "FAKE-HD")).isNull();

        HRMCategory general = persistCategory("FAKE category for all", "FAKE-HD", null);
        entityManager.flush();
        assertThat(hrmCategoryDao.findByFacilityAndMnemonic(null, "FAKE-HD").getId()).isEqualTo(general.getId());
        assertThat(hrmCategoryDao.findByFacilityAndMnemonic("FAKE-A", "FAKE-HD").getId()).isEqualTo(ofOneHospital.getId());
    }

    @Test
    void shouldIncludeParentReportVersionChains_whenFindingVersionCandidates() {
        HRMDocument original = persistDocument("FAKE-FAC-LEGACY", "fake-orig.xml", new Date(10_000L), null);
        HRMDocument resend = persistDocument("FAKE-FAC-LEGACY", "fake-resend.xml", new Date(20_000L), original.getId());
        HRMDocument singleton = persistDocument("FAKE-FAC-SINGLE", "fake-single.xml", new Date(30_000L), null);
        persistDemographicLink(original.getId(), 601);
        persistDemographicLink(resend.getId(), 601);
        persistDemographicLink(singleton.getId(), 601);
        persistProviderRoute(original.getId(), "999401", 0, null);
        persistProviderRoute(resend.getId(), "999401", 0, null);
        persistProviderRoute(singleton.getId(), "999401", 0, null);
        entityManager.flush();

        List<HRMDocumentDao.VersionCandidate> candidates = hrmDocumentDao.findVersionCandidates("999401", 0);

        assertThat(candidates).extracting(HRMDocumentDao.VersionCandidate::documentId)
                .containsExactly(original.getId(), resend.getId());
        assertThat(candidates).extracting(HRMDocumentDao.VersionCandidate::originalId)
                .containsOnly(original.getId());
    }

    @Test
    void shouldIgnoreNonNumericAndNonPositiveDemographicValues_whenParsingVersionCandidateDemographicNo() {
        assertThat(HRMDocumentDao.parsePositiveDemographicNo("123abc")).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo("")).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo(null)).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo("0")).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo("-5")).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo(0L)).isNull();
        assertThat(HRMDocumentDao.parsePositiveDemographicNo(" 42 ")).isEqualTo(42);
        assertThat(HRMDocumentDao.parsePositiveDemographicNo(101)).isEqualTo(101);
    }

    private void persistRule(String facility, String mnemonic, String description) {
        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setClassName("Diagnostic Imaging");
        rule.setSubClassName("CT");
        rule.setSubClassMnemonic(mnemonic);
        rule.setSubClassDescription(description);
        rule.setSendingFacilityId(facility);
        facilitySubClassRuleRepository.persist(rule);
    }

    private HRMCategory persistCategory(String name, String mnemonic, String facility) {
        HRMCategory category = new HRMCategory();
        category.setCategoryName(name);
        category.setSubClassNameMnemonic(mnemonic);
        category.setSendingFacilityId(facility);
        hrmCategoryDao.persist(category);
        return category;
    }

    private HRMDocument persistDocument(String facility, String file, Date reportDate, Integer parentReport) {
        HRMDocument doc = new HRMDocument();
        doc.setSourceFacility(facility);
        doc.setReportFile(file);
        doc.setReportDate(reportDate);
        doc.setTimeReceived(reportDate);
        doc.setParentReport(parentReport);
        hrmDocumentDao.persist(doc);
        return doc;
    }

    private HRMDocumentToDemographic persistDemographicLink(Integer docId, Integer demoNo) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setHrmDocumentId(docId);
        link.setDemographicNo(demoNo);
        link.setTimeAssigned(new Date());
        hrmDocumentToDemographicDao.persist(link);
        return link;
    }

    /** The provider opens the report in one window while the sign-off of another window is stored. */
    @Test
    void shouldMarkOnlyTheRowsOfTheProvider_withoutTouchingTheirSignOff() {
        int report = persistDocument("FAKE-FAC", "fake-viewed.xml", new Date(400_000L), null).getId();
        HRMDocumentToProvider unread = persistProviderRoute(report, "999201", 0, null);
        HRMDocumentToProvider second = persistProviderRoute(report, "999201", 0, null);
        HRMDocumentToProvider colleague = persistProviderRoute(report, "999202", 0, null);
        entityManager.flush();
        entityManager.createQuery("UPDATE HRMDocumentToProvider p SET p.signedOff = 1 WHERE p.id = :id")
                .setParameter("id", unread.getId()).executeUpdate();

        HrmProviderRoutingService routing = new HrmProviderRoutingService(hrmDocumentToProviderDao, null, null);
        routing.markViewed(report, "999201");
        routing.markViewed(report, " ");
        assertThat(hrmDocumentToProviderDao.markViewed(report, "999201")).as("a second visit").isZero();

        entityManager.clear();
        assertThat(hrmDocumentToProviderDao.findByHrmDocumentId(report))
                .extracting(HRMDocumentToProvider::getId, HRMDocumentToProvider::getViewed, HRMDocumentToProvider::getSignedOff)
                .containsExactly(tuple(unread.getId(), 1, 1), tuple(second.getId(), 1, 0), tuple(colleague.getId(), 0, 0));
    }

    private HRMDocumentToProvider persistProviderRoute(
            Integer docId, String providerNo, int signedOff, Integer mrpDemoNo) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setHrmDocumentId(docId);
        route.setProviderNo(providerNo);
        route.setSignedOff(signedOff);
        route.setMrpDemographicNo(mrpDemoNo);
        hrmDocumentToProviderDao.persist(route);
        return route;
    }
}
