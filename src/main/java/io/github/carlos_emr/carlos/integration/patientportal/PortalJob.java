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

import java.util.Set;

/**
 * The CARLOS jobs that call the portal with no person behind them.
 *
 * <p>A job is never a CARLOS provider. It signs its own {@code X-CARLOS-Job-Assertion} with its own
 * Ed25519 key, separate from the staff key and from every other job's, and each call claims exactly
 * one of the permissions listed here. The portal keeps the same list in code
 * ({@code system_jobs.py}), so adding a job, or giving one another permission, is a reviewed change
 * on both sides rather than a configuration line.
 *
 * <p>Rows a job writes in CARLOS name the built-in system provider
 * ({@link io.github.carlos_emr.carlos.commn.model.Provider#SYSTEM_PROVIDER_NO}); the log names the
 * job itself, as {@code PortalJob.<job>.<event>}.
 *
 * @since 2026-10-20
 */
public enum PortalJob {

    /** Lists patients' picks of offered times and reports whether CARLOS booked them. */
    BOOKING_SYNC("booking-sync", Set.of(PortalJob.PERMISSION_BOOKING_PROMPT_SYNC)),

    /**
     * Reports the settlement of an existing portal payment request, and, when a payment saved in
     * CARLOS changed an invoice's balance, withdraws the request for the old amount and asks for
     * the new balance (the portal's job-only withdraw and create).
     */
    PAYMENT_SETTLEMENT("payment-settlement", Set.of(PortalJob.PERMISSION_REPORT_PAID,
            PortalJob.PERMISSION_WITHDRAW_OPERATION, PortalJob.PERMISSION_REQUEST_PAYMENT)),

    /** Publishes the clinic's complete document-signing public key inventory. */
    KEY_PUBLISH("key-publish", Set.of(PortalJob.PERMISSION_CLINIC_KEYS_PUBLISH,
            PortalJob.PERMISSION_INBOX_KEY_PUBLISH)),

    /** Collects device proofs and publishes locally authorized approval decisions. */
    DEVICE_APPROVAL_SYNC("device-approval-sync", Set.of(
            PortalJob.PERMISSION_APPROVAL_REQUESTS_READ, PortalJob.PERMISSION_APPROVAL_CHALLENGES_PUBLISH,
            PortalJob.PERMISSION_APPROVAL_PROOFS_READ, PortalJob.PERMISSION_APPROVAL_DECISIONS_PUBLISH,
            PortalJob.PERMISSION_APPROVAL_DEVICES_REMOVE, PortalJob.PERMISSION_APPROVAL_CODES_READ,
            PortalJob.PERMISSION_APPROVAL_CODES_CONSUME)),

    /** Uploads immutable sealed copies and collects terminal delivery evidence. */
    DELIVERY_SYNC("delivery-sync", Set.of(PortalJob.PERMISSION_DELIVERY_UPLOAD,
            PortalJob.PERMISSION_DELIVERY_EVENTS_READ, PortalJob.PERMISSION_DELIVERY_EVENTS_ACK)),

    /**
     * Collects the files and messages patients send through myCarlos and reports each one's signed
     * result (mycarlos-send/1, #282). Its key is its own: a leaked delivery or approval key cannot
     * collect what patients sent.
     */
    UPLOAD_SYNC("upload-sync", Set.of(PortalJob.PERMISSION_UPLOAD_REQUEST_COLLECT));

    /**
     * List patients' picks of offered times and report whether they were booked. Only a job holds
     * it: the portal refuses a staff assertion that carries it, on every route.
     */
    public static final String PERMISSION_BOOKING_PROMPT_SYNC = "portal.booking_prompt.sync";

    /** Publish public signing keys; staff callers never hold this job-only permission. */
    public static final String PERMISSION_CLINIC_KEYS_PUBLISH = "portal.mycarlos.clinic_keys.publish";
    /** Publish the clinic's signed inbox key statement (mycarlos-send/1). */
    public static final String PERMISSION_INBOX_KEY_PUBLISH = "portal.mycarlos.send.inbox_key.publish";

    public static final String PERMISSION_REPORT_PAID = "portal.payment.report_paid";
    /** Withdraw, by its operation, a request CARLOS created; job-only at the portal. */
    public static final String PERMISSION_WITHDRAW_OPERATION = "portal.payment.withdraw";
    /** Ask for an invoice's new balance after a payment changed it; job-only at the portal. */
    public static final String PERMISSION_REQUEST_PAYMENT = "portal.payment.request";
    public static final String PERMISSION_APPROVAL_REQUESTS_READ = "portal.mycarlos.device_approval.requests.read";
    public static final String PERMISSION_APPROVAL_CHALLENGES_PUBLISH = "portal.mycarlos.device_approval.challenges.publish";
    public static final String PERMISSION_APPROVAL_PROOFS_READ = "portal.mycarlos.device_approval.approvals.read";
    public static final String PERMISSION_APPROVAL_DECISIONS_PUBLISH = "portal.mycarlos.device_approval.decisions.publish";
    public static final String PERMISSION_APPROVAL_DEVICES_REMOVE = "portal.mycarlos.device_approval.devices.remove";
    /** Read the clinic codes devices sent (clinic code v1, mycarlos#141). */
    public static final String PERMISSION_APPROVAL_CODES_READ = "portal.mycarlos.device_approval.codes.read";
    /** Mark one sent clinic code used, which erases it on the portal. */
    public static final String PERMISSION_APPROVAL_CODES_CONSUME = "portal.mycarlos.device_approval.codes.consume";
    public static final String PERMISSION_DELIVERY_UPLOAD = "portal.mycarlos.delivery.upload";
    public static final String PERMISSION_DELIVERY_EVENTS_READ = "portal.mycarlos.delivery.events.read";
    public static final String PERMISSION_DELIVERY_EVENTS_ACK = "portal.mycarlos.delivery.events.ack";
    /** Claim, fetch and report the sends patients make (the portal's upload-sync routes). */
    public static final String PERMISSION_UPLOAD_REQUEST_COLLECT = "portal.upload_request.collect";

    private static final String PROPERTY_PREFIX = "patient_portal.job.";

    private final String jobName;
    private final Set<String> permissions;

    PortalJob(String jobName, Set<String> permissions) {
        this.jobName = jobName;
        this.permissions = Set.copyOf(permissions);
    }

    /** The registered name the portal knows the job by, and the {@code job} claim. */
    public String jobName() {
        return jobName;
    }

    /** Every permission the job may claim, one per call. */
    public Set<String> permissions() {
        return permissions;
    }

    /** The job's private key: unpadded base64url PKCS#8, protected like the staff key. */
    public String privateKeyProperty() {
        return PROPERTY_PREFIX + jobName + ".private_key";
    }

    /** The job's key id: {@code [A-Za-z0-9._-]{1,64}}, never the staff key id or another job's. */
    public String keyIdProperty() {
        return PROPERTY_PREFIX + jobName + ".key_id";
    }

    /** The audit log action for one thing the job did, for example {@code PortalJob.booking-sync.booked}. */
    public String logAction(String event) {
        return "PortalJob." + jobName + "." + event;
    }
}
