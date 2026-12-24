/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.ServiceRequest;

/**
 * Reads the clinical part of a referral for the details page and the printed copies: the reason, the requested
 * service, the priority, the notes and the appointments the partner reported.
 *
 * <p>The texts are read from the stored message each time and not copied into columns of their own: withdrawing a
 * referral erases the message, and a copy would survive that.</p>
 *
 * @since 2026-12-24
 */
public final class EReferralClinicalDetailLoader {

    private static final Logger LOG = LogManager.getLogger(EReferralClinicalDetailLoader.class);

    private final ConsultationRequestDao consultationRequestDao;

    /** The clinical part of one referral. A text the sender left out is an empty list or {@code null}. */
    public record ClinicalDetails(
            List<String> reasons,
            String service,
            String priority,
            List<String> notes,
            List<EReferralAppointments.Entry> appointments) {

        /** Leaves the texts out, so that logging this object cannot reveal them. */
        @Override
        public String toString() {
            return "ClinicalDetails[reasons=" + reasons.size() + ", notes=" + notes.size()
                    + ", appointments=" + appointments.size() + ']';
        }
    }

    /**
     * @param consultationRequestDao ConsultationRequestDao finds the consultation a referral is linked to, or
     *                               {@code null} to read the message only
     */
    public EReferralClinicalDetailLoader(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    /**
     * @param referral EReferralRequest the stored referral
     * @return ClinicalDetails the reason from the linked consultation when it has one, and everything else from the
     *         newest message about the referral
     */
    public ClinicalDetails load(EReferralRequest referral) {
        ServiceRequest sent = readServiceRequest(referral);
        String consultationReason = readConsultationReason(referral.getConsultationRequestId());
        List<String> reasons = consultationReason != null
                ? List.of(consultationReason)
                : sent.getReasonCode().stream()
                        .map(EReferralClinicalDetailLoader::label).filter(Objects::nonNull).toList();
        return new ClinicalDetails(
                reasons,
                label(sent.getCode()),
                sent.getPriority() == null ? null : sent.getPriority().toCode(),
                sent.getNote().stream().map(Annotation::getText)
                        .map(EReferralClinicalDetailLoader::trimToNull).filter(Objects::nonNull).toList(),
                EReferralAppointments.read(referral.getAppointmentsJson()));
    }

    private String readConsultationReason(Integer consultationRequestId) {
        if (consultationRequestDao == null || consultationRequestId == null) {
            return null;
        }
        ConsultationRequest consultation = consultationRequestDao.find(consultationRequestId);
        return consultation == null ? null : trimToNull(consultation.getReasonForReferral());
    }

    /** Returns an empty request when no message is stored or none in it describes this referral. */
    private static ServiceRequest readServiceRequest(EReferralRequest referral) {
        String message = referral.getPayloadJson();
        if (message == null || message.isBlank()) {
            return new ServiceRequest();
        }
        Bundle bundle;
        try {
            bundle = EReferralMessageBundleBuilder.parseBundle(message);
        } catch (RuntimeException unreadable) {
            LOG.warn("Stored eReferral message cannot be read ({})", unreadable.getClass().getSimpleName());
            return new ServiceRequest();
        }
        // A message can carry other requests as well, for example the one this referral follows from.
        return bundle.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(ServiceRequest.class::isInstance)
                .map(ServiceRequest.class::cast)
                .filter(request -> Objects.equals(referral.getFhirServiceRequestId(),
                        EReferralDirectMessagingService.extractResourceId(request)))
                .findFirst()
                .orElseGet(ServiceRequest::new);
    }

    /** The sender's own words, else the name of the code, else the code itself. */
    static String label(CodeableConcept concept) {
        return Stream.of(
                        Stream.of(concept).map(CodeableConcept::getText),
                        concept.getCoding().stream().map(Coding::getDisplay),
                        concept.getCoding().stream().map(Coding::getCode))
                .flatMap(texts -> texts)
                .map(EReferralClinicalDetailLoader::trimToNull)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    static String trimToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
