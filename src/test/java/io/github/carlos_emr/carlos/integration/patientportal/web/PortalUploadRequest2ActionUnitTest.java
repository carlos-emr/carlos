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
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalStaffContextResolver;
import io.github.carlos_emr.carlos.integration.patientportal.PortalUploadRequestService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Who may ask a patient to send something, who is named as asking, and what the screen is told.
 * FAKE patient and words.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("patient-portal")
class PortalUploadRequest2ActionUnitTest {
    private static final String OBJECT = "_portal.upload_request";
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final PortalStaffContextResolver resolver = mock(PortalStaffContextResolver.class);
    private final PortalUploadRequestService requests = mock(PortalUploadRequestService.class);
    private final LoggedInInfo session = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final PatientPortalStaffContext staff = new PatientPortalStaffContext("999001", "Dr. FAKE Provider",
            Set.of(PatientPortalStaffContext.PERMISSION_UPLOAD_REQUEST_MANAGE));
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void setUp() {
        request.setMethod("POST");
        request.setParameter("method", "create");
        request.setParameter("demographicNo", "123");
        request.setParameter("need", "FAKE: your last blood test result.");
        request.setParameter("why", "FAKE: to review before your visit.");
        // A browser naming another provider is ignored.
        request.setParameter("providerNo", "999777");
        audit = mockStatic(LogAction.class);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(session);
        when(session.getLoggedInProviderNo()).thenReturn("999001");
        when(security.hasPrivilege(any(), anyString(), anyString(), eq("123"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        when(resolver.resolveForPatient(any(), any(), eq(123))).thenReturn(staff);
        when(requests.isEnabled()).thenReturn(true);
        when(requests.ask(any(), any(), any())).thenReturn(listed("open"));
    }

    @AfterEach
    void tearDown() {
        login.close();
        servlet.close();
        audit.close();
    }

    private static PortalUploadRequestService.Listed listed(String state) {
        return new PortalUploadRequestService.Listed("FAKErefFAKErefFAKEref0", "999001", "FAKE need", "FAKE why", 3,
                1_792_364_400L, 1_792_969_200L, state);
    }

    private JsonNode execute() throws Exception {
        new PortalUploadRequest2Action(security, portal, resolver, requests).execute();
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "DELETE", "post"})
    @DisplayName("should refuse anything but POST before any check or call")
    void shouldRejectUnsafeMethod_beforeAccessOrCalls(String method) throws Exception {
        request.setMethod(method);
        execute();
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(security, resolver, requests, portal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_demographic", OBJECT})
    @DisplayName("should refuse a user without the right for this patient")
    void shouldRefuse_withoutTheRightForThisPatient(String object) throws Exception {
        when(security.hasPrivilege(any(), eq(object), anyString(), eq("123"))).thenReturn(false);
        execute();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(resolver, requests, portal);
    }

    @Test
    @DisplayName("should refuse to create with read only, and still list")
    void shouldRefuseCreate_whenOnlyReadIsHeld() throws Exception {
        when(security.hasPrivilege(any(), eq(OBJECT), eq(SecurityInfoManager.WRITE), eq("123"))).thenReturn(false);
        execute();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(requests, portal);
    }

    @Test
    @DisplayName("should list with read only and say the user may not create")
    void shouldList_whenOnlyReadIsHeld() throws Exception {
        when(security.hasPrivilege(any(), eq(OBJECT), eq(SecurityInfoManager.WRITE), eq("123"))).thenReturn(false);
        request.setParameter("method", "panel");
        when(requests.latest(123, 20)).thenReturn(List.of(listed("open"), listed("expired")));

        JsonNode payload = execute();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(payload.get("enabled").booleanValue()).isTrue();
        assertThat(payload.get("mayCreate").booleanValue()).isFalse();
        assertThat(payload.get("requests")).hasSize(2);
        assertThat(payload.get("requests").get(1).get("state").textValue()).isEqualTo("expired");
        verify(requests, never()).ask(any(), any(), any());
        verifyNoInteractions(portal);
    }

    @Test
    @DisplayName("should ask as the signed-in provider with the defaults and audit the reference only")
    void shouldAskAsSignedInProvider_withDefaults() throws Exception {
        JsonNode payload = execute();

        assertThat(response.getStatus()).isEqualTo(201);
        var asked = ArgumentCaptor.forClass(PortalUploadRequestService.Ask.class);
        verify(requests).ask(asked.capture(), same(portal), same(staff));
        assertThat(asked.getValue().demographicNo()).isEqualTo(123);
        assertThat(asked.getValue().requestingProviderNo()).isEqualTo("999001");
        assertThat(asked.getValue().createdByProviderNo()).isEqualTo("999001");
        assertThat(asked.getValue().requestingProviderName()).isEqualTo("Dr. FAKE Provider");
        assertThat(asked.getValue().maxFiles()).isEqualTo(3);
        assertThat(asked.getValue().days()).isEqualTo(7);
        assertThat(asked.getValue().need()).isEqualTo("FAKE: your last blood test result.");
        assertThat(payload.get("request").get("ref").textValue()).isEqualTo("FAKErefFAKErefFAKEref0");
        // The audit line carries the reference and the patient number, never the words.
        audit.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq("PortalUploadRequest2Action.create"),
                anyString(), anyString(), eq("123"), eq("ref:FAKErefFAKErefFAKEref0")));
    }

    @Test
    @DisplayName("should tell the screen why nothing was sent")
    void shouldTellTheScreen_whyNothingWasSent() throws Exception {
        when(requests.ask(any(), any(), any())).thenThrow(refusal("provider_limit"));

        JsonNode payload = execute();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(payload.toString()).contains("provider_limit")
                .contains("You already have an open request for this patient.");
        audit.verifyNoInteractions();
    }

    @Test
    @DisplayName("should name the staff member's recorded name when it is empty or too long to show")
    void shouldNameTheRecordedName_whenItCannotBeShown() throws Exception {
        when(requests.ask(any(), any(), any())).thenThrow(refusal("bad_provider"));

        JsonNode payload = execute();

        assertThat(payload.toString()).contains("bad_provider")
                .contains("Your name as recorded in CARLOS cannot be shown to the patient.");
        audit.verifyNoInteractions();
    }

    @Test
    @DisplayName("should audit an attempt whose outcome is unknown")
    void shouldAuditAttempt_whenTheOutcomeIsUnknown() throws Exception {
        when(requests.ask(any(), any(), any())).thenThrow(refusal("outcome_unknown"));

        execute();

        assertThat(response.getStatus()).isEqualTo(409);
        audit.verify(() -> LogAction.addLog(any(LoggedInInfo.class),
                eq("PortalUploadRequest2Action.create.unconfirmed"), anyString(), anyString(), eq("123"), anyString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-1", "1.5"})
    @DisplayName("should refuse a count that is not a whole number")
    void shouldRefuseCount_whenNotAWholeNumber(String value) throws Exception {
        request.setParameter("maxFiles", value);
        execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verify(requests, never()).ask(any(), any(), any());
    }

    @Test
    @DisplayName("should refuse a missing patient and an unknown method")
    void shouldRefuse_withoutAPatientOrAKnownMethod() throws Exception {
        request.setParameter("method", "withdraw");
        execute();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(requests, portal);
        verify(security, never()).hasPrivilege(any(), eq(OBJECT), anyString(), anyString());
    }

    private static RuntimeException refusal(String reason) throws Exception {
        var constructor = PortalUploadRequestService.Refusal.class.getDeclaredConstructor(String.class);
        constructor.setAccessible(true);
        return constructor.newInstance(reason);
    }
}
