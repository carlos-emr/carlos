/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Whether CARLOS asked for a message a patient sent through myCarlos (issue #282; the contract's point 8 of
 * the request window, "CARLOS files only what it asked for"). The portal checks the same things, but a
 * dishonest portal can skip its checks; this one decides.
 *
 * <p>The request a signed envelope names must be one CARLOS issued for this patient and recipient, still
 * open (not withdrawn, declined, expired, refused or answered by another message), and the message must
 * fit its files and bytes. A message that names no request is taken only while the clinic's and the
 * patient's any-time switches are on and the patient is under the day's cap. The reasons are the
 * contract's refusal reasons. The request's own time is not checked here: a request reserved by the
 * message that answers it stays answerable after its {@code expires_at} (the portal closed its window on
 * submit), and the message's own time was checked with the outer record.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendRequestRule {
    /** The patient's any-time settings, as CARLOS holds them. */
    record AnyTime(boolean clinicSwitchOn, boolean patientSwitchOn, int sentToday, int dailyCap) {}

    /** What the gate looks up, in this clinic. */
    interface Lookups {
        /** The request CARLOS issued under this reference, whoever it was for. */
        Optional<PortalUploadRequestDao.Row> request(String requestRef) throws IOException;

        /** The patient's any-time settings and today's count of any-time messages. */
        AnyTime anyTime(int demographicNo) throws IOException;

        /** Whether this device's message id was already claimed with another chain head. */
        boolean seenWithAnotherHead(String deviceKeyId, String messageId, String chainHead) throws IOException;
    }

    private PortalMyCarlosSendRequestRule() {}

    /**
     * The opener's gate for one claimed message: the request step, then the already-seen step, in the
     * contract's adapter order. The same device, message id and chain head again never reaches here: it
     * is answered with the original acknowledgement before anything is opened.
     *
     * @param chainHead the message head from the outer record, which the opener checks against the chunks
     */
    static PortalMyCarlosSendOpener.Gate gate(Lookups lookups, String chainHead) {
        return (envelope, device) -> {
            String ref = (String) envelope.get("request_ref");
            String reason = ref == null
                    ? check(envelope, Optional.empty(), device, lookups.anyTime(device.demographicNo()))
                    : check(envelope, lookups.request(ref), device, null);
            if (reason != null) {
                return reason;
            }
            return lookups.seenWithAnotherHead((String) envelope.get("device_key_id"),
                    (String) envelope.get("message_id"), chainHead) ? "duplicate_message" : null;
        };
    }

    /**
     * @param envelope the signed envelope (its {@code request_ref} and attachments)
     * @param request the request row its {@code request_ref} names, looked up by reference alone and locked
     * @param device the accepted device the message came from (its patient and recipient)
     * @return {@code null} when CARLOS asked for this message, else the refusal reason
     */
    static String check(Map<?, ?> envelope, Optional<PortalUploadRequestDao.Row> request,
            PortalMyCarlosSendOpener.Device device, AnyTime anyTime) {
        if (envelope.get("request_ref") == null) {
            boolean allowed = anyTime.clinicSwitchOn() && anyTime.patientSwitchOn()
                    && anyTime.sentToday() < anyTime.dailyCap();
            return allowed ? null : "request_required";
        }
        if (request.isEmpty()) {
            return "no_such_request";
        }
        PortalUploadRequestDao.Row row = request.get();
        // The reference alone proves neither the patient nor the recipient: both must be the device's.
        if (!row.requestRef().equals(envelope.get("request_ref")) || row.demographicNo() != device.demographicNo()
                || !row.recipientId().equals(device.recipientId())) {
            return "no_such_request";
        }
        if (!PortalUploadRequestDao.OPEN.equals(row.state())) {
            return "request_closed";
        }
        List<?> files = (List<?>) envelope.get("attachments");
        long bytes = 0;
        for (Object item : files) {
            bytes += ((Number) ((Map<?, ?>) item).get("size")).longValue();
        }
        if (files.size() > row.maxFiles() || bytes > row.maxBytes()) {
            return "request_limit_exceeded";
        }
        return null;
    }
}
