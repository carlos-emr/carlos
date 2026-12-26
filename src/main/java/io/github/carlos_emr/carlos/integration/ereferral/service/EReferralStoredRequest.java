/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.util.Objects;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;

/**
 * The newest message a partner sent about a referral, and the request in it.
 *
 * @param request ServiceRequest the sender's request; empty when no message is stored, it cannot be read or it does
 *                not describe this referral
 * @param message Bundle the message, which holds what the references of the request point to
 * @since 2026-12-25
 */
public record EReferralStoredRequest(ServiceRequest request, Bundle message) {

    private static final Logger LOG = LogManager.getLogger(EReferralStoredRequest.class);

    /**
     * @param referral EReferralRequest the stored referral
     * @return EReferralStoredRequest what the partner sent about it, never {@code null}
     */
    public static EReferralStoredRequest read(EReferralRequest referral) {
        Bundle message = parse(referral.getPayloadJson());
        // A message can carry other requests as well, for example the one this referral follows from.
        ServiceRequest request = message.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(ServiceRequest.class::isInstance)
                .map(ServiceRequest.class::cast)
                .filter(candidate -> Objects.equals(referral.getFhirServiceRequestId(),
                        EReferralDirectMessagingService.extractResourceId(candidate)))
                .findFirst()
                .orElseGet(ServiceRequest::new);
        return new EReferralStoredRequest(request, message);
    }

    /**
     * @param formId String the id a form is stored under
     * @return Resource the form as it is in the message; the request when the message came later and is without it
     */
    public Resource formOrRequest(String formId) {
        // Of a form that a message holds twice, the last one is stored.
        return message.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(QuestionnaireResponse.class::isInstance)
                .filter(form -> Objects.equals(formId, EReferralDirectMessagingService.extractResourceId(form)))
                .reduce((first, last) -> last)
                .orElse(request);
    }

    /**
     * @param reference Reference one of the request or of a form
     * @param holder    Resource the resource of the message that has the reference
     * @return Patient the one of the message it means, by the rule that a referral is filed by, or {@code null}
     */
    public Patient patientNamedBy(Reference reference, Resource holder) {
        return EReferralDirectMessagingService.findPatient(reference, holder, message);
    }

    /** @return Patient the one whose Ontario health card number the request gives as its subject, or {@code null} */
    public Patient patientByNumber() {
        return EReferralDirectMessagingService.patientsWithNumberOf(request.getSubject(), message).stream()
                .findFirst().orElse(null);
    }

    private static Bundle parse(String message) {
        if (message == null || message.isBlank()) {
            return new Bundle();
        }
        try {
            return EReferralMessageBundleBuilder.parseBundle(message);
        } catch (RuntimeException unreadable) {
            LOG.warn("Stored eReferral message cannot be read ({})", unreadable.getClass().getSimpleName());
            return new Bundle();
        }
    }
}
