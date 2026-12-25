/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralStoredRequest;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import org.hl7.fhir.instance.model.api.IIdType;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.HealthcareService;
import org.hl7.fhir.r4.model.IdType;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;

/**
 * Builds the ServiceRequest an application reads from a referral a partner sent.
 *
 * <p>Whose referral it is comes from CARLOS; what is asked, why, when and by whom comes from the partner's message.
 * The message itself cannot be handed out: its references name resources of the sender, which this server does not
 * have. The people and organizations behind them are therefore contained in the resource, and the patient is the chart
 * the referral is filed in.</p>
 *
 * <p>The provider stored with a referral is the user whose sign-in delivered the message. He is not the one who asked
 * for the referral, and the day it was stored is not the day it was written, so neither is given.</p>
 *
 * @since 2026-12-25
 */
final class FhirR4ServiceRequestComposer {

    private static final String REQUESTER = "requester";

    private final ServiceRequest result = new ServiceRequest();
    private final EReferralStoredRequest stored;
    private final Reference chart;

    private FhirR4ServiceRequestComposer(EReferralRequest referral) {
        this.stored = EReferralStoredRequest.read(referral);
        Integer demographicNo = referral.getDemographicNo();
        this.chart = demographicNo == null || demographicNo <= 0 ? null : new Reference("Patient/" + demographicNo);
    }

    /**
     * @param referral EReferralRequest a referral that was not revoked
     * @return ServiceRequest without id, status and identifier, which the caller takes from the stored row
     */
    static ServiceRequest compose(EReferralRequest referral) {
        return new FhirR4ServiceRequestComposer(referral).compose();
    }

    private ServiceRequest compose() {
        ServiceRequest sent = stored.request();
        // An addition that changes the meaning of the request must reach the reader, as FHIR demands.
        sent.getModifierExtension().forEach(extension -> result.addModifierExtension(extension.copy()));
        result.setIntent(sent.hasIntent() ? sent.getIntent() : ServiceRequest.ServiceRequestIntent.ORDER);
        result.setPriority(sent.getPriority());
        if (sent.hasDoNotPerform()) {
            result.setDoNotPerform(sent.getDoNotPerform());
        }
        if (sent.hasRequisition()) {
            result.setRequisition(withoutAssignerAddress(sent.getRequisition()));
        }
        sent.getCategory().forEach(category -> result.addCategory(category.copy()));
        if (sent.hasCode()) {
            result.setCode(sent.getCode().copy());
        }
        sent.getOrderDetail().forEach(detail -> result.addOrderDetail(detail.copy()));
        if (sent.hasQuantity()) {
            result.setQuantity(sent.getQuantity().copy());
        }
        result.setSubject(chart);
        if (sent.hasOccurrence()) {
            result.setOccurrence(sent.getOccurrence().copy());
        }
        if (sent.hasAuthoredOn()) {
            result.setAuthoredOnElement(sent.getAuthoredOnElement().copy());
        }
        addReference(sent.getRequester(), REQUESTER, result::setRequester);
        if (sent.hasPerformerType()) {
            result.setPerformerType(sent.getPerformerType().copy());
        }
        addReferences(sent.getPerformer(), "performer", result::addPerformer);
        sent.getReasonCode().forEach(reason -> result.addReasonCode(reason.copy()));
        addReferences(sent.getReasonReference(), null, result::addReasonReference);
        addReferences(sent.getSupportingInfo(), null, result::addSupportingInfo);
        sent.getBodySite().forEach(site -> result.addBodySite(site.copy()));
        sent.getNote().forEach(note -> result.addNote(withoutAuthorAddress(note)));
        result.setPatientInstruction(sent.getPatientInstruction());
        return result;
    }

    private void addReferences(List<Reference> sent, String containedId, Consumer<Reference> target) {
        for (int i = 0; i < sent.size(); i++) {
            addReference(sent.get(i), containedId == null ? null : containedId + "-" + (i + 1), target);
        }
    }

    /** @param containedId String the id to contain the resource under, or null to give only its name */
    private void addReference(Reference sent, String containedId, Consumer<Reference> target) {
        Reference usable = toUsableReference(sent, resource -> containedId == null ? null : contain(resource, containedId));
        if (!usable.isEmpty()) {
            target.accept(usable);
        }
    }

    /**
     * Keeps what still means something outside the message: the name, a business identifier, the full address of a
     * resource on another server, the patient, and a resource that was put into the result.
     */
    private Reference toUsableReference(Reference sent, Function<Resource, String> container) {
        Reference usable = new Reference();
        usable.setDisplay(sent.getDisplay());
        if (sent.hasIdentifier()) {
            usable.setIdentifier(withoutAssignerAddress(sent.getIdentifier()));
        }
        Resource resource = find(sent, stored.request(), stored);
        if (resource instanceof Patient) {
            return resource == find(stored.request().getSubject(), stored.request(), stored) && chart != null
                    ? chart.copy() : usable;
        }
        String contained = resource == null ? null : container.apply(resource);
        if (contained != null) {
            return usable.setReference("#" + contained);
        }
        if (isWebAddress(sent.getReference())) {
            usable.setReference(sent.getReference().trim());
        }
        return usable;
    }

    /** @return String the id the resource was contained under, or null for a kind that is not needed to reach somebody */
    private String contain(Resource sent, String id) {
        DomainResource contained = switch (sent) {
            case PractitionerRole role -> toContainedRole(role, id);
            case Practitioner person -> toContainedPerson(person);
            case Organization organization -> toContainedOrganization(organization);
            case HealthcareService service -> toContainedService(service, id);
            default -> null;
        };
        if (contained == null) {
            return null;
        }
        contained.setId(id);
        result.addContained(contained);
        return id;
    }

    private PractitionerRole toContainedRole(PractitionerRole sent, String id) {
        PractitionerRole role = new PractitionerRole();
        sent.getIdentifier().forEach(identifier -> role.addIdentifier(withoutAssignerAddress(identifier)));
        role.setPractitioner(toUsableReference(sent.getPractitioner(), resource ->
                resource instanceof Practitioner ? contain(resource, id + "-practitioner") : null));
        role.setOrganization(toUsableReference(sent.getOrganization(), resource ->
                resource instanceof Organization ? contain(resource, id + "-organization") : null));
        sent.getCode().forEach(code -> role.addCode(code.copy()));
        sent.getSpecialty().forEach(specialty -> role.addSpecialty(specialty.copy()));
        sent.getTelecom().forEach(telecom -> role.addTelecom(telecom.copy()));
        return role;
    }

    private static Practitioner toContainedPerson(Practitioner sent) {
        Practitioner person = new Practitioner();
        sent.getIdentifier().forEach(identifier -> person.addIdentifier(withoutAssignerAddress(identifier)));
        sent.getName().forEach(name -> person.addName(name.copy()));
        sent.getTelecom().forEach(telecom -> person.addTelecom(telecom.copy()));
        return person;
    }

    private static Organization toContainedOrganization(Organization sent) {
        Organization organization = new Organization();
        sent.getIdentifier().forEach(identifier -> organization.addIdentifier(withoutAssignerAddress(identifier)));
        organization.setName(sent.getName());
        sent.getTelecom().forEach(telecom -> organization.addTelecom(telecom.copy()));
        sent.getAddress().forEach(address -> organization.addAddress(address.copy()));
        return organization;
    }

    private HealthcareService toContainedService(HealthcareService sent, String id) {
        HealthcareService service = new HealthcareService();
        sent.getIdentifier().forEach(identifier -> service.addIdentifier(withoutAssignerAddress(identifier)));
        service.setProvidedBy(toUsableReference(sent.getProvidedBy(), resource ->
                resource instanceof Organization ? contain(resource, id + "-organization") : null));
        service.setName(sent.getName());
        sent.getSpecialty().forEach(specialty -> service.addSpecialty(specialty.copy()));
        sent.getTelecom().forEach(telecom -> service.addTelecom(telecom.copy()));
        return service;
    }

    /**
     * The resource of the message a reference points to, or null.
     *
     * @param holder Resource the resource of the message that has the reference
     */
    static Resource find(Reference reference, Resource holder, EReferralStoredRequest stored) {
        Resource found = findByAddress(reference, stored.message());
        // Two servers can give one number to two people, and the parser does not look at the server.
        return found instanceof Patient ? stored.patientNamedBy(reference, holder) : found;
    }

    /** As in the guide, a UUID may be in either case. */
    static Resource findByAddress(Reference reference, Bundle message) {
        if (reference.getResource() instanceof Resource resource) {
            return resource;
        }
        if (!reference.hasReference()) {
            return null;
        }
        String address = reference.getReference().trim();
        IIdType id = new IdType(address);
        return message.getEntry().stream()
                .filter(entry -> entry.hasResource() && (address.equalsIgnoreCase(entry.getFullUrl())
                        || (!id.isAbsolute() && id.hasResourceType() && names(id, entry))))
                .map(Bundle.BundleEntryComponent::getResource)
                .findFirst().orElse(null);
    }

    private static boolean names(IIdType id, Bundle.BundleEntryComponent entry) {
        return id.getResourceType().equals(entry.getResource().fhirType())
                && id.getIdPart().equalsIgnoreCase(entry.getResource().getIdElement().getIdPart());
    }

    static boolean isWebAddress(String reference) {
        String address = reference == null ? "" : reference.trim().toLowerCase(Locale.ROOT);
        return address.startsWith("https://") || address.startsWith("http://");
    }

    private static Identifier withoutAssignerAddress(Identifier sent) {
        Identifier identifier = sent.copy();
        if (identifier.hasAssigner()) {
            identifier.setAssigner(new Reference().setDisplay(sent.getAssigner().getDisplay()));
        }
        return identifier;
    }

    private static Annotation withoutAuthorAddress(Annotation sent) {
        Annotation note = sent.copy();
        if (sent.hasAuthorReference()) {
            String author = sent.getAuthorReference().getDisplay();
            note.setAuthor(author == null ? null : new StringType(author));
        }
        return note;
    }
}
