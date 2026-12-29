/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link RxDeleteAllergyController} ID parameter validation and deletion flow.
 * Covers missing, blank, and invalid IDs returning bad request, plus successful deletion
 * with audit logging verification when the ID is valid.
 *
 * @since 2026-05-29
 */
@DisplayName("RxDeleteAllergyController Unit Tests")
@Tag("unit")
@Tag("rx")
class RxDeleteAllergyControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private RxPatientData.Patient mockRxPatient;

    @Mock
    private Allergy mockAllergy;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private RxDeleteAllergyController action;

    @BeforeEach
    void setUp() {
        // Bootstrap mock in case this is the first time RxPatientData.Patient is
        // initialized in this JVM/fork: its <clinit> resolves AllergyDao via
        // SpringUtils.getBean, and an unmocked failure here permanently poisons
        // the class (NoClassDefFoundError) for every other test in the same fork.
        registerMock(AllergyDao.class, mock(AllergyDao.class));

        mocks = MockitoAnnotations.openMocks(this);
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(123);
        registerMock(DemographicMergeResolver.class, merges);
        mockRequest = new MockHttpServletRequest();
        // Deleting or re-activating an allergy is POST-only (#3908).
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_allergy"), eq("u"), isNull()))
                .thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        registerMock(PlatformTransactionManager.class, transactions);
        var patients = mock(DemographicDao.class);
        when(patients.findForUpdate(123)).thenReturn(new Demographic());
        registerMock(DemographicDao.class, patients);
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[0]);
        action = newController(RxDeleteAllergyController.class);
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
    @DisplayName("should return bad request when ID parameter is missing")
    void shouldReturn400BadRequest_whenIdParameterIsMissing() throws Exception {
        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("Missing ID parameter");
    }

    @Test
    @DisplayName("should return bad request when ID parameter is blank")
    void shouldReturn400BadRequest_whenIdParameterIsBlank() throws Exception {
        mockRequest.setParameter("ID", " ");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("Missing ID parameter");
    }

    @Test
    @DisplayName("should return bad request when ID parameter is invalid")
    void shouldReturn400BadRequest_whenIdParameterIsInvalid() throws Exception {
        mockRequest.setParameter("ID", "abc");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(mockResponse.getErrorMessage()).isEqualTo("Invalid ID parameter");
    }

    @Test
    @DisplayName("should delete allergy when ID parameter is valid")
    void shouldDeleteAllergy_whenIdParameterIsValid() throws Exception {
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        openRxForPatient();
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        when(mockRxPatient.deleteAllergy(42)).thenReturn(true);
        when(mockRxPatient.getDemographicNo()).thenReturn(123);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provider1");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo("123");
        verify(mockRxPatient).deleteAllergy(42);
        // The allergy is named by its id; its description (clinical text) is not copied into the row.
        logActionMock.verify(() -> LogAction.addLog(
                eq("provider1"),
                eq("delete"),
                eq("allergy"),
                eq("42"),
                any(String.class),
                eq("123"),
                isNull()));
        verify(mockAllergy, never()).getAuditString();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseReactivation_whenNkdaWasAddedSinceTheListLoaded(boolean carlosRx) throws Exception {
        if (carlosRx) mockRequest.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        openRxForPatient();
        var nkda = new Allergy();
        nkda.setDemographicNo(123);
        nkda.setId(87);
        nkda.setTypeCode(0);
        nkda.setDescription("No Known Drug Allergies");
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{nkda});
        when(mockRxPatient.getDemographicNo()).thenReturn(123);
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        when(mockAllergy.isNonDrug()).thenReturn(false);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).activateAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRequireAccessToPrimary_beforeReadingMergedAllergies() throws Exception {
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(456);
        when(merges.findHead(456)).thenReturn(456);
        when(merges.getTail(456)).thenReturn(new java.util.ArrayList<>(java.util.List.of("123")));
        registerMock(DemographicMergeResolver.class, merges);
        var patients = mock(DemographicDao.class);
        when(patients.findForUpdate(456)).thenReturn(new Demographic());
        registerMock(DemographicDao.class, patients);
        var allergies = mock(AllergyDao.class);
        registerMock(AllergyDao.class, allergies);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 456)).thenReturn(false);
        openRxForPatient();
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);

        org.assertj.core.api.Assertions.assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verify(allergies, never()).findActiveAllergies(456);
        verify(mockRxPatient, never()).activateAllergy(anyInt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLockPrimaryAndCheckMergedList_beforeReactivatingLinkedNkda(boolean conflict) throws Exception {
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(456);
        when(merges.findHead(456)).thenReturn(456);
        when(merges.getTail(456)).thenReturn(new java.util.ArrayList<>(java.util.List.of("123")));
        registerMock(DemographicMergeResolver.class, merges);
        var patients = mock(DemographicDao.class);
        when(patients.findForUpdate(456)).thenReturn(new Demographic());
        registerMock(DemographicDao.class, patients);
        var allergies = mock(AllergyDao.class);
        registerMock(AllergyDao.class, allergies);
        var drug = new Allergy();
        drug.setDemographicNo(456);
        drug.setTypeCode(14);
        drug.setArchived(false);
        var child = new Allergy();
        child.setDemographicNo(123);
        child.setNonDrug(true);
        when(mockRxPatient.getActiveAllergies()).thenReturn(new Allergy[]{child});
        when(allergies.findActiveAllergies(456)).thenReturn(conflict
                ? java.util.List.of(child, drug) : java.util.List.of(child));
        openRxForPatient();
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        when(mockAllergy.getTypeCode()).thenReturn(0);
        when(mockAllergy.getDescription()).thenReturn("NKDA");
        when(mockRxPatient.activateAllergy(42)).thenReturn(true);

        action.execute();
        var order = org.mockito.Mockito.inOrder(patients, allergies);
        order.verify(patients).findForUpdate(456);
        order.verify(allergies).findActiveAllergies(456);
        assertThat(mockResponse.getStatus()).isEqualTo(conflict ? 409 : 200);
        verify(mockRxPatient, org.mockito.Mockito.times(conflict ? 0 : 1)).activateAllergy(42);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseReactivation_whenMergeIsAmbiguousOrChangesDuringLock(boolean ambiguous) throws Exception {
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(123)).thenReturn(ambiguous ? null : Integer.valueOf(123), 456);
        registerMock(DemographicMergeResolver.class, merges);
        openRxForPatient();
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(409);
        verify(mockRxPatient, never()).activateAllergy(anyInt());
    }

    @Test
    @DisplayName("should audit a re-activation by id without the allergy description")
    void shouldAuditReactivationWithoutDescription_whenAllergyIsActivated() throws Exception {
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        when(mockRxPatient.activateAllergy(42)).thenReturn(true);
        openRxForPatient();
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        when(mockRxPatient.getDemographicNo()).thenReturn(123);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provider1");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient).activateAllergy(42);
        logActionMock.verify(() -> LogAction.addLog(
                eq("provider1"), eq("Activate"), eq("allergy"), eq("42"), any(String.class), eq("123"), isNull()));
        verify(mockAllergy, never()).getAuditString();
    }

    @Test
    @DisplayName("should return forbidden when allergy does not belong to the session patient")
    void shouldReturn403Forbidden_whenAllergyBelongsToDifferentPatient() throws Exception {
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        openRxForPatient();
        when(mockRxPatient.getAllergy(42)).thenReturn(null);

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        verify(mockRxPatient, never()).activateAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }
    @ParameterizedTest(name = "action={0}")
    @NullSource
    @ValueSource(strings = {"activate", "delete"})
    @DisplayName("should refuse the change when the request names no patient, even with Rx open for the fallback patient")
    void shouldReturn403Forbidden_whenRequestNamesNoPatient(String allergyAction) throws Exception {
        // Per-patient Rx state (#3875): a delete/activate that names no patient must not land on
        // the session's last-opened Rx patient.
        mockRequest.setParameter("ID", "42");
        if (allergyAction != null) {
            mockRequest.setParameter("action", allergyAction);
        }
        openRxForPatient();
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(mockRxPatient, never()).getAllergy(anyInt());
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        verify(mockRxPatient, never()).activateAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should refuse the change when the named patient has no Rx open in this session")
    void shouldReturn403Forbidden_whenNamedPatientHasNoRxOpen() throws Exception {
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "456");
        openRxForPatient();

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should re-activate the allergy when the request names the patient")
    void shouldActivateAllergy_whenRequestNamesPatient() throws Exception {
        when(mockRxPatient.activateAllergy(42)).thenReturn(true);
        mockRequest.setParameter("ID", "42");
        mockRequest.setParameter("demographicNo", "123");
        mockRequest.setParameter("action", "activate");
        openRxForPatient();
        when(mockRxPatient.getAllergy(42)).thenReturn(mockAllergy);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("provider1");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        verify(mockRxPatient).activateAllergy(42);
        verify(mockRxPatient, never()).deleteAllergy(anyInt());
    }

    /**
     * Opens Rx for patient 123 in this session (per-patient Rx state, #3875) and seeds the
     * resolver's per-request patient cache with the mock, so no demographic lookup runs.
     */
    private void openRxForPatient() {
        RxSessionBean rxBean = new RxSessionBean();
        rxBean.setDemographicNo(123);
        RxSessionBeanResolver.register(mockRequest.getSession(), rxBean);
        when(mockRxPatient.getDemographicNo()).thenReturn(123);
        mockRequest.setAttribute(RxSessionBeanResolver.PATIENT_REQUEST_ATTRIBUTE, mockRxPatient);
    }

}
