/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryOutboxService.SendResult;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Audit;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The audit-log entries of the myCarlos device and delivery features (FAKE identifiers only): a committed approval or
 * removal, a send written before the copy can leave, and a Check-status retry written only for a copy really claimed.
 */
@Tag("unit")
class PortalMyCarlosAuditTrailUnitTest {
    private static final String DELIVERY = "00000000-0000-4000-8000-000000000001";

    private static LoggedInInfo staff() {
        var info = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("999998");
        var security = new Security();
        security.setSecurityNo(1);
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(security);
        return info;
    }

    @Test
    void shouldWriteAnAddEntryWithTheStaffMember_whenADeviceIsApproved() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 11, 6001, "accepted", "999998"));
            logging.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, "mycarlosDeviceApproved", "11", null, "6001", null));
            logging.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldWriteItsOwnEntry_whenADeviceIsAReenrolmentAndNotAFirstApproval() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 11, 6001, "accepted", "999998"));
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 13, 6001, "reenrolled", "999998"));
            logging.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, "mycarlosDeviceApproved", "11", null, "6001", null));
            logging.verify(() -> LogAction.addLogStrict("999998", LogConst.ADD, "mycarlosDeviceReenrolled", "13", null, "6001", null));
            logging.verifyNoMoreInteractions();
        }
        assertThat(PortalMyCarlosAuditTrail.DEVICE_REENROLLED).isNotEqualTo(PortalMyCarlosAuditTrail.DEVICE_APPROVED);
    }

    @Test
    void shouldRecordTheSystemProvider_whenAReenrolmentWasAcceptedByEmailedCode() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 14, 6002, "reenrolled", null));
            logging.verify(() -> LogAction.addLogStrict("-1", LogConst.ADD, "mycarlosDeviceReenrolled", "14", null, "6002", null));
            logging.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldWriteADeleteEntryWithTheStaffMember_whenADeviceIsRemoved() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 11, 6001, "removed", "999998"));
            logging.verify(() -> LogAction.addLogStrict("999998", LogConst.DELETE, "mycarlosDeviceRemoved", "11", null, "6001", null));
            logging.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldRecordHowStaffCheckedThePatient_whenStaffRemoveADevice() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 11, 6001, "removed", "999998", "identity=in_person"));
            logging.verify(() -> LogAction.addLogStrict("999998", LogConst.DELETE, "mycarlosDeviceRemoved", "11", null, "6001",
                    "identity=in_person"));
            logging.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldWriteTheSystemProviderAndSource_whenThePatientStopsOrResumesSending() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.sendingChoice(true, 41, 6001, "device");
            PortalMyCarlosAuditTrail.sendingChoice(false, 42, 6001, "patient");
            logging.verify(() -> LogAction.addLog("-1", LogConst.UPDATE, "mycarlosSendingStopped", "41", null, "6001", "by=device"));
            logging.verify(() -> LogAction.addLog("-1", LogConst.UPDATE, "mycarlosSendingResumed", "42", null, "6001", "by=patient"));
            logging.verifyNoMoreInteractions();
        }
    }

    @Test
    void shouldRecordTheSystemProvider_whenAnApprovalWasImportedFromThePortal() {
        try (var logging = mockStatic(LogAction.class)) {
            PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 12, 6002, "accepted", null));
            logging.verify(() -> LogAction.addLogStrict("-1", LogConst.ADD, "mycarlosDeviceApproved", "12", null, "6002", null));
        }
    }

    @Test
    void shouldThrowTheWriteFailure_soTheDecisionRollsBackInsteadOfLosingItsEntry() {
        try (var logging = mockStatic(LogAction.class)) {
            var failure = new IllegalStateException("FAKE log table unavailable");
            logging.when(() -> LogAction.addLogStrict("-1", LogConst.DELETE, "mycarlosDeviceRemoved", "12", null, "6002",
                    null)).thenThrow(failure);

            assertThatThrownBy(() -> PortalMyCarlosAuditTrail.deviceDecision(new Audit("clinic-a", 7, 12, 6002, "removed", null)))
                    .isSameAs(failure);
        }
    }

    @Test
    void shouldWriteTheSendEntryBeforeTheUpload_whenAStaffMemberSends() {
        List<String> order = new ArrayList<>();
        var info = staff();
        try (var logging = mockStatic(LogAction.class)) {
            logging.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), any(String.class), any(String.class),
                    any(String.class), any(String.class), any(String.class))).thenAnswer(call -> {
                        order.add("log");
                        return null;
                    });
            var result = PortalMyCarlosDeliveryApplicationService.sendAudited(info, 6001, DELIVERY, "new", row -> {
                order.add("upload");
                return SendResult.WAITING;
            }, 5L);
            assertThat(result).isEqualTo(SendResult.WAITING);
            assertThat(order).containsExactly("log", "upload");
            logging.verify(() -> LogAction.addLogSynchronous(info, LogConst.EXPORT, "mycarlosDeliverySend", DELIVERY, "6001", "new"));
        }
    }

    @Test
    void shouldWriteTheSendEntryEvenWhenTheUploadFails_soNoAttemptIsUnlogged() {
        var info = staff();
        try (var logging = mockStatic(LogAction.class)) {
            try {
                PortalMyCarlosDeliveryApplicationService.sendAudited(info, 6001, DELIVERY, "retry", row -> {
                    throw new IllegalStateException("upload failed");
                }, 5L);
            } catch (IllegalStateException expected) {
                // the entry was written before the attempt
            }
            logging.verify(() -> LogAction.addLogSynchronous(info, LogConst.EXPORT, "mycarlosDeliverySend", DELIVERY, "6001", "retry"));
        }
    }

    @Test
    void shouldRefuseAsSendingStopped_whenThePortalRefusesTheUploadForThePatientsStop() {
        // The stop crossed this send: CARLOS had not read it yet, the portal refused, and the copy is fenced.
        var info = staff();
        try (var logging = mockStatic(LogAction.class)) {
            assertThatThrownBy(() -> PortalMyCarlosDeliveryApplicationService.sendAudited(info, 6001, DELIVERY, "new",
                    row -> SendResult.STOPPED, 5L)).isInstanceOf(PortalMyCarlosDeliveryApplicationService.SendingStopped.class);
            // The attempt is still logged: the copy was sent to the portal, which refused it.
            logging.verify(() -> LogAction.addLogSynchronous(info, LogConst.EXPORT, "mycarlosDeliverySend", DELIVERY, "6001", "new"));
        }
        // Control: a copy fenced for any other reason is returned as before, with no refusal.
        try (var logging = mockStatic(LogAction.class)) {
            assertThat(PortalMyCarlosDeliveryApplicationService.sendAudited(info, 6001, DELIVERY, "new", row -> SendResult.FENCED, 5L))
                    .isEqualTo(SendResult.FENCED);
        }
    }

    @Test
    void shouldWriteARetryEntryWithTheOutcomeWord_whenCheckStatusClaimsACopy() {
        var info = staff();
        try (var logging = mockStatic(LogAction.class)) {
            var result = PortalMyCarlosDeliveryApplicationService.retryAudited(info, 6001, DELIVERY, row -> SendResult.RETRY_PENDING, 5L);
            assertThat(result).isEqualTo(SendResult.RETRY_PENDING);
            logging.verify(() -> LogAction.addLogSynchronous(info, LogConst.EXPORT, "mycarlosDeliveryRetry", DELIVERY, "6001", "RETRY_PENDING"));
        }
    }

    @Test
    void shouldWriteNoRetryEntry_whenNoCopyWasClaimed() {
        try (var logging = mockStatic(LogAction.class)) {
            var result = PortalMyCarlosDeliveryApplicationService.retryAudited(staff(), 6001, DELIVERY, row -> SendResult.NOT_CLAIMED, 5L);
            assertThat(result).isEqualTo(SendResult.NOT_CLAIMED);
            logging.verifyNoInteractions();
        }
    }
}
