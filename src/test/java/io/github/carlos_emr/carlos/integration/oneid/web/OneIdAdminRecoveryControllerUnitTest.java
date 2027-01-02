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

import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdNotificationOutbox;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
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
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.PROVIDER_NO;
import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.REMOTE_ADDR;
import static io.github.carlos_emr.carlos.integration.oneid.web.OneIdAdminPages.SECURITY_NO;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * What the recovery page of ONE ID asks for, shows and hands to its services. The operations end the link of one
 * account or of all, so the checks that come before them are the point.
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID recovery: right, methods, reason code and operations")
class OneIdAdminRecoveryControllerUnitTest {

    private static final String RECOVERY = "_admin.oneid.recovery";
    private static final String ADDRESS = "/admin/oneId/recovery";
    private static final String PAGE = "/WEB-INF/jsp/admin/oneid/recovery.jsp";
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
    private final OneIdNotificationOutboxService notices = new OneIdNotificationOutboxService(outboxDao,
            mock(OneIdEnvelopeCipher.class), Clock.fixed(NOW, ZoneOffset.UTC));
    private final OneIdAdminPages pages = new OneIdAdminPages(OneIdAdminRecoveryController.class,
            _ -> new OneIdAdminRecoveryController(providerOf(runtimeLoader), providerOf(linkService),
                    providerOf(lifecycleService), providerOf(supervisedLinkService), providerOf(notices),
                    providerOf(auditService), providerOf(new OneIdRecoveryPageLoader(linkDao,
                            mock(OneIdAccountNameResolver.class), providerOf(supervisedLinkService),
                            providerOf(notices)))));

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(linkDao.findAllByDeploymentId(any(byte[].class))).thenReturn(links);
        pages.grantOnly(RECOVERY, "w");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void verifyNoRecoveryWork() {
        verifyNoInteractions(linkService, lifecycleService);
        verify(supervisedLinkService, never()).confirm(any(), any());
        verify(outboxDao, never()).find(any());
    }

    /** Sends the form of an operation; every one of them answers with the page. */
    private void submit(String operation, Map<String, String> form) throws Exception {
        assertThat(pages.post(ADDRESS + operation, form).getForwardedUrl()).isEqualTo(PAGE);
        assertThat(pages.response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest(name = "{0} {1} needs write, so everything but the recovery write right refuses it")
    @CsvSource({"GET,''", "HEAD,''", "POST,ConfirmLink", "POST,RetryNotification", "POST,DisableAndReconcile",
            "POST,EmergencyUnlink"})
    @DisplayName("should refuse when only the read right of the recovery object is granted")
    void shouldRefuse_whenOnlyReadIsGranted(String method, String operation) throws Exception {
        pages.grantEverythingBut(RECOVERY, "w");

        pages.send(method, ADDRESS + operation, unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.response.getStatus()).isEqualTo(403);
        verifyNoInteractions(linkDao);
        verifyNoRecoveryWork();
    }

    @Test
    @DisplayName("should show the active links when only the recovery object with write is granted")
    void shouldShowTheLinks_whenOnlyTheRecoveryWriteRightIsGranted() throws Exception {
        assertThat(pages.get(ADDRESS).getForwardedUrl()).isEqualTo(PAGE);

        verify(pages.rights).hasPrivilege(any(), eq(RECOVERY), eq("w"), isNull());
        verify(pages.rights, never()).hasPrivilege(any(), anyString(), eq("r"), isNull());
    }

    @ParameterizedTest(name = "{0} {1} is answered 405")
    @CsvSource({"PUT,''", "DELETE,''", "PATCH,''", "POST,''", "GET,ConfirmLink", "HEAD,ConfirmLink",
            "GET,RetryNotification", "HEAD,RetryNotification", "GET,DisableAndReconcile", "HEAD,DisableAndReconcile",
            "GET,EmergencyUnlink", "HEAD,EmergencyUnlink"})
    @DisplayName("should answer 405 when a page is posted to or an operation is asked for by a link")
    void shouldAnswer405_forAnyOtherMethod(String method, String operation) throws Exception {
        pages.send(method, ADDRESS + operation, unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.response.getStatus()).isEqualTo(405);
        verifyNoInteractions(linkDao);
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "a {0} of the page with operation={1} is refused")
    @CsvSource({"GET,disableAndReconcile", "HEAD,emergencyUnlink", "GET,''"})
    @DisplayName("should refuse a link to the page that names an operation")
    void shouldRefuseTheLink_whenItNamesAnOperation(String method, String operation) throws Exception {
        pages.send(method, ADDRESS, Map.of("operation", operation, "targetSecurityNo", "17", "reason", "CREDENTIAL_LOST"));

        assertThat(pages.response.getStatus()).isEqualTo(400);
        verifyNoInteractions(linkDao);
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "a {0} shows the links of the deployment and does nothing else")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should show the active links of the deployment and run no operation")
    void shouldShowTheLinksAndRunNothing_forALink(String method) throws Exception {
        pages.send(method, ADDRESS, unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.response.getForwardedUrl()).isEqualTo(PAGE);
        ArgumentCaptor<byte[]> deployment = ArgumentCaptor.forClass(byte[].class);
        verify(linkDao).findAllByDeploymentId(deployment.capture());
        assertThat(new String(deployment.getValue(), StandardCharsets.UTF_8)).isEqualTo(DEPLOYMENT);
        assertThat(pages.shown("oneIdActiveLinks")).isSameAs(links);
        assertThat(pages.shown("oneIdRecoverySuccess")).isNull();
        assertThat(pages.response.getHeader("Cache-Control")).contains("no-store");
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"GET,''", "POST,ConfirmLink", "POST,RetryNotification", "POST,DisableAndReconcile",
            "POST,EmergencyUnlink"})
    @DisplayName("should answer 404 and touch nothing when the clinic is not in Ontario")
    void shouldAnswerNotFound_whenTheClinicIsNotInOntario(String method, String operation) throws Exception {
        pages.inProvince("BC");

        pages.send(method, ADDRESS + operation, unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.response.getStatus()).isEqualTo(404);
        verifyNoInteractions(runtimeLoader, linkDao);
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "reason=\"{0}\" is refused with the reason-code message")
    @ValueSource(strings = {"", "BOGUS", "CREDENTIAL", "CREDENTIAL_LOST_", "ADMIN-RECOVERY"})
    @DisplayName("should refuse with the reason-code message when the reason is not one of the five")
    void shouldRefuseWithTheReasonMessage_whenTheReasonIsNotAllowed(String reason) throws Exception {
        submit("DisableAndReconcile", Map.of("reason", reason));

        assertThat(pages.shown("oneIdRecoveryError"))
                .isEqualTo("A valid operational recovery reason code must be selected.");
        assertThat(pages.shown("oneIdRecoverySuccess")).isNull();
        verifyNoRecoveryWork();
        verify(linkDao).findAllByDeploymentId(any(byte[].class));
    }

    @Test
    @DisplayName("should refuse the unlink with the reason-code message when no reason is sent")
    void shouldRefuseWithTheReasonMessage_whenNoReasonIsSent() throws Exception {
        submit("EmergencyUnlink", Map.of("targetSecurityNo", "17"));

        assertThat(pages.shown("oneIdRecoveryError"))
                .isEqualTo("A valid operational recovery reason code must be selected.");
        verifyNoRecoveryWork();
    }

    @ParameterizedTest(name = "reason {0} is accepted")
    @ValueSource(strings = {"CREDENTIAL_LOST", "ACCOUNT_COMPROMISE", "STAFF_DEPARTURE", "POST_CDS_RECONCILE",
            "ADMIN_RECOVERY"})
    @DisplayName("should hand each of the five reason codes to the reconcile service")
    void shouldReconcileWithTheReason_whenTheReasonIsOneOfTheFive(String reason) throws Exception {
        when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString()))
                .thenReturn(new ReconciliationSummary(1, 2, 3, "REF-9"));

        submit("DisableAndReconcile", Map.of("reason", reason));

        verify(lifecycleService).disableAndReconcileLinks(SECURITY_NO, reason, REMOTE_ADDR);
    }

    @Test
    @DisplayName("should trim and upper-case the reason before it is checked and handed on")
    void shouldNormaliseTheReason_whenItHasSpacesAndLowerCase() throws Exception {
        when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString()))
                .thenReturn(new ReconciliationSummary(0, 0, 0, "REF-9"));

        submit("DisableAndReconcile", Map.of("reason", "  staff_departure "));

        verify(lifecycleService).disableAndReconcileLinks(SECURITY_NO, "STAFF_DEPARTURE", REMOTE_ADDR);
    }

    @Test
    @DisplayName("should show the summary and support reference when the reconcile succeeds")
    void shouldShowTheSummaryAndReference_whenTheReconcileSucceeds() throws Exception {
        ReconciliationSummary summary = new ReconciliationSummary(1, 2, 3, "REF-9");
        when(lifecycleService.disableAndReconcileLinks(any(), anyString(), anyString())).thenReturn(summary);

        submit("DisableAndReconcile", Map.of("reason", "ACCOUNT_COMPROMISE"));

        assertThat(pages.shown("oneIdRecoverySuccess")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdReconcileSummary")).isSameAs(summary);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-9");
        assertThat(pages.shown("oneIdActiveLinks")).isSameAs(links);
        verifyNoInteractions(linkService);
    }

    @Test
    @DisplayName("should put the named unsent notice back in the queue and record who did it")
    void shouldQueueTheNoticeAgain_whenTheAdministratorAsksForIt() throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(DEPLOYMENT, OneIdNotificationOutboxService.STATUS_EXHAUSTED);
        when(outboxDao.find(7L)).thenReturn(notice);
        when(auditService.record(anyString(), anyString(), anyString(), anyString(), any(), any(), any(), anyString(),
                any(), anyString())).thenReturn("ONEID-FAKE");

        submit("RetryNotification", Map.of("outboxId", "7"));

        assertThat(pages.shown("oneIdRecoveryError")).isNull();
        assertThat(pages.shown("oneIdNoticeQueued")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("ONEID-FAKE");
        assertThat(notice.getStatus()).isEqualTo(OneIdNotificationOutboxService.STATUS_PENDING);
        assertThat(notice.getAttemptCount()).isZero();
        assertThat(notice.getNextRetryAt()).isEqualTo(NOW);
        verify(outboxDao).merge(notice);
        verify(auditService).record(DEPLOYMENT, "ONEID_NOTICE_REQUEUED", "SUCCESS", "ADMIN_RETRY", 4107,
                SECURITY_NO, null, REMOTE_ADDR, null, "outboxId=7");
        verifyNoInteractions(linkService, lifecycleService);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "sent in the meantime, fake-deployment, SENT, 7",
            "queued in the meantime, fake-deployment, PENDING, 7",
            "of another deployment, other-deployment, EXHAUSTED, 7",
            "that does not exist, fake-deployment, EXHAUSTED, 8",
            "that is not named, fake-deployment, EXHAUSTED, ''"})
    @DisplayName("should change nothing and say so when the notice is not waiting to be sent again")
    void shouldChangeNothing_whenTheNoticeIsNotWaiting(String which, String deployment, String status, String id)
            throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(deployment, status);
        when(outboxDao.find(7L)).thenReturn(notice);

        submit("RetryNotification", Map.of("outboxId", id));

        assertThat(pages.shown("oneIdNoticeQueued")).isNull();
        assertThat(pages.shown("oneIdRecoveryErrorKey")).isEqualTo("oneid.admin.recovery.notices.ended");
        assertThat(notice.getStatus()).isEqualTo(status);
        assertThat(notice.getAttemptCount()).isEqualTo(5);
        verify(outboxDao, never()).merge(any());
        verifyNoInteractions(auditService);
    }

    @ParameterizedTest(name = "{0} with {1}={2}")
    @CsvSource({"RetryNotification,outboxId,x", "ConfirmLink,attemptId,x", "EmergencyUnlink,targetSecurityNo,abc",
            "EmergencyUnlink,targetSecurityNo,1.5", "EmergencyUnlink,targetSecurityNo,99999999999"})
    @DisplayName("should refuse a number that cannot be read")
    void shouldRefuseTheRequest_whenANumberIsUnreadable(String operation, String name, String value) throws Exception {
        activeProfile();
        Map<String, String> form = linkRequest();
        form.putAll(Map.of("reason", "CREDENTIAL_LOST", name, value));

        assertThat(pages.post(ADDRESS + operation, form).getStatus()).isEqualTo(400);

        verifyNoRecoveryWork();
        verifyNoInteractions(linkDao, auditService);
    }

    @Test
    @DisplayName("should list the unsent notices of this deployment without the address or the text")
    void shouldListTheUnsentNotices_forTheRecoveryPage() throws Exception {
        OneIdNotificationOutbox notice = unsentNotice(DEPLOYMENT, OneIdNotificationOutboxService.STATUS_EXHAUSTED);
        when(outboxDao.findByDeploymentAndStatus(
                eq(DEPLOYMENT.getBytes(StandardCharsets.UTF_8)), eq("EXHAUSTED"), anyInt())).thenReturn(List.of(notice));

        assertThat(pages.get(ADDRESS).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(pages.shown("oneIdUnsentNotices")).isEqualTo(List.of(new UnsentNotice(
                7L, 4107, "ACCOUNT_LINKED", Date.from(NOW.minusSeconds(1800)), Date.from(NOW.minusSeconds(60)), false)));
        assertThat(pages.shown("oneIdUnsentNoticesUnreadable")).isNull();
    }

    @Test
    @DisplayName("should still show the page when the notices cannot be read, and log no text of the failure")
    void shouldShowThePage_whenTheNoticesCannotBeRead() throws Exception {
        when(outboxDao.findByDeploymentAndStatus(any(), anyString(), anyInt()))
                .thenThrow(new IllegalStateException("FAKE store failure"));

        try (LogCapture log = LogCapture.forLogger(OneIdRecoveryPageLoader.class)) {
            assertThat(pages.get(ADDRESS).getForwardedUrl()).isEqualTo(PAGE);

            assertThat(log.messages()).singleElement().asString()
                    .contains("could not be read", "IllegalStateException").doesNotContain("FAKE store failure");
        }

        assertThat(pages.shown("oneIdUnsentNoticesUnreadable")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdActiveLinks")).isEqualTo(links);
    }

    @Test
    @DisplayName("should unlink the named account once as an emergency with the reason carried in the request")
    void shouldUnlinkTheNamedAccountOnce_whenTheEmergencyUnlinkIsAskedFor() throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

        submit("EmergencyUnlink", unlinkForm("17", "STAFF_DEPARTURE"));

        verify(linkService).unlinkAccount(new UnlinkRequest(DEPLOYMENT, 17, SECURITY_NO, PROVIDER_NO, true, null,
                "STAFF_DEPARTURE", null, REMOTE_ADDR));
        assertThat(pages.shown("oneIdRecoverySuccess")).isEqualTo(Boolean.TRUE);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-7");
        verifyNoInteractions(lifecycleService);
    }

    @Test
    @DisplayName("should read a padded target security number as the number")
    void shouldReadAPaddedTargetAsTheNumber_whenTheEmergencyUnlinkIsAskedFor() throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

        submit("EmergencyUnlink", unlinkForm(" 17 ", "CREDENTIAL_LOST"));

        ArgumentCaptor<UnlinkRequest> sent = ArgumentCaptor.forClass(UnlinkRequest.class);
        verify(linkService).unlinkAccount(sent.capture());
        assertThat(sent.getValue().targetSecurityNo()).isEqualTo(17);
    }

    @ParameterizedTest(name = "targetSecurityNo=\"{0}\" is refused with the target message")
    @ValueSource(strings = {"", " ", "0", "-4"})
    @DisplayName("should refuse the emergency unlink with the target message when no account can have the number")
    void shouldRefuseWithTheTargetMessage_whenTheTargetIsNotAPositiveNumber(String target) throws Exception {
        submit("EmergencyUnlink", unlinkForm(target, "CREDENTIAL_LOST"));

        assertThat(pages.shown("oneIdRecoveryError")).isEqualTo("Valid target security_no is required.");
        assertThat(pages.shown("oneIdRecoverySuccess")).isNull();
        verifyNoRecoveryWork();
    }

    @Test
    @DisplayName("should refuse the emergency unlink with the target message when no target is sent")
    void shouldRefuseWithTheTargetMessage_whenNoTargetIsSent() throws Exception {
        submit("EmergencyUnlink", Map.of("reason", "CREDENTIAL_LOST"));

        assertThat(pages.shown("oneIdRecoveryError")).isEqualTo("Valid target security_no is required.");
        verifyNoRecoveryWork();
    }

    @Test
    @DisplayName("should list the links after an operation, not before it")
    void shouldListTheLinksAfterTheOperation_whenAnEmergencyUnlinkRuns() throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

        submit("EmergencyUnlink", unlinkForm("17", "CREDENTIAL_LOST"));

        InOrder order = inOrder(linkService, linkDao);
        order.verify(linkService).unlinkAccount(any(UnlinkRequest.class));
        order.verify(linkDao).findAllByDeploymentId(any(byte[].class));
    }

    @Test
    @DisplayName("should carry the trimmed and upper-cased reason in the emergency unlink request")
    void shouldCarryTheNormalisedReason_whenTheEmergencyUnlinkReasonIsPaddedLowerCase() throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");

        submit("EmergencyUnlink", unlinkForm("17", " staff_departure "));

        verify(linkService).unlinkAccount(new UnlinkRequest(DEPLOYMENT, 17, SECURITY_NO, PROVIDER_NO, true, null,
                "STAFF_DEPARTURE", null, REMOTE_ADDR));
    }

    @ParameterizedTest(name = "{0} is told as {1}")
    @CsvSource({"LINK_NOT_FOUND, oneid.admin.recovery.unlink.noLink",
            "VERIFIED_CONTACT_REQUIRED, oneid.admin.recovery.unlink.refused"})
    @DisplayName("should say on the page why the account keeps its link")
    void shouldTellTheReason_whenTheUnlinkIsRefused(OneIdAccountLinkException.Reason reason, String key)
            throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenThrow(new OneIdAccountLinkException(reason, "FAKE refusal"));

        submit("EmergencyUnlink", unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.shown("oneIdRecoveryErrorKey")).isEqualTo(key);
        assertThat(pages.shown("oneIdRecoverySuccess")).isNull();
    }

    @Test
    @DisplayName("should hand over the request with the recovery operator as the confirming person")
    void shouldConfirmTheLinkRequest_withTheSignedInOperator() throws Exception {
        OneIdProfileConfig config = activeProfile();
        when(supervisedLinkService.confirm(any(), any()))
                .thenReturn(new ConfirmationResult(Outcome.CONFIRMED, "REF-11"));

        submit("ConfirmLink", linkRequest());

        verify(supervisedLinkService).confirm(config, new ConfirmationRequest(31L, "a1b2 c3d4",
                "fake.clinician@example.invalid", SECURITY_NO, PROVIDER_NO, REMOTE_ADDR));
        assertThat(pages.shown("oneIdLinkRequestConfirmed")).isEqualTo(true);
        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-11");
        assertThat(pages.shown("oneIdRecoveryErrorKey")).isNull();
        verifyNoInteractions(linkService, lifecycleService);
    }

    @Test
    @DisplayName("should confirm nothing when the operator has not ticked that the ONE ID is the person's own")
    void shouldConfirmNothing_whenTheTickIsMissing() throws Exception {
        activeProfile();
        Map<String, String> form = linkRequest();
        form.remove("ownOneIdSeen");

        submit("ConfirmLink", form);

        verify(supervisedLinkService, never()).confirm(any(), any());
        assertThat(pages.shown("oneIdRecoveryErrorKey")).isEqualTo("oneid.admin.recovery.linkRequest.tickRequired");
    }

    @Test
    @DisplayName("should keep the emergency functions when the waiting requests cannot be read")
    void shouldKeepTheEmergencyFunctions_whenTheWaitingRequestsCannotBeRead() throws Exception {
        when(linkService.unlinkAccount(any(UnlinkRequest.class))).thenReturn("REF-7");
        when(runtimeLoader.loadActiveProfile()).thenThrow(new IllegalStateException("FAKE unreadable profile"));

        submit("EmergencyUnlink", unlinkForm("17", "CREDENTIAL_LOST"));

        assertThat(pages.shown("oneIdSupportRef")).isEqualTo("REF-7");
        assertThat(pages.shown("oneIdActiveLinks")).isEqualTo(links);
        assertThat(pages.shown("oneIdWaitingLinksUnreadable")).isEqualTo(true);
    }

    private OneIdProfileConfig activeProfile() {
        OneIdProfileConfig config = new OneIdProfileConfig();
        when(runtimeLoader.loadActiveProfile()).thenReturn(Optional.of(
                new OneIdProfileRuntimeLoader.LoadedProfile(config, new OneIdRegistrationProfile())));
        return config;
    }

    private static Map<String, String> linkRequest() {
        return new HashMap<>(Map.of("attemptId", "31", "checkCode", "a1b2 c3d4",
                "notificationEmail", "fake.clinician@example.invalid", "ownOneIdSeen", "true"));
    }

    private static Map<String, String> unlinkForm(String account, String reason) {
        return Map.of("targetSecurityNo", account, "reason", reason);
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
}
