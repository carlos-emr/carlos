/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralStoredRequest;
import java.util.Objects;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;

/**
 * Builds the QuestionnaireResponse an application reads from the answers a partner sent with a referral.
 *
 * <p>The answers are given as they were sent. Their references are not: they name records of the sender, and
 * {@code Patient/8} of the sender is somebody else here. So the patient of the referral is given as the chart it is
 * filed in, and this referral under its own address. A whole web address and a contained record keep their meaning. Of
 * any other reference only the kind of record, the name and the identifier remain.</p>
 *
 * @since 2026-12-25
 */
final class FhirR4QuestionnaireResponseComposer {

    private final EReferralStoredRequest message;
    private final Reference subject;
    private final Resource patient;
    private final String chart;
    private final String referral;

    private FhirR4QuestionnaireResponseComposer(EReferralRequest parent) {
        this.message = EReferralStoredRequest.read(parent);
        this.subject = message.request().getSubject();
        this.patient = subject.hasReference()
                ? FhirR4ServiceRequestComposer.find(subject, message.message()) : patientOfRequestWithoutReference();
        Integer demographicNo = parent.getDemographicNo();
        this.chart = demographicNo == null || demographicNo <= 0 ? null : "Patient/" + demographicNo;
        this.referral = "ServiceRequest/" + parent.getFhirServiceRequestId();
    }

    /**
     * @param stored String the answers as the partner sent them, which are not changed
     * @param parent EReferralRequest the referral they belong to
     * @return QuestionnaireResponse the answers for an application
     */
    static QuestionnaireResponse compose(String stored, EReferralRequest parent) {
        QuestionnaireResponse answers = EReferralMessageBundleBuilder.FHIR_R4.newJsonParser()
                .parseResource(QuestionnaireResponse.class, stored);
        FhirR4QuestionnaireResponseComposer composer = new FhirR4QuestionnaireResponseComposer(parent);
        EReferralMessageBundleBuilder.FHIR_R4.newTerser()
                .getAllPopulatedChildElementsOfType(answers, Reference.class).forEach(composer::makeUsable);
        return answers;
    }

    private void makeUsable(Reference reference) {
        String address = reference.hasReference() ? reference.getReference().trim() : "";
        if (address.isEmpty() || address.startsWith("#")) {
            return;
        }
        Resource named = FhirR4ServiceRequestComposer.find(reference, message.message());
        if (chart != null && isPatientOfReferral(address, named)) {
            // The chart says who that is; the name and number in the form can be older.
            reference.setDisplay(null).setIdentifier(null).setType(null).setReference(chart);
        } else if (named == message.request() || address.equals(referral)) {
            reference.setReference(referral);
        } else if (!FhirR4ServiceRequestComposer.isWebAddress(address)) {
            if (!reference.hasType()) {
                // Without it, an answer that names a record would look like a question nobody answered.
                reference.setType(named != null ? named.fhirType() : new IdType(address).getResourceType());
            }
            reference.setReference((String) null);
        }
    }

    /** The form can be older than the message the referral holds now, which then need not contain its patient. */
    private boolean isPatientOfReferral(String address, Resource named) {
        if (named == null) {
            return subject.hasReference() && address.equals(subject.getReference().trim());
        }
        return named instanceof Patient && named == patient;
    }

    /**
     * CARLOS files a request that references nobody under the first Patient of its message. A health card number that
     * the request gives must be the one of this Patient; otherwise it cannot be told whom the request means.
     */
    private Patient patientOfRequestWithoutReference() {
        Identifier number = subject.getIdentifier();
        return message.message().getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(Patient.class::isInstance)
                .map(Patient.class::cast)
                .findFirst()
                .filter(first -> !subject.hasIdentifier() || first.getIdentifier().stream()
                        .anyMatch(known -> Objects.equals(known.getSystem(), number.getSystem())
                                && Objects.equals(known.getValue(), number.getValue())))
                .orElse(null);
    }
}
