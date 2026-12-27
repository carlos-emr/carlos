/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.model.api.TemporalPrecisionEnum;
import ca.uhn.fhir.parser.DataFormatException;
import ca.uhn.fhir.parser.IParser;
import ca.uhn.fhir.parser.LenientErrorHandler;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAmount;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrBundlePage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDispenseEvent;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrDosage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEventDate;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrFrequency;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPharmacy;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPrescriber;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrDisplayDates;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrFhirSystems;
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrRegulatoryBodies;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.hl7.fhir.instance.model.api.IBaseResource;
import org.hl7.fhir.r4.model.BaseDateTimeType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Composition;
import org.hl7.fhir.r4.model.ContactPoint;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.Dosage;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Medication;
import org.hl7.fhir.r4.model.MedicationDispense;
import org.hl7.fhir.r4.model.MedicationRequest;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.PrimitiveType;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Range;
import org.hl7.fhir.r4.model.Ratio;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Substance;
import org.hl7.fhir.r4.model.Timing;
import org.hl7.fhir.r4.model.Type;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads one DHDR response body: a search result, in any of the published shapes, or an
 * OperationOutcome on its own (plan section 5.3).
 *
 * <p>The current shape is a {@code searchset} Bundle whose entries are {@code document}
 * Bundles. Inside a document the resources point at each other by {@code urn:uuid:} address:
 * the dispense at its Medication; at its MedicationRequest, whose requester is a
 * PractitionerRole that links the prescriber; and, as performer, at a PractitionerRole that
 * links the pharmacist and the pharmacy. The older shape returns the dispenses themselves, with
 * the other resources contained in each ({@code #id}) or pointed at directly. All three kinds of
 * reference are resolved here. A reference that cannot be resolved leaves its items absent; it
 * never fails the result.</p>
 *
 * <p>The parser is lenient about what it cannot use: an unknown element, an invalid code or a
 * malformed date costs that one item, not the page, because real data is not always valid FHIR.
 * An entry that should have given an event and gave none is counted, so the user can be told.
 * A body that is not JSON, or not a Bundle or an OperationOutcome, is reported as unreadable.
 * Nothing read here is ever logged.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrBundleParser {

    private static final Logger logger = MiscUtils.getLogger();

    /** Building a context is expensive; the cached one is shared and thread-safe. */
    private static final FhirContext FHIR_R4 = FhirContext.forR4Cached();

    /** The longest text kept for one displayed item. */
    static final int MAX_ITEM_LENGTH = 500;

    /** The most dosage instructions, reasons or identifiers kept for one event. */
    static final int MAX_REPEATS = 10;

    /** What an older search returns beside its dispenses. None of these holds an event of its own. */
    private static final Set<String> SUPPORTING_TYPES = Set.of("Medication", "MedicationRequest", "Patient",
            "Practitioner", "PractitionerRole", "Organization", "Location");

    private final DhdrOperationOutcomeParser outcomeParser;
    private final ZoneId zone;

    /**
     * @param outcomeParser DhdrOperationOutcomeParser classifies OperationOutcome issues
     */
    @Autowired
    public DhdrBundleParser(DhdrOperationOutcomeParser outcomeParser) {
        this(outcomeParser, ZoneId.systemDefault());
    }

    /**
     * @param outcomeParser DhdrOperationOutcomeParser classifies OperationOutcome issues
     * @param zone          ZoneId the clinic's time zone, in which a time of day is shown
     */
    DhdrBundleParser(DhdrOperationOutcomeParser outcomeParser, ZoneId zone) {
        this.outcomeParser = Objects.requireNonNull(outcomeParser, "outcomeParser");
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    /**
     * @param json String a DHDR response body
     * @return DhdrBundlePage what the body held; {@link DhdrBundlePage#UNREADABLE} when it is
     *         not a FHIR Bundle or OperationOutcome
     */
    public DhdrBundlePage parse(String json) {
        if (json == null || json.isBlank()) {
            return DhdrBundlePage.UNREADABLE;
        }
        IBaseResource resource;
        try {
            IParser parser = FHIR_R4.newJsonParser();
            // Each resource keeps the id it was sent with. By default HAPI replaces it with the
            // entry's fullUrl, which in a document is a urn:uuid: address, not the dispense's id
            // the transaction log records.
            parser.setOverrideResourceIdWithBundleEntryFullUrl(false);
            // Not logging: the handler's messages quote the values it rejects.
            LenientErrorHandler lenient = new LenientErrorHandler(false);
            lenient.setErrorOnInvalidValue(false);
            lenient.setErrorOnInvalidExtension(false);
            parser.setParserErrorHandler(lenient);
            resource = parser.parseResource(json);
        } catch (DataFormatException | ClassCastException | IllegalArgumentException | IllegalStateException e) {
            // The message can quote the body, so only the kind of failure is logged.
            logger.warn("DHDR response body is not readable FHIR JSON ({})", e.getClass().getSimpleName());
            return DhdrBundlePage.UNREADABLE;
        }
        if (resource instanceof OperationOutcome outcome) {
            return new DhdrBundlePage(true, null, List.of(), List.of(), List.of(),
                    outcomeParser.parse(outcome), null, 0);
        }
        if (!(resource instanceof Bundle bundle)) {
            return DhdrBundlePage.UNREADABLE;
        }

        List<String> documentIds = new ArrayList<>();
        List<String> dispenseRefs = new ArrayList<>();
        List<DhdrDispenseEvent> events = new ArrayList<>();
        List<DhdrOutcomeIssue> issues = new ArrayList<>();
        int unreadEntries = 0;
        Index outer = Index.of(bundle);

        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            Resource entryResource = entry.getResource();
            if (entryResource instanceof Bundle document) {
                documentIds.add(describeDocument(document, entry.getFullUrl()));
                if (!readDocument(document, outer, events, dispenseRefs, issues)) {
                    unreadEntries++;
                }
            } else if (entryResource instanceof MedicationDispense dispense) {
                DhdrDispenseEvent event = readDispense(dispense, entry.getFullUrl(), null, outer, null, false);
                events.add(event);
                addReference(dispenseRefs, event);
            } else if (entryResource instanceof OperationOutcome outcome) {
                issues.addAll(outcomeParser.parse(outcome));
            } else if (shouldHoldEvent(entry)) {
                unreadEntries++;
            }
        }
        return new DhdrBundlePage(true, text(bundle.getIdElement().getIdPart()), documentIds, dispenseRefs,
                events, issues, nextLink(bundle), unreadEntries);
    }

    /** Whether an entry that is no document, dispense or message was sent as a record of its own. */
    private static boolean shouldHoldEvent(Bundle.BundleEntryComponent entry) {
        Bundle.SearchEntryMode mode = entry.getSearch().getMode();
        if (mode == Bundle.SearchEntryMode.INCLUDE || mode == Bundle.SearchEntryMode.OUTCOME) {
            return false;
        }
        return entry.getResource() == null || !SUPPORTING_TYPES.contains(entry.getResource().fhirType());
    }

    /**
     * @return boolean whether the document held a dispense or a message
     */
    private boolean readDocument(
            Bundle document,
            Index outer,
            List<DhdrDispenseEvent> events,
            List<String> dispenseRefs,
            List<DhdrOutcomeIssue> issues) {
        Index inner = Index.of(document);
        Patient documentPatient = null;
        boolean documentInError = false;
        for (Bundle.BundleEntryComponent entry : document.getEntry()) {
            if (entry.getResource() instanceof Patient patient && documentPatient == null) {
                documentPatient = patient;
            } else if (entry.getResource() instanceof Composition composition
                    && composition.getStatus() == Composition.CompositionStatus.ENTEREDINERROR) {
                documentInError = true;
            }
        }
        boolean read = false;
        for (Bundle.BundleEntryComponent entry : document.getEntry()) {
            Resource resource = entry.getResource();
            if (resource instanceof MedicationDispense dispense) {
                read = true;
                DhdrDispenseEvent event = readDispense(dispense, entry.getFullUrl(), inner, outer, documentPatient,
                        documentInError);
                events.add(event);
                addReference(dispenseRefs, event);
            } else if (resource instanceof OperationOutcome outcome) {
                read = true;
                issues.addAll(outcomeParser.parse(outcome));
            }
        }
        return read;
    }

    /**
     * Adds the dispense's reference to the list the transaction log records. A dispense with
     * neither an id nor an entry address has none: it is still shown, and nothing is logged for it.
     */
    private static void addReference(List<String> dispenseRefs, DhdrDispenseEvent event) {
        if (event.reference() != null) {
            dispenseRefs.add(event.reference());
        }
    }

    private DhdrDispenseEvent readDispense(
            MedicationDispense dispense, String entryAddress, Index inner, Index outer, Patient documentPatient,
            boolean documentInError) {
        References references = new References(dispense, inner, outer);
        DhdrDispenseEvent.Builder event = DhdrDispenseEvent.builder();

        String id = text(dispense.getIdElement().getIdPart());
        String address = text(entryAddress);
        event.reference(id != null ? "MedicationDispense/" + id : address);

        DispenseCategory category = category(dispense);
        event.category(category.code()).pharmacyService(category.service());
        event.status(status(dispense, documentInError));

        event.dispensed(eventDate(dispense.getWhenPreparedElement()));
        event.pickedUp(eventDate(dispense.getWhenHandedOverElement()));

        Medication medication = dispense.hasMedicationReference()
                ? references.find(dispense.getMedicationReference(), Medication.class)
                : null;
        CodeableConcept drugCode = drugCode(dispense, medication);
        DrugCodes codes = drugCodes(drugCode);
        event.genericName(codes.genericName()).productName(codes.productName());
        event.ingredients(medication == null ? List.of() : ingredients(medication, references));
        if (codes.din() != null) {
            event.drugIdentifier(codes.din(), DhdrDispenseEvent.DrugIdentifierType.DIN);
        } else if (codes.pin() != null) {
            event.drugIdentifier(codes.pin(), DhdrDispenseEvent.DrugIdentifierType.PIN);
        }

        String strength = medication == null ? null : strength(medication);
        String dosageForm = medication == null ? null : conceptText(medication.getForm());
        // Ontario Health's published example carries neither strength nor form, only a product
        // description that includes both. It is shown whole and never taken apart.
        boolean strengthIsDescription = strength == null && dosageForm == null && codes.productDescription() != null;
        event.strength(strengthIsDescription ? codes.productDescription() : strength)
                .strengthIsProductDescription(strengthIsDescription)
                .dosageForm(dosageForm);

        event.dosages(dosages(dispense));
        event.daysSupply(dispense.hasDaysSupply() ? amount(dispense.getDaysSupply()) : null);
        event.quantity(dispense.hasQuantity() ? amount(dispense.getQuantity()) : null);
        readRemaining(dispense, event);

        MedicationRequest request = authorizingRequest(dispense, references);
        if (request != null) {
            event.prescriber(prescriber(request.getRequester(), references));
            event.reasonsForUse(reasons(request));
        }
        readPerformers(dispense, references, event);
        event.rxNumbers(rxNumbers(dispense));

        ServiceCodes serviceCodes = category.service()
                ? serviceCodes(dispense, drugCode, codes.pinCoding())
                : new ServiceCodes(null, null);
        event.serviceType(serviceCodes.type()).serviceDescription(serviceCodes.description());

        Patient patient = references.find(dispense.getSubject(), Patient.class);
        if (patient == null) {
            patient = documentPatient;
        }
        event.patient(patient == null ? null : identity(patient));

        event.groupKey(groupKey(category.service(), serviceCodes.type(), serviceCodes.description(),
                codes.genericName(), strengthIsDescription ? null : strength, dosageForm,
                codes.din() != null ? codes.din() : codes.pin()));
        return event.build();
    }

    /** The dispense's first category code, and whether any of its codes marks a pharmacy service. */
    private record DispenseCategory(String code, boolean service) {
    }

    /** The drug's names and product numbers, each the first its coding of that kind carries. */
    private record DrugCodes(String genericName, String productName, String productDescription, String din, String pin,
            Coding pinCoding) {
    }

    /** A pharmacy service's type code and description. */
    private record ServiceCodes(String type, String description) {
    }

    /**
     * Drug or service: a pharmacy service has the category code "service", whichever system
     * accompanies it.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static DispenseCategory category(MedicationDispense dispense) {
        String category = null;
        boolean service = false;
        for (Coding coding : dispense.getCategory().getCoding()) {
            String code = text(coding.getCode());
            if (code == null) {
                continue;
            }
            if (category == null) {
                category = code;
            }
            if (DhdrFhirSystems.CATEGORY_SERVICE.equalsIgnoreCase(code)) {
                service = true;
            }
        }
        return new DispenseCategory(category, service);
    }

    /**
     * What became of the dispense. Ontario Health sends "completed" for a dispense that occurred and
     * "entered-in-error" for one the pharmacy reversed, and gives the document of a deleted record the
     * status "entered-in-error" too, whatever its dispense says. The other FHIR codes are not
     * published DHDR usage, but none of them means that the patient received the item.
     *
     * @return DispenseStatus the status, or {@code null} for "unknown" and for one that cannot be read
     */
    private static DhdrDispenseEvent.DispenseStatus status(MedicationDispense dispense, boolean documentInError) {
        if (documentInError) {
            return DhdrDispenseEvent.DispenseStatus.REVERSED;
        }
        return switch (dispense.getStatus()) {
            case null -> null;
            case UNKNOWN, NULL -> null;
            case COMPLETED -> DhdrDispenseEvent.DispenseStatus.COMPLETED;
            case ENTEREDINERROR -> DhdrDispenseEvent.DispenseStatus.REVERSED;
            default -> DhdrDispenseEvent.DispenseStatus.NOT_COMPLETED;
        };
    }

    /** The drug's code: the referenced Medication's, or the one written on the dispense itself. */
    private static CodeableConcept drugCode(MedicationDispense dispense, Medication medication) {
        if (dispense.hasMedicationReference()) {
            return medication == null ? null : medication.getCode();
        }
        return dispense.hasMedicationCodeableConcept() ? dispense.getMedicationCodeableConcept() : null;
    }

    private static DrugCodes drugCodes(CodeableConcept drugCode) {
        if (drugCode == null) {
            return new DrugCodes(null, null, null, null, null, null);
        }
        String genericName = null;
        String dinName = null;
        String pinName = null;
        String olderName = null;
        String productDescription = null;
        String din = null;
        String pin = null;
        Coding pinCoding = null;
        for (Coding coding : drugCode.getCoding()) {
            String system = coding.getSystem();
            if (genericName == null && DhdrFhirSystems.endsWith(system, DhdrFhirSystems.GENERIC_NAME_SUFFIX)) {
                genericName = text(coding.getDisplay());
            } else if (productDescription == null
                    && DhdrFhirSystems.endsWith(system, DhdrFhirSystems.PRODUCT_DESCRIPTION_SUFFIX)) {
                productDescription = text(coding.getDisplay());
            } else if (din == null && DhdrFhirSystems.isDin(system)) {
                din = text(coding.getCode());
                dinName = text(coding.getDisplay());
            } else if (pin == null && DhdrFhirSystems.isPin(system)) {
                pin = text(coding.getCode());
                pinName = text(coding.getDisplay());
                pinCoding = coding;
            } else if (olderName == null
                    && DhdrFhirSystems.endsWith(system, DhdrFhirSystems.PRODUCT_DESCRIPTION_LEGACY_SUFFIX)) {
                olderName = text(coding.getDisplay());
            }
        }
        if (genericName == null) {
            genericName = text(drugCode.getText());
        }
        // The profile makes the brand name mandatory and the generic name optional. The brand name is
        // kept as an item of its own: as a generic name it would split one drug over two groups.
        String productName = Stream.of(dinName, pinName, productDescription, olderName)
                .filter(Objects::nonNull).findFirst().orElse(null);
        return new DrugCodes(genericName, productName, productDescription, din, pin, pinCoding);
    }

    /** A concept's text, or else the first of its codings that has a display. */
    private static String conceptText(CodeableConcept concept) {
        String conceptText = text(concept.getText());
        if (conceptText == null) {
            for (Coding coding : concept.getCoding()) {
                conceptText = text(coding.getDisplay());
                if (conceptText != null) {
                    break;
                }
            }
        }
        return conceptText;
    }

    /**
     * What a compound is made of: each ingredient DHDR names, with its strength. A list too long to
     * keep ends in an ellipsis, so it never reads as complete.
     */
    private static List<String> ingredients(Medication medication, References references) {
        List<String> ingredients = new ArrayList<>();
        for (Medication.MedicationIngredientComponent ingredient : medication.getIngredient()) {
            String name = ingredientName(ingredient.getItem(), references);
            if (name == null) {
                continue;
            }
            if (ingredients.size() == MAX_REPEATS) {
                ingredients.add("\u2026");
                break;
            }
            String strength = ingredient.hasStrength() ? ratio(ingredient.getStrength()) : null;
            ingredients.add(strength == null ? name : cut(name + " " + strength));
        }
        return ingredients;
    }

    private static String ingredientName(Type item, References references) {
        if (item instanceof CodeableConcept concept) {
            return conceptText(concept);
        }
        if (item instanceof Reference reference) {
            Resource named = references.find(reference, Resource.class);
            String name = null;
            if (named instanceof Substance substance) {
                name = conceptText(substance.getCode());
            } else if (named instanceof Medication medication) {
                name = conceptText(medication.getCode());
            }
            return name != null ? name : text(reference.getDisplay());
        }
        return null;
    }

    /** The refills and the quantity remaining, each read from its current or its legacy extension. */
    private static void readRemaining(MedicationDispense dispense, DhdrDispenseEvent.Builder event) {
        Extension refills = extension(dispense, DhdrFhirSystems.REFILLS_REMAINING_SUFFIX,
                DhdrFhirSystems.REFILLS_REMAINING_LEGACY_SUFFIX);
        if (refills != null && refills.getValue() instanceof PrimitiveType<?> primitive) {
            event.refillsRemaining(text(primitive.getValueAsString()));
        }
        Extension remaining = extension(dispense, DhdrFhirSystems.QUANTITY_REMAINING_SUFFIX,
                DhdrFhirSystems.QUANTITY_REMAINING_LEGACY_SUFFIX);
        if (remaining != null) {
            event.quantityRemaining(amount(remaining.getValue()));
        }
    }

    /** The first authorising prescription the reply includes. */
    private static MedicationRequest authorizingRequest(MedicationDispense dispense, References references) {
        for (Reference reference : dispense.getAuthorizingPrescription()) {
            MedicationRequest request = references.find(reference, MedicationRequest.class);
            if (request != null) {
                return request;
            }
        }
        return null;
    }

    /**
     * The pharmacist and the pharmacy, each the first a performer names: a PractitionerRole
     * names both, or a performer is the Practitioner or the Organization itself.
     */
    private static void readPerformers(MedicationDispense dispense, References references,
            DhdrDispenseEvent.Builder event) {
        Practitioner pharmacist = null;
        Organization pharmacy = null;
        for (MedicationDispense.MedicationDispensePerformerComponent performer : dispense.getPerformer()) {
            Resource actor = references.find(performer.getActor(), Resource.class);
            if (actor instanceof PractitionerRole role) {
                if (pharmacist == null) {
                    pharmacist = references.find(role.getPractitioner(), Practitioner.class);
                }
                if (pharmacy == null) {
                    pharmacy = references.find(role.getOrganization(), Organization.class);
                }
            } else if (actor instanceof Practitioner practitioner && pharmacist == null) {
                pharmacist = practitioner;
            } else if (actor instanceof Organization organization && pharmacy == null) {
                pharmacy = organization;
            }
        }
        if (pharmacist != null) {
            event.pharmacistName(fullName(pharmacist));
        }
        if (pharmacy != null) {
            DhdrPharmacy read = new DhdrPharmacy(text(pharmacy.getName()),
                    telecom(pharmacy.getTelecom(), ContactPoint.ContactPointSystem.PHONE),
                    telecom(pharmacy.getTelecom(), ContactPoint.ContactPointSystem.FAX));
            event.pharmacy(read.isEmpty() ? null : read);
        }
    }

    private static List<String> rxNumbers(MedicationDispense dispense) {
        List<String> rxNumbers = new ArrayList<>();
        for (Identifier identifier : dispense.getIdentifier()) {
            String value = text(identifier.getValue());
            if (value != null && rxNumbers.size() < MAX_REPEATS) {
                rxNumbers.add(value);
            }
        }
        return rxNumbers;
    }

    /**
     * A pharmacy service's type: the dispense's type, or with no type on the dispense, the
     * product's own code (its PIN coding, else its first coding, else its text).
     */
    private static ServiceCodes serviceCodes(MedicationDispense dispense, CodeableConcept drugCode, Coding pinCoding) {
        String serviceType = null;
        String serviceDescription = null;
        for (Coding coding : dispense.getType().getCoding()) {
            serviceType = text(coding.getCode());
            serviceDescription = text(coding.getDisplay());
            if (serviceType != null || serviceDescription != null) {
                break;
            }
        }
        if (serviceDescription == null) {
            serviceDescription = text(dispense.getType().getText());
        }
        if (serviceType == null && serviceDescription == null && drugCode != null) {
            Coding described = pinCoding;
            if (described == null && !drugCode.getCoding().isEmpty()) {
                described = drugCode.getCodingFirstRep();
            }
            if (described != null) {
                serviceType = text(described.getCode());
                serviceDescription = text(described.getDisplay());
            }
            if (serviceDescription == null) {
                serviceDescription = text(drugCode.getText());
            }
        }
        return new ServiceCodes(serviceType, serviceDescription);
    }

    /**
     * Events with the same key form one group. Drugs group by generic name, strength and dosage
     * form when an event has all three; otherwise by generic name and the DIN or PIN, which can
     * never merge two strengths. Services group by their type code, or by their description
     * when they have no code. An event with too little to group by gets a key of its own: a
     * random one, since resource ids repeat across the documents of one reply.
     */
    private static String groupKey(
            boolean service,
            String serviceType,
            String serviceDescription,
            String genericName,
            String strength,
            String dosageForm,
            String productNumber) {
        if (service) {
            if (serviceType != null) {
                return "service-type|" + key(serviceType);
            }
            if (serviceDescription != null) {
                return "service-text|" + key(serviceDescription);
            }
        } else if (genericName != null) {
            if (strength != null && dosageForm != null) {
                return "drug|" + key(genericName) + "|" + key(strength) + "|" + key(dosageForm);
            }
            if (productNumber != null) {
                return "product|" + key(genericName) + "|" + key(productNumber);
            }
        }
        return "single|" + UUID.randomUUID();
    }

    private static String key(String value) {
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String strength(Medication medication) {
        Extension described = extension(medication, DhdrFhirSystems.STRENGTH_DESCRIPTION_SUFFIX,
                DhdrFhirSystems.STRENGTH_SUFFIX);
        if (described != null) {
            String value = typeText(described.getValue());
            if (value != null) {
                return value;
            }
        }
        List<String> strengths = new ArrayList<>();
        for (Medication.MedicationIngredientComponent ingredient : medication.getIngredient()) {
            if (ingredient.hasStrength()) {
                String value = ratio(ingredient.getStrength());
                if (value != null && strengths.size() < MAX_REPEATS) {
                    strengths.add(value);
                }
            }
        }
        if (!strengths.isEmpty()) {
            return cut(String.join(" + ", strengths));
        }
        return medication.hasAmount() ? ratio(medication.getAmount()) : null;
    }

    private static List<DhdrDosage> dosages(MedicationDispense dispense) {
        List<DhdrDosage> dosages = new ArrayList<>();
        for (Dosage dosage : dispense.getDosageInstruction()) {
            String dose = null;
            DhdrDosage.DoseLimit limit = null;
            for (Dosage.DosageDoseAndRateComponent doseAndRate : dosage.getDoseAndRate()) {
                if (doseAndRate.hasDose()) {
                    dose = typeText(doseAndRate.getDose());
                    if (dose != null) {
                        limit = doseLimit(doseAndRate.getDose());
                        break;
                    }
                }
            }
            String maximumDose = dosage.hasMaxDosePerPeriod() ? ratio(dosage.getMaxDosePerPeriod()) : null;
            DhdrFrequency frequency = dosage.hasTiming() ? frequency(dosage.getTiming()) : null;
            String instructions = text(dosage.getText());
            List<String> additional = dosage.getAdditionalInstruction().stream()
                    .map(DhdrBundleParser::conceptText).filter(Objects::nonNull).limit(MAX_REPEATS).toList();
            // The profile allows only the boolean; in FHIR a reason instead of it means "as needed" too.
            boolean asNeeded = dosage.hasAsNeededBooleanType() ? dosage.getAsNeededBooleanType().booleanValue()
                    : dosage.hasAsNeededCodeableConcept();
            String route = route(dosage.getRoute());
            String patientInstruction = text(dosage.getPatientInstruction());
            boolean empty = dose == null && maximumDose == null && frequency == null && instructions == null
                    && additional.isEmpty() && !asNeeded && route == null && patientInstruction == null;
            if (!empty && dosages.size() < MAX_REPEATS) {
                dosages.add(new DhdrDosage(dose, limit, maximumDose, frequency, asNeeded, route, instructions,
                        additional, patientInstruction));
            }
        }
        return dosages;
    }

    /** The route's words, or else its code, which is an abbreviation prescribers use ("PO"). */
    private static String route(CodeableConcept route) {
        String words = conceptText(route);
        return words != null ? words : text(route.getCodingFirstRep().getCode());
    }

    /** Which end of a range the dose is, when the other end was not sent: "4 tablet" alone would read as the dose. */
    private static DhdrDosage.DoseLimit doseLimit(Type dose) {
        if (!(dose instanceof Range range)) {
            return null;
        }
        boolean low = range.hasLow() && amount(range.getLow()) != null;
        boolean high = range.hasHigh() && amount(range.getHigh()) != null;
        if (low == high) {
            return null;
        }
        return low ? DhdrDosage.DoseLimit.AT_LEAST : DhdrDosage.DoseLimit.UP_TO;
    }

    private static DhdrFrequency frequency(Timing timing) {
        Timing.TimingRepeatComponent repeat = timing.getRepeat();
        String code = text(timing.getCode().getText());
        if (code == null) {
            for (Coding coding : timing.getCode().getCoding()) {
                code = text(coding.getDisplay());
                if (code == null) {
                    code = text(coding.getCode());
                }
                if (code != null) {
                    break;
                }
            }
        }
        DhdrFrequency frequency = new DhdrFrequency(
                repeat.hasFrequency() ? Integer.valueOf(repeat.getFrequency()) : null,
                repeat.hasFrequencyMax() ? Integer.valueOf(repeat.getFrequencyMax()) : null,
                repeat.hasPeriod() ? repeat.getPeriod() : null,
                repeat.hasPeriodMax() ? repeat.getPeriodMax() : null,
                text(repeat.getPeriodUnitElement().getValueAsString()),
                code);
        return frequency.isEmpty() ? null : frequency;
    }

    private static DhdrPrescriber prescriber(Reference requester, References references) {
        Resource resource = references.find(requester, Resource.class);
        Practitioner practitioner = null;
        String phone = null;
        if (resource instanceof PractitionerRole role) {
            practitioner = references.find(role.getPractitioner(), Practitioner.class);
            phone = telecom(role.getTelecom(), ContactPoint.ContactPointSystem.PHONE);
        } else if (resource instanceof Practitioner direct) {
            practitioner = direct;
        }
        if (practitioner == null) {
            return phone == null ? null : new DhdrPrescriber(null, null, phone, null, null);
        }
        if (phone == null) {
            phone = telecom(practitioner.getTelecom(), ContactPoint.ContactPointSystem.PHONE);
        }
        HumanName name = name(practitioner.getName());
        String first = null;
        String last = null;
        if (name != null) {
            first = joinGiven(name);
            last = text(name.getFamily());
            if (first == null && last == null) {
                last = text(name.getText());
            }
        }
        // A licence number from a regulatory body CARLOS knows is preferred; otherwise the
        // first identifier that has a value.
        Identifier licence = null;
        for (Identifier identifier : practitioner.getIdentifier()) {
            if (text(identifier.getValue()) == null) {
                continue;
            }
            if (DhdrRegulatoryBodies.isKnown(identifier.getSystem())) {
                licence = identifier;
                break;
            }
            if (licence == null) {
                licence = identifier;
            }
        }
        DhdrPrescriber prescriber = new DhdrPrescriber(first, last, phone,
                licence == null ? null : text(licence.getValue()),
                licence == null ? null : text(licence.getSystem()));
        return prescriber.isEmpty() ? null : prescriber;
    }

    private static List<String> reasons(MedicationRequest request) {
        List<String> reasons = new ArrayList<>();
        for (CodeableConcept reason : request.getReasonCode()) {
            boolean coded = false;
            for (Coding coding : reason.getCoding()) {
                String display = text(coding.getDisplay());
                if (display != null && reasons.size() < MAX_REPEATS) {
                    reasons.add(display);
                    coded = true;
                }
            }
            if (!coded) {
                String reasonText = text(reason.getText());
                if (reasonText != null && reasons.size() < MAX_REPEATS) {
                    reasons.add(reasonText);
                }
            }
        }
        return reasons;
    }

    private DhdrPatientIdentity identity(Patient patient) {
        HumanName name = name(patient.getName());
        List<String> given = new ArrayList<>();
        String family = null;
        if (name != null) {
            for (StringType part : name.getGiven()) {
                String value = text(part.getValue());
                if (value != null) {
                    given.add(value);
                }
            }
            family = text(name.getFamily());
        }
        String healthCard = null;
        for (Identifier identifier : patient.getIdentifier()) {
            if (DhdrFhirSystems.endsWith(identifier.getSystem(), DhdrFhirSystems.HEALTH_CARD_NUMBER_SUFFIX)) {
                String value = text(identifier.getValue());
                if (value != null) {
                    String digits = DhdrPatientIdentity.ontarioHealthCardDigits(value);
                    healthCard = digits != null ? digits : value;
                    break;
                }
            }
        }
        String gender = text(patient.getGenderElement().getValueAsString());
        LocalDate birthDate = null;
        if (patient.getBirthDateElement().getPrecision() == TemporalPrecisionEnum.DAY) {
            birthDate = day(patient.getBirthDateElement().getValueAsString());
        }
        return new DhdrPatientIdentity(given, family, healthCard,
                gender == null ? null : gender.toLowerCase(Locale.ROOT), birthDate);
    }

    private DhdrEventDate eventDate(BaseDateTimeType value) {
        if (value == null || value.getValue() == null) {
            return null;
        }
        String raw = value.getValueAsString();
        TemporalPrecisionEnum precision = value.getPrecision();
        if (raw == null || precision == null) {
            return null;
        }
        try {
            switch (precision) {
                case YEAR -> {
                    LocalDate date = LocalDate.of(Integer.parseInt(raw.substring(0, 4)), 1, 1);
                    return new DhdrEventDate(date, raw.substring(0, 4), startOfDay(date));
                }
                case MONTH -> {
                    LocalDate date = LocalDate.of(
                            Integer.parseInt(raw.substring(0, 4)), Integer.parseInt(raw.substring(5, 7)), 1);
                    return new DhdrEventDate(date, raw.substring(0, 7), startOfDay(date));
                }
                case DAY -> {
                    LocalDate date = day(raw);
                    return date == null ? null : new DhdrEventDate(date, DhdrDisplayDates.date(date), startOfDay(date));
                }
                default -> {
                    Instant moment = value.getValue().toInstant();
                    return new DhdrEventDate(moment.atZone(zone).toLocalDate(),
                            DhdrDisplayDates.dateTime(moment, zone), moment.toEpochMilli());
                }
            }
        } catch (DateTimeException | NumberFormatException | IndexOutOfBoundsException unusable) {
            return null;
        }
    }

    private long startOfDay(LocalDate date) {
        return date.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    private static LocalDate day(String raw) {
        if (raw == null || raw.length() < 10) {
            return null;
        }
        try {
            return LocalDate.parse(raw.substring(0, 10));
        } catch (DateTimeException notADay) {
            return null;
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String nextLink(Bundle bundle) {
        for (Bundle.BundleLinkComponent link : bundle.getLink()) {
            if ("next".equalsIgnoreCase(link.getRelation())) {
                String url = link.getUrl();
                return url == null || url.isBlank() ? null : url.trim();
            }
        }
        return null;
    }

    private static String describeDocument(Bundle document, String entryAddress) {
        StringBuilder description = new StringBuilder();
        String id = text(document.getIdElement().getIdPart());
        description.append(id != null ? id : String.valueOf(text(entryAddress)));
        if (document.hasIdentifier()) {
            String value = text(document.getIdentifier().getValue());
            if (value != null) {
                String system = text(document.getIdentifier().getSystem());
                description.append(" [").append(system == null ? "" : system + "|").append(value).append(']');
            }
        }
        return cut(description.toString());
    }

    private static Extension extension(DomainResource holder, String suffix, String olderSuffix) {
        Extension older = null;
        for (Extension extension : holder.getExtension()) {
            if (DhdrFhirSystems.endsWith(extension.getUrl(), suffix)) {
                return extension;
            }
            if (older == null && DhdrFhirSystems.endsWith(extension.getUrl(), olderSuffix)) {
                older = extension;
            }
        }
        return older;
    }

    private static DhdrAmount amount(Type value) {
        if (value instanceof Quantity quantity) {
            String unit = text(quantity.getUnit());
            if (unit == null) {
                unit = text(quantity.getCode());
            }
            BigDecimal number = quantity.hasValue() ? quantity.getValue() : null;
            return number == null && unit == null ? null : new DhdrAmount(number, unit);
        }
        if (value instanceof PrimitiveType<?> primitive) {
            String raw = text(primitive.getValueAsString());
            if (raw == null) {
                return null;
            }
            try {
                return new DhdrAmount(new BigDecimal(raw), null);
            } catch (NumberFormatException notANumber) {
                return new DhdrAmount(null, raw);
            }
        }
        return null;
    }

    private static String typeText(Type value) {
        if (value instanceof Quantity || value instanceof PrimitiveType<?>) {
            if (value instanceof StringType string) {
                return text(string.getValue());
            }
            DhdrAmount amount = amount(value);
            return amount == null ? null : text(amount.display());
        }
        if (value instanceof Ratio ratio) {
            return ratio(ratio);
        }
        if (value instanceof Range range) {
            DhdrAmount low = range.hasLow() ? amount(range.getLow()) : null;
            DhdrAmount high = range.hasHigh() ? amount(range.getHigh()) : null;
            if (low != null && high != null) {
                // The unit is written once when both ends share it.
                String lowText = Objects.equals(low.unit(), high.unit())
                        ? new DhdrAmount(low.value(), null).display() : low.display();
                return text(lowText + " to " + high.display());
            }
            DhdrAmount only = low != null ? low : high;
            return only == null ? null : text(only.display());
        }
        return null;
    }

    private static String ratio(Ratio ratio) {
        DhdrAmount numerator = ratio.hasNumerator() ? amount(ratio.getNumerator()) : null;
        DhdrAmount denominator = ratio.hasDenominator() ? amount(ratio.getDenominator()) : null;
        if (numerator == null) {
            return null;
        }
        boolean plainOne = denominator != null && denominator.unit() == null && denominator.value() != null
                && denominator.value().compareTo(BigDecimal.ONE) == 0;
        if (denominator == null || plainOne) {
            return text(comparator(ratio.getNumerator()) + numerator.display());
        }
        return text(comparator(ratio.getNumerator()) + numerator.display() + " / "
                + comparator(ratio.getDenominator()) + denominator.display());
    }

    /** "<= " and the like. Only a ratio's quantities may carry one: "<= 8 tablet" is a limit, not an amount. */
    private static String comparator(Quantity quantity) {
        String comparator = text(quantity.getComparatorElement().getValueAsString());
        return comparator == null ? "" : comparator + " ";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static String telecom(List<ContactPoint> telecoms, ContactPoint.ContactPointSystem wanted) {
        for (ContactPoint telecom : telecoms) {
            if (wanted.toCode().equalsIgnoreCase(telecom.getSystemElement().getValueAsString())) {
                String value = text(telecom.getValue());
                if (value != null) {
                    return value;
                }
            }
        }
        return null;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static HumanName name(List<HumanName> names) {
        HumanName first = null;
        for (HumanName name : names) {
            if (name.isEmpty()) {
                continue;
            }
            if ("official".equalsIgnoreCase(name.getUseElement().getValueAsString())) {
                return name;
            }
            if (first == null) {
                first = name;
            }
        }
        return first;
    }

    private static String joinGiven(HumanName name) {
        List<String> given = new ArrayList<>();
        for (StringType part : name.getGiven()) {
            String value = text(part.getValue());
            if (value != null) {
                given.add(value);
            }
        }
        return given.isEmpty() ? null : cut(String.join(" ", given));
    }

    private static String fullName(Practitioner practitioner) {
        HumanName name = name(practitioner.getName());
        if (name == null) {
            return null;
        }
        String given = joinGiven(name);
        String family = text(name.getFamily());
        if (given == null && family == null) {
            return text(name.getText());
        }
        return given == null ? family : family == null ? given : cut(given + " " + family);
    }

    /** One displayed item: control characters become spaces, blank becomes absent, long text is cut. */
    private static String text(String value) {
        if (value == null) {
            return null;
        }
        String cleaned = value.replaceAll("\\p{Cntrl}+", " ").trim();
        return cleaned.isEmpty() ? null : cut(cleaned);
    }

    private static String cut(String value) {
        return value.length() <= MAX_ITEM_LENGTH ? value : value.substring(0, MAX_ITEM_LENGTH);
    }

    /** The resources of one Bundle by the addresses a reference can name them with. */
    private static final class Index {
        private final Map<String, Resource> byAddress = new HashMap<>();

        static Index of(Bundle bundle) {
            Index index = new Index();
            for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
                Resource resource = entry.getResource();
                if (resource == null) {
                    continue;
                }
                String fullUrl = entry.getFullUrl();
                if (fullUrl != null && !fullUrl.isBlank()) {
                    index.byAddress.putIfAbsent(normalize(fullUrl), resource);
                }
                String id = resource.getIdElement().getIdPart();
                if (id != null && !id.isBlank()) {
                    index.byAddress.putIfAbsent(resource.fhirType() + "/" + id, resource);
                }
            }
            return index;
        }

        Resource find(String reference) {
            String address = normalize(reference);
            Resource found = byAddress.get(address);
            if (found != null) {
                return found;
            }
            // An absolute address whose last two segments are "Type/id".
            int idSlash = address.lastIndexOf('/');
            int typeSlash = idSlash <= 0 ? -1 : address.lastIndexOf('/', idSlash - 1);
            if (address.contains("://") && typeSlash >= 0) {
                return byAddress.get(address.substring(typeSlash + 1));
            }
            return null;
        }

        /** {@code urn:uuid:} addresses are compared without regard to letter case. */
        private static String normalize(String address) {
            String trimmed = address.trim();
            return trimmed.regionMatches(true, 0, "urn:uuid:", 0, 9) ? trimmed.toLowerCase(Locale.ROOT) : trimmed;
        }
    }

    /** Resolves the references of one dispense: contained, in its own document, in the result. */
    private static final class References {
        private final MedicationDispense container;
        private final Index inner;
        private final Index outer;

        References(MedicationDispense container, Index inner, Index outer) {
            this.container = container;
            this.inner = inner;
            this.outer = outer;
        }

        <T extends Resource> T find(Reference reference, Class<T> type) {
            if (reference == null) {
                return null;
            }
            if (type.isInstance(reference.getResource())) {
                return type.cast(reference.getResource());
            }
            String address = reference.getReference();
            if (address == null || address.isBlank()) {
                return null;
            }
            Resource found = null;
            if (address.trim().startsWith("#")) {
                String wanted = address.trim().substring(1);
                for (Resource contained : container.getContained()) {
                    String id = contained.getIdElement().getIdPart();
                    if (id != null && wanted.equals(id.startsWith("#") ? id.substring(1) : id)) {
                        found = contained;
                        break;
                    }
                }
            } else {
                if (inner != null) {
                    found = inner.find(address);
                }
                if (found == null && outer != null) {
                    found = outer.find(address);
                }
            }
            return type.isInstance(found) ? type.cast(found) : null;
        }
    }
}
