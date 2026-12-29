/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The Ontario billing review JSON lookup ({@code /BillingONReview}): its clinic answer is billing
 * metadata, so it requires a session with billing read access before the clinic row is read.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("billing")
@Tag("security")
@DisplayName("Billing review clinic lookup requires billing read access")
class BillingONReviewControllerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/BillingONReview");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private ClinicDAO clinics;
    private DemographicDao demographics;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> sessions;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        clinics = createAndRegisterMock(ClinicDAO.class);
        demographics = createAndRegisterMock(DemographicDao.class);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mock(LoggedInInfo.class));
        request.setParameter("method", "getClinic");
    }

    @AfterEach
    void tearDown() {
        sessions.close();
        servlet.close();
    }

    @Test
    @DisplayName("should refuse the clinic lookup without a session before reading the clinic")
    void shouldRefuseClinic_whenThereIsNoSession() {
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        // A signed-in caller would be granted; the anonymous request still must not be.
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        assertThatThrownBy(() -> newController(BillingONReviewController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verify(security).hasPrivilege(isNull(), eq("_billing"), eq("r"), isNull());
        verifyNoInteractions(clinics, demographics);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should refuse the clinic lookup for a caller without billing read access")
    void shouldRefuseClinic_whenBillingReadIsDenied() {
        assertThatThrownBy(() -> newController(BillingONReviewController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull());
        verifyNoInteractions(clinics, demographics);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    @DisplayName("should return the clinic as JSON to a caller with billing read access")
    void shouldReturnClinic_whenBillingReadIsGranted() throws Exception {
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull())).thenReturn(true);
        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        when(clinics.getClinic()).thenReturn(clinic);

        assertThat(newController(BillingONReviewController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("FAKE Clinic");
        verifyNoInteractions(demographics);
    }
}
