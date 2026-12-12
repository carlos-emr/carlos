/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.PMmodule.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ClientManager;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Issue #6029: the referral view no longer reads date-change history from the
 * audit log. Nothing writes the {@code update_*_date} actions and no page renders the history, so
 * the reads only produced empty, unused request attributes.
 *
 * @since 2026-11-19
 */
@Tag("unit")
@Tag("pmmodule")
@DisplayName("PMM referrals and retired admissions")
class ClientManager2ActionDateHistoryUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private ClientManager clientManager;
    private AdmissionManager admissionManager;
    private OscarLogDao oscarLogDao;

    @BeforeEach
    void setUp() {
        // The action resolves its collaborators in field initializers; a plain mock of each
        // unregistered one is enough for these views.
        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class)))
                .thenAnswer(invocation -> mockedBeans.computeIfAbsent(invocation.getArgument(0),
                        type -> mock((Class<?>) type)));
        clientManager = mock(ClientManager.class);
        registerMock(ClientManager.class, clientManager);
        admissionManager = mock(AdmissionManager.class);
        registerMock(AdmissionManager.class, admissionManager);
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        oscarLogDao = mock(OscarLogDao.class);
        registerMock(OscarLogDao.class, oscarLogDao);

        request = new MockHttpServletRequest("GET", "/carlos/PMmodule/ClientManager");
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        response = new MockHttpServletResponse();
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        servletActionContextMock.close();
    }

    @Test
    void shouldNotReadAuditHistory_whenViewingAReferral() {
        ClientReferral referral = mock(ClientReferral.class);
        when(referral.getClientId()).thenReturn(7L);
        when(referral.getProviderNo()).thenReturn("999998");
        when(clientManager.getClientReferral("31")).thenReturn(referral);
        request.setParameter("referralId", "31");

        assertThat(new ClientManager2Action().view_referral()).isEqualTo("view_referral");

        verifyNoInteractions(oscarLogDao);
        assertThat(request.getAttribute("referral_date_updates")).isNull();
        assertThat(request.getAttribute("completion_date_updates")).isNull();
    }

    @Test
    void shouldReturnGoneWithoutLoadingAnAdmissionWhenAnOldUrlIsRequested() {
        var login = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        io.github.carlos_emr.carlos.utility.LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        when(securityInfoManager.hasPrivilege(login, "_pmm_management", "w", (String) null)).thenReturn(true);
        request.setParameter("method", "view_admission");
        request.setParameter("admissionId", "43");

        assertThat(new ClientManager2Action().execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(410);
        verifyNoInteractions(admissionManager, oscarLogDao);
    }

    @Test
    void shouldRequireASessionBeforeHandlingARetiredAdmissionRoute() {
        request.setParameter("method", "view_admission");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ClientManager2Action().execute())
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(admissionManager, oscarLogDao);
    }
}
