/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.messaging;

import java.util.Locale;
import java.util.Optional;

/**
 * Canonical {@code MessageHeader.eventCoding.code} values across all four {@code MessageDefinition}
 * bundle families in the Ontario eReferral–eConsult HL7 FHIR Implementation Guide
 * ({@code ca-on-ereferral-r4-iguide v1.0.0 TU}).
 *
 * @since 2026-12-21
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII FHIR MessageHeader.eventCoding.code normalization using Locale.ROOT")
public enum EReferralEventCode {

    // MessageDefinition 1: ServiceRequest Bundle
    ADD_SERVICE_REQUEST(
            "add-service-request", "Add Service Request",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_SOURCE, EReferralActorRole.RMS_TARGET),
    NOTIFY_UPDATE_SERVICE_REQUEST(
            "notify-update-service-request", "Notify Update Service Request",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_SOURCE, EReferralActorRole.RMS_TARGET),
    NOTIFY_DATA_CORRECTION(
            "notify-data-correction", "Notify Data Correction",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),
    REVOKE_SERVICE_REQUEST(
            "revoke-service-request", "Revoke Service Request",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_SOURCE, EReferralActorRole.RMS_TARGET),
    NOTIFY_ADD_SERVICE_RECORD(
            "notify-add-service-record", "Notify Add Service Record",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),
    NOTIFY_UPDATE_SERVICE_RECORD(
            "notify-update-service-record", "Notify Update Service Record",
            BundleFamily.SERVICE_REQUEST, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),

    // MessageDefinition 2: Task Bundle
    NOTIFY_ADD_PROCESS_REQUEST(
            "notify-add-process-request", "Notify Add Process Request",
            BundleFamily.TASK, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),
    NOTIFY_UPDATE_PROCESS_REQUEST(
            "notify-update-process-request", "Notify Update Process Request",
            BundleFamily.TASK, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),

    // MessageDefinition 3: Appointment Bundle
    NOTIFY_ADD_APPOINTMENT(
            "notify-add-appointment", "Notify Add Appointment",
            BundleFamily.APPOINTMENT, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE),

    // MessageDefinition 4: Communication Bundle
    SEND_COMMUNICATION_FROM_REQUESTER(
            "send-communication-from-requester", "Send Communication From Requester",
            BundleFamily.COMMUNICATION, EReferralActorRole.RMS_SOURCE, EReferralActorRole.RMS_TARGET),
    SEND_COMMUNICATION_FROM_PROVIDER(
            "send-communication-from-provider", "Send Communication From Provider",
            BundleFamily.COMMUNICATION, EReferralActorRole.RMS_TARGET, EReferralActorRole.RMS_SOURCE);

    /** Canonical Ontario Health FHIR message event CodeSystem URI. Only the value set of the same name starts with http. */
    public static final String EVENT_CODE_SYSTEM = "https://ehealthontario.ca/fhir/CodeSystem/message-event-code";

    /** Code system of {@code Task.code}, which tells the two workflows apart, in every version of the guide. */
    public static final String TASK_CODE_SYSTEM = "https://ehealthontario.ca/fhir/CodeSystem/task-code";

    /** {@code Task.code} of the Task that tracks an eReferral. */
    public static final String TASK_CODE_EREFERRAL = "process-request";

    /** {@code Task.code} of the Task that tracks an eConsult. */
    public static final String TASK_CODE_ECONSULT = "process-request-consult";

    /** Ontario HCN (OHIP health card number) NamingSystem URI. */
    public static final String ONTARIO_HCN_SYSTEM = "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn";

    /**
     * Task extension with which the performer of an eConsult says whether the patient needs to be seen in person, as
     * published in the Ontario guide 0.11.0 and 0.11.1. CARLOS uses this address in messages of its own.
     */
    public static final String NEED_TO_BE_SEEN_EXTENSION_URL =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-eConsult-ext-patient-needs-to-be-seen";

    /** The same extension as published in the pan-Canadian guide 1.0.0-TU. */
    public static final String NEED_TO_BE_SEEN_EXTENSION_URL_PAN_CANADIAN =
            "http://fhir.infoway-inforoute.ca/io/CA-eReC/StructureDefinition/CA-eReC-patient-needs-to-be-seen-EXT";

    /** The four Ontario eReferral–eConsult {@code MessageDefinition} bundle families. */
    public enum BundleFamily {
        SERVICE_REQUEST,
        TASK,
        APPOINTMENT,
        COMMUNICATION
    }

    private final String code;
    private final String display;
    private final BundleFamily bundleFamily;
    private final EReferralActorRole senderRole;
    private final EReferralActorRole receiverRole;

    EReferralEventCode(
            String code,
            String display,
            BundleFamily bundleFamily,
            EReferralActorRole senderRole,
            EReferralActorRole receiverRole) {
        this.code = code;
        this.display = display;
        this.bundleFamily = bundleFamily;
        this.senderRole = senderRole;
        this.receiverRole = receiverRole;
    }

    public String getCode() {
        return code;
    }

    public String getDisplay() {
        return display;
    }

    public BundleFamily getBundleFamily() {
        return bundleFamily;
    }

    public EReferralActorRole getSenderRole() {
        return senderRole;
    }

    public EReferralActorRole getReceiverRole() {
        return receiverRole;
    }

    /**
     * Resolves an event code string using strict {@link Locale#ROOT} comparison.
     *
     * @param raw String candidate {@code MessageHeader.eventCoding.code}
     * @return Optional&lt;EReferralEventCode&gt; matching event code when supported
     */
    public static Optional<EReferralEventCode> fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (EReferralEventCode candidate : values()) {
            if (candidate.code.equals(normalized)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
