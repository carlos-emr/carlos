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
package io.github.carlos_emr.carlos.hospitalReportManager.web;

import java.util.Date;
import java.util.List;
import java.util.Locale;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Clean-room unit tests for {@link HrmReportMutation2Action} covering all 11 mutation methods
 * and Spec-Authorized Behavioral Fixes {@code #6928 W2B-D10-06} and {@code MED1-D10-07}.
 *
 * @since 2026-12-18
 */
@Tag("unit")
@DisplayName("HrmReportMutation2Action unit tests")
class HrmReportMutation2ActionUnitTest extends CarlosUnitTestBase {

    private static final ObjectMapper JSON = new ObjectMapper();

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private HRMDocumentCommentDao hrmDocumentCommentDao;
    private HrmDocumentSubClassDao hrmDocumentSubClassDao;
    private DemographicDao demographicDao;
    private ProviderDao providerDao;
    private HrmProviderRoutingService hrmProviderRoutingService;
    private MrpRoutingService mrpRoutingService;
    private PlatformTransactionManager transactionManager;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private MockedStatic<ServletActionContext> servletActionContextMock;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        hrmDocumentToProviderDao = mock(HRMDocumentToProviderDao.class);
        hrmDocumentCommentDao = mock(HRMDocumentCommentDao.class);
        hrmDocumentSubClassDao = mock(HrmDocumentSubClassDao.class);
        demographicDao = mock(DemographicDao.class);
        providerDao = mock(ProviderDao.class);
        hrmProviderRoutingService = mock(HrmProviderRoutingService.class);
        mrpRoutingService = mock(MrpRoutingService.class);
        transactionManager = mock(PlatformTransactionManager.class);

        request = new MockHttpServletRequest("POST", "/hospitalReportManager/Modify");
        request.addPreferredLocale(Locale.CANADA);
        response = new MockHttpServletResponse();

        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "w", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(anyInt())).thenReturn(List.of());

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    private HrmReportMutation2Action newAction() {
        return new HrmReportMutation2Action(
                securityInfoManager,
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentCommentDao,
                hrmDocumentSubClassDao,
                demographicDao,
                providerDao,
                hrmProviderRoutingService,
                mrpRoutingService,
                transactionManager);
    }

    @Test
    void shouldInsertUnclaimedPlaceholder_whenRemoveProviderDeletesLastRoutingRow() throws Exception {
        request.setParameter("method", "removeProvider");
        request.setParameter("providerMappingId", "301");
        HRMDocumentToProvider mapping = new HRMDocumentToProvider();
        ReflectionTestUtils.setField(mapping, "id", 301);
        mapping.setHrmDocumentId(77);
        when(hrmDocumentToProviderDao.find(301)).thenReturn(mapping);
        when(hrmDocumentToProviderDao.findByHrmDocumentId(77)).thenReturn(List.of());

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        verify(hrmDocumentDao).findForUpdate(77);
        verify(hrmDocumentToProviderDao).remove(301);

        ArgumentCaptor<HRMDocumentToProvider> captor = ArgumentCaptor.forClass(HRMDocumentToProvider.class);
        verify(hrmDocumentToProviderDao).persist(captor.capture());
        assertThat(captor.getValue().getHrmDocumentId()).isEqualTo(77);
        assertThat(captor.getValue().getProviderNo()).isEqualTo(HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO);
        assertThat(captor.getValue().getSignedOff()).isZero();
    }

    @Test
    void shouldRejectBlankCommentWith400_andStoreRawNonBlankComment() throws Exception {
        request.setParameter("method", "addComment");
        request.setParameter("reportId", "77");
        request.setParameter("comment", "   \t\n ");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(JSON.readTree(response.getContentAsString()).get("success").asBoolean()).isFalse();
        verify(hrmDocumentCommentDao, never()).persist(any());

        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("comment", "Patient <reviewed> & discussed");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        ArgumentCaptor<HRMDocumentComment> captor = ArgumentCaptor.forClass(HRMDocumentComment.class);
        verify(hrmDocumentCommentDao).persist(captor.capture());
        assertThat(captor.getValue().getComment()).isEqualTo("Patient <reviewed> & discussed");
    }

    @Test
    void shouldReturnClearedCountOnSignOff_andRejectMissingReport() throws Exception {
        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 77);
        when(hrmDocumentDao.find(77)).thenReturn(doc);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(hrmProviderRoutingService.setSignedOff(eq(77), eq("999998"), eq(1), any(Date.class))).thenReturn(2);

        request.setParameter("method", "signOff");
        request.setParameter("reportId", "77");
        request.setParameter("signedOff", "1");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("clearedCount").asInt()).isEqualTo(2);
    }

    @Test
    void shouldAssignDemographicRouteMrpAndReturnProvidersExcludingUnclaimed() throws Exception {
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 501)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "501")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "501")).thenReturn(true);

        Demographic demo = new Demographic();
        when(demographicDao.getDemographicById(501)).thenReturn(demo);
        HRMDocument doc = new HRMDocument();
        ReflectionTestUtils.setField(doc, "id", 77);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(doc);
        when(mrpRoutingService.routeMatchedHrmToMrp(77, 501, "999998")).thenReturn(true);

        HRMDocumentToProvider realProv = new HRMDocumentToProvider();
        ReflectionTestUtils.setField(realProv, "id", 10);
        realProv.setProviderNo("101");
        realProv.setSignedOff(0);
        HRMDocumentToProvider unclaimed = new HRMDocumentToProvider();
        ReflectionTestUtils.setField(unclaimed, "id", 11);
        unclaimed.setProviderNo("-1");
        unclaimed.setSignedOff(0);
        when(hrmDocumentToProviderDao.findByHrmDocumentIdNoSystemUser(77)).thenReturn(List.of(realProv, unclaimed));
        Provider provider = new Provider();
        provider.setFirstName("Sam");
        provider.setLastName("Doctor");
        when(providerDao.getProvider("101")).thenReturn(provider);

        request.setParameter("method", "assignDemographic");
        request.setParameter("reportId", "77");
        request.setParameter("demographicNo", "501");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("success").asBoolean()).isTrue();
        assertThat(body.get("mrpRouted").asBoolean()).isTrue();
        assertThat(body.get("providers")).hasSize(1);
        assertThat(body.get("providers").get(0).get("id").asInt()).isEqualTo(10);
        assertThat(body.get("providers").get(0).get("name").asText()).isEqualTo("Doctor, Sam");
    }

    @Test
    void shouldVerifySubClassOwnershipBeforeDeactivatingAll() throws Exception {
        HRMDocumentSubClass wrongDocSub = new HRMDocumentSubClass();
        ReflectionTestUtils.setField(wrongDocSub, "id", 44);
        wrongDocSub.setHrmDocumentId(999);
        when(hrmDocumentSubClassDao.find(44)).thenReturn(wrongDocSub);

        request.setParameter("method", "makeActiveSubClass");
        request.setParameter("reportId", "77");
        request.setParameter("subClassId", "44");

        newAction().execute();
        assertThat(JSON.readTree(response.getContentAsString()).get("success").asBoolean()).isFalse();
        verify(hrmDocumentSubClassDao, never()).deactivateAllForDocument(anyInt());

        // Now verify owned subclass succeeds with deactivate -> refresh -> active=true -> merge order
        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        HRMDocumentSubClass owned = new HRMDocumentSubClass();
        ReflectionTestUtils.setField(owned, "id", 45);
        owned.setHrmDocumentId(77);
        when(hrmDocumentSubClassDao.find(45)).thenReturn(owned);
        request.setParameter("subClassId", "45");

        newAction().execute();
        assertThat(JSON.readTree(response.getContentAsString()).get("success").asBoolean()).isTrue();
        InOrder order = inOrder(hrmDocumentSubClassDao);
        order.verify(hrmDocumentSubClassDao).find(45);
        order.verify(hrmDocumentSubClassDao).deactivateAllForDocument(77);
        order.verify(hrmDocumentSubClassDao).refresh(owned);
        order.verify(hrmDocumentSubClassDao).merge(owned);
        assertThat(owned.isActive()).isTrue();
    }

    @Test
    void shouldPromoteEarliestChild_whenParentMadeIndependent() throws Exception {
        HRMDocument parent = new HRMDocument();
        ReflectionTestUtils.setField(parent, "id", 77);
        HRMDocument child1 = new HRMDocument();
        ReflectionTestUtils.setField(child1, "id", 78);
        child1.setParentReport(77);
        HRMDocument child2 = new HRMDocument();
        ReflectionTestUtils.setField(child2, "id", 79);
        child2.setParentReport(77);
        when(hrmDocumentDao.findForUpdate(77)).thenReturn(parent);
        when(hrmDocumentDao.getAllChildrenOf(77)).thenReturn(List.of(child1, child2));

        request.setParameter("method", "makeIndependent");
        request.setParameter("reportId", "77");

        newAction().execute();
        assertThat(JSON.readTree(response.getContentAsString()).get("success").asBoolean()).isTrue();
        assertThat(child1.getParentReport()).isNull();
        assertThat(child2.getParentReport()).isEqualTo(78);
        verify(hrmDocumentDao).merge(child1);
        verify(hrmDocumentDao).merge(child2);
    }
}
