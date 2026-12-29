/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.fax.admin;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClient;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderException;
import io.github.carlos_emr.carlos.fax.provider.FaxProviderClientFactory;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ManageFaxesController}: the exact-POST 405 gate on the mutator
 * dispatch targets (CancelFax/ResendFax/SetCompleted), the {@code _admin.fax}
 * privilege gates, the provider-abstracted CancelFax flow, and the null-safe
 * fetchFaxStatus filter handling.
 *
 * <p>This is the focused conditional-mutator test required by
 * {@code MutatorActionGetRejectionContractUnitTest} for this action.</p>
 */
@DisplayName("ManageFaxesController unit tests")
@Tag("unit")
@Tag("fax")
class ManageFaxesControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private FaxManager faxManager;
    private DocumentAttachmentManager documentAttachmentManager;
    private FaxProviderClientFactory faxProviderClientFactory;
    private FaxJobDao faxJobDao;
    private FaxConfigDao faxConfigDao;
    private FaxClientLogDao faxClientLogDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private void setUpCommonMocks() {
        securityInfoManager = mock(SecurityInfoManager.class);
        faxManager = mock(FaxManager.class);
        documentAttachmentManager = mock(DocumentAttachmentManager.class);
        faxProviderClientFactory = mock(FaxProviderClientFactory.class);
        faxJobDao = mock(FaxJobDao.class);
        faxConfigDao = mock(FaxConfigDao.class);
        faxClientLogDao = mock(FaxClientLogDao.class);

        request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        response = new MockHttpServletResponse();

        // Register mocks BEFORE construction: the action (and its FaxController parent)
        // resolves all of these via SpringUtils.getBean in field initializers.
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(FaxManager.class, faxManager);
        registerMock(DocumentAttachmentManager.class, documentAttachmentManager);
        registerMock(FaxProviderClientFactory.class, faxProviderClientFactory);
        registerMock(FaxJobDao.class, faxJobDao);
        registerMock(FaxConfigDao.class, faxConfigDao);
        registerMock(FaxClientLogDao.class, faxClientLogDao);
    }

    private void grantAdminFaxWrite(boolean granted) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("w"), isNull()))
                .thenReturn(granted);
    }

    private FaxJob waitingFaxJob(Integer id, Long providerJobId) {
        FaxJob faxJob = new FaxJob();
        faxJob.setId(id);
        faxJob.setJobId(providerJobId);
        faxJob.setStatus(FaxJob.STATUS.WAITING);
        faxJob.setFax_line("4165550100");
        faxJob.setUser("123456");
        return faxJob;
    }

    private FaxConfig activeSrfaxConfig() {
        FaxConfig faxConfig = new FaxConfig();
        faxConfig.setId(1);
        faxConfig.setActive(true);
        faxConfig.setFaxNumber("4165550100");
        faxConfig.setFaxUser("123456");
        faxConfig.setProviderType(FaxConfig.ProviderType.SRFAX);
        return faxConfig;
    }

    private static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> rejectedMutationMethods() {
        return java.util.stream.Stream.of("CancelFax", "ResendFax", "SetCompleted", "VerifyDelivery")
                .flatMap(mutator -> java.util.stream.Stream.of("GET", "HEAD", "PUT", "PATCH", "DELETE",
                        "OPTIONS", "TRACE", "post", "PoSt", "POſT")
                        .map(verb -> org.junit.jupiter.params.provider.Arguments.of(mutator, verb)));
    }

    @ParameterizedTest(name = "{1} method={0} is rejected with 405 before dispatch")
    @org.junit.jupiter.params.provider.MethodSource("rejectedMutationMethods")
    @DisplayName("should send 405 on non-POST with a mutator method before any side effect")
    void shouldSend405_onNonPostWithMutatorMethod(String mutatorMethod, String verb) {
        setUpCommonMocks();
        request.setMethod(verb);
        request.setParameter("method", mutatorMethod);
        request.setParameter("jobId", "5");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ManageFaxesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(response.getErrorMessage()).isEqualTo("Method not allowed");
            // The verb gate must fire before any DAO lookup or provider call.
            verifyNoInteractions(faxJobDao, faxConfigDao, faxClientLogDao, faxManager,
                    faxProviderClientFactory, securityInfoManager, documentAttachmentManager);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"delivered", "notDelivered", "unknown"})
    void shouldRequireExplicitOutcome_whenVerifyingFax(String outcome) throws Exception {
        setUpCommonMocks();
        request.setMethod("POST");
        request.setParameter("method", "VerifyDelivery");
        request.setParameter("outcome", outcome);
        request.setParameter("jobId", "5");
        try (var context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            var action = newController(ManageFaxesController.class);
            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(faxManager);
            grantAdminFaxWrite(true);
            if ("unknown".equals(outcome)) {
                action.execute();
                assertThat(response.getStatus()).isEqualTo(400);
                verifyNoInteractions(faxManager);
            } else {
                boolean delivered = "delivered".equals(outcome);
                when(faxManager.verifyOutboundFax(any(), eq(5), eq(delivered))).thenReturn(true);
                action.execute();
                verify(faxManager).verifyOutboundFax(any(), eq(5), eq(delivered));
                assertThat(response.getContentAsString()).contains("success", "true");
            }
        }
    }

    @Test
    void shouldReturnLocalisedReason_whenResendRejectsTypedNumber() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        request.setMethod("POST");
        request.setParameter("method", "ResendFax");
        request.setParameter("jobId", "123");
        request.setParameter("faxNumber", "604-555-010");
        request.addHeader("Accept-Language", "en");
        try (var servlet = mockStatic(CurrentRequest.class); var service = mockStatic(FaxManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            service.when(FaxManager::isEnabled).thenReturn(true);
            when(faxManager.resendFax(any(), eq("123"), eq("604-555-010"))).thenAnswer(invocation ->
                    io.github.carlos_emr.carlos.fax.provider.FaxDestination.readTyped(invocation.getArgument(2)));
            newController(ManageFaxesController.class).execute();
            var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString());
            assertThat(json.path("success").asBoolean()).isFalse();
            assertThat(json.path("messageKey").asText()).isEqualTo("phone.error.digitCount");
            assertThat(json.path("message").asText()).contains("9").doesNotContain("604");
            verifyNoInteractions(faxJobDao, faxProviderClientFactory);
        }
    }

    @Test
    @DisplayName("should send 405 on HEAD with method CancelFax before any side effect")
    void shouldSend405_onHeadCancelFax() {
        setUpCommonMocks();
        request.setMethod("HEAD");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "5");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ManageFaxesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(faxJobDao);
            verifyNoInteractions(faxProviderClientFactory);
        }
    }

    @Test
    @DisplayName("should throw SecurityException when the admin fax write privilege is missing on CancelFax")
    void shouldThrowSecurityException_whenCancelFaxWritePrivilegeMissing() {
        setUpCommonMocks();
        grantAdminFaxWrite(false);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "5");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            ManageFaxesController action = newController(ManageFaxesController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin.fax)");
            verifyNoInteractions(faxJobDao);
            verifyNoInteractions(faxProviderClientFactory);
        }
    }

    @Test
    @DisplayName("should permit CancelFax for a user holding only the broader admin privilege")
    void shouldPermitCancelFax_forBroaderAdminPrivilege() {
        // Mirrors the ViewManageFaxes gate and manageFaxes.jsp: _admin OR _admin.fax opens the
        // page, so either object must also drive its endpoints (review finding on privilege drift).
        setUpCommonMocks();
        grantAdminFaxWrite(false);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        // No jobId: the request passes the privilege gate and stops at the 400 validation.

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            ManageFaxesController action = newController(ManageFaxesController.class);
            action.execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    @DisplayName("should send 400 without any DAO lookup when the CancelFax jobId parameter is missing")
    void shouldSend400_whenCancelFaxJobIdMissing() {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ManageFaxesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            // Param validation fails before the DAO is ever consulted.
            verifyNoInteractions(faxJobDao);
            verifyNoInteractions(faxProviderClientFactory);
        }
    }

    @Test
    @DisplayName("should send 400 without a merge when the CancelFax jobId is unknown")
    void shouldSend400_whenCancelFaxJobIdUnknown() {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(99))).thenReturn(null);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "99");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ManageFaxesController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verify(faxJobDao, never()).merge(any());
            verifyNoInteractions(faxProviderClientFactory);
        }
    }

    @Test
    @DisplayName("should cancel at the provider and merge CANCELLED when the provider confirms cancellation")
    void shouldReportSuccess_whenProviderConfirmsCancellation() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        FaxJob faxJob = waitingFaxJob(5, 123L);
        FaxConfig faxConfig = activeSrfaxConfig();
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(5))).thenReturn(faxJob);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(faxConfig);

        FaxProviderClient providerClient = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(faxConfig)).thenReturn(providerClient);
        FaxJob cancelled = new FaxJob();
        cancelled.setId(5);
        cancelled.setStatus(FaxJob.STATUS.CANCELLED);
        cancelled.setStatusString("Fax Cancelled");
        when(providerClient.cancelFax(faxConfig, faxJob)).thenReturn(cancelled);

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "5");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            ArgumentCaptor<FaxJob> mergedCaptor = ArgumentCaptor.forClass(FaxJob.class);
            verify(faxJobDao).merge(mergedCaptor.capture());
            assertThat(mergedCaptor.getValue().getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
            assertThat(mergedCaptor.getValue().getStatusString()).isEqualTo("Fax Cancelled");
            assertThat(response.getContentAsString()).contains("\"success\":true");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(longs = 123L)
    void shouldRequireManualCancellation_whenLineIsRetired(Long remoteId) throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        FaxJob job = waitingFaxJob(7, remoteId);
        if (remoteId != null) job.setStatus(FaxJob.STATUS.SENT);
        FaxConfig retired = activeSrfaxConfig();
        retired.setProviderType(FaxConfig.ProviderType.MIDDLEWARE);
        when(faxJobDao.find((Object) Integer.valueOf(7))).thenReturn(job);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(retired);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "7");
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ManageFaxesController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false", "manually");
            assertThat(job.getStatus()).isEqualTo(remoteId == null ? FaxJob.STATUS.WAITING : FaxJob.STATUS.SENT);
            verifyNoInteractions(faxProviderClientFactory);
            verify(faxJobDao, never()).merge(any());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldNeverContactProvider_whenLocalOnlyRequestSucceedsOrBecomesStale(boolean cancelled) throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "7");
        request.setParameter("localOnly", "true");
        when(faxJobDao.cancelBlockedWaitingJob(7)).thenReturn(cancelled);
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ManageFaxesController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":" + cancelled);
            verify(faxJobDao).cancelBlockedWaitingJob(7);
            verifyNoInteractions(faxProviderClientFactory, faxConfigDao);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should confirm cancellation only if the waiting fax was still available under lock")
    void shouldConfirmOnlyLocalCancellation_whenJobWasWaitingAtLookup(boolean cancelled) throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        FaxJob faxJob = waitingFaxJob(7, null);
        FaxConfig faxConfig = activeSrfaxConfig();
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(7))).thenReturn(faxJob);
        when(faxJobDao.cancelWaiting(7, "4165550100")).thenReturn(cancelled);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(faxConfig);

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "7");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            // A local cancellation that lost to the sender must never merge the stale row.
            verifyNoInteractions(faxProviderClientFactory);
            verify(faxJobDao).cancelWaiting(7, "4165550100");
            verify(faxJobDao, never()).merge(any());
            assertThat(response.getContentAsString()).contains("\"success\":" + cancelled);
        }
    }

    @Test
    @DisplayName("should refuse provider cancellation when the line belongs to another account")
    void shouldRefuseProviderCancellation_whenLineBelongsToAnotherAccount() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        FaxJob faxJob = waitingFaxJob(11, 456L);
        faxJob.setStatus(FaxJob.STATUS.SENT);
        faxJob.setUser("654321");
        when(faxJobDao.find((Object) Integer.valueOf(11))).thenReturn(faxJob);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(activeSrfaxConfig());

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "11");
        try (MockedStatic<CurrentRequest> context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            verifyNoInteractions(faxProviderClientFactory);
            verify(faxJobDao, never()).merge(any());
            assertThat(faxJob.getStatus()).isEqualTo(FaxJob.STATUS.SENT);
            assertThat(response.getContentAsString()).contains("\"success\":false", "original account");
        }
    }

    @Test
    @DisplayName("should route a SENT job with a provider id through the provider cancel")
    void shouldCancelAtProvider_forSentJobWithProviderId() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        // The headline behavior change of this PR: a SENT job is no longer silently marked
        // cancelled locally - it goes to the provider (SRFax Stop_Fax) and the provider's
        // outcome is what gets persisted.
        FaxJob faxJob = waitingFaxJob(11, 456L);
        faxJob.setStatus(FaxJob.STATUS.SENT);
        FaxConfig faxConfig = activeSrfaxConfig();
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(11))).thenReturn(faxJob);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(faxConfig);

        FaxProviderClient providerClient = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(faxConfig)).thenReturn(providerClient);
        FaxJob cancelled = new FaxJob();
        cancelled.setId(11);
        cancelled.setStatus(FaxJob.STATUS.CANCELLED);
        cancelled.setStatusString("Fax cancelled but partially sent");
        when(providerClient.cancelFax(faxConfig, faxJob)).thenReturn(cancelled);

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "11");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            verify(providerClient).cancelFax(faxConfig, faxJob);
            ArgumentCaptor<FaxJob> mergedCaptor = ArgumentCaptor.forClass(FaxJob.class);
            verify(faxJobDao).merge(mergedCaptor.capture());
            assertThat(mergedCaptor.getValue().getStatus()).isEqualTo(FaxJob.STATUS.CANCELLED);
            assertThat(response.getContentAsString())
                    .contains("\"success\":true")
                    .contains("Fax cancelled but partially sent");
        }
    }

    @Test
    @DisplayName("should report failure without persisting when the provider cancel throws")
    void shouldReportFailureWithoutMerge_whenProviderCancelThrows() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        FaxJob faxJob = waitingFaxJob(12, 789L);
        FaxConfig faxConfig = activeSrfaxConfig();
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(12))).thenReturn(faxJob);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(faxConfig);

        FaxProviderClient providerClient = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(faxConfig)).thenReturn(providerClient);
        when(providerClient.cancelFax(faxConfig, faxJob))
                .thenThrow(new FaxProviderException("PRIVATE_PROVIDER_MESSAGE", new IllegalStateException("PRIVATE_PROVIDER_CAUSE")));

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "12");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ManageFaxesController.class)) {
                newController(ManageFaxesController.class).execute();
                assertThat(logs.messages()).anyMatch(message -> message.contains("cancel could not be confirmed"));
                assertThat(logs.messages().toString()).doesNotContain("PRIVATE_PROVIDER");
                assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
            }

            // A failed provider cancel must not rewrite the job's state.
            verify(faxJobDao, never()).merge(any());
            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Unable to confirm fax cancellation. Check the fax status before retrying.")
                    .doesNotContain("PRIVATE_PROVIDER");
        }
    }

    @Test
    @DisplayName("should send 400 for a non-numeric jobId on SetCompleted")
    void shouldSend400_forNonNumericSetCompletedJobId() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        request.setMethod("POST");
        request.setParameter("method", "SetCompleted");
        request.setParameter("jobId", "abc");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            // Malformed input is a 400 like the sibling CancelFax, not a 500 through the error page.
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verify(faxJobDao, never()).merge(any());
        }
    }

    @Test
    @DisplayName("should report failure with the provider message when the fax already transmitted")
    void shouldReportFailure_whenProviderSaysFaxAlreadyTransmitted() throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);

        FaxJob faxJob = waitingFaxJob(5, 123L);
        FaxConfig faxConfig = activeSrfaxConfig();
        // CancelFax passes an Integer, binding the find(Object) overload.
        when(faxJobDao.find((Object) Integer.valueOf(5))).thenReturn(faxJob);
        when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(faxConfig);

        FaxProviderClient providerClient = mock(FaxProviderClient.class);
        when(faxProviderClientFactory.getClient(faxConfig)).thenReturn(providerClient);
        FaxJob transmitted = new FaxJob();
        transmitted.setId(5);
        transmitted.setStatus(FaxJob.STATUS.SENT);
        transmitted.setStatusString("Fax transmission completed");
        when(providerClient.cancelFax(faxConfig, faxJob)).thenReturn(transmitted);

        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "5");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            ArgumentCaptor<FaxJob> mergedCaptor = ArgumentCaptor.forClass(FaxJob.class);
            verify(faxJobDao).merge(mergedCaptor.capture());
            // The provider outcome is persisted verbatim; success stays false.
            assertThat(mergedCaptor.getValue().getStatus()).isEqualTo(FaxJob.STATUS.SENT);
            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("Fax transmission completed");
        }
    }

    @Test
    @DisplayName("should throw SecurityException when the admin fax read privilege is missing on fetchFaxStatus")
    void shouldThrowSecurityException_whenFetchFaxStatusReadPrivilegeMissing() {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("r"), isNull()))
                .thenReturn(false);
        request.setMethod("POST");
        request.setParameter("method", "fetchFaxStatus");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            ManageFaxesController action = newController(ManageFaxesController.class);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("(_admin.fax)");
            verifyNoInteractions(faxJobDao);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("should safely treat absent or invalid date filters as null without exposing submitted text")
    void shouldReturnFaxstatus_whenFilterParametersAbsentOrInvalid(boolean invalidDates) {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("r"), isNull()))
                .thenReturn(true);
        when(faxJobDao.getFaxStatusByDateDemographicProviderStatusTeam(
                isNull(), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(Collections.emptyList());
        when(faxClientLogDao.findClientLogbyFaxIds(any())).thenReturn(Collections.emptyList());

        request.setMethod("POST");
        request.setParameter("method", "fetchFaxStatus");
        if (invalidDates) {
            request.setParameter("dateBegin", "PRIVATE_DATE_BEGIN\nforged-log-entry");
            request.setParameter("dateEnd", "PRIVATE_DATE_END\nforged-log-entry");
        }
        // Deliberately no status/team/oscarUser/demographic_no/date params: the
        // constant-first comparisons must treat them all as null filters.

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class);
             var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ManageFaxesController.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            String result = newController(ManageFaxesController.class).execute();

            assertThat(result).isEqualTo("faxstatus");
            if (invalidDates) {
                assertThat(logs.messages().stream().filter(message -> message.contains("Unparseable fax status")).toList()).hasSize(2);
            }
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_DATE", "forged-log-entry");
            verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                    isNull(), isNull(), isNull(), isNull(), isNull(), isNull());
        }
    }

    @Test
    @DisplayName("should send 400 without a merge when the SetCompleted jobId is unknown")
    void shouldSend400_whenSetCompletedJobIdUnknown() {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        when(faxJobDao.find(99)).thenReturn(null);
        request.setMethod("POST");
        request.setParameter("method", "SetCompleted");
        request.setParameter("jobId", "99");

        try (MockedStatic<CurrentRequest> servletActionContextMock = mockStatic(CurrentRequest.class)) {
            servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
            servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

            newController(ManageFaxesController.class).execute();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verify(faxJobDao, never()).merge(any());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false", "true,false", "true,true"})
    void shouldAcknowledgeResend_onlyWhenEnabledAndQueued(boolean enabled, boolean queued) throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        request.setMethod("POST");
        request.setParameter("method", "ResendFax");
        request.setParameter("jobId", "123");
        request.setParameter("faxNumber", "4165550100");
        try (var servlet = mockStatic(CurrentRequest.class); var service = mockStatic(FaxManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            service.when(FaxManager::isEnabled).thenReturn(enabled);
            if (enabled) when(faxManager.resendFax(any(), eq("123"), eq("4165550100"))).thenReturn(queued);
            newController(ManageFaxesController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":" + queued);
            if (!enabled) verifyNoInteractions(faxManager);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRejectCancellation_whenLocalFlagIsMalformedOrJobAlreadyComplete(boolean malformed) throws Exception {
        setUpCommonMocks();
        grantAdminFaxWrite(true);
        request.setMethod("POST");
        request.setParameter("method", "CancelFax");
        request.setParameter("jobId", "7");
        if (malformed) {
            request.setParameter("localOnly", "false");
        } else {
            FaxJob job = waitingFaxJob(7, 75L);
            job.setStatus(FaxJob.STATUS.COMPLETE);
            when(faxJobDao.find((Object) Integer.valueOf(7))).thenReturn(job);
            when(faxConfigDao.getConfigByNumber("4165550100")).thenReturn(activeSrfaxConfig());
        }
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            newController(ManageFaxesController.class).execute();
            assertThat(response.getContentAsString()).contains("\"success\":false");
            verifyNoInteractions(faxProviderClientFactory);
            if (malformed) verifyNoInteractions(faxJobDao, faxConfigDao);
            verify(faxJobDao, never()).merge(any());
        }
    }

    @Test
    void shouldIncludeTheLastMillisecond_whenFilteringASingleFaxDay() {
        setUpCommonMocks();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.fax"), eq("r"), isNull()))
                .thenReturn(true);
        request.setMethod("POST");
        request.setParameter("method", "fetchFaxStatus");
        request.setParameter("dateBegin", "2026-03-08");
        request.setParameter("dateEnd", "2026-03-08");
        try (var actions = mockStatic(CurrentRequest.class)) {
            actions.when(CurrentRequest::getRequest).thenReturn(request);
            actions.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(ManageFaxesController.class).execute()).isEqualTo("faxstatus");
            var start = org.mockito.ArgumentCaptor.forClass(java.util.Date.class);
            var end = org.mockito.ArgumentCaptor.forClass(java.util.Date.class);
            verify(faxJobDao).getFaxStatusByDateDemographicProviderStatusTeam(
                    isNull(), isNull(), isNull(), isNull(), start.capture(), end.capture());
            var format = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
            assertThat(format.format(start.getValue())).isEqualTo("2026-03-08 00:00:00.000");
            assertThat(format.format(end.getValue())).isEqualTo("2026-03-08 23:59:59.999");
        }
    }
}
