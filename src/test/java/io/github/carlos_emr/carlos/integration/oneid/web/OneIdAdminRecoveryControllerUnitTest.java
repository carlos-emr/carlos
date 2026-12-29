/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService.UnlinkRequest;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService.ReconciliationSummary;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService.UnsentNotice;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService.ConfirmationRequest;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService.ConfirmationResult;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService.Outcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pins the OneId administrator recovery action ({@code OneIdAdminRecoveryController}): the single
 * privilege it asks for whatever the method, which methods it answers and what a GET may carry,
 * the reason-code rule, and what the two recovery operations hand to their services.
 *
 * <p>This class pins the action as it is. Both recovery operations act on every identity link of
 * the deployment or on one named account, so the checks that come before them are the point.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("OneId administrator recovery action: privilege, method, reason code and operations")
class OneIdAdminRecoveryControllerUnitTest {

    private static final String RECOVERY = "_admin.oneid.recovery";
    private static final String DEPLOYMENT = "fake-deployment";
    private static final Instant NOW = Instant.parse("2026-12-10T15:00:00Z");

    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdAccountLinkDao linkDao = mock(OneIdAccountLinkDao.class);
    private final OneIdAccountLinkService linkService = mock(OneIdAccountLinkService.class);
    private final OneIdLifecycleInvalidationService lifecycleService = mock(OneIdLifecycleInvalidationService.class);
    private final OneIdSupervisedLinkService supervisedLinkService = mock(OneIdSupervisedLinkService.class);
    private final OneIdNotificationOutboxDao outboxDao = mock(OneIdNotificationOutboxDao.class);
    private final OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
    private final List<OneIdAccountLink> links = List.of(mock(OneIdAccountLink.class));

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(linkDao.findAllByDeploymentId(any(byte[].class))).thenReturn(links);
    }

    private OneIdAdminRecoveryController action(OneIdActionScenario scenario) {
        return newController(OneIdAdminRecoveryController.class, OneIdActionScenario.ontario(), scenario.securityInfoManager,
                runtimeLoader, linkDao, linkService, lifecycleService, supervisedLinkService,
                mock(OneIdAccountNameResolver.class));
    }

    private void verifyNoRecoveryWork() {
        verifyNoInteractions(linkService, lifecycleService);
    }

    @ParameterizedTest(name = "a {0} needs write, so everything but {1} write refuses it")
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    @DisplayName("should refuse naming the recovery object when only its read right is granted, whatever the method")
    void shouldRefuseNamingTheObject_whenOnlyReadIsGrantedForAnyMethod(String method) {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantEverythingBut(RECOVERY, "w");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.recovery)");
            verifyNoInteractions(linkDao);
            verifyNoRecoveryWork();
        }
    }

    @Test
    @DisplayName("should show the active links when only the recovery object with write is granted")
    void shouldShowTheLinks_whenOnlyTheRecoveryWriteRightIsGranted() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(RECOVERY, "w");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, RECOVERY, "w", null);
            verify(scenario.securityInfoManager, never())
                    .hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull());
        }
    }

    @Test
    @DisplayName("should refuse naming the recovery object when the session holds no signed-in user")
    void shouldRefuseNamingTheObject_whenThereIsNoSignedInUser() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();
            scenario.grantOnly(RECOVERY, "w");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.recovery)");
        }
    }

    @ParameterizedTest(name = "a {0} request is answered 405 with Allow GET, HEAD, POST")
    @ValueSource(strings = {"PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 with Allow GET, HEAD, POST when the method is not GET, HEAD or POST")
    void shouldAnswer405_whenTheMethodIsNotGetHeadOrPost(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(RECOVERY, "w");

            DeclaredMethods.refuse(action(scenario), "execute", scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
            verifyNoInteractions(linkDao);
            verifyNoRecoveryWork();
        }
    }

    @ParameterizedTest(name = "a {0} carrying {1}={2} is answered 405 with Allow POST")
    @CsvSource({
            "GET,operation,disableAndReconcile",
            "HEAD,operation,emergencyUnlink",
            "GET,targetSecurityNo,17",
            "HEAD,targetSecurityNo,17"})
    @DisplayName("should answer 405 with Allow POST when a GET or HEAD carries an operation or a target")
    void shouldAnswer405WithAllowPost_whenAGetCarriesAnOperationOrATarget(String method, String name, String value)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter(name, value);
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(linkDao);
            verifyNoRecoveryWork();
        }
    }

    @ParameterizedTest(name = "a plain {0} shows the deployment's links and does nothing else")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should show the deployment's active links and run no operation on a plain GET or HEAD")
    void shouldShowTheLinksAndRunNothing_whenTheRequestIsAPlainGetOrHead(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(RECOVERY, "w");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            ArgumentCaptor<byte[]> deployment = ArgumentCaptor.forClass(byte[].class);
            verify(linkDao).findAllByDeploymentId(deployment.capture());
            assertThat(new String(deployment.getValue(), StandardCharsets.UTF_8)).isEqualTo(DEPLOYMENT);
            assertThat(scenario.request.getAttribute("oneIdActiveLinks")).isSameAs(links);
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isNull();
            assertThat(scenario.response.getHeader("Cache-Control")).contains("no-store");
            verifyNoRecoveryWork();
        }
    }

    @Test
    @DisplayName("should answer 404 and touch nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");

            String result = newController(OneIdAdminRecoveryController.class, OneIdActionScenario.notOntario(),
                    scenario.securityInfoManager, runtimeLoader, linkDao, linkService, lifecycleService,
                    supervisedLinkService, mock(OneIdAccountNameResolver.class)).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(runtimeLoader, linkDao);
            verifyNoRecoveryWork();
        }
    }

    @ParameterizedTest(name = "reason=\"{0}\" is refused with the reason-code message")
    @ValueSource(strings = {"", "BOGUS", "CREDENTIAL", "CREDENTIAL_LOST_", "ADMIN-RECOVERY"})
    @DisplayName("should refuse the operation with the reason-code message when the reason is not one of the five")
    void shouldRefuseWithTheReasonMessage_whenTheReasonIsNotAllowed(String reason) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", reason);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdRecoveryError"))
                    .isEqualTo("A valid operational recovery reason code must be selected.");
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isNull();
            verifyNoRecoveryWork();
            verify(linkDao).findAllByDeploymentId(any(byte[].class));
        }
    }

    @Test
    @DisplayName("should refuse the operation with the reason-code message when no reason is sent")
    void shouldRefuseWithTheReasonMessage_whenNoReasonIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("targetSecurityNo", "17");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdRecoveryError"))
                    .isEqualTo("A valid operational recovery reason code must be selected.");
            verifyNoRecoveryWork();
        }
    }

    @ParameterizedTest(name = "reason {0} is accepted")
    @ValueSource(strings = {"CREDENTIAL_LOST", "ACCOUNT_COMPROMISE", "STAFF_DEPARTURE", "POST_CDS_RECONCILE",
            "ADMIN_RECOVERY"})
    @DisplayName("should hand each of the five reason codes to the reconcile service")
    void shouldReconcileWithTheReason_whenTheReasonIsOneOfTheFive(String reason) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", reason);
            when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString()))
                    .thenReturn(new ReconciliationSummary(1, 2, 3, "REF-9"));

            action(scenario).execute(scenario.request, scenario.response);

            verify(lifecycleService).disableAndReconcileLinks(OneIdActionScenario.SECURITY_NO, reason,
                    OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @Test
    @DisplayName("should trim and upper-case the reason before it is checked and handed on")
    void shouldNormaliseTheReason_whenItHasSpacesAndLowerCase() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", "  staff_departure ");
            when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString()))
                    .thenReturn(new ReconciliationSummary(0, 0, 0, "REF-9"));

            action(scenario).execute(scenario.request, scenario.response);

            verify(lifecycleService).disableAndReconcileLinks(OneIdActionScenario.SECURITY_NO, "STAFF_DEPARTURE",
                    OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @Test
    @DisplayName("should show the summary and support reference when the reconcile succeeds")
    void shouldShowTheSummaryAndReference_whenTheReconcileSucceeds() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", "ACCOUNT_COMPROMISE");
            ReconciliationSummary summary = new ReconciliationSummary(1, 2, 3, "REF-9");
            when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString())).thenReturn(summary);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdReconcileSummary")).isSameAs(summary);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-9");
            assertThat(scenario.request.getAttribute("oneIdActiveLinks")).isSameAs(links);
            verifyNoInteractions(linkService);
        }
    }

    @Test
    @DisplayName("should put the named unsent notice back in the queue and record who did it")
    void shouldQueueTheNoticeAgain_whenTheAdministratorAsksForIt() throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(DEPLOYMENT, OneIdNotificationOutboxService.STATUS_EXHAUSTED);
        when(outboxDao.find(7L)).thenReturn(notice);
        when(auditService.record(anyString(), anyString(), anyString(), anyString(), any(), any(), any(), anyString(),
                any(), anyString())).thenReturn("ONEID-FAKE");

        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            retry(scenario, "7");

            assertThat(scenario.request.getAttribute("oneIdRecoveryError")).isNull();
            assertThat(scenario.request.getAttribute("oneIdNoticeQueued")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("ONEID-FAKE");
        }

        assertThat(notice.getStatus()).isEqualTo(OneIdNotificationOutboxService.STATUS_PENDING);
        assertThat(notice.getAttemptCount()).isZero();
        assertThat(notice.getNextRetryAt()).isEqualTo(NOW);
        verify(outboxDao).merge(notice);
        verify(auditService).record(DEPLOYMENT, "ONEID_NOTICE_REQUEUED", "SUCCESS", "ADMIN_RETRY", 4107,
                OneIdActionScenario.SECURITY_NO, null, OneIdActionScenario.REMOTE_ADDR, null, "outboxId=7");
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "sent in the meantime, fake-deployment, SENT, 7",
            "queued in the meantime, fake-deployment, PENDING, 7",
            "of another deployment, other-deployment, EXHAUSTED, 7",
            "that does not exist, fake-deployment, EXHAUSTED, 8",
            "that is not named, fake-deployment, EXHAUSTED, x"})
    @DisplayName("should change nothing and say so when the notice is not waiting to be sent again")
    void shouldChangeNothing_whenTheNoticeIsNotWaiting(String which, String deployment, String status, String id)
            throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(deployment, status);
        when(outboxDao.find(7L)).thenReturn(notice);

        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            retry(scenario, id);

            assertThat(scenario.request.getAttribute("oneIdNoticeQueued")).isNull();
            assertThat(scenario.request.getAttribute("oneIdRecoveryErrorKey"))
                    .isEqualTo("oneid.admin.recovery.notices.ended");
        }

        assertThat(notice.getStatus()).isEqualTo(status);
        assertThat(notice.getAttemptCount()).isEqualTo(5);
        verify(outboxDao, never()).merge(any());
        verifyNoInteractions(auditService);
    }

    @Test
    @DisplayName("should list the unsent notices of this deployment without the address or the text")
    void shouldListTheUnsentNotices_forTheRecoveryPage() throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(DEPLOYMENT, OneIdNotificationOutboxService.STATUS_EXHAUSTED);
        when(outboxDao.findByDeploymentAndStatus(
                eq(DEPLOYMENT.getBytes(StandardCharsets.UTF_8)), eq("EXHAUSTED"), anyInt())).thenReturn(List.of(notice));

        try (OneIdActionScenario scenario = new OneIdActionScenario("GET");
                MockedStatic<SpringUtils> beans = noticeBeans()) {
            scenario.grantOnly(RECOVERY, "w");
            assertThat(action(scenario).execute(scenario.request, scenario.response)).isEqualTo(PageSupport.SUCCESS);

            assertThat(scenario.request.getAttribute("oneIdUnsentNotices")).isEqualTo(List.of(new UnsentNotice(
                    7L, 4107, "ACCOUNT_LINKED", Date.from(NOW.minusSeconds(1800)), Date.from(NOW.minusSeconds(60)), false)));
            assertThat(scenario.request.getAttribute("oneIdUnsentNoticesUnreadable")).isNull();
        }
    }

    @Test
    @DisplayName("should still show the page when the notices cannot be read")
    void shouldShowThePage_whenTheNoticesCannotBeRead() throws Exception {
        when(outboxDao.findByDeploymentAndStatus(any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("FAKE store failure"));

        try (OneIdActionScenario scenario = new OneIdActionScenario("GET");
                MockedStatic<SpringUtils> beans = noticeBeans()) {
            scenario.grantOnly(RECOVERY, "w");
            assertThat(action(scenario).execute(scenario.request, scenario.response)).isEqualTo(PageSupport.SUCCESS);

            assertThat(scenario.request.getAttribute("oneIdUnsentNoticesUnreadable")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdActiveLinks")).isEqualTo(links);
        }
    }

    private void retry(OneIdActionScenario scenario, String outboxId) throws Exception {
        scenario.grantOnly(RECOVERY, "w");
        scenario.request.setParameter("operation", "retryNotification");
        scenario.request.setParameter("outboxId", outboxId);
        try (MockedStatic<SpringUtils> beans = noticeBeans()) {
            assertThat(action(scenario).execute(scenario.request, scenario.response)).isEqualTo(PageSupport.SUCCESS);
        }
    }

    /** The real outbox service over a mocked table; the action asks Spring for it. */
    private MockedStatic<SpringUtils> noticeBeans() {
        OneIdNotificationOutboxService outbox = new OneIdNotificationOutboxService(
                outboxDao, mock(OneIdEnvelopeCipher.class), Clock.fixed(NOW, ZoneOffset.UTC));
        MockedStatic<SpringUtils> beans = mockStatic(SpringUtils.class);
        beans.when(() -> SpringUtils.getBean(OneIdNotificationOutboxService.class)).thenReturn(outbox);
        beans.when(() -> SpringUtils.getBean(OneIdSecurityAuditService.class)).thenReturn(auditService);
        return beans;
    }

    private static OneIdNotificationOutbox unsentNotice(String deployment, String status) {
        OneIdNotificationOutbox notice = new OneIdNotificationOutbox();
        notice.setId(7L);
        notice.setDeploymentId(deployment.getBytes(StandardCharsets.UTF_8));
        notice.setSecurityNo(4107);
        notice.setEventType("ACCOUNT_LINKED");
        notice.setStatus(status);
        notice.setAttemptCount(5);
        notice.setCreatedAt(NOW.minusSeconds(1800));
        notice.setUpdatedAt(NOW.minusSeconds(60));
        return notice;
    }

    @Test
    @DisplayName("should unlink the named account once as an emergency with the reason carried in the request")
    void shouldUnlinkTheNamedAccountOnce_whenTheEmergencyUnlinkIsAskedFor() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "STAFF_DEPARTURE");
            scenario.request.setParameter("targetSecurityNo", "17");
            when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(linkService).unlinkAccount(new UnlinkRequest(DEPLOYMENT, 17, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, true, null, "STAFF_DEPARTURE", null,
                    OneIdActionScenario.REMOTE_ADDR));
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-7");
            verifyNoInteractions(lifecycleService);
        }
    }

    @Test
    @DisplayName("should read a padded target security number as the number")
    void shouldReadAPaddedTargetAsTheNumber_whenTheEmergencyUnlinkIsAskedFor() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");
            scenario.request.setParameter("targetSecurityNo", " 17 ");
            when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

            action(scenario).execute(scenario.request, scenario.response);

            ArgumentCaptor<UnlinkRequest> sent = ArgumentCaptor.forClass(UnlinkRequest.class);
            verify(linkService).unlinkAccount(sent.capture());
            assertThat(sent.getValue().targetSecurityNo()).isEqualTo(17);
        }
    }

    @ParameterizedTest(name = "targetSecurityNo=\"{0}\" is refused with the target message")
    @ValueSource(strings = {"", " ", "0", "-4", "abc", "1.5", "99999999999"})
    @DisplayName("should refuse the emergency unlink with the target message when the target is not a positive whole number")
    void shouldRefuseWithTheTargetMessage_whenTheTargetIsNotAPositiveNumber(String target) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");
            scenario.request.setParameter("targetSecurityNo", target);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdRecoveryError"))
                    .isEqualTo("Valid target security_no is required.");
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isNull();
            verifyNoRecoveryWork();
        }
    }

    @Test
    @DisplayName("should refuse the emergency unlink with the target message when no target is sent")
    void shouldRefuseWithTheTargetMessage_whenNoTargetIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdRecoveryError"))
                    .isEqualTo("Valid target security_no is required.");
            verifyNoRecoveryWork();
        }
    }

    @ParameterizedTest(name = "operation=\"{0}\" runs nothing")
    @ValueSource(strings = {"", "unlink", "DisableAndReconcile", "emergencyunlink", "disableAndReconcile "})
    @DisplayName("should run nothing and report nothing when the operation is not exactly one of the two")
    void shouldRunNothing_whenTheOperationIsNotExactlyOneOfTheTwo(String operation) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", operation);
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");
            scenario.request.setParameter("targetSecurityNo", "17");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdRecoverySuccess")).isNull();
            assertThat(scenario.request.getAttribute("oneIdRecoveryError")).isNull();
            verifyNoRecoveryWork();
            assertThat(scenario.request.getAttribute("oneIdActiveLinks")).isSameAs(links);
        }
    }

    @Test
    @DisplayName("should list the links after an operation, not before it")
    void shouldListTheLinksAfterTheOperation_whenAnEmergencyUnlinkRuns() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");
            scenario.request.setParameter("targetSecurityNo", "17");
            when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

            action(scenario).execute(scenario.request, scenario.response);

            InOrder order = inOrder(linkService, linkDao);
            order.verify(linkService).unlinkAccount(any(UnlinkRequest.class));
            order.verify(linkDao).findAllByDeploymentId(any(byte[].class));
        }
    }

    @Test
    @DisplayName("should treat a lower-case post as a POST because the method is compared ignoring case")
    void shouldTreatALowerCasePostAsAPost_whenTheMethodIsCompared() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("post")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "disableAndReconcile");
            scenario.request.setParameter("reason", "ADMIN_RECOVERY");
            when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString()))
                    .thenReturn(new ReconciliationSummary(1, 2, 3, "REF-9"));

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isNotEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verify(lifecycleService).disableAndReconcileLinks(OneIdActionScenario.SECURITY_NO, "ADMIN_RECOVERY",
                    OneIdActionScenario.REMOTE_ADDR);
        }
    }

    @Test
    @DisplayName("should carry the trimmed and upper-cased reason in the emergency unlink request")
    void shouldCarryTheNormalisedReason_whenTheEmergencyUnlinkReasonIsPaddedLowerCase() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", " staff_departure ");
            scenario.request.setParameter("targetSecurityNo", "17");
            when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

            action(scenario).execute(scenario.request, scenario.response);

            verify(linkService).unlinkAccount(new UnlinkRequest(DEPLOYMENT, 17, OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, true, null, "STAFF_DEPARTURE", null,
                    OneIdActionScenario.REMOTE_ADDR));
        }
    }

    @Test
    @DisplayName("should hand over the request with the recovery operator as the confirming person")
    void shouldConfirmTheLinkRequest_withTheSignedInOperator() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            OneIdProfileConfig config = activeProfile();
            linkRequest(scenario);
            when(supervisedLinkService.confirm(any(), any()))
                    .thenReturn(new ConfirmationResult(Outcome.CONFIRMED, "REF-11"));

            action(scenario).execute(scenario.request, scenario.response);

            verify(supervisedLinkService).confirm(config, new ConfirmationRequest(31L, "a1b2 c3d4",
                    "fake.clinician@example.invalid", OneIdActionScenario.SECURITY_NO,
                    OneIdActionScenario.PROVIDER_NO, OneIdActionScenario.REMOTE_ADDR));
            assertThat(scenario.request.getAttribute("oneIdLinkRequestConfirmed")).isEqualTo(true);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-11");
            assertThat(scenario.request.getAttribute("oneIdRecoveryErrorKey")).isNull();
            verifyNoRecoveryWork();
        }
    }

    @Test
    @DisplayName("should confirm nothing when the operator has not ticked that the ONE ID is the person's own")
    void shouldConfirmNothing_whenTheTickIsMissing() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            activeProfile();
            linkRequest(scenario);
            scenario.request.removeParameter("ownOneIdSeen");

            action(scenario).execute(scenario.request, scenario.response);

            verify(supervisedLinkService, never()).confirm(any(), any());
            assertThat(scenario.request.getAttribute("oneIdRecoveryErrorKey"))
                    .isEqualTo("oneid.admin.recovery.linkRequest.tickRequired");
        }
    }

    @Test
    @DisplayName("should keep the emergency functions when the waiting requests cannot be read")
    void shouldKeepTheEmergencyFunctions_whenTheWaitingRequestsCannotBeRead() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(RECOVERY, "w");
            scenario.request.setParameter("operation", "emergencyUnlink");
            scenario.request.setParameter("reason", "CREDENTIAL_LOST");
            scenario.request.setParameter("targetSecurityNo", "17");
            when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");
            when(runtimeLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE unreadable profile"));

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo("success");
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-7");
            assertThat(scenario.request.getAttribute("oneIdActiveLinks")).isEqualTo(links);
            assertThat(scenario.request.getAttribute("oneIdWaitingLinksUnreadable")).isEqualTo(true);
        }
    }

    private OneIdProfileConfig activeProfile() {
        OneIdProfileConfig config = new OneIdProfileConfig();
        when(runtimeLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(config, new OneIdRegistrationProfile())));
        return config;
    }

    private static void linkRequest(OneIdActionScenario scenario) {
        scenario.grantOnly(RECOVERY, "w");
        scenario.request.setParameter("operation", "confirmLink");
        scenario.request.setParameter("attemptId", "31");
        scenario.request.setParameter("checkCode", "a1b2 c3d4");
        scenario.request.setParameter("notificationEmail", "fake.clinician@example.invalid");
        scenario.request.setParameter("ownOneIdSeen", "true");
    }
}
