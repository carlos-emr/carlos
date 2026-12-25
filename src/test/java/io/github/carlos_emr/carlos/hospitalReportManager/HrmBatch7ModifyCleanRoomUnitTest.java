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
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportModify2Action;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.apache.logging.log4j.core.LogEvent;

/**
 * Clean-room unit tests covering all 11 operations of {@link HrmReportModify2Action} and
 * {@link HrmReportMutationService}, including {@link TransactionDefinition#ISOLATION_READ_COMMITTED},
 * lock-scoped authorization, ownership checks, code-point validation, and error contracts.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("Batch 7 HRM Modify action and mutation service clean-room tests")
class HrmBatch7ModifyCleanRoomUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HRMCategoryDao hrmCategoryDao;
    private HrmReportSubClassAssignmentRepository subClassAssignmentRepository;
    private HrmFacilitySubClassRuleRepository facilitySubClassRuleRepository;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmProviderRoutingService hrmProviderRoutingService;
    private MrpRoutingService mrpRoutingService;
    private PlatformTransactionManager transactionManager;
    private List<Integer> observedIsolations;
    private HrmReportMutationService mutationService;
    private HrmReportModify2Action action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private LoggedInInfo loggedInInfo;
    private String answer;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        hrmCategoryDao = mock(HRMCategoryDao.class);
        subClassAssignmentRepository = mock(HrmReportSubClassAssignmentRepository.class);
        facilitySubClassRuleRepository = mock(HrmFacilitySubClassRuleRepository.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmProviderRoutingService = mock(HrmProviderRoutingService.class);
        mrpRoutingService = mock(MrpRoutingService.class);
        transactionManager = mock(PlatformTransactionManager.class);
        observedIsolations = new ArrayList<>();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(inv -> {
            TransactionDefinition def = inv.getArgument(0);
            observedIsolations.add(def.getIsolationLevel());
            return new SimpleTransactionStatus();
        });

        mutationService = new HrmReportMutationService(
                securityInfoManager,
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentCommentDao,
                hrmCategoryDao,
                subClassAssignmentRepository,
                facilitySubClassRuleRepository,
                demographicDao,
                providerDao,
                hrmProviderRoutingService,
                mrpRoutingService,
                transactionManager);
        action = new HrmReportModify2Action(securityInfoManager, mutationService);

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null)).thenReturn(true);

        resetHttp();
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenAnswer(inv -> request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenAnswer(inv -> response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    private void resetHttp() {
        request = new MockHttpServletRequest("POST", "/carlos/hospitalReportManager/Modify");
        request.addPreferredLocale(Locale.CANADA);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        response = new MockHttpServletResponse();
    }

    private HRMDocument stubOpenDocument(int id) {
        HRMDocument doc = new HRMDocument();
        doc.setId(id);
        when(hrmDocumentDao.findForUpdate(id)).thenReturn(doc);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(id)).thenReturn(List.of());
        return doc;
    }

    @Test
    @DisplayName("signOff succeeds with ISOLATION_READ_COMMITTED, Allow: POST on 405, and clearedCount")
    void shouldExecuteSignOffAndReturnClearedCount() throws Exception {
        request.setMethod("GET");
        request.setParameter("method", "signOff");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");

        resetHttp();
        stubOpenDocument(77);
        when(hrmProviderRoutingService.setSignedOff(eq(77), eq("999998"), eq(1), any(Date.class))).thenReturn(2);
        request.setParameter("method", "signOff");
        request.setParameter("reportId", "77");
        request.setParameter("signedOff", "1");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("message").asText()).isEqualTo("Success");
        assertThat(body.get("clearedCount").asInt()).isEqualTo(2);
        assertThat(observedIsolations).containsOnly(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    @DisplayName("an unknown recipient is dismissed by POST, with write access, once a provider holds the report")
    void shouldDismissTheUnknownRecipient_whenAProviderHoldsTheReport() throws Exception {
        for (String refused : List.of("GET", "HEAD")) {
            request.setMethod(refused);
            assertThat(dismissUnknownRecipients()).isEqualTo(405);
        }
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null))
                .thenReturn(false, true);
        assertThatThrownBy(this::dismissUnknownRecipients)
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_hrm)");
        verify(hrmProviderRoutingService, never()).dismissUnknownRecipients(anyInt());

        stubOpenDocument(77);
        when(hrmProviderRoutingService.dismissUnknownRecipients(77)).thenReturn(false, true);
        assertThat(dismissUnknownRecipients()).as("no provider holds the report").isEqualTo(400);

        assertThat(dismissUnknownRecipients()).isEqualTo(200);
        assertThat(JSON.readTree(answer).get("unknownRecipients").asBoolean(true)).isFalse();
    }

    /** Sends the request, leaves a new one behind and returns the status. */
    private int dismissUnknownRecipients() throws Exception {
        request.setParameter("method", "dismissUnknownRecipients");
        request.setParameter("reportId", "77");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        int status = response.getStatus();
        answer = response.getContentAsString();
        resetHttp();
        return status;
    }

    @Test
    @DisplayName("signOff of an update records the review of that version only")
    void shouldSignOnlyTheReviewedVersion_whenAnUpdateIsSignedOff() throws Exception {
        HRMDocument update = stubOpenDocument(78);
        update.setParentReport(77);
        when(hrmProviderRoutingService.setSignedOff(eq(78), eq("999998"), eq(1), any(Date.class))).thenReturn(1);
        request.setParameter("method", "signOff");
        request.setParameter("reportId", "78");
        request.setParameter("signedOff", "1");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(hrmProviderRoutingService).setSignedOff(eq(78), eq("999998"), eq(1), any(Date.class));
        verify(hrmProviderRoutingService, never()).setSignedOff(eq(77), any(), anyInt(), any());
        assertThat(JSON.readTree(response.getContentAsString()).get("clearedCount").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("assignProvider validates ProviderDao existence and delegates under findForUpdate lock")
    void shouldValidateProviderBeforeAssigning() throws Exception {
        stubOpenDocument(77);
        when(providerDao.getProvider("888888")).thenReturn(null);
        request.setParameter("method", "assignProvider");
        request.setParameter("reportId", "77");
        request.setParameter("providerNo", "888888");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(hrmProviderRoutingService, never()).assignProvider(anyInt(), anyString(), any());

        resetHttp();
        Provider targetProv = new Provider();
        targetProv.setProviderNo("999999");
        when(providerDao.getProvider("999999")).thenReturn(targetProv);
        request.setParameter("method", "assignProvider");
        request.setParameter("reportId", "77");
        request.setParameter("providerNo", "999999");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("message").asText()).isEqualTo("Success");
        verify(hrmProviderRoutingService).assignProvider(77, "999999", "999998");
        assertThat(observedIsolations).containsOnly(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Test
    @DisplayName("assignDemographic and removeDemographic enforce target patient authz, route MRP, exclude -1, and never swallow delete failures")
    void shouldLinkAndUnlinkDemographicAtomically() throws Exception {
        stubOpenDocument(77);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 4242)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "4242")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "4242")).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(4242);
        when(demographicDao.getDemographicById(4242)).thenReturn(demo);
        when(mrpRoutingService.routeMatchedHrmToMrp(77, 4242, "999998")).thenReturn(true);

        HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
        unclaimed.setId(1);
        unclaimed.setProviderNo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
        HRMDocumentToProvider realProv = new HRMDocumentToProvider();
        realProv.setId(2);
        realProv.setProviderNo("999998");
        realProv.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentId(77)).thenReturn(List.of(unclaimed, realProv));

        Provider prov = new Provider();
        prov.setProviderNo("999998");
        prov.setFirstName("FAKE");
        prov.setLastName("Doctor");
        when(providerDao.getProvider("999998")).thenReturn(prov);

        request.setParameter("method", "assignDemographic");
        request.setParameter("reportId", "77");
        request.setParameter("demographicNo", "4242");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode assignBody = JSON.readTree(response.getContentAsString());
        assertThat(assignBody.get("success").asBoolean()).isTrue();
        assertThat(assignBody.get("mrpRouted").asBoolean()).isTrue();
        assertThat(assignBody.get("providers")).hasSize(1);
        assertThat(assignBody.get("providers").get(0).get("id").asInt()).isEqualTo(2);
        assertThat(assignBody.get("providers").get(0).get("name").asText()).isEqualTo("FAKE Doctor");
        verify(hrmDocumentToDemographicDao).deleteByHrmDocumentId(77);
        verify(hrmDocumentToDemographicDao).merge(any(HRMDocumentToDemographic.class));

        // Failure in deleteByHrmDocumentId must NOT be swallowed
        resetHttp();
        doThrow(new IllegalStateException("FAKE clinical text")).when(hrmDocumentToDemographicDao).deleteByHrmDocumentId(77);
        request.setParameter("method", "removeDemographic");
        request.setParameter("reportId", "77");
        try (LogCapture log = LogCapture.forLogger(HrmReportMutationService.class)) {
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(log.messages()).singleElement().asString()
                    .contains("java.lang.IllegalStateException").doesNotContain("FAKE clinical text");
            assertThat(log.events()).extracting(LogEvent::getThrown).containsOnlyNulls();
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(JSON.readTree(response.getContentAsString()).get("success").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("makeActiveSubClass verifies ownership BEFORE bulk deactivation")
    void shouldVerifySubClassOwnershipBeforeDeactivating() throws Exception {
        stubOpenDocument(77);
        HRMDocumentSubClass foreignSubClass = new HRMDocumentSubClass();
        foreignSubClass.setId(900);
        foreignSubClass.setHrmDocumentId(88);
        when(subClassAssignmentRepository.find(900)).thenReturn(foreignSubClass);

        request.setParameter("method", "makeActiveSubClass");
        request.setParameter("reportId", "77");
        request.setParameter("subClassId", "900");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(subClassAssignmentRepository, never()).deactivateAllForDocument(anyInt());

        resetHttp();
        HRMDocumentSubClass ownedSubClass = new HRMDocumentSubClass();
        ownedSubClass.setId(901);
        ownedSubClass.setHrmDocumentId(77);
        ownedSubClass.setActive(false);
        when(subClassAssignmentRepository.find(901)).thenReturn(ownedSubClass);

        request.setParameter("method", "makeActiveSubClass");
        request.setParameter("reportId", "77");
        request.setParameter("subClassId", "901");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(subClassAssignmentRepository).deactivateAllForDocument(77);
        verify(subClassAssignmentRepository).refresh(ownedSubClass);
        verify(subClassAssignmentRepository).merge(ownedSubClass);
        assertThat(ownedSubClass.isActive()).isTrue();
    }

    @ParameterizedTest(name = "stored category {0}")
    @CsvSource(nullValues = "none", value = {"41, 42", "7, 7", "none, none"})
    @DisplayName("a mapped category follows the active sub-class; one that a person chose stays")
    void shouldFollowTheMappedCategory_whenAnotherSubClassIsMadeActive(Integer stored, Integer expected)
            throws Exception {
        HRMDocument report = stubOpenDocument(77);
        report.setClassName("Diagnostic Imaging Report");
        report.setSourceFacility("FAKE");
        report.setHrmCategoryId(stored);
        HRMDocumentSubClass former = subClass(900, "CT1", true);
        HRMDocumentSubClass chosen = subClass(901, "US1", false);
        when(subClassAssignmentRepository.find(901)).thenReturn(chosen);
        when(subClassAssignmentRepository.findActiveByDocumentId(77)).thenReturn(List.of(former));
        mapCategory("CT1", 41);
        mapCategory("US1", 42);
        request.setParameter("method", "makeActiveSubClass");
        request.setParameter("reportId", "77");
        request.setParameter("subClassId", "901");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chosen.isActive()).isTrue();
        assertThat(report.getHrmCategoryId()).isEqualTo(expected);
    }

    private static HRMDocumentSubClass subClass(int id, String name, boolean active) {
        HRMDocumentSubClass subClass = new HRMDocumentSubClass();
        subClass.setId(id);
        subClass.setHrmDocumentId(77);
        subClass.setSubClass(name);
        subClass.setSubClassMnemonic("OBR-" + name);
        subClass.setActive(active);
        return subClass;
    }

    private void mapCategory(String subClass, int categoryId) {
        HRMCategory category = new HRMCategory();
        category.setId(categoryId);
        HrmFacilitySubClassRule rule = new HrmFacilitySubClassRule();
        rule.setHrmCategory(category);
        when(facilitySubClassRuleRepository.findApplicable(
                "Diagnostic Imaging Report", subClass, "FAKE", "OBR-" + subClass)).thenReturn(rule);
    }

    @Test
    @DisplayName("makeIndependent detaches child and promotes a remaining child when detaching a root or self-parent")
    void shouldDetachChildAndPromoteNewRoot_inMakeIndependent() throws Exception {
        // Root with self-parent and 2 children -> promotes child 81 to root and repoints child 82 to 81
        HRMDocument root = stubOpenDocument(80);
        root.setParentReport(80); // self-parent edge case
        HRMDocument child1 = new HRMDocument();
        child1.setId(81);
        child1.setParentReport(80);
        HRMDocument child2 = new HRMDocument();
        child2.setId(82);
        child2.setParentReport(80);
        when(hrmDocumentDao.findChildrenOfParent(80)).thenReturn(List.of(child1, child2));
        when(hrmDocumentDao.findForUpdate(81)).thenReturn(child1);
        when(hrmDocumentDao.findForUpdate(82)).thenReturn(child2);

        request.setParameter("method", "makeIndependent");
        request.setParameter("reportId", "80");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(root.getParentReport()).isNull();
        assertThat(child1.getParentReport()).isNull();
        assertThat(child2.getParentReport()).isEqualTo(81);
        assertThat(List.of(root, child1, child2)).extracting(HRMDocument::isIndependent).containsExactly(true, false, false);
        verify(hrmDocumentDao).merge(root);
        verify(hrmDocumentDao).merge(child1);
        verify(hrmDocumentDao).merge(child2);
    }

    @Test
    @DisplayName("setDescription accepts 255 supplementary code points, addComment stores raw text, deleteComment soft-deletes, updateCategory checks HRMCategoryDao")
    void shouldHandleDescriptionCommentAndCategoryMutations() throws Exception {
        HRMDocument doc = stubOpenDocument(77);

        // 255 supplementary code points (510 UTF-16 code units) MUST be accepted
        String exact255 = "\uD83D\uDE00".repeat(255);
        request.setParameter("method", "setDescription");
        request.setParameter("reportId", "77");
        request.setParameter("description", exact255);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(doc.getDescription()).isEqualTo(exact255);

        // addComment stores raw text without HTML escaping
        resetHttp();
        request.setParameter("method", "addComment");
        request.setParameter("reportId", "77");
        request.setParameter("comment", "FAKE <raw> & \"comment\"");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        ArgumentCaptor<HRMDocumentComment> commentCaptor = ArgumentCaptor.forClass(HRMDocumentComment.class);
        verify(hrmDocumentCommentDao).persist(commentCaptor.capture());
        assertThat(commentCaptor.getValue().getComment()).isEqualTo("FAKE <raw> & \"comment\"");
        assertThat(commentCaptor.getValue().getDeleted()).isFalse();

        // deleteComment soft-deletes under document lock
        resetHttp();
        HRMDocumentComment existing = new HRMDocumentComment();
        existing.setId(501);
        existing.setHrmDocumentId(77);
        existing.setDeleted(false);
        when(hrmDocumentCommentDao.find(501)).thenReturn(existing);
        request.setParameter("method", "deleteComment");
        request.setParameter("commentId", "501");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(existing.getDeleted()).isTrue();

        // updateCategory rejects unknown category ID and accepts valid HRMCategory
        resetHttp();
        when(hrmCategoryDao.find(999)).thenReturn(null);
        request.setParameter("method", "updateCategory");
        request.setParameter("reportId", "77");
        request.setParameter("categoryId", "999");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);

        resetHttp();
        HRMCategory validCategory = new HRMCategory();
        validCategory.setId(2);
        validCategory.setCategoryName("Radiology");
        when(hrmCategoryDao.find(2)).thenReturn(validCategory);
        request.setParameter("method", "updateCategory");
        request.setParameter("reportId", "77");
        request.setParameter("categoryId", "2");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(doc.getHrmCategoryId()).isEqualTo(2);
        assertThat(observedIsolations).containsOnly(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
}
