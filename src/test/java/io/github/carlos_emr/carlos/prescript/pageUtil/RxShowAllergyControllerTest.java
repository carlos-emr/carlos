/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.ArgumentMatchers.anyList;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link RxShowAllergyController}.
 *
 * @since 2026-05-29
 */
@DisplayName("RxShowAllergyController Unit Tests")
@Tag("unit")
@Tag("rx")
class RxShowAllergyControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private AllergyDao mockAllergyDao;

    @Mock
    private SystemPreferencesDao mockSystemPreferencesDao;

    @Mock
    private DemographicMergeResolver merges;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private RxShowAllergyController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(AllergyDao.class, mockAllergyDao);
        when(merges.findHead(2)).thenReturn(2);
        registerMock(DemographicMergeResolver.class, merges);
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(SystemPreferencesDao.class, mockSystemPreferencesDao);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull()))
                .thenReturn(false);
        // Patient-level _allergy read and record access for the named patient (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_allergy"), eq("r"), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        action = newController(RxShowAllergyController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    @DisplayName("should return an allergy reorder to the submitting module for the same patient")
    void shouldStayInCarlosRx_afterReorder() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setServletPath("/carlosrx/allergies");
        mockRequest.setParameter("method", "reorder");
        mockRequest.setParameter("demographicNo", "123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull()))
                .thenReturn(true);
        try (var resolver = mockStatic(io.github.carlos_emr.carlos.carlosrx.RxPageResolver.class)) {
            resolver.when(() -> io.github.carlos_emr.carlos.carlosrx.RxPageResolver.enabled(mockLoggedInInfo))
                    .thenReturn(true);
            var chain = new org.springframework.mock.web.MockFilterChain();
            new io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter().doFilter(mockRequest, mockResponse, chain);
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn((HttpServletRequest) chain.getRequest());
            assertThat(newController(RxShowAllergyController.class).execute()).isEqualTo(PageSupport.NONE);
        }
        assertThat(mockResponse.getRedirectedUrl()).isEqualTo("/carlosrx/allergies?demographicNo=123");
    }

    @Test
    @DisplayName("should reject reorder when only read allergy privilege is granted")
    void shouldRejectReorder_whenOnlyReadAllergyPrivilegeIsGranted() {
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "reorder");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("allergyId", "456");
        mockRequest.setParameter("direction", "up");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_allergy");

        verify(mockSecurityInfoManager, atLeastOnce()).hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("r"), isNull());
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull());
        verify(mockAllergyDao, never()).merge(any(AbstractModel.class));
    }
    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a non-POST reorder before any privilege check or allergy write")
    void shouldRejectReorder_whenMethodIsNotPost(String httpMethod) throws Exception {
        // Reorder rewrites allergy positions; CSRFGuard does not check GET (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod(httpMethod);
        mockRequest.setParameter("method", "reorder");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("allergyId", "456");
        mockRequest.setParameter("direction", "up");

        String result = action.execute();

        org.assertj.core.api.Assertions.assertThat(result).isEqualTo(PageSupport.NONE);
        org.assertj.core.api.Assertions.assertThat(mockResponse.getStatus()).isEqualTo(405);
        org.assertj.core.api.Assertions.assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull());
        verify(mockAllergyDao, never()).merge(any(AbstractModel.class));
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"0", "-3", "abc", "1234567890123"})
    @DisplayName("should answer 400 without opening Rx for a malformed or non-positive patient")
    void shouldRejectAllergyPage_whenRequestedPatientIsMalformed(String demographicNo) throws Exception {
        mockRequest.setParameter("demographicNo", demographicNo);

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getSession().getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should answer 400 without opening Rx when demographicNo and demographic_no disagree")
    void shouldRejectAllergyPage_whenPatientParametersConflict() throws Exception {
        mockRequest.setParameter("demographicNo", "1");
        mockRequest.setParameter("demographic_no", "2");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        assertThat(mockRequest.getSession().getAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should keep the failure page when no patient is named")
    void shouldReturnFailure_whenNoPatientNamed() throws Exception {
        assertThat(action.execute()).isEqualTo("failure");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @DisplayName("should keep the open chart's reaction when linked access is denied or the primary changes")
    void shouldRetainKnownReaction_whenLinkedReviewFails(boolean denied) throws Exception {
        if (denied) {
            when(merges.getTail(2)).thenReturn(new java.util.ArrayList<>(List.of("3")));
            when(merges.findHead(3)).thenReturn(2);
            when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_allergy", "r", 3)).thenReturn(false);
        } else {
            when(merges.findHead(2)).thenReturn(2, 3);
        }
        Allergy known = allergy("PENICILLINS", "3");
        known.setReaction("Anaphylaxis");

        JsonNode json = check(new Allergy[]{known}, new Allergy[0], List.of(), false, false);

        assertThat(json.path("checkFailed").asBoolean()).isTrue();
        assertThat(json.path("checkComplete").asBoolean()).isFalse();
        assertThat(json.path("results")).isEmpty();
        assertThat(json.path("unchecked")).hasSize(1);
        JsonNode detail = json.path("unchecked").get(0);
        assertThat(detail.path("DESCRIPTION").asText()).isEqualTo("PENICILLINS");
        assertThat(detail.path("reaction").asText()).isEqualTo("Anaphylaxis");
        assertThat(detail.path("severity").asText()).isEqualTo("Severe");
        verify(mockAllergyDao, never()).findActiveAllergies(3);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldKeepLinkedReactionsUnchecked_whenAnotherChartIsDenied(boolean deniedFirst) throws Exception {
        when(merges.getTail(2)).thenReturn(new java.util.ArrayList<>(deniedFirst ? List.of("4", "3") : List.of("3", "4")));
        when(merges.findHead(3)).thenReturn(2);
        when(merges.findHead(4)).thenReturn(2);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_allergy", "r", 4)).thenReturn(false);
        Allergy known = allergy("PENICILLINS", "3");
        known.setDemographicNo(3);
        known.setReaction("Anaphylaxis");
        when(mockAllergyDao.findActiveAllergies(3)).thenReturn(List.of(known));

        JsonNode result = check(new Allergy[0], new Allergy[0], List.of(), false, false);

        assertThat(result.path("checkFailed").asBoolean()).isTrue();
        assertThat(result.path("checkComplete").asBoolean()).isFalse();
        assertThat(result.path("results")).isEmpty();
        assertThat(result.path("unchecked")).hasSize(1);
        JsonNode detail = result.path("unchecked").get(0);
        assertThat(detail.path("DESCRIPTION").asText()).isEqualTo("PENICILLINS");
        assertThat(detail.path("reaction").asText()).isEqualTo("Anaphylaxis");
        assertThat(detail.path("severity").asText()).isEqualTo("Severe");
        verify(mockAllergyDao, never()).findActiveAllergies(4);
    }

    @Test
    void shouldRetainOnlyUnresolvedDrugs_whenTheCheckFails() throws Exception {
        Allergy nkda = allergy("No Known Drug Allergies", "4");
        nkda.setTypeCode(0);
        Allergy pollen = allergy("POLLEN", "1");
        pollen.setNonDrug(true);
        pollen.setTypeCode(0);
        Allergy drug = allergy("CUSTOM", "3");
        JsonNode result = check(new Allergy[]{nkda, pollen, drug}, new Allergy[0], List.of(), false, true);
        assertThat(result.path("checkFailed").asBoolean()).isTrue();
        assertThat(result.path("unchecked")).hasSize(1);
        assertThat(result.path("unchecked").get(0).path("DESCRIPTION").asText()).isEqualTo("CUSTOM");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"true", "false", "no", "TRUE", "typo"})
    void shouldDisableOnlyOnExplicitTrue_whenReadingAllergySetting(String value) throws Exception {
        warningSetting = value;
        Allergy[] match = {allergy("PENICILLINS", "3")};
        JsonNode result = check(match, match, List.of(), false, false);
        assertThat(result.path("results")).hasSize("true".equals(value) ? 0 : 1);
        assertThat(result.path("disabled").asBoolean()).isEqualTo("true".equals(value));
        assertThat(result.path("checkComplete").asBoolean()).isEqualTo(!"true".equals(value));
    }

    private String warningSetting = "false";

    @Test
    void shouldKeepOnlyLocalReactions_whenMergeLookupFails() {
        when(merges.findHead(2)).thenThrow(new IllegalStateException("lookup unavailable"));
        Allergy known = allergy("PENICILLINS", "3");
        Allergy nkda = allergy("NKDA", "1");
        nkda.setTypeCode(0);
        Allergy other = allergy("LATEX", "1");
        other.setDemographicNo(3);
        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 2, new Allergy[]{known, nkda, other});
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.records()).containsExactly(known);
    }

    @Test
    void shouldRejectStrictReview_whenLinkedMembershipCannotBeVerified() {
        when(merges.getTail(2)).thenReturn(new java.util.ArrayList<>(List.of("3")));
        when(merges.findHead(3)).thenThrow(new IllegalStateException("lookup unavailable"));
        assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(mockLoggedInInfo, 2, new Allergy[0]))
                .isInstanceOf(IllegalStateException.class).hasMessage("lookup unavailable");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldMarkIncomplete_whenTheLinkedGroupChangesDuringRead(boolean detached) {
        when(merges.findHead(2)).thenReturn(3);
        when(merges.findHead(3)).thenReturn(3);
        when(merges.getTail(3)).thenReturn(new java.util.ArrayList<>(List.of("2")))
                .thenReturn(new java.util.ArrayList<>(detached ? List.of() : List.of("2", "4")));
        Allergy known = allergy("PENICILLINS", "3");
        var sidebar = CarlosRxAllergyWrite.forSidebar(mockLoggedInInfo, 2, new Allergy[]{known});
        assertThat(sidebar.complete()).isFalse();
        assertThat(sidebar.records()).containsExactly(known);
    }

    private Allergy allergy(String name, String severity) {
        Allergy allergy = new Allergy();
        allergy.setDemographicNo(2);
        allergy.setId(name.hashCode());
        allergy.setDescription(name);
        allergy.setReaction("test reaction");
        allergy.setSeverityOfReaction(severity);
        return allergy;
    }

    @Test
    @DisplayName("should expose unresolved allergies alongside confirmed matches")
    void shouldExposeUnresolvedAllergies_whenDrugRefCannotResolveAName() throws Exception {
        Allergy matched = allergy("PENICILLINS", "3");
        Allergy unresolved = allergy("MACROLIDES", "1");
        JsonNode json = check(new Allergy[]{matched, unresolved}, new Allergy[]{matched}, List.of(unresolved), false, false);
        assertThat(json.path("results").get(0).path("DESCRIPTION").asText()).isEqualTo("PENICILLINS");
        assertThat(json.path("unchecked").get(0).path("DESCRIPTION").asText()).isEqualTo("MACROLIDES");
        assertThat(json.path("checkComplete").asBoolean()).isFalse();
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    @DisplayName("should preserve unresolved allergies when only the highest severity match is requested")
    void shouldPreserveUnresolvedAllergies_whenHighestSeverityOnlyIsEnabled() throws Exception {
        Allergy mild = allergy("mild", "1");
        Allergy severe = allergy("severe", "3");
        Allergy unresolved = allergy("unresolved", null);
        Allergy noReaction = allergy("none", "5");
        JsonNode json = check(new Allergy[]{mild, severe, noReaction, unresolved}, new Allergy[]{mild, severe, noReaction}, List.of(unresolved), true, false);
        assertThat(json.path("results")).hasSize(1);
        assertThat(json.path("additionalMatches").asInt()).isEqualTo(2);
        assertThat(json.path("results").get(0).path("DESCRIPTION").asText()).isEqualTo("severe");
        assertThat(json.path("additionalMatches").asInt()).isEqualTo(2);
        assertThat(json.path("unchecked")).hasSize(1);
    }

    @Test
    @DisplayName("should omit the additional count when there are no confirmed matches")
    void shouldOmitAdditionalMatches_whenOnlyAnUnresolvedAllergenRemains() throws Exception {
        Allergy unresolved = allergy("unresolved", null);
        JsonNode json = check(new Allergy[]{unresolved}, new Allergy[0], List.of(unresolved), true, false);
        assertThat(json.path("results")).isEmpty();
        assertThat(json.has("additionalMatches")).isFalse();
        assertThat(json.path("unchecked")).hasSize(1);
    }

    @Test
    @DisplayName("should report failed checks rather than an empty all-clear result")
    void shouldReportFailedChecks_whenDrugRefThrows() throws Exception {
        JsonNode json = check(new Allergy[]{allergy("PENICILLINS", "3")}, new Allergy[0], List.of(), false, true);
        assertThat(json.path("checkFailed").asBoolean()).isTrue();
        assertThat(json.path("checkComplete").asBoolean()).isFalse();
        assertThat(json.path("unchecked")).hasSize(1);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    @DisplayName("should identify a complete negative check when every allergy was compared")
    void shouldIdentifyCompleteNegativeCheck_whenNoAllergiesMatch(boolean highestOnly) throws Exception {
        JsonNode json = check(new Allergy[]{allergy("unrelated", "1")}, new Allergy[0], List.of(), highestOnly, false);
        assertThat(json.path("checkComplete").asBoolean()).isTrue();
        assertThat(json.path("results")).isEmpty();
        assertThat(json.path("unchecked")).isEmpty();
    }

    @Test
    @DisplayName("should check the requested patient when another tab changes the prescribing session")
    void shouldCheckRequestedPatient_whenAnotherTabChangesPrescribingSession() throws Exception {
        Allergy target = allergy("target patient allergy", "3");
        JsonNode json = check(new Allergy[]{target}, new Allergy[]{target}, List.of(), false, false, "2", 99);
        assertThat(json.path("checkComplete").asBoolean()).isTrue();
        assertThat(json.path("results").get(0).path("DESCRIPTION").asText()).isEqualTo("target patient allergy");
    }

    @Test
    @DisplayName("should reject an allergy check with no patient instead of using shared session state")
    void shouldRejectAllergyCheck_whenRequestedPatientIsMissing() throws Exception {
        JsonNode json = check(new Allergy[0], new Allergy[0], List.of(), false, false, null, 2);
        assertThat(json.path("checkFailed").asBoolean()).isTrue();
        assertThat(json.path("checkComplete").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("should reject an allergy check with a malformed patient identifier")
    void shouldRejectAllergyCheck_whenRequestedPatientIsMalformed() throws Exception {
        JsonNode json = check(new Allergy[0], new Allergy[0], List.of(), false, false, "2invalid", 2);
        assertThat(json.path("checkFailed").asBoolean()).isTrue();
        assertThat(json.path("checkComplete").asBoolean()).isFalse();
    }

    private JsonNode check(Allergy[] allergies, Allergy[] matches, List<Allergy> unresolved,
                           boolean highestOnly, boolean failed) throws Exception {
        return check(allergies, matches, unresolved, highestOnly, failed, "2", 2);
    }

    private JsonNode check(Allergy[] allergies, Allergy[] matches, List<Allergy> unresolved,
                           boolean highestOnly, boolean failed, String requestedPatient, int sessionPatient) throws Exception {
        mockRequest.setParameter("method", "allergyData");
        mockRequest.setParameter("atcCode", "J01FA09");
        mockRequest.setParameter("id", "7");
        if (requestedPatient != null) mockRequest.setParameter("demographicNo", requestedPatient);
        RxSessionBean session = mock(RxSessionBean.class);
        when(session.getDemographicNo()).thenReturn(sessionPatient);
        mockRequest.getSession().setAttribute("RxSessionBean", session);
        RxPatientData.Patient patient = mock(RxPatientData.Patient.class);
        when(patient.getActiveAllergies()).thenReturn(allergies);
        when(mockSystemPreferencesDao.isReadBooleanPreference(any())).thenReturn(highestOnly);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("rx.disable_allergy_warnings", "false")).thenReturn(warningSetting);
        try (MockedStatic<CarlosProperties> propertyMock = mockStatic(CarlosProperties.class);
             MockedStatic<RxPatientData> patients = mockStatic(RxPatientData.class);
             var _ = mockConstruction(RxDrugData.class, (mock, context) -> {
                 when(mock.getAllergyWarnings(eq("J01FA09"), eq(allergies), anyList(), org.mockito.ArgumentMatchers.isNull())).thenAnswer(invocation -> {
                     if (failed) throw new IllegalStateException("reference unavailable");
                     invocation.<List<Allergy>>getArgument(2).addAll(unresolved);
                     return matches;
                 });
             })) {
            propertyMock.when(CarlosProperties::getInstance).thenReturn(properties);
            patients.when(() -> RxPatientData.getPatient(mockLoggedInInfo, 2)).thenReturn(patient);
            action.execute();
            return new ObjectMapper().readTree(mockResponse.getContentAsByteArray());
        }
    }

}
