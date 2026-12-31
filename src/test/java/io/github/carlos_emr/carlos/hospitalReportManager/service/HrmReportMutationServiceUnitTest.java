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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome.AssignedProviderSummary;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * What staff can change in a hospital report, and what is refused. {@link HrmReportAuditIntegrationTest} has the rows
 * that a change leaves in the audit log.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Changes of a hospital report")
class HrmReportMutationServiceUnitTest extends CarlosUnitTestBase {

    private static final int REPORT = 77;
    private static final int PATIENT = 4242;
    private static final String USER = "999998";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final HRMDocumentDao documents = mock(HRMDocumentDao.class);
    private final HRMDocumentToDemographicDao patientLinks = mock(HRMDocumentToDemographicDao.class);
    private final HRMDocumentToProviderDao routes = mock(HRMDocumentToProviderDao.class);
    private final HRMDocumentCommentDao comments = mock(HRMDocumentCommentDao.class);
    private final HRMCategoryDao categories = mock(HRMCategoryDao.class);
    private final HrmReportSubClassAssignmentRepository subClasses = mock(HrmReportSubClassAssignmentRepository.class);
    private final HrmFacilitySubClassRuleRepository subClassRules = mock(HrmFacilitySubClassRuleRepository.class);
    private final DemographicDao demographics = mock(DemographicDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final HrmProviderRoutingService routing = mock(HrmProviderRoutingService.class);
    private final MrpRoutingService mrpRouting = mock(MrpRoutingService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final List<Integer> isolations = new ArrayList<>();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final HrmReportMutationService service = new HrmReportMutationService(rights, documents, patientLinks, routes,
            comments, categories, subClasses, subClassRules, demographics, providers, routing, mrpRouting, transactions);
    private HRMDocument report;

    @BeforeEach
    void storeAReport() {
        when(user.getLoggedInProviderNo()).thenReturn(USER);
        when(transactions.getTransaction(any())).thenAnswer(call -> {
            isolations.add(call.<TransactionDefinition>getArgument(0).getIsolationLevel());
            return new SimpleTransactionStatus();
        });
        report = stored(REPORT);
    }

    @Test
    void shouldCountTheClearedRows_whenAReportIsSignedOff() {
        when(routing.setSignedOff(eq(REPORT), eq(USER), eq(1), any(Date.class))).thenReturn(2);

        HrmReportMutationOutcome outcome = service.signOff(user, new String[] {"77"}, new String[] {"1"});

        assertThat(outcome.success()).isTrue();
        assertThat(outcome.clearedCount()).isEqualTo(2);
    }

    @Test
    void shouldSignOnlyTheReviewedVersion_whenAnUpdateIsSignedOff() {
        stored(78).setParentReport(REPORT);
        when(routing.setSignedOff(eq(78), eq(USER), eq(1), any(Date.class))).thenReturn(1);

        assertThat(service.signOff(user, new String[] {"78"}, new String[] {"1"}).clearedCount()).isEqualTo(1);

        verify(routing, never()).setSignedOff(eq(REPORT), any(), anyInt(), any());
    }

    @ParameterizedTest(name = "reports {0}, signed {1}")
    @CsvSource({"77 78, 1", "77, 1 0", "77, 2", "77,", ", 1", "x, 1"})
    void shouldSignNothing_whenTheRequestDoesNotSayWhat(String reports, String flags) {
        HrmReportMutationOutcome outcome = service.signOff(user, texts(reports), texts(flags));

        assertThat(outcome.httpStatus()).isEqualTo(400);
        assertThat(outcome.clearedCount()).isZero();
        verifyNoInteractions(routing);
    }

    private static String[] texts(String sent) {
        return sent == null ? null : sent.split(" ");
    }

    @Test
    void shouldAssignTheReport_onlyToAProviderWhoExists() {
        assertThat(service.assignProvider(user, "77", "888888").httpStatus()).isEqualTo(400);
        verifyNoInteractions(routing);

        when(providers.getProvider("999999")).thenReturn(new Provider());
        assertThat(service.assignProvider(user, "77", "999999").success()).isTrue();
        verify(routing).assignProvider(REPORT, "999999", USER);
    }

    @Test
    void shouldDismissTheUnknownRecipients_onlyOnceAProviderHasTheReport() {
        when(routing.dismissUnknownRecipients(REPORT)).thenReturn(false, true);

        assertThat(service.dismissUnknownRecipients(user, "77").httpStatus()).isEqualTo(400);
        HrmReportMutationOutcome dismissed = service.dismissUnknownRecipients(user, "77");

        assertThat(dismissed.success()).isTrue();
        assertThat(dismissed.unknownRecipients()).isFalse();
    }

    @Test
    void shouldRouteTheReportToTheMainProvider_whenItIsFiledToAPatient() {
        when(rights.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
        when(rights.hasPrivilege(eq(user), any(), eq("r"), eq("4242"))).thenReturn(true);
        when(demographics.getDemographicById(PATIENT)).thenReturn(new Demographic());
        when(mrpRouting.routeMatchedHrmToMrp(REPORT, PATIENT, USER)).thenReturn(true);
        when(routes.findByHrmDocumentId(REPORT))
                .thenReturn(List.of(route(1, HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO), route(2, USER)));
        Provider mainProvider = new Provider();
        mainProvider.setFirstName("FAKE");
        mainProvider.setLastName("Doctor");
        when(providers.getProvider(USER)).thenReturn(mainProvider);

        HrmReportMutationOutcome outcome = service.assignDemographic(user, "77", "4242");

        assertThat(outcome.mrpRouted()).isTrue();
        assertThat(outcome.providers()).as("without the row that stands for nobody")
                .containsExactly(new AssignedProviderSummary(2, "FAKE Doctor", false, ""));
        verify(patientLinks).deleteByHrmDocumentId(REPORT);
        ArgumentCaptor<HRMDocumentToDemographic> link = ArgumentCaptor.forClass(HRMDocumentToDemographic.class);
        verify(patientLinks).merge(link.capture());
        assertThat(link.getValue().getDemographicNo()).isEqualTo(PATIENT);
    }

    @Test
    void shouldFileNothing_toAPatientWhoseChartIsLocked() {
        assertThat(service.assignDemographic(user, "77", "4242").httpStatus()).isEqualTo(403);

        verifyNoInteractions(patientLinks, mrpRouting);
    }

    @Test
    void shouldChangeNothing_whenThePatientOfTheReportIsLocked() {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(PATIENT);
        when(patientLinks.findByHrmDocumentId(REPORT)).thenReturn(List.of(link));
        when(routes.find(301)).thenReturn(route(301, USER));

        assertThat(service.removeProvider(user, "301").httpStatus()).isEqualTo(403);

        verify(routes, never()).deleteByRoutingId(any());
    }

    @Test
    void shouldReportTheFailureWithoutItsText_whenAPatientCannotBeRemoved() {
        doThrow(new IllegalStateException("FAKE clinical text")).when(patientLinks).deleteByHrmDocumentId(REPORT);

        try (LogCapture log = LogCapture.forLogger(HrmReportMutationService.class)) {
            assertThat(service.removeDemographic(user, "77").httpStatus()).isEqualTo(500);

            assertThat(log.messages()).singleElement().asString()
                    .contains("java.lang.IllegalStateException").doesNotContain("FAKE clinical text");
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
    }

    @Test
    void shouldKeepTheActiveSubClass_whenTheChosenOneBelongsToAnotherReport() {
        HRMDocumentSubClass foreign = subClass(900, "CT1", false);
        foreign.setHrmDocumentId(88);
        when(subClasses.find(900)).thenReturn(foreign);

        assertThat(service.makeActiveSubClass(user, "77", "900").httpStatus()).isEqualTo(400);

        verify(subClasses, never()).deactivateAllForDocument(anyInt());
    }

    @ParameterizedTest(name = "stored category {0}")
    @CsvSource(nullValues = "none", value = {"41, 42", "7, 7", "none, none"})
    @DisplayName("a mapped category follows the active sub-class; one that a person chose stays")
    void shouldFollowTheMappedCategory_whenAnotherSubClassIsMadeActive(Integer stored, Integer expected) {
        report.setClassName("Diagnostic Imaging Report");
        report.setSourceFacility("FAKE");
        report.setHrmCategoryId(stored);
        HRMDocumentSubClass chosen = subClass(901, "US1", false);
        when(subClasses.find(901)).thenReturn(chosen);
        when(subClasses.findActiveByDocumentId(REPORT)).thenReturn(List.of(subClass(900, "CT1", true)));
        mapCategory("CT1", 41);
        mapCategory("US1", 42);

        assertThat(service.makeActiveSubClass(user, "77", "901").success()).isTrue();

        verify(subClasses).deactivateAllForDocument(REPORT);
        verify(subClasses).refresh(chosen);
        verify(subClasses).merge(chosen);
        assertThat(chosen.isActive()).isTrue();
        assertThat(report.getHrmCategoryId()).isEqualTo(expected);
    }

    private static HRMDocumentSubClass subClass(int id, String name, boolean active) {
        HRMDocumentSubClass subClass = new HRMDocumentSubClass();
        subClass.setId(id);
        subClass.setHrmDocumentId(REPORT);
        subClass.setSubClass(name);
        subClass.setSubClassMnemonic("OBR-" + name);
        subClass.setActive(active);
        return subClass;
    }

    private void mapCategory(String subClass, int categoryId) {
        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setHrmCategory(category(categoryId));
        when(subClassRules.findApplicable("Diagnostic Imaging Report", subClass, "FAKE", "OBR-" + subClass))
                .thenReturn(rule);
    }

    private static HRMCategory category(int id) {
        HRMCategory category = new HRMCategory();
        category.setId(id);
        return category;
    }

    @Test
    @DisplayName("the oldest of the other versions becomes the original when the original is made independent")
    void shouldKeepTheOtherVersionsTogether_whenTheOriginalIsMadeIndependent() {
        report.setParentReport(REPORT);
        HRMDocument second = stored(81);
        second.setParentReport(REPORT);
        HRMDocument third = stored(82);
        third.setParentReport(REPORT);
        when(documents.findChildIdsOfParent(REPORT)).thenReturn(List.of(81, 82));

        assertThat(service.makeIndependent(user, "77").success()).isTrue();

        assertThat(List.of(report, second, third)).extracting(HRMDocument::getParentReport).containsExactly(null, null, 81);
        assertThat(List.of(report, second, third)).extracting(HRMDocument::isIndependent)
                .containsExactly(true, false, false);
        verify(documents).merge(report);
        verify(documents).merge(second);
        verify(documents).merge(third);
    }

    @Test
    @DisplayName("a description may have 255 characters, however many bytes each of them needs")
    void shouldCountTheCharacters_whenADescriptionIsSaved() {
        String longest = "\uD83D\uDE00".repeat(255);
        assertThat(service.setDescription(user, "77", longest, Locale.CANADA).success()).isTrue();

        HrmReportMutationOutcome tooLong = service.setDescription(user, "77", longest + "a", Locale.CANADA);

        assertThat(tooLong.httpStatus()).isEqualTo(400);
        assertThat(tooLong.message()).isEqualTo(
                ResourceBundle.getBundle("oscarResources", Locale.CANADA).getString("dms.error.descriptionTooLong"));
        assertThat(report.getDescription()).isEqualTo(longest);
    }

    @Test
    void shouldStoreAComment_asItWasTyped() {
        assertThat(service.addComment(user, "77", "FAKE <raw> & \"comment\"").success()).isTrue();

        ArgumentCaptor<HRMDocumentComment> comment = ArgumentCaptor.forClass(HRMDocumentComment.class);
        verify(comments).persist(comment.capture());
        assertThat(comment.getValue().getComment()).isEqualTo("FAKE <raw> & \"comment\"");
        assertThat(comment.getValue().getProviderNo()).isEqualTo(USER);
        assertThat(comment.getValue().getDeleted()).isFalse();
    }

    @Test
    void shouldStoreNoComment_withoutText() {
        assertThat(service.addComment(user, "77", "   ").httpStatus()).isEqualTo(400);

        verifyNoInteractions(comments);
    }

    @Test
    void shouldMarkACommentDeleted_andKeepItsRow() {
        HRMDocumentComment comment = new HRMDocumentComment();
        comment.setHrmDocumentId(REPORT);
        when(comments.find(501)).thenReturn(comment);

        assertThat(service.deleteComment(user, "501").success()).isTrue();

        assertThat(comment.getDeleted()).isTrue();
        verify(comments, never()).remove(any());
    }

    @Test
    void shouldNotTellWhetherAReportExists_whenItsCommentOrRouteIsMissing() {
        assertThat(service.deleteComment(user, "501").httpStatus()).isEqualTo(403);
        assertThat(service.removeProvider(user, "301").httpStatus()).isEqualTo(403);
    }

    @Test
    void shouldFileTheReportUnderACategory_onlyIfBothExist() {
        assertThat(service.updateCategory(user, "77", "2").message()).isEqualTo("HRM category not found");
        when(categories.find(2)).thenReturn(category(2));
        assertThat(service.updateCategory(user, "888", "2").message()).isEqualTo("HRM report not found");

        assertThat(service.updateCategory(user, "77", "2").success()).isTrue();

        assertThat(report.getHrmCategoryId()).isEqualTo(2);
    }

    @Test
    @DisplayName("a change reads what others have committed while it waited for the lock")
    void shouldReadCommittedRows_whileTheReportIsLocked() {
        when(providers.getProvider("999999")).thenReturn(new Provider("999999"));

        service.setDescription(user, "77", "FAKE", Locale.CANADA);
        service.makeIndependent(user, "77");
        service.signOff(user, new String[] {"77"}, new String[] {"1"});
        service.assignProvider(user, "77", "999999");

        assertThat(isolations).hasSize(4).containsOnly(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    private HRMDocument stored(int id) {
        HRMDocument document = new HRMDocument();
        document.setId(id);
        when(documents.findForUpdate(id)).thenReturn(document);
        return document;
    }

    private static HRMDocumentToProvider route(int id, String providerNo) {
        HRMDocumentToProvider route = new HRMDocumentToProvider();
        route.setId(id);
        route.setHrmDocumentId(REPORT);
        route.setProviderNo(providerNo);
        route.setSignedOff(0);
        return route;
    }
}
