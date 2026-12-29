/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import org.hl7.fhir.r4.model.Practitioner;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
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
    private final Resource holder;
    private final Reference subject;
    private final Resource patient;
    private final String chart;
    private final String referral;

    private FhirR4QuestionnaireResponseComposer(String formId, EReferralRequest parent) {
        this.message = EReferralStoredRequest.read(parent);
        this.holder = message.formOrRequest(formId);
        this.subject = message.request().getSubject();
        this.patient = subject.hasReference()
                ? FhirR4ServiceRequestComposer.find(subject, message.request(), message)
                : patientOfRequestWithoutReference();
        Integer demographicNo = parent.getDemographicNo();
        this.chart = demographicNo == null || demographicNo <= 0 ? null : "Patient/" + demographicNo;
        this.referral = "ServiceRequest/" + parent.getFhirServiceRequestId();
    }

    /** Maps the partner's subject to this chart only when the referral identifies that patient. */
    static QuestionnaireResponse forReferralSubject(
            QuestionnaireResponse answers, EReferralQuestionnaireResponse stored, EReferralRequest parent) {
        if (!answers.hasSubject() || !answers.getSubject().hasReference()) {
            return null;
        }
        FhirR4QuestionnaireResponseComposer composer =
                new FhirR4QuestionnaireResponseComposer(stored.getFhirQrId(), parent);
        Reference subject = answers.getSubject();
        if (composer.chart == null || !composer.isPatientOfReferral(subject,
                FhirR4ServiceRequestComposer.find(subject, composer.holder, composer.message))) {
            return null;
        }
        // Older forms may identify the person recording the answers with a contained
        // Practitioner. Keep the name only, without a dangling reference or partner narrative.
        if (answers.hasSource() && answers.getSource().hasReference()
                && answers.getSource().getReference().startsWith("#")) {
            String sourceId = answers.getSource().getReference().substring(1);
            var sources = answers.getContained().stream()
                    .filter(resource -> sourceId.equals(resource.getIdElement().getIdPart())).toList();
            if (sources.size() == 1 && sources.getFirst() instanceof Practitioner practitioner
                    && practitioner.hasName()) {
                answers.setSource(new Reference().setType("Practitioner")
                        .setDisplay(practitioner.getNameFirstRep().getNameAsSingleString()));
            }
        }
        EReferralMessageBundleBuilder.FHIR_R4.newTerser()
                .getAllPopulatedChildElementsOfType(answers, Reference.class).forEach(composer::makeUsable);
        return answers;
    }

    /** A locally filed subject does not establish who a patient mentioned in an answer is. */
    static void resolvePatientReferences(QuestionnaireResponse answers, EReferralQuestionnaireResponse stored,
                                         EReferralRequest parent) {
        var references = EReferralMessageBundleBuilder.FHIR_R4.newTerser()
                .getAllPopulatedChildElementsOfType(answers, Reference.class).stream()
                .filter(ref -> ref != answers.getSubject() && ref.hasReference()
                        && "Patient".equals(ref.getReferenceElement().getResourceType())).toList();
        if (!references.isEmpty()) {
            var composer = new FhirR4QuestionnaireResponseComposer(stored.getFhirQrId(), parent);
            references.forEach(composer::makeUsable);
        }
    }

    private void makeUsable(Reference reference) {
        String address = reference.hasReference() ? reference.getReference().trim() : "";
        if (address.isEmpty() || address.startsWith("#")) {
            return;
        }
        Resource named = FhirR4ServiceRequestComposer.find(reference, holder, message);
        if (chart != null && isPatientOfReferral(reference, named)) {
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

    /**
     * The form can be older than the message the referral holds now, which then need not contain its patient. When the
     * message has a Patient with that id but the reference does not mean him, or leaves it open, the same text says
     * nothing.
     */
    private boolean isPatientOfReferral(Reference reference, Resource named) {
        if (named == null) {
            return subject.hasReference() && reference.getReference().trim().equals(subject.getReference().trim())
                    && FhirR4ServiceRequestComposer.findByAddress(reference, message.message()) == null;
        }
        return named instanceof Patient && named == patient;
    }

    /**
     * A request that references nobody is about the Patient with the Ontario number it gives, or else about the only one
     * of its message. Older referrals can have several, and are in the chart of the first. Another number that the request
     * gives must be the one of this Patient; otherwise it cannot be told whom the request means.
     */
    private Patient patientOfRequestWithoutReference() {
        Patient byNumber = message.patientByNumber();
        if (byNumber != null) {
            return byNumber;
        }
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
