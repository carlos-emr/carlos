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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The country and province pickers of the demographic add/edit pages ({@code /demographicSupport}):
 * both ISO 3166-2 lookups answer only a signed-in caller with demographic read access, like the
 * other lookups of the same action.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("demographic")
@Tag("security")
@DisplayName("Demographic country and province lookups require demographic read access")
class DemographicControllerCountryCodesUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demographicSupport");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private SecurityInfoManager security;
    private DemographicDao demographics;
    private DemographicArchiveDao archives;
    private DemographicExtArchiveDao extensionArchives;
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> sessions;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        demographics = createAndRegisterMock(DemographicDao.class);
        archives = createAndRegisterMock(DemographicArchiveDao.class);
        extensionArchives = createAndRegisterMock(DemographicExtArchiveDao.class);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mock(LoggedInInfo.class));
    }

    @AfterEach
    void tearDown() {
        sessions.close();
        servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getSubdivisionCodes", "getCountryAndProvinceCodes"})
    @DisplayName("should refuse a country lookup without a session before any rights lookup")
    void shouldRefuseCountryLookup_whenThereIsNoSession(String method) {
        request.setParameter("method", method);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);
        // A signed-in caller would be granted; the anonymous request still must not be.
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull())).thenReturn(true);

        assertThatThrownBy(() -> newController(DemographicController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        // A null identity never reaches the rights manager, which would log it as an unexpected error.
        verifyNoInteractions(security, demographics, archives, extensionArchives);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getSubdivisionCodes", "getCountryAndProvinceCodes"})
    @DisplayName("should refuse a country lookup for a caller without demographic read access")
    void shouldRefuseCountryLookup_whenDemographicReadIsDenied(String method) {
        request.setParameter("method", method);

        assertThatThrownBy(() -> newController(DemographicController.class).execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(security).hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull());
        verifyNoInteractions(demographics, archives, extensionArchives);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"getSubdivisionCodes", "getCountryAndProvinceCodes"})
    @DisplayName("should list the provinces of a country for a caller with demographic read access")
    void shouldListProvinces_whenDemographicReadIsGranted(String method) throws Exception {
        request.setParameter("method", method);
        request.setParameter("country", "CA");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull())).thenReturn(true);

        newController(DemographicController.class).execute();

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("\"value\":\"CA-ON\"");
        verifyNoInteractions(demographics, archives, extensionArchives);
    }
}
