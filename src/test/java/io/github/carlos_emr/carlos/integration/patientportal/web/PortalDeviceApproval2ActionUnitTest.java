/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryApplicationService;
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
