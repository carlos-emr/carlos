/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalSettings;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDecisionNotRecordedException;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryApplicationService;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosStaffApprovalService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
class PortalDeviceApproval2ActionUnitTest {
    @Test void shouldRefuseMutationGetAndHead_whenApprovalParametersArePresent() throws Exception {
        for (String method : new String[]{"GET", "HEAD"}) {
            var security = mock(SecurityInfoManager.class);
            var request = new MockHttpServletRequest(method, "/demographic/portalDeviceApproval");
            request.setParameter("method", "approveFirst");
            request.setParameter("demographicNo", "6001");
            var response = new MockHttpServletResponse();
            try (var context = mockStatic(ServletActionContext.class)) {
                context.when(ServletActionContext::getRequest).thenReturn(request);
                context.when(ServletActionContext::getResponse).thenReturn(response);
                assertEquals("none", new PortalDeviceApproval2Action(security).execute());
                assertEquals(405, response.getStatus());
                verifyNoInteractions(security);
            }
        }
    }
    @Test void shouldRefuseARemovalSentAsGetOrHead_beforeAnySecurityCheck() throws Exception {
        for (String method : new String[]{"GET", "HEAD"}) {
            var security = mock(SecurityInfoManager.class);
            var request = new MockHttpServletRequest(method, "/demographic/portalDeviceApproval");
            request.setParameter("method", "remove");
            request.setParameter("demographicNo", "6001");
            request.setParameter("deviceKeyId", "A".repeat(43));
            request.setParameter("identityCheck", "in_person");
            request.setParameter("confirmed", "true");
            var response = new MockHttpServletResponse();
            try (var context = mockStatic(ServletActionContext.class)) {
                context.when(ServletActionContext::getRequest).thenReturn(request);
                context.when(ServletActionContext::getResponse).thenReturn(response);
                assertEquals("none", new PortalDeviceApproval2Action(security).execute());
                assertEquals(405, response.getStatus());
                verifyNoInteractions(security);
            }
        }
    }
    @Test void shouldSayNothingChangedAndAskAgain_whenARemovalsAuditEntryCannotBeWritten() throws Exception {
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/demographic/portalDeviceApproval");
        request.setParameter("method", "remove");
        request.setParameter("demographicNo", "6001");
        request.setParameter("deviceKeyId", "A".repeat(43));
        request.setParameter("identityCheck", "in_person");
        request.setParameter("confirmed", "true");
        var response = new MockHttpServletResponse();
        var service = mock(PortalMyCarlosStaffApprovalService.class);
        // The removal rolled back whole (the database test shows the device stays current); here, what staff are told.
        when(service.remove(any(), eq(6001), eq("A".repeat(43)), eq("in_person"), any())).thenThrow(
                new PortalMyCarlosDecisionNotRecordedException(new IllegalStateException("FAKE log table unavailable")));
        try (var context = mockStatic(ServletActionContext.class); var beans = mockStatic(SpringUtils.class);
             var identity = mockStatic(LoggedInInfo.class); var enabled = mockStatic(PortalMyCarlosStaffApprovalService.class);
             var portal = mockStatic(PatientPortalSettings.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            identity.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(mock(LoggedInInfo.class));
            enabled.when(PortalMyCarlosStaffApprovalService::isEnabled).thenReturn(true);
            beans.when(() -> SpringUtils.getBean(PortalMyCarlosStaffApprovalService.class)).thenReturn(service);
            var action = spy(new PortalDeviceApproval2Action(security));
            doAnswer(call -> call.getArgument(0)).when(action).getText(anyString());

            assertEquals("none", action.execute());

            assertEquals(503, response.getStatus(), "a JSON answer, not an error page");
            var json = new ObjectMapper().readTree(response.getContentAsString());
            assertFalse(json.get("ok").booleanValue());
            assertEquals("not_recorded", json.get("reason").textValue());
            assertEquals("mycarlos.approval.error.notRecorded", json.get("message").textValue());
            assertFalse(response.getContentAsString().contains("FAKE log table"), "the cause stays out of the page");
        }
    }
    @Test void shouldRefusePatientWithoutAccess_whenReadingApprovalState() throws Exception {
        var security = mock(SecurityInfoManager.class);
        var request = new MockHttpServletRequest("GET", "/demographic/portalDeviceApproval");
        request.setParameter("demographicNo", "6001");
        var response = new MockHttpServletResponse();
        try (var context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            assertEquals("none", new PortalDeviceApproval2Action(security).execute());
            assertEquals(403, response.getStatus());
        }
    }
    /** The stop-sending line is optional: any failure reading it leaves the panel working (agent 3's review). */
    @Test void shouldLeaveOutTheSendingLine_whenReadingItFailsAnyWay() {
        var service = mock(PortalMyCarlosDeliveryApplicationService.class);
        var info = mock(LoggedInInfo.class);
        var action = new PortalDeviceApproval2Action(mock(SecurityInfoManager.class));
        try (var settings = mockStatic(PortalMyCarlosDeliveryApplicationService.class);
             var spring = mockStatic(SpringUtils.class);
             var log = LogCapture.forLogger(PortalDeviceApproval2Action.class)) {
            settings.when(PortalMyCarlosDeliveryApplicationService::isEnabled).thenReturn(true);
            spring.when(() -> SpringUtils.getBean(PortalMyCarlosDeliveryApplicationService.class)).thenReturn(service);
            doThrow(new IllegalArgumentException("FAKE detail for patient 6001")).when(service).sending(info, 6001);
            assertNull(action.sendingOf(info, 6001));
            assertEquals(List.of("myCarlos sending line unavailable: java.lang.IllegalArgumentException"), log.messages());
            doThrow(new IllegalStateException("off")).when(service).sending(info, 6001);
            assertNull(action.sendingOf(info, 6001));
            var stopped = new PortalMyCarlosDeliveryApplicationService.Sending(true, "patient", Instant.ofEpochSecond(1_800_000_000L));
            doReturn(Optional.of(stopped)).when(service).sending(info, 6001);
            assertSame(stopped, action.sendingOf(info, 6001));
            assertEquals(1, log.messages().size());
        }
    }
}
