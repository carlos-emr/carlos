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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.EmailLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.EmailLog.EmailStatus;
import io.github.carlos_emr.carlos.commn.model.EmailLog.PortalDeliveryState;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.email.core.EmailData;
import io.github.carlos_emr.carlos.email.core.EmailSendResult;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Encrypted email while the clinic has turned document passwords off in the patient portal.
 *
 * <p>The portal then answers every password call {@code 409 module_disabled}, before it stores
 * anything. CARLOS must not send the email, must not leave a revocation behind that can never
 * succeed while the feature is off, and must tell staff why a recovery cannot go ahead. A portal
 * that cannot read its switches ({@code 503 module_switches_unavailable}) is a passing fault and
 * keeps today's retryable handling. All data is synthetic.
 */
@Tag("unit")
@Tag("security")
@Tag("patient-portal")
@DisplayName("Portal email while document passwords are off")
class PortalEmailDeliveryModuleSwitchUnitTest extends CarlosUnitTestBase {
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final EmailLogDaoImpl logs = mock(EmailLogDaoImpl.class);
    private final PatientPortalService portal = mock(PatientPortalService.class);
    private final PatientPortalSettings settings = mock(PatientPortalSettings.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final EmailLog log = new EmailLog();
    private final EmailData data = new EmailData();
    private final List<String> operations = new ArrayList<>();
    private PortalEmailDeliveryService delivery;

    private static PatientPortalException passwordsOff() {
        return PatientPortalException.ofStatus(409, "/internal/carlos/patients/{id}/unlock-secrets",
                PatientPortalException.MODULE_DISABLED_DETAIL);
    }

    private static PatientPortalException switchesUnreadable() {
        return PatientPortalException.ofStatus(503, "/internal/carlos/patients/{id}/unlock-secrets",
                PatientPortalException.MODULE_SWITCHES_UNAVAILABLE_DETAIL);
    }

    @BeforeEach
    void setUp() {
        var provider = new Provider();
        provider.setProviderNo("999998");
        user.setLoggedInProvider(provider);
        var demographic = new Demographic();
        demographic.setDemographicNo(123);
        demographic.setEmail("patient@example.org");
        org.springframework.test.util.ReflectionTestUtils.setField(log, "id", 45);
        log.setDemographic(demographic);
        log.setPassword("");
        log.setPasswordClue("");
        log.setStatus(EmailStatus.PENDING);
        data.setDemographicNo(123);
        data.setRecipients(new String[] {"patient@example.org"});
        data.setIsEncrypted(true);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), eq("123"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 123)).thenReturn(true);
        when(settings.clinicId()).thenReturn("clinic");
        when(settings.baseUrl()).thenReturn("https://portal.example.org");
        when(logs.initializePortalDelivery(log)).thenReturn(true);
        when(logs.transitionPortalDelivery(eq(log), any(), any(), nullable(Long.class))).thenReturn(true);
        when(logs.find(45)).thenReturn(log);
        when(logs.transitionEmailStatus(eq(45), any(), any(), anyString(), any())).thenReturn(1);
        when(portal.findAccount(eq(123), any()))
                .thenReturn(new PatientPortalAccountDto(1, "clinic", 123, "active", false, false, null, null));
        delivery = new PortalEmailDeliveryService(security, logs, () -> portal, () -> settings);
    }

    private void encrypt() {
        operations.add("encrypt");
    }

    private void send() {
        operations.add("send");
    }

    private void stored(PortalDeliveryState state, EmailStatus status) {
        log.setPortalDeliveryState(state);
        log.setStatus(status);
        log.setTimestamp(new java.util.Date(System.currentTimeMillis() - 16L * 60L * 1000L));
        log.setPortalSecretId(77L);
        log.setPortalSourceReference("email-fixed-reference");
        log.setPortalOrigin(settings.baseUrl());
        log.setPortalClinicId(settings.clinicId());
    }

    @Test
    @DisplayName("should send nothing and settle the delivery when passwords are off")
    void shouldNotSendOrLeaveARevocation_whenThePortalRefusesThePasswordAsSwitchedOff() {
        when(portal.createUnlockSecret(eq(123), anyString(), eq("Email 45"), any())).thenThrow(passwordsOff());

        EmailSendResult outcome = delivery.send(user, log, data, this::encrypt, this::send);

        assertThat(operations).isEmpty();
        assertThat(outcome.getTransportOutcome()).isEqualTo(EmailSendResult.TransportOutcome.FAILED);
        assertThat(log.getErrorMessage()).isEqualTo(PortalEmailDeliveryService.PASSWORDS_OFF);
        // The portal stored nothing, so there is nothing to revoke: settled, not REVOKE_PENDING.
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.REVOKED);
        verify(logs).transitionPortalDelivery(log, PortalDeliveryState.PREPARING, PortalDeliveryState.REVOKED, null);
        verify(portal, times(1)).createUnlockSecret(eq(123), anyString(), anyString(), any());
        verify(portal, never()).revokeUnlockSecret(anyLong(), anyString(), any());
        verify(portal, never()).publishUnlockSecret(anyLong(), any());
        log.setStatus(EmailStatus.FAILED); // EmailManager records the failure once send returns
        assertThat(PortalEmailDeliveryService.classify(log)).isEqualTo(PortalEmailDeliveryService.RecoveryView.REVOKED);
        // The recovery page must not say a password was revoked: none was ever created.
        assertThat(log.getPortalSecretId()).isNull();
        assertThat(PortalEmailDeliveryService.stoppedBeforeAnyPassword(log)).isTrue();
    }

    @Test
    @DisplayName("should say passwords were turned off when they go off between the create and the publish")
    void shouldSayPasswordsWentOff_whenThePublishIsRefusedAfterTheEmailWasSent() {
        when(portal.createUnlockSecret(eq(123), anyString(), eq("Email 45"), any())).thenAnswer(call ->
                new PatientPortalUnlockSecretDto(77, true, PortalSecret.of("synthetic-password-31"), call.getArgument(1), "pending"));
        when(portal.publishUnlockSecret(eq(77L), any())).thenThrow(passwordsOff());

        EmailSendResult outcome = delivery.send(user, log, data, this::encrypt, this::send);

        assertThat(operations).containsExactly("encrypt", "send");
        assertThat(outcome.isTransportAccepted()).isTrue();
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.SENT);
        assertThat(log.getErrorMessage()).isEqualTo(PortalEmailDeliveryService.PUBLISH_PASSWORDS_OFF);
        verify(portal, never()).revokeUnlockSecret(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("should keep the plain publish-pending message when the portal only cannot read its switches")
    void shouldKeepPublishPending_whenThePublishMeetsUnreadableSwitches() {
        when(portal.createUnlockSecret(eq(123), anyString(), eq("Email 45"), any())).thenAnswer(call ->
                new PatientPortalUnlockSecretDto(77, true, PortalSecret.of("synthetic-password-32"), call.getArgument(1), "pending"));
        when(portal.publishUnlockSecret(eq(77L), any())).thenThrow(switchesUnreadable());

        EmailSendResult outcome = delivery.send(user, log, data, this::encrypt, this::send);

        assertThat(outcome.isTransportAccepted()).isTrue();
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.SENT);
        assertThat(log.getErrorMessage()).isEqualTo(PortalEmailDeliveryService.PUBLISH_PENDING);
    }

    @Test
    @DisplayName("should treat an email whose real password was revoked as revoked, not as stopped by passwords off")
    void shouldNotCallItStoppedBeforeAnyPassword_whenARealPasswordWasRevoked() {
        stored(PortalDeliveryState.REVOKED, EmailStatus.FAILED);

        assertThat(PortalEmailDeliveryService.classify(log)).isEqualTo(PortalEmailDeliveryService.RecoveryView.REVOKED);
        assertThat(PortalEmailDeliveryService.stoppedBeforeAnyPassword(log)).isFalse();
        log.setPortalDeliveryState(PortalDeliveryState.REVOKE_PENDING);
        log.setPortalSecretId(null);
        assertThat(PortalEmailDeliveryService.stoppedBeforeAnyPassword(log)).isFalse();
    }

    @Test
    @DisplayName("should keep today's retryable revocation when the portal cannot read its switches")
    void shouldKeepTheRevocationPending_whenThePortalCannotReadItsSwitches() {
        when(portal.createUnlockSecret(eq(123), anyString(), eq("Email 45"), any())).thenThrow(switchesUnreadable());

        EmailSendResult outcome = delivery.send(user, log, data, this::encrypt, this::send);

        assertThat(operations).isEmpty();
        assertThat(outcome.getTransportOutcome()).isEqualTo(EmailSendResult.TransportOutcome.FAILED);
        assertThat(log.getErrorMessage()).isEqualTo(PortalEmailDeliveryService.UNAVAILABLE);
        // A passing fault: the create may be retried later under the same reference, then revoked.
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.REVOKE_PENDING);
    }

    @Test
    @DisplayName("should tell staff why a password publication cannot be retried while passwords are off")
    void shouldRefuseRetryPublication_withThePasswordsOffReason() {
        stored(PortalDeliveryState.SENT, EmailStatus.SUCCESS);
        when(portal.publishUnlockSecret(eq(77L), any())).thenThrow(passwordsOff());

        var refused = catchThrowableOfType(PortalEmailDeliveryService.RecoveryRefusedException.class,
                () -> delivery.recover(user, 45, "retry", false));

        assertThat(refused.messageKey()).isEqualTo("email.portalDelivery.error.passwordsOff");
        assertThat(refused.isConflict()).isTrue();
        // Unchanged, so the same recovery succeeds once passwords are back on.
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.SENT);
    }

    @Test
    @DisplayName("should tell staff why a revocation cannot be retried while passwords are off")
    void shouldRefuseRetryRevocation_withThePasswordsOffReason() {
        stored(PortalDeliveryState.REVOKE_PENDING, EmailStatus.FAILED);
        when(portal.revokeUnlockSecret(eq(77L), eq("email_not_sent"), any())).thenThrow(passwordsOff());

        var refused = catchThrowableOfType(PortalEmailDeliveryService.RecoveryRefusedException.class,
                () -> delivery.recover(user, 45, "retry", false));

        assertThat(refused.messageKey()).isEqualTo("email.portalDelivery.error.passwordsOff");
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.REVOKE_PENDING);
    }

    @Test
    @DisplayName("should keep staff's 'not sent' decision and refuse only the portal step while passwords are off")
    void shouldKeepTheNotSentDecision_whenTheRevocationIsRefusedAsSwitchedOff() {
        stored(PortalDeliveryState.SENDING, EmailStatus.PENDING);
        when(portal.revokeUnlockSecret(eq(77L), eq("email_not_sent"), any())).thenThrow(passwordsOff());

        var refused = catchThrowableOfType(PortalEmailDeliveryService.RecoveryRefusedException.class,
                () -> delivery.recover(user, 45, "confirmNotSent", true));

        assertThat(refused.messageKey()).isEqualTo("email.portalDelivery.error.passwordsOff");
        // The decision is recorded; only the revocation is left, and "retry" finishes it later.
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.REVOKE_PENDING);
        verify(logs).transitionPortalDelivery(log, PortalDeliveryState.SENDING, PortalDeliveryState.REVOKE_PENDING, 77L);
        // The status stays PENDING (recovery did not finish), and the row is past the sending window.
        assertThat(PortalEmailDeliveryService.classify(log)).isEqualTo(PortalEmailDeliveryService.RecoveryView.RETRY_REVOKE);
    }

    @Test
    @DisplayName("should leave other recovery failures as they were")
    void shouldRethrowTheFailure_whenTheSwitchesAreOnlyUnreadable() {
        stored(PortalDeliveryState.SENT, EmailStatus.SUCCESS);
        when(portal.publishUnlockSecret(eq(77L), any())).thenThrow(switchesUnreadable());

        var failure = catchThrowableOfType(PatientPortalException.class,
                () -> delivery.recover(user, 45, "retry", false));

        assertThat(failure.isModuleSwitchesUnavailable()).isTrue();
        assertThat(log.getPortalDeliveryState()).isEqualTo(PortalDeliveryState.SENT);
    }
}
