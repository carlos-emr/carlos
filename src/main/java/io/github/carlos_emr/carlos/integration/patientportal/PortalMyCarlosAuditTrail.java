/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The audit-log entries of the myCarlos device and delivery features: who approved or removed a device for a patient,
 * and who sent (or re-sent) which saved document to a device. A delivery sends the patient's document outside CARLOS,
 * so each one is on the log report like any other disclosure.
 *
 * <p>Entries carry identifiers only: the acting provider, the patient, the delivery UUID or the numeric device row id
 * and a fixed outcome word. They never carry a device key, a fingerprint, a document title or any clinical text.
 * Device decisions require a successful audit write. Delivery logging is best effort because the durable outbox
 * records the delivery for retry.
 */
final class PortalMyCarlosAuditTrail {
    static final String DEVICE_APPROVED = "mycarlosDeviceApproved";
    /**
     * A device accepted on a patient's existing binding after every earlier device was lost (a re-enrolment, by staff
     * or by emailed code; lost-device design, section 2 item 5): its own entry, so the log report tells a replaced
     * phone from a first one. Ben approved the separate entry on 4 Dec 2026.
     */
    static final String DEVICE_REENROLLED = "mycarlosDeviceReenrolled";
    static final String DEVICE_REMOVED = "mycarlosDeviceRemoved";
    static final String DELIVERY_SEND = "mycarlosDeliverySend";
    static final String DELIVERY_RETRY = "mycarlosDeliveryRetry";
    static final String SENDING_STOPPED = "mycarlosSendingStopped";
    static final String SENDING_RESUMED = "mycarlosSendingResumed";
    static final String READINESS = "mycarlosReadiness";
    static final String SEND_FILED = "mycarlosSendFiled";
    /** The provider recorded for an approval imported from the portal: no staff member acted in CARLOS. */
    static final String SYSTEM_PROVIDER = "-1";

    private PortalMyCarlosAuditTrail() {}

    /**
     * A document a patient sent through myCarlos, filed in their chart by the upload-sync job after its commit.
     * The provider is the system: no staff member acted; the document waits in the requesting provider's inbox.
     */
    static void sendFiled(int demographicNo, int documentNo) {
        LogAction.addLog(SYSTEM_PROVIDER, LogConst.ADD, SEND_FILED, Integer.toString(documentNo), null,
                Integer.toString(demographicNo), null);
    }

    /**
     * An approval or removal, written inside the transaction that makes it (the approval service's audit consumer, and the
     * delivery sync for a removal the portal reports), so the entry commits with the decision or not at all. Strict: a
     * failed write is thrown, which rolls the decision back to be made again, rather than logged and lost. A staff
     * removal's data is how staff checked the request came from the patient ({@code identity=in_person} or
     * {@code identity=chart_phone_callback}), a fixed word.
     */
    static void deviceDecision(PortalMyCarlosDeviceApprovalService.Audit event) {
        boolean removed = "removed".equals(event.operation());
        String content = switch (event.operation()) {
            case "removed" -> DEVICE_REMOVED;
            case "reenrolled" -> DEVICE_REENROLLED;
            default -> DEVICE_APPROVED;
        };
        LogAction.addLogStrict(event.provider() == null ? SYSTEM_PROVIDER : event.provider(),
                removed ? LogConst.DELETE : LogConst.ADD, content,
                Long.toString(event.deviceId()), null, Integer.toString(event.demographicNo()), event.detail());
    }

    /**
     * A send or a retry of a saved copy by this staff member. {@code detail} is a fixed word: "new" or "retry" for a
     * send, the outbox outcome name for a retry done by Check status.
     */
    static void delivery(LoggedInInfo info, String content, int demographicNo, String deliveryId, String detail) {
        LogAction.addLogSynchronous(info, LogConst.EXPORT, content, deliveryId, Integer.toString(demographicNo), detail);
    }

    /**
     * The patient's own "stop sending" or its undo, as CARLOS applied it from the portal's delivery feed. No staff
     * member acted, so the provider is {@link #SYSTEM_PROVIDER}; the content id is the feed sequence and the detail
     * says only where the patient asked ({@code by=patient} on the portal, {@code by=device} from the app).
     */
    static void sendingChoice(boolean stopped, long sequence, int demographicNo, String by) {
        LogAction.addLog(SYSTEM_PROVIDER, LogConst.UPDATE, stopped ? SENDING_STOPPED : SENDING_RESUMED,
                Long.toString(sequence), null, Integer.toString(demographicNo), "by=" + by);
    }

    /**
     * The myCarlos on-switch state for one level, written when it changes (so enabling, switching off, a failed check and
     * the return to ready each leave one entry, not one per request). {@code mode} is {@code off}, {@code demo},
     * {@code clinic} or {@code invalid}; {@code outcome} is {@code ready}, {@code off} or {@code failed:<row id>}: fixed
     * words, never a value or a secret. {@code goLiveRef} is the operator's free-text approval reference (already limited to
     * printable text of at most 200 characters), logged so the person who turned the feature on is on record. The provider
     * is the system: the change comes from a configuration edit, not from a person acting in CARLOS.
     */
    static void readiness(String mode, String level, String outcome, String goLiveRef) {
        String data = "mode=" + mode + " level=" + level + " outcome=" + outcome
                + (goLiveRef == null ? "" : " goLiveRef=" + io.github.carlos_emr.carlos.utility.LogSafe.sanitize(goLiveRef, 200));
        LogAction.addLog(SYSTEM_PROVIDER, LogConst.UPDATE, READINESS, null, null, null, data);
    }
}
