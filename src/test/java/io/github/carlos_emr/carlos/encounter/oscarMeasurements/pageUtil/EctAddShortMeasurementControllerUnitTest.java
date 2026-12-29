/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("security")
class EctAddShortMeasurementControllerUnitTest extends CarlosUnitTestBase {
    @org.junit.jupiter.api.Test
    void shouldRollBackTheBatch_whenAWriteFails() throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMeasurement/AddShortMeasurement");
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(eq(actor), eq("_measurement"), eq("w"), nullable(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(actor), anyInt())).thenReturn(true);
        request.setParameter("method", "addMeasurements");
        request.setParameter("nsp", "101,L1", "102,P1");
        request.setParameter("followUpType", "FLUF");
        try (var servlet = mockStatic(CurrentRequest.class);
             var writer = mockConstruction(FollowupManagement.class, (service, context) ->
                     doNothing().doThrow(new IllegalStateException()).when(service).markFollowupProcedure(
                             anyString(), anyString(), any(String[].class), anyString(), any(), isNull()))) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            var action = newController(EctAddShortMeasurementController.class);
            assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class);
            verify(transactions).rollback(status);
            verify(transactions, never()).commit(any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAuthorizeAllPatientsBeforeWriting_forBothFollowupForms(boolean bulk) throws Exception {
        var request = new MockHttpServletRequest("POST", "/oscarMeasurement/AddShortMeasurement");
        var response = new MockHttpServletResponse();
        var security = createAndRegisterMock(SecurityInfoManager.class);
        var transactions = createAndRegisterMock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = mock(org.springframework.transaction.TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(actor, "_measurement", "w", (String) null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_measurement", "w", "101")).thenReturn(true);
        when(security.hasPrivilege(actor, "_measurement", "w", "102")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(actor, 101)).thenReturn(true);
        if (bulk) {
            request.setParameter("method", "addMeasurements");
            request.setParameter("nsp", "101,L1", "102,P1");
            request.setParameter("followUpType", "FLUF");
        } else {
            request.setParameter("demos", "101", "102");
            request.setParameter("followupType", "FLUF");
            request.setParameter("followupValue", "L1");
        }
        try (var servlet = mockStatic(CurrentRequest.class);
             var writer = mockConstruction(FollowupManagement.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            var action = newController(EctAddShortMeasurementController.class);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(writer.constructed()).isEmpty();
            when(security.isAllowedAccessToPatientRecord(actor, 102)).thenReturn(true);
            action.execute();
            assertThat(writer.constructed()).hasSize(1);
            var service = writer.constructed().getFirst();
            verify(service).markFollowupProcedure(eq("FLUF"), eq("L1"),
                    eq(bulk ? new String[]{"101"} : new String[]{"101", "102"}), eq("999998"), any(), isNull());
            if (bulk) {
                verify(service).markFollowupProcedure(eq("FLUF"), eq("P1"), eq(new String[]{"102"}),
                        eq("999998"), any(), isNull());
            }
            verifyNoMoreInteractions(service);
            verify(transactions).commit(status);
        }
    }
}
