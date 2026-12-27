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
package io.github.carlos_emr.carlos.integration.olis.parser;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.DataFormatException;
import ca.uhn.fhir.parser.IParser;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirIssueCodeTolerance;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.OrganizationInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ParentResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.SourceTransport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.hl7.fhir.r4.model.Annotation;
import org.hl7.fhir.r4.model.Attachment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.DiagnosticReport;
import org.hl7.fhir.r4.model.DomainResource;
import org.hl7.fhir.r4.model.Encounter;
import org.hl7.fhir.r4.model.Extension;
import org.hl7.fhir.r4.model.HumanName;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.Observation;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.hl7.fhir.r4.model.Organization;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.Period;
import org.hl7.fhir.r4.model.Practitioner;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Range;
import org.hl7.fhir.r4.model.Ratio;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Specimen;
import org.hl7.fhir.r4.model.StringType;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Clean-room Ontario Health OLIS FHIR R4 {@code Bundle} parser ({@code ca.on.oh-olis} Provider
 * Query IG v2.0.2) that normalizes {@link DiagnosticReport}, {@link ServiceRequest},
 * {@link Observation} (including microbiology {@code hasMember} trees), {@link Specimen},
 * {@link Patient}, {@link Practitioner}, {@link Organization}, {@link Encounter}, and
 * {@link OperationOutcome} ({@code 320}/{@code 920}) entries into {@link OlisNormalizedReport}.
 *
 * <p>Security invariants:</p>
 * <ul>
 *   <li>Strict 4 MiB payload ceiling per page ({@link #MAX_PAYLOAD_BYTES}).</li>
 *   <li>Hardened SAX XML pre-validation disallowing DOCTYPE declarations and external entities
 *       before any FHIR XML deserialization.</li>
 *   <li>Zero PHI in logs or thrown {@link OlisParseException} messages.</li>
 * </ul>
 *
 * @since 2026-12-20
 */
public class OlisFhirBundleParser {

    /** Strict maximum FHIR R4 Bundle payload size per page (4 MiB). */
    public static final int MAX_PAYLOAD_BYTES = 4 * 1024 * 1024;

    private static final int MAX_HAS_MEMBER_DEPTH = 16;

    /** The naming system of a licence number gives its province and profession, such as {@code ca-on-license-physician}. */
    private static final Pattern LICENCE_SYSTEM = Pattern.compile("/ca-([a-z]{2})-license-([a-z-]+)$");

    /** The professions that may order tests, as an HL7 v2 message of OLIS names their licences. */
    private static final Map<String, String> LICENCE_TYPES = Map.of(
            "physician", "MDL", "dental-surgeon", "DDSL", "nurse", "NPL", "midwife", "ML", "naturopath", "NAT",
            "pharmacist", "PHARM");

    /** The province is part of the system name of a health number, such as {@code ca-bc-patient-healthcare-id}. */
    private static final Pattern HEALTH_NUMBER_SYSTEM = Pattern.compile("/ca-([a-z]{2})-patient-(?:hcn|healthcare-id)");

    /** A laboratory's own naming system ends with its licence number, such as {@code report-id-lab-license-4004}. */
    private static final Pattern LABORATORY_SYSTEM = Pattern.compile("/[\\w-]+-lab-license-(\\d+)$");

    /** The register of laboratory licences, which names a laboratory in an HL7 v2 message. */
    private static final String LABORATORY_LICENCE_OID = "2.16.840.1.113883.3.59.1:";

    private static final String REQUEST_STATUS_EXTENSION =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status";

    private static final String REPORT_NOTE_EXTENSION =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-note";

    private static final String COPIED_TO_EXTENSION =
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-cc-list";

    /** The profile gives the first address, Ontario Health's example report uses the second. */
    private static final List<String> VALUE_ATTACHMENT_EXTENSIONS = List.of(
            "http://hl7.org/fhir/3.0/StructureDefinition/extension-Observation.value",
            "http://hl7.org/fhir/3.0/StructureDefinition/extension-Observation.value[x]");

    private static final String CONTENT_NOT_DISPLAYED_NOTICE = "CONTENT NOT DISPLAYED: OLIS sent no value for this "
            + "result, or one that CARLOS cannot show. Check the result in OLIS or with the laboratory.";

    private static final String RESULT_MISSING_NOTICE = "RESULT MISSING: OLIS lists a result here that it did not "
            + "send, or that CARLOS cannot read. Check the report in OLIS or with the laboratory.";

    private final FhirContext fhirContext;
    private final OlisFhirConsentDetector consentDetector;
    private final OlisNomenclatureLoaderService nomenclatureService;

    /**
     * Aggregated result of parsing a single OLIS FHIR R4 {@link Bundle} page.
     *
     * @param reports          List&lt;OlisNormalizedReport&gt; normalized reports parsed from the bundle
     * @param consentDetection OlisFhirConsentDetector.ConsentDetectionResult detected {@code 320}/{@code 920} blocks
     * @param warnings         List&lt;ConsentWarning&gt; combined consent and non-fatal diagnostic warnings
     * @param nextPageUrl      String optional FHIR {@code Bundle.link[relation=next].url} (nullable)
     */
    public record OlisFhirBundleParseResult(
            List<OlisNormalizedReport> reports,
            OlisFhirConsentDetector.ConsentDetectionResult consentDetection,
            List<ConsentWarning> warnings,
            String nextPageUrl) {

        /** Defensive copies. */
        public OlisFhirBundleParseResult {
            reports = reports == null ? List.of() : List.copyOf(reports);
            consentDetection = consentDetection == null
                    ? OlisFhirConsentDetector.ConsentDetectionResult.NONE : consentDetection;
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    /**
     * Constructs a standalone FHIR R4 Bundle parser without DB nomenclature lookup.
     */
    public OlisFhirBundleParser() {
        this(FhirContext.forR4(), new OlisFhirConsentDetector(), null);
    }

    /**
     * Constructs a FHIR R4 Bundle parser with optional runtime nomenclature enrichment.
     *
     * @param consentDetector     OlisFhirConsentDetector consent warning inspector
     * @param nomenclatureService OlisNomenclatureLoaderService optional TR/LOINC lookup (nullable)
     */
    public OlisFhirBundleParser(
            OlisFhirConsentDetector consentDetector,
            OlisNomenclatureLoaderService nomenclatureService) {
        this(FhirContext.forR4(), consentDetector, nomenclatureService);
    }

    /**
     * Constructs a FHIR R4 Bundle parser with explicit FHIR context, consent detector, and optional
     * nomenclature loader.
     *
     * @param fhirContext         FhirContext HAPI FHIR R4 context
     * @param consentDetector     OlisFhirConsentDetector consent warning inspector
     * @param nomenclatureService OlisNomenclatureLoaderService optional TR/LOINC lookup (nullable)
     */
    public OlisFhirBundleParser(
            FhirContext fhirContext,
            OlisFhirConsentDetector consentDetector,
            OlisNomenclatureLoaderService nomenclatureService) {
        this.fhirContext = Objects.requireNonNull(fhirContext, "fhirContext");
        this.consentDetector = Objects.requireNonNull(consentDetector, "consentDetector");
        this.nomenclatureService = nomenclatureService;
    }

    /**
     * Parses a FHIR R4 JSON {@link Bundle} payload into normalized reports and consent metadata.
     *
     * @param jsonPayload String raw FHIR R4 JSON payload (max 4 MiB)
     * @return OlisFhirBundleParseResult parsed reports, consent warnings, and next-page link
     * @throws OlisParseException if payload is missing, oversized, or structurally invalid
     */
    public OlisFhirBundleParseResult parseJson(String jsonPayload) {
        return parseJson(jsonPayload, false);
    }

    /**
     * Parses a FHIR R4 JSON {@link Bundle} payload into normalized reports and consent metadata,
     * preserving blocked observation values when an audited consent override has been verified.
     *
     * @param jsonPayload     String raw FHIR R4 JSON payload (max 4 MiB)
     * @param overrideApplied boolean {@code true} only after server-side PCOI override verification
     * @return OlisFhirBundleParseResult parsed reports, consent warnings, and next-page link
     * @throws OlisParseException if payload is missing, oversized, or structurally invalid
     */
    public OlisFhirBundleParseResult parseJson(String jsonPayload, boolean overrideApplied) {
        enforcePayloadBounds(jsonPayload);
        Bundle bundle = parseBundle(jsonPayload, false);
        return normalizeBundle(bundle, overrideApplied);
    }

    /**
     * Parses a FHIR R4 XML {@link Bundle} payload after enforcing strict XXE/DOCTYPE defenses.
     *
     * @param xmlPayload String raw FHIR R4 XML payload (max 4 MiB)
     * @return OlisFhirBundleParseResult parsed reports, consent warnings, and next-page link
     * @throws OlisParseException if payload is missing, oversized, contains DTD/XXE, or is invalid
     */
    public OlisFhirBundleParseResult parseXml(String xmlPayload) {
        return parseXml(xmlPayload, false);
    }

    /**
     * Parses a FHIR R4 XML {@link Bundle} payload after enforcing strict XXE/DOCTYPE defenses,
     * preserving blocked observation values when an audited consent override has been verified.
     *
     * @param xmlPayload      String raw FHIR R4 XML payload (max 4 MiB)
     * @param overrideApplied boolean {@code true} only after server-side PCOI override verification
     * @return OlisFhirBundleParseResult parsed reports, consent warnings, and next-page link
     * @throws OlisParseException if payload is missing, oversized, contains DTD/XXE, or is invalid
     */
    public OlisFhirBundleParseResult parseXml(String xmlPayload, boolean overrideApplied) {
        enforcePayloadBounds(xmlPayload);
        enforceHardenedXml(xmlPayload);
        Bundle bundle = parseBundle(xmlPayload, true);
        return normalizeBundle(bundle, overrideApplied);
    }

    /**
     * Parses either a FHIR R4 JSON or XML payload (auto-detected by first non-whitespace character)
     * and returns the normalized reports and consent metadata.
     *
     * @param payload String raw FHIR R4 JSON or XML payload
     * @return OlisFhirBundleParseResult parsed bundle result
     * @throws OlisParseException if payload violates bounds, XML security, or FHIR structure
     */
    public OlisFhirBundleParseResult parse(String payload) {
        return parse(payload, false);
    }

    /**
     * Parses either a FHIR R4 JSON or XML payload, preserving blocked observation values when an
     * audited consent override has been verified.
     *
     * @param payload         String raw FHIR R4 JSON or XML payload
     * @param overrideApplied boolean {@code true} only after server-side PCOI override verification
     * @return OlisFhirBundleParseResult parsed bundle result
     * @throws OlisParseException if payload violates bounds, XML security, or FHIR structure
     */
    public OlisFhirBundleParseResult parse(String payload, boolean overrideApplied) {
        enforcePayloadBounds(payload);
        String trimmed = payload.trim();
        if (trimmed.startsWith("<")) {
            return parseXml(payload, overrideApplied);
        }
        return parseJson(payload, overrideApplied);
    }

    /**
     * Normalizes an already-parsed HAPI FHIR R4 {@link Bundle} into canonical OLIS reports.
     *
     * @param bundle Bundle parsed FHIR R4 Bundle
     * @return OlisFhirBundleParseResult normalized reports, consent warnings, and pagination link
     */
    public OlisFhirBundleParseResult normalizeBundle(Bundle bundle) {
        return normalizeBundle(bundle, false);
    }

    /**
     * Normalizes an already-parsed HAPI FHIR R4 {@link Bundle} into canonical OLIS reports,
     * preserving blocked observation values when an audited consent override has been verified.
     *
     * @param bundle          Bundle parsed FHIR R4 Bundle
     * @param overrideApplied boolean {@code true} only after server-side PCOI override verification
     * @return OlisFhirBundleParseResult normalized reports, consent warnings, and pagination link
     */
    public OlisFhirBundleParseResult normalizeBundle(Bundle bundle, boolean overrideApplied) {
        if (bundle == null) {
            throw new OlisParseException("OLIS_FHIR_NULL_BUNDLE", "FHIR Bundle is required");
        }
        OlisFhirConsentDetector.ConsentDetectionResult bundleConsent = consentDetector.inspectBundle(bundle);
        List<ConsentWarning> bundleWarnings = buildWarnings(bundleConsent);
        String nextUrl = bundle.getLink("next") != null ? bundle.getLink("next").getUrl() : null;

        Map<String, Resource> resourceIndex = indexBundleResources(bundle);
        List<DiagnosticReport> diagnosticReports = new ArrayList<>();
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry != null && entry.hasResource() && entry.getResource() instanceof DiagnosticReport dr) {
                diagnosticReports.add(dr);
            }
        }

        List<OlisNormalizedReport> normalizedReports = new ArrayList<>(diagnosticReports.size());
        for (DiagnosticReport dr : diagnosticReports) {
            normalizedReports.add(normalizeDiagnosticReport(
                    dr, resourceIndex, bundleConsent, bundleWarnings, overrideApplied));
        }
        return new OlisFhirBundleParseResult(normalizedReports, bundleConsent, bundleWarnings, nextUrl);
    }

    private Bundle parseBundle(String payload, boolean xml) {
        try {
            IParser parser = xml ? fhirContext.newXmlParser() : fhirContext.newJsonParser();
            parser.setParserErrorHandler(new OlisFhirIssueCodeTolerance());
            Resource parsed = (Resource) parser.parseResource(payload);
            if (parsed instanceof Bundle bundle) {
                return bundle;
            }
            if (parsed instanceof OperationOutcome outcome) {
                Bundle wrapper = new Bundle();
                wrapper.setType(Bundle.BundleType.SEARCHSET);
                wrapper.addEntry().setResource(outcome);
                return wrapper;
            }
            throw new OlisParseException(
                    "OLIS_FHIR_UNEXPECTED_RESOURCE",
                    "FHIR payload root resource must be Bundle or OperationOutcome");
        } catch (OlisParseException e) {
            throw e;
        } catch (DataFormatException e) {
            throw new OlisParseException(
                    "OLIS_FHIR_MALFORMED_PAYLOAD",
                    "FHIR payload could not be parsed due to structural format error");
        }
    }

    private OlisNormalizedReport normalizeDiagnosticReport(
            DiagnosticReport report,
            Map<String, Resource> bundleIndex,
            OlisFhirConsentDetector.ConsentDetectionResult bundleConsent,
            List<ConsentWarning> bundleWarnings,
            boolean overrideApplied) {

        Map<String, Resource> localIndex = buildLocalIndex(report, bundleIndex);

        Patient patientRes = resolve(report.getSubject(), Patient.class, localIndex);
        PatientSnapshot patientSnapshot = buildPatientSnapshot(patientRes, extractReportNotes(report));

        List<ServiceRequest> serviceRequests = collectServiceRequests(report, localIndex);

        // Resolve Specimens
        List<Specimen> reportSpecimens = new ArrayList<>();
        for (Reference ref : report.getSpecimen()) {
            Specimen sp = resolve(ref, Specimen.class, localIndex);
            if (sp != null) {
                reportSpecimens.add(sp);
            }
        }

        // Resolve Organizations & Practitioners
        OrganizationInfo reportingLab = null;
        OrganizationInfo performingLab = null;
        OrganizationInfo collectingLab = null;
        OrganizationInfo orderingFacility = null;
        PractitionerInfo orderingProvider = null;
        PractitionerInfo attendingProvider = null;
        PractitionerInfo admittingProvider = null;
        List<PractitionerInfo> copiedToProviders = new ArrayList<>();

        for (Reference perfRef : report.getPerformer()) {
            Resource res = resolveAny(perfRef, localIndex);
            if (res instanceof Organization org) {
                OrganizationInfo info = toOrgInfo(org, "REPORTING");
                if (reportingLab == null) {
                    reportingLab = info;
                } else if (performingLab == null) {
                    performingLab = toOrgInfo(org, "PERFORMING");
                }
            } else if (res instanceof PractitionerRole role) {
                Organization org = resolve(role.getOrganization(), Organization.class, localIndex);
                if (org != null && reportingLab == null) {
                    reportingLab = toOrgInfo(org, "REPORTING");
                }
            } else if (perfRef != null && perfRef.hasDisplay() && reportingLab == null
                    && !(res instanceof Practitioner)) {
                reportingLab = new OrganizationInfo("", perfRef.getDisplay(), "REPORTING");
            }
        }

        for (Reference interpRef : report.getResultsInterpreter()) {
            Resource res = resolveAny(interpRef, localIndex);
            if (res instanceof Practitioner prac) {
                copiedToProviders.add(toPractitionerInfo(prac));
            } else if (res instanceof PractitionerRole role) {
                Practitioner prac = resolve(role.getPractitioner(), Practitioner.class, localIndex);
                if (prac != null) {
                    copiedToProviders.add(toPractitionerInfo(prac));
                }
            }
        }

        for (ServiceRequest sr : serviceRequests) {
            for (Extension copiedTo : sr.getExtensionsByUrl(COPIED_TO_EXTENSION)) {
                if (copiedTo.getValue() instanceof Reference ref
                        && resolvePractitionerFromRef(ref, localIndex) instanceof Practitioner prac) {
                    PractitionerInfo copied = toPractitionerInfo(prac);
                    if (!copiedToProviders.contains(copied)) {
                        copiedToProviders.add(copied);
                    }
                }
            }
        }

        // Encounter -> attending / admitting providers & ordering facility
        Encounter encounter = resolve(report.getEncounter(), Encounter.class, localIndex);
        if (encounter != null) {
            for (Encounter.EncounterParticipantComponent participant : encounter.getParticipant()) {
                Practitioner prac = resolvePractitionerFromRef(participant.getIndividual(), localIndex);
                if (prac == null) {
                    continue;
                }
                String typeCode = extractFirstCode(participant.getType()).toUpperCase(Locale.ROOT);
                if ("ADM".equals(typeCode) || typeCode.contains("ADMIT")) {
                    if (admittingProvider == null) {
                        admittingProvider = toPractitionerInfo(prac);
                    }
                } else if (attendingProvider == null) {
                    attendingProvider = toPractitionerInfo(prac);
                }
            }
            Organization serviceOrg = resolve(encounter.getServiceProvider(), Organization.class, localIndex);
            if (serviceOrg != null) {
                orderingFacility = toOrgInfo(serviceOrg, "ORDERING_FACILITY");
            }
        }

        // Extract Identifiers (Placer Group Number, Filler Order Number, Accession Number)
        String placerGroupNumber = "";
        String fillerOrderNumber = "";
        String accessionNumber = "";
        for (Identifier id : report.getIdentifier()) {
            if (id == null || !id.hasValue()) {
                continue;
            }
            String typeCode = extractIdentifierType(id);
            String system = id.hasSystem() ? id.getSystem().toLowerCase(Locale.ROOT) : "";
            if ("PGN".equals(typeCode) || system.contains("placer-group") || system.contains("placergroup")) {
                placerGroupNumber = id.getValue().trim();
            } else if ("FILL".equals(typeCode) || system.contains("filler")) {
                fillerOrderNumber = id.getValue().trim();
            } else if ("ACSN".equals(typeCode) || system.contains("accession")) {
                accessionNumber = id.getValue().trim();
            } else if (accessionNumber.isEmpty()) {
                accessionNumber = id.getValue().trim();
            }
        }

        // OLIS leaves out what it may not release and then warns with 320 or 920. What it does return was
        // released to this practitioner, so neither a warning nor the block mark of a request hides a result:
        // they say that it is sensitive. Only a result that OLIS itself masked has no value to show.
        boolean patientBlockWarning = bundleConsent.blocked920();
        boolean anyBlocked = false;

        // Extract top-level observations referenced by DiagnosticReport.result
        List<ObservationRecord> allObservations = new ArrayList<>();
        List<Observation> resolvedObservations = new ArrayList<>();
        Map<Observation, String> subIds = new IdentityHashMap<>();
        Map<String, Observation> observationsBySubId = new HashMap<>();
        Set<String> sensitiveResults = new HashSet<>();
        int obsSeq = 0;
        boolean resultMissing = false;
        for (Reference obsRef : report.getResult()) {
            Observation obs = resolve(obsRef, Observation.class, localIndex);
            if (obs == null) {
                resultMissing = true;
                continue;
            }
            obsSeq++;
            Set<String> visited = new HashSet<>();
            ObservationRecord rec = parseObservation(
                    obs, localIndex, String.valueOf(obsSeq), visited, 0,
                    false, overrideApplied, subIds);
            allObservations.add(rec);
            resolvedObservations.add(obs);
            observationsBySubId.put(rec.subId(), obs);
            if (isSensitive(obs, localIndex, new HashSet<>())) {
                sensitiveResults.add(rec.subId());
            }
            if (rec.blocked() || hasBlockedChild(rec.childObservations())) {
                anyBlocked = true;
            }
            if (performingLab == null && !rec.performingLabName().isEmpty()) {
                performingLab = new OrganizationInfo("", rec.performingLabName(), "PERFORMING");
            }
        }

        // The conclusion and the document of the whole report can repeat a result that OLIS masked.
        List<ObservationRecord> documents = new ArrayList<>();
        List<String> notesOnReport = new ArrayList<>();
        if (!anyBlocked || overrideApplied) {
            for (Attachment form : report.getPresentedForm()) {
                Observation document = new Observation().setCode(report.getCode());
                document.addExtension(VALUE_ATTACHMENT_EXTENSIONS.get(0), form);
                obsSeq++;
                documents.add(parseObservation(document, localIndex, String.valueOf(obsSeq), new HashSet<>(), 0,
                        false, overrideApplied, subIds));
            }
            notesOnReport.addAll(OlisNormalizedReport.conclusion(report.getConclusion()));
        }
        if (resultMissing) {
            notesOnReport.add(RESULT_MISSING_NOTICE);
        }

        // Build TestRequestRecords from ServiceRequests (or synthesize one from DiagnosticReport.code)
        List<TestRequestRecord> testRequests = new ArrayList<>();
        Specimen primarySpecimen = reportSpecimens.isEmpty() ? null : reportSpecimens.get(0);
        if (primarySpecimen != null && primarySpecimen.hasCollection() && primarySpecimen.getCollection().hasCollector()) {
            Resource collectorRes = resolveAny(primarySpecimen.getCollection().getCollector(), localIndex);
            if (collectorRes instanceof Organization org) {
                collectingLab = toOrgInfo(org, "COLLECTING");
            }
        }

        // Results that no request claims; they keep the general heading of the report.
        List<ObservationRecord> unassignedObservations = serviceRequests.isEmpty() ? allObservations : new ArrayList<>();
        if (!serviceRequests.isEmpty()) {
            Map<ServiceRequest, Integer> srIndexByIdentity = new IdentityHashMap<>();
            Map<String, Integer> srIndexById = new HashMap<>();
            List<List<ObservationRecord>> obsBuckets = new ArrayList<>(serviceRequests.size());
            for (int idx = 0; idx < serviceRequests.size(); idx++) {
                ServiceRequest sr = serviceRequests.get(idx);
                srIndexByIdentity.put(sr, idx);
                String srId = safeId(sr);
                if (!srId.isEmpty()) {
                    srIndexById.putIfAbsent(srId, idx);
                }
                obsBuckets.add(new ArrayList<>());
            }
            for (int i = 0; i < resolvedObservations.size(); i++) {
                Observation rawObs = resolvedObservations.get(i);
                ObservationRecord rec = allObservations.get(i);
                Set<Integer> matchedBuckets = new LinkedHashSet<>();
                if (rawObs.hasBasedOn()) {
                    for (Reference basedOnRef : rawObs.getBasedOn()) {
                        ServiceRequest targetSr = resolve(basedOnRef, ServiceRequest.class, localIndex);
                        if (targetSr != null) {
                            Integer idx = srIndexByIdentity.get(targetSr);
                            if (idx == null) {
                                String targetId = safeId(targetSr);
                                if (!targetId.isEmpty()) {
                                    idx = srIndexById.get(targetId);
                                }
                            }
                            if (idx != null) {
                                matchedBuckets.add(idx);
                            }
                        }
                    }
                }
                if (matchedBuckets.isEmpty()) {
                    // With several requests, picking one would put the result under the wrong test name.
                    (serviceRequests.size() == 1 ? obsBuckets.get(0) : unassignedObservations).add(rec);
                } else {
                    for (Integer bucketIdx : matchedBuckets) {
                        obsBuckets.get(bucketIdx).add(rec);
                    }
                }
            }

            for (int idx = 0; idx < serviceRequests.size(); idx++) {
                ServiceRequest sr = serviceRequests.get(idx);
                if (placerGroupNumber.isEmpty() && sr.hasRequisition() && sr.getRequisition().hasValue()) {
                    placerGroupNumber = sr.getRequisition().getValue().trim();
                }
                String srFiller = "";
                String srPlacer = "";
                for (Identifier id : sr.getIdentifier()) {
                    if (id == null || !id.hasValue()) {
                        continue;
                    }
                    String t = extractIdentifierType(id);
                    if ("FILL".equals(t) || srFiller.isEmpty()) {
                        srFiller = id.getValue().trim();
                    } else if ("PLAC".equals(t) || srPlacer.isEmpty()) {
                        srPlacer = id.getValue().trim();
                    }
                }
                if (fillerOrderNumber.isEmpty() && !srFiller.isEmpty()) {
                    fillerOrderNumber = srFiller;
                }
                if (orderingProvider == null && sr.hasRequester()) {
                    Practitioner reqPrac = resolvePractitionerFromRef(sr.getRequester(), localIndex);
                    if (reqPrac != null) {
                        orderingProvider = toPractitionerInfo(reqPrac);
                    }
                }
                Specimen srSpecimen = primarySpecimen;
                if (sr.hasSpecimen()) {
                    Specimen resolvedSp = resolve(sr.getSpecimenFirstRep(), Specimen.class, localIndex);
                    if (resolvedSp != null) {
                        srSpecimen = resolvedSp;
                    }
                }
                String reqCode = extractCodingCode(sr.getCode());
                String reqSystem = extractCodingSystem(sr.getCode());
                String reqName = enrichRequestName(reqCode, extractConceptDisplay(sr.getCode()));
                List<String> reqNotes = collectorComments(srSpecimen);
                for (CodeableConcept reason : sr.getReasonCode()) {
                    String reasonCode = extractCodingCode(reason);
                    String reasonName = extractConceptDisplay(reason);
                    if (!reasonName.isEmpty()) {
                        reqNotes.add("Reason for test: "
                                + (reasonCode.equals(reasonName) ? reasonName : (reasonCode + " " + reasonName).trim()));
                    }
                }
                reqNotes.addAll(extractAnnotations(sr.getNote()));
                List<ObservationRecord> assignedObs = arrangeResults(
                        obsBuckets.get(idx), observationsBySubId, localIndex);
                boolean sensitive = patientBlockWarning || isMarkedBlocked(sr)
                        || containsAny(assignedObs, sensitiveResults) || namesSensitiveResult(sr, localIndex);
                testRequests.add(new TestRequestRecord(
                        reqCode,
                        reqName,
                        reqSystem,
                        srFiller.isEmpty() ? fillerOrderNumber : srFiller,
                        srPlacer,
                        extractSpecimenCollected(srSpecimen),
                        extractSpecimenReceived(srSpecimen),
                        extractSpecimenType(srSpecimen),
                        extractSpecimenBodySite(srSpecimen),
                        extractRequestStatus(sr, report),
                        sr.hasPriority() ? sr.getPriority().toCode() : "",
                        false,
                        performingLab != null ? performingLab.displayLabel() : "",
                        collectingLab != null ? collectingLab.displayLabel() : "",
                        assignedObs,
                        reqNotes,
                        sensitive,
                        null));
            }
            for (int idx = 0; idx < serviceRequests.size(); idx++) {
                ParentResult parent = resolveParentResult(
                        serviceRequests.get(idx), subIds, testRequests, localIndex, overrideApplied);
                if (parent != null) {
                    testRequests.set(idx, testRequests.get(idx).withParentResult(parent));
                }
            }
            testRequests = OlisLaboratoryOrder.arrange(testRequests,
                    serviceRequests.stream().map(OlisFhirBundleParser::extractSortKey).toList());
        }
        if (serviceRequests.isEmpty() || !unassignedObservations.isEmpty() || !documents.isEmpty()) {
            String reqCode = extractCodingCode(report.getCode());
            String reqSystem = extractCodingSystem(report.getCode());
            String reqName = enrichRequestName(reqCode, extractConceptDisplay(report.getCode()));
            List<ObservationRecord> obsList = new ArrayList<>(
                    arrangeResults(unassignedObservations, observationsBySubId, localIndex));
            obsList.addAll(documents);
            testRequests.add(new TestRequestRecord(
                    reqCode,
                    reqName,
                    reqSystem,
                    fillerOrderNumber,
                    "",
                    extractSpecimenCollected(primarySpecimen),
                    extractSpecimenReceived(primarySpecimen),
                    extractSpecimenType(primarySpecimen),
                    extractSpecimenBodySite(primarySpecimen),
                    toRequestStatus(report.hasStatus() ? report.getStatus().toCode() : null),
                    "",
                    false,
                    performingLab != null ? performingLab.displayLabel() : "",
                    collectingLab != null ? collectingLab.displayLabel() : "",
                    obsList,
                    collectorComments(primarySpecimen),
                    patientBlockWarning || containsAny(obsList, sensitiveResults),
                    null));
        }
        if (!notesOnReport.isEmpty()) {
            // Below the mark of a sensitive request if there is one, because a conclusion can repeat its result.
            TestRequestRecord noted = testRequests.stream()
                    .filter(TestRequestRecord::sensitivityMarked).findFirst().orElse(testRequests.get(0));
            testRequests.set(testRequests.indexOf(noted), noted.withReportNotes(notesOnReport));
        }

        if (accessionNumber.isEmpty()) {
            accessionNumber = !placerGroupNumber.isEmpty()
                    ? placerGroupNumber
                    : (!fillerOrderNumber.isEmpty() ? fillerOrderNumber : safeId(report));
        }
        if (placerGroupNumber.isEmpty()) {
            placerGroupNumber = accessionNumber;
        }
        if (fillerOrderNumber.isEmpty()) {
            fillerOrderNumber = accessionNumber;
        }

        String placerGroupAssigner = Stream.concat(report.getIdentifier().stream(),
                        serviceRequests.stream().map(ServiceRequest::getRequisition))
                .map(id -> LABORATORY_SYSTEM.matcher(id.hasSystem() ? id.getSystem() : ""))
                .filter(Matcher::find).findFirst()
                .map(laboratory -> LABORATORY_LICENCE_OID + laboratory.group(1)).orElse("");

        String discipline = extractFirstDisplayOrCode(report.getCategory());
        ReportStatus status = deriveOverallStatus(
                ReportStatus.fromFhirStatus(report.hasStatus() ? report.getStatus().toCode() : null),
                testRequests);

        String issued = report.hasIssuedElement() && report.getIssuedElement().hasValue()
                ? report.getIssuedElement().getValueAsString() : "";
        String lastUpdated = report.hasMeta() && report.getMeta().hasLastUpdatedElement()
                && report.getMeta().getLastUpdatedElement().hasValue()
                ? report.getMeta().getLastUpdatedElement().getValueAsString() : "";

        return new OlisNormalizedReport(
                placerGroupNumber,
                fillerOrderNumber,
                accessionNumber,
                status,
                issued,
                lastUpdated,
                SourceTransport.FHIR_R4,
                discipline,
                patientSnapshot,
                orderingProvider,
                attendingProvider,
                admittingProvider,
                copiedToProviders,
                reportingLab,
                performingLab,
                collectingLab,
                null,
                orderingFacility,
                testRequests,
                bundleWarnings,
                anyBlocked,
                overrideApplied,
                "",
                placerGroupAssigner);
    }

    /**
     * Follows {@code ServiceRequest.reasonReference}, which for a sensitivity panel points to the
     * culture result that names the organism.
     *
     * @return ParentResult the linked result with a blank value when it is not in the bundle or names no
     *         organism, or {@code null} when the request has no such link
     */
    private ParentResult resolveParentResult(
            ServiceRequest sr,
            Map<Observation, String> subIds,
            List<TestRequestRecord> testRequests,
            Map<String, Resource> localIndex,
            boolean overrideApplied) {
        for (Reference ref : sr.getReasonReference()) {
            Resource target = resolveAny(ref, localIndex);
            if (target instanceof Observation obs) {
                String subId = subIds.get(obs);
                if (subId != null) {
                    for (TestRequestRecord request : testRequests) {
                        for (ObservationRecord result : flatten(request.observations())) {
                            if (result.subId().equals(subId)) {
                                return toParentResult(
                                        result, request.placerOrderNumber(), request.fillerOrderNumber());
                            }
                        }
                    }
                }
                boolean blocked = isPartOfMaskedGroup(obs, localIndex, new HashSet<>());
                return toParentResult(parseObservation(
                        obs, localIndex, "", new HashSet<>(), 0, blocked, overrideApplied, new IdentityHashMap<>()), "", "");
            }
            String targetType = ref.getReferenceElement().getResourceType();
            if (target == null && ref.hasReference() && (targetType == null || "Observation".equals(targetType))) {
                // Keeps the id of the missing result, so that the stored copy also shows a broken link.
                return new ParentResult("", "", "", "", "", ref.getReferenceElement().getIdPart(), "", false, false);
            }
        }
        return null;
    }

    private static ParentResult toParentResult(ObservationRecord result, String placerOrder, String fillerOrder) {
        return new ParentResult(placerOrder, fillerOrder,
                result.observationCode(), result.observationName(), result.codingSystem(), result.subId(),
                result.isCancelled() || !result.hasCodedValue() ? "" : result.value(),
                result.blocked(), result.sensitiveOverride());
    }

    /**
     * Whether the patient has blocked a request that the result, or a result below it, belongs to. OLIS names
     * the request on the result, which can be listed below another request.
     */
    private static boolean isSensitive(
            Observation obs, Map<String, Resource> localIndex, Set<Observation> visited) {
        return obs != null && visited.add(obs)
                && (obs.getBasedOn().stream()
                        .anyMatch(ref -> isMarkedBlocked(resolve(ref, ServiceRequest.class, localIndex)))
                || obs.getHasMember().stream()
                        .anyMatch(ref -> isSensitive(resolve(ref, Observation.class, localIndex), localIndex, visited)));
    }

    /** Whether the heading of the request, as of a sensitivity panel, can repeat a sensitive result. */
    private static boolean namesSensitiveResult(ServiceRequest sr, Map<String, Resource> localIndex) {
        return sr.getReasonReference().stream().anyMatch(ref ->
                isSensitive(resolve(ref, Observation.class, localIndex), localIndex, new HashSet<>()));
    }

    private static boolean containsAny(List<ObservationRecord> results, Set<String> subIds) {
        return results.stream().anyMatch(result -> subIds.contains(result.subId()));
    }

    /** Tells whether OLIS masked the result that a result outside this report is part of. */
    private static boolean isPartOfMaskedGroup(
            Observation obs, Map<String, Resource> localIndex, Set<Observation> visited) {
        if (!visited.add(obs)) {
            return false;
        }
        for (Resource resource : localIndex.values()) {
            if (resource instanceof Observation group) {
                for (Reference member : group.getHasMember()) {
                    if (resolveAny(member, localIndex) == obs
                            && (isMasked(group) || isPartOfMaskedGroup(group, localIndex, visited))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Every test request of a report, once each. OLIS always names the request on the result; the link
     * on the report itself is optional, and a request that has no result yet is only contained.
     */
    private static List<ServiceRequest> collectServiceRequests(
            DiagnosticReport report, Map<String, Resource> localIndex) {
        List<Reference> references = new ArrayList<>(report.getBasedOn());
        for (Reference resultRef : report.getResult()) {
            Observation result = resolve(resultRef, Observation.class, localIndex);
            if (result != null) {
                references.addAll(result.getBasedOn());
            }
        }
        List<Resource> candidates = new ArrayList<>();
        for (Reference ref : references) {
            candidates.add(resolve(ref, ServiceRequest.class, localIndex));
        }
        candidates.addAll(report.getContained());

        Map<Object, ServiceRequest> requests = new LinkedHashMap<>();
        for (Resource candidate : candidates) {
            if (candidate instanceof ServiceRequest sr) {
                String id = safeId(sr);
                requests.putIfAbsent(id.isEmpty() ? sr : id, sr);
            }
        }
        return new ArrayList<>(requests.values());
    }

    /** The request's own OLIS status, so an order still waiting for results is not filed as final. */
    private static String extractRequestStatus(ServiceRequest sr, DiagnosticReport report) {
        Extension own = sr.getStatusElement().getExtensionByUrl(REQUEST_STATUS_EXTENSION);
        if (own != null && own.getValue() instanceof Coding coding && coding.hasCode()) {
            String code = coding.getCode().trim();
            // O and I are HL7 codes already: ordered, and collected without results.
            return "O".equals(code) || "I".equals(code) ? code : toRequestStatus(code);
        }
        return toRequestStatus(report.hasStatus() ? report.getStatus().toCode() : null);
    }

    /** {@code partial} stands for OBR-25 = A, some results with more to come, which is not the same as preliminary. */
    private static String toRequestStatus(String fhirCode) {
        return "partial".equals(fhirCode) ? "A" : ReportStatus.fromFhirStatus(fhirCode).toHl7Code();
    }

    private ObservationRecord parseObservation(
            Observation obs,
            Map<String, Resource> localIndex,
            String subId,
            Set<String> visited,
            int depth,
            boolean parentBlocked,
            boolean overrideApplied,
            Map<Observation, String> subIds) {

        String visitKey = obs.hasId() ? obs.getId() : "obj@" + System.identityHashCode(obs);
        visited.add(visitKey);
        subIds.putIfAbsent(obs, subId);

        String code = extractCodingCode(obs.getCode());
        String system = extractCodingSystem(obs.getCode());
        String name = enrichResultName(code, extractConceptDisplay(obs.getCode()));
        String status = mapObservationStatus(obs.hasStatus() ? obs.getStatus().toCode() : null);

        boolean blocked = parentBlocked || isMasked(obs);

        String valueType = "ST";
        String value = "";
        String units = "";
        if (obs.hasValueQuantity()) {
            Quantity qty = obs.getValueQuantity();
            valueType = qty.hasComparator() ? "SN" : "NM";
            String comparator = qty.hasComparator() ? qty.getComparator().toCode() : "";
            String number = qty.hasValue() ? qty.getValue().stripTrailingZeros().toPlainString() : "";
            value = comparator + number;
            units = qty.hasUnit() ? qty.getUnit() : (qty.hasCode() ? qty.getCode() : "");
        } else if (obs.hasValueStringType()) {
            valueType = "ST";
            value = obs.getValueStringType().getValue();
        } else if (obs.hasValueCodeableConcept()) {
            valueType = "CWE";
            value = extractConceptDisplay(obs.getValueCodeableConcept());
            if (value.isEmpty()) {
                value = extractCodingCode(obs.getValueCodeableConcept());
            }
        } else if (obs.hasValueRange()) {
            valueType = "SN";
            Range r = obs.getValueRange();
            String low = r.hasLow() && r.getLow().hasValue()
                    ? r.getLow().getValue().stripTrailingZeros().toPlainString() : "";
            String high = r.hasHigh() && r.getHigh().hasValue()
                    ? r.getHigh().getValue().stripTrailingZeros().toPlainString() : "";
            value = low + "-" + high;
            units = r.hasLow() && r.getLow().hasUnit() ? r.getLow().getUnit()
                    : (r.hasHigh() && r.getHigh().hasUnit() ? r.getHigh().getUnit() : "");
        } else if (obs.hasValueRatio()) {
            valueType = "SN";
            Ratio ratio = obs.getValueRatio();
            String num = ratio.hasNumerator() && ratio.getNumerator().hasValue()
                    ? ratio.getNumerator().getValue().stripTrailingZeros().toPlainString() : "";
            String den = ratio.hasDenominator() && ratio.getDenominator().hasValue()
                    ? ratio.getDenominator().getValue().stripTrailingZeros().toPlainString() : "";
            value = num + ":" + den;
        } else if (obs.hasValueIntegerType()) {
            valueType = "NM";
            value = String.valueOf(obs.getValueIntegerType().getValue());
        } else if (obs.hasValueBooleanType()) {
            valueType = "ST";
            value = String.valueOf(obs.getValueBooleanType().getValue());
        } else if (obs.hasValueDateTimeType()) {
            valueType = "ST";
            value = obs.getValueDateTimeType().getValueAsString();
        } else if (obs.hasValueTimeType()) {
            valueType = "ST";
            value = obs.getValueTimeType().getValue();
        } else if (obs.hasValuePeriod()) {
            valueType = "ST";
            Period p = obs.getValuePeriod();
            String start = p.hasStartElement() ? p.getStartElement().getValueAsString() : "";
            String end = p.hasEndElement() ? p.getEndElement().getValueAsString() : "";
            value = start + " - " + end;
        } else if (obs.hasDataAbsentReason()) {
            valueType = "ST";
            value = blocked ? OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER
                    : extractConceptDisplay(obs.getDataAbsentReason());
        }

        boolean redacted = blocked && !overrideApplied;
        String refRange = redacted ? "" : extractReferenceRange(obs);
        String abnormalFlag = redacted ? "" : extractInterpretationFlag(obs);
        if (redacted) {
            value = OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER;
            units = "";
        }
        String obsTime = extractObservationTimestamp(obs);
        String perfLab = extractObservationPerformerName(obs, localIndex);
        List<String> notes = new ArrayList<>();
        if (!redacted) {
            notes.addAll(OlisNormalizedReport.observationMethod(extractConceptDisplay(obs.getMethod())));
            notes.addAll(extractAnnotations(obs.getNote()));
        }
        boolean readable = value != null && !value.isBlank();

        Attachment attachment = redacted ? null : extractValueAttachment(obs);
        if (attachment != null) {
            if (attachment.hasData()) {
                if (readable) {
                    notes.add(0, (value + " " + units).trim());
                    units = "";
                }
                valueType = "ED";
                value = "^TEXT^" + toHl7DataSubtype(attachment.getContentType()) + "^Base64^"
                        + Base64.getEncoder().encodeToString(attachment.getData());
            }
            // The chart and the printed report can only open a PDF.
            readable = EmbeddedLabDocumentLoader.isPdf(attachment.getData());
        }

        List<ObservationRecord> members = new ArrayList<>();
        Map<String, Observation> membersBySubId = new HashMap<>();
        boolean memberMissing = depth >= MAX_HAS_MEMBER_DEPTH && obs.hasHasMember();
        int childIdx = 0;
        if (depth < MAX_HAS_MEMBER_DEPTH) {
            for (Reference memberRef : obs.getHasMember()) {
                Observation child = resolve(memberRef, Observation.class, localIndex);
                if (child == null) {
                    memberMissing = true;
                    continue;
                }
                String childKey = child.hasId() ? child.getId() : "obj@" + System.identityHashCode(child);
                if (visited.contains(childKey)) {
                    continue;
                }
                childIdx++;
                String childSubId = subId + "." + childIdx;
                members.add(parseObservation(
                        child, localIndex, childSubId, visited, depth + 1, blocked, overrideApplied, subIds));
                membersBySubId.put(childSubId, child);
            }
        }
        List<ObservationRecord> children = new ArrayList<>(arrangeResults(members, membersBySubId, localIndex));
        for (Observation.ObservationComponentComponent component : obs.getComponent()) {
            childIdx++;
            children.add(parseObservation(toObservation(component, obs), localIndex, subId + "." + childIdx,
                    visited, depth + 1, blocked, overrideApplied, subIds));
        }

        boolean resultExpected = !"X".equals(status) && !"W".equals(status) && !"I".equals(status);
        if (!redacted && !readable && children.isEmpty() && resultExpected) {
            notes.add(CONTENT_NOT_DISPLAYED_NOTICE);
        }
        if (!redacted && memberMissing) {
            notes.add(RESULT_MISSING_NOTICE);
        }

        return new ObservationRecord(
                code,
                name,
                system,
                subId,
                valueType,
                value,
                units,
                refRange,
                abnormalFlag,
                status,
                obsTime,
                perfLab,
                blocked,
                blocked && overrideApplied,
                children,
                notes);
    }

    /** A component, such as the systolic part of a blood pressure, is read like a result of its own. */
    private static Observation toObservation(Observation.ObservationComponentComponent component, Observation whole) {
        return new Observation()
                .setStatus(whole.getStatus())
                .setCode(component.getCode())
                .setEffective(whole.getEffective())
                .setValue(component.getValue())
                .setDataAbsentReason(component.getDataAbsentReason())
                .setInterpretation(component.getInterpretation())
                .setReferenceRange(component.getReferenceRange());
    }

    private static Attachment extractValueAttachment(Observation obs) {
        for (Extension ext : obs.getExtension()) {
            if (VALUE_ATTACHMENT_EXTENSIONS.contains(ext.getUrl()) && ext.getValue() instanceof Attachment attachment) {
                return attachment;
            }
        }
        return null;
    }

    /** The OBX-5.3 data subtype (PDF, TIFF, DOC, ...) of a MIME type. */
    private static String toHl7DataSubtype(String contentType) {
        String mime = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).replaceFirst(";.*", "");
        String subtype = mime.substring(mime.lastIndexOf('/') + 1).replaceAll("[^a-z0-9]", "");
        return "msword".equals(subtype) ? "DOC" : subtype.toUpperCase(Locale.ROOT);
    }

    /** The laboratory's notes on the whole report; OLIS leaves HL7 line break codes in their text. */
    private static List<String> extractReportNotes(DiagnosticReport report) {
        List<Annotation> annotations = new ArrayList<>();
        for (Extension note : report.getExtensionsByUrl(REPORT_NOTE_EXTENSION)) {
            for (Extension part : note.getExtensionsByUrl("annotation")) {
                if (part.getValue() instanceof Annotation annotation) {
                    annotations.add(annotation);
                }
            }
        }
        return extractAnnotations(annotations).stream()
                .map(text -> OlisHl7EscapeCodec.unescape(text, false).trim()).toList();
    }

    private PatientSnapshot buildPatientSnapshot(Patient patient, List<String> reportNotes) {
        if (patient == null) {
            return new PatientSnapshot("", "", "", "", "", "", "", "", "", false, reportNotes);
        }
        String hin = "";
        String hinVersion = "";
        String hinProvince = "";
        String mrn = "";
        String mrnAuth = "";
        for (Identifier id : patient.getIdentifier()) {
            if (id == null || !id.hasValue()) {
                continue;
            }
            String typeCode = extractIdentifierType(id);
            String sys = id.hasSystem() ? id.getSystem().toLowerCase(Locale.ROOT) : "";
            Matcher province = HEALTH_NUMBER_SYSTEM.matcher(sys);
            boolean stated = province.find();
            String issuer = stated ? province.group(1).toUpperCase(Locale.ROOT) : "";
            // A registered provincial system may omit the type or use the health card codes
            // also used by HL7. An explicit MR is still a hospital record number.
            boolean provincialCard = (typeCode.isEmpty() || "HC".equals(typeCode) || "OHIP".equals(typeCode))
                    && stated && CdsHealthCardAuthority.CANADIAN.contains(issuer)
                    && sys.equals("https://fhir.infoway-inforoute.ca/namingsystem" + province.group());
            boolean legacySystem = !"MR".equals(typeCode)
                    && (sys.contains("health-card") || sys.contains("on-hcn") || sys.contains("ohip"));
            if (provincialCard || "JHN".equals(typeCode) || legacySystem) {
                String raw = PatientSnapshot.canonicalHin(id.getValue());
                // Twelve digits are a whole number, as Newfoundland and Labrador issues them.
                boolean hasVersion = raw.matches("\\d{10}[A-Za-z]{2}");
                String number = hasVersion ? raw.substring(0, 10) : raw;
                // A bare JHN can repeat a number that also has its own provincial system.
                // Never transfer the issuer or version between different numbers.
                if (!number.equals(hin)) {
                    if (provincialCard && !hin.isEmpty()) {
                        continue;
                    }
                    hin = number;
                    hinVersion = "";
                    hinProvince = issuer;
                } else if (!issuer.isEmpty() && (!provincialCard || hinProvince.isEmpty())) {
                    hinProvince = issuer;
                }
                if (hasVersion) {
                    hinVersion = raw.substring(10).toUpperCase(Locale.ROOT);
                }
                // The published place is the value of the identifier (ext-id-health-card-version-code), so it wins.
                List<Extension> extensions = new ArrayList<>(id.getExtension());
                extensions.addAll(id.getValueElement().getExtension());
                for (Extension ext : extensions) {
                    if (ext != null && ext.hasUrl()
                            && ext.getUrl().toLowerCase(Locale.ROOT).contains("version")
                            && ext.getValue() instanceof StringType st && st.hasValue()) {
                        hinVersion = st.getValue().trim().toUpperCase(Locale.ROOT);
                    }
                }
            } else if ("MR".equals(typeCode) || sys.contains("mrn")) {
                mrn = id.getValue().trim();
                mrnAuth = id.hasSystem() ? id.getSystem().trim() : "";
            }
        }
        String lastName = "";
        String firstName = "";
        String middleName = "";
        if (patient.hasName()) {
            HumanName hn = patient.getNameFirstRep();
            lastName = hn.hasFamily() ? hn.getFamily().trim() : "";
            if (hn.hasGiven()) {
                firstName = hn.getGiven().get(0).getValueNotNull().trim();
                if (hn.getGiven().size() > 1) {
                    middleName = hn.getGiven().get(1).getValueNotNull().trim();
                }
            }
        }
        String dob = patient.hasBirthDateElement() && patient.getBirthDateElement().hasValue()
                ? patient.getBirthDateElement().getValueAsString() : "";
        String sex = mapFhirGender(patient.hasGender() ? patient.getGender().toCode() : null);

        return new PatientSnapshot(
                hin, hinVersion, mrn, mrnAuth, lastName, firstName, middleName, dob, sex,
                false, reportNotes, hinProvince);
    }

    private static String mapFhirGender(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        return switch (code.trim().toLowerCase(Locale.ROOT)) {
            case "male" -> "M";
            case "female" -> "F";
            case "other" -> "O";
            case "unknown" -> "U";
            default -> code.trim().toUpperCase(Locale.ROOT);
        };
    }

    private static String mapObservationStatus(String code) {
        if (code == null || code.isBlank()) {
            return "";
        }
        return switch (code.trim().toLowerCase(Locale.ROOT)) {
            case "registered" -> "I";
            case "preliminary" -> "P";
            case "final" -> "F";
            case "amended", "corrected" -> "C";
            case "cancelled" -> "X";
            case "entered-in-error" -> "W";
            default -> "";
        };
    }

    private static ReportStatus deriveOverallStatus(ReportStatus declared, List<TestRequestRecord> requests) {
        // A final report may contain only cancelled observations. Only the report's own status
        // withdraws the whole report, including any observations that still say final.
        if (declared == ReportStatus.CANCELLED || declared == ReportStatus.PRELIMINARY || declared == ReportStatus.PARTIAL) {
            return declared;
        }
        boolean anyCorrected = false;
        for (TestRequestRecord req : requests) {
            for (ObservationRecord obs : flatten(req.observations())) {
                String st = obs.resultStatus().trim().toUpperCase(Locale.ROOT);
                if ("P".equals(st) || "I".equals(st) || "R".equals(st)) {
                    return ReportStatus.PARTIAL;
                }
                anyCorrected |= "C".equals(st);
            }
        }
        if (declared == ReportStatus.AMENDED) {
            return ReportStatus.AMENDED;
        }
        if (declared == ReportStatus.CORRECTED || anyCorrected) {
            return ReportStatus.CORRECTED;
        }
        return declared;
    }

    private static List<ObservationRecord> flatten(List<ObservationRecord> list) {
        List<ObservationRecord> out = new ArrayList<>();
        for (ObservationRecord obs : list) {
            out.add(obs);
            out.addAll(flatten(obs.childObservations()));
        }
        return out;
    }

    private static boolean hasBlockedChild(List<ObservationRecord> list) {
        for (ObservationRecord obs : list) {
            if (obs.blocked() || hasBlockedChild(obs.childObservations())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the patient has blocked access to this request in OLIS (ZBR-1 in HL7). The published mark is
     * {@code ca-on-lab-ext-record-block}. Its name decides, because Ontario Health's own examples write the
     * address in two ways.
     */
    private static boolean isMarkedBlocked(ServiceRequest sr) {
        return sr != null && sr.getExtension().stream().anyMatch(ext -> ext.hasUrl()
                && ext.getUrl().toLowerCase(Locale.ROOT).endsWith("-block")
                && ext.getValue() instanceof BooleanType mark && mark.booleanValue());
    }

    private static boolean isMasked(Observation obs) {
        return "masked".equals(extractCodingCode(obs.getDataAbsentReason()).trim().toLowerCase(Locale.ROOT));
    }

    private String enrichRequestName(String code, String fallbackName) {
        if (nomenclatureService != null && code != null && !code.isBlank()) {
            Optional<String> mapped = nomenclatureService.findRequestNameByCode(code);
            if (mapped.isPresent() && !mapped.get().isBlank()) {
                return mapped.get();
            }
        }
        return fallbackName == null ? "" : fallbackName;
    }

    private String enrichResultName(String code, String fallbackName) {
        if (nomenclatureService != null && code != null && !code.isBlank()) {
            Optional<String> mapped = nomenclatureService.findResultNameByCode(code);
            if (mapped.isPresent() && !mapped.get().isBlank()) {
                return mapped.get();
            }
        }
        return fallbackName == null ? "" : fallbackName;
    }

    private static List<ConsentWarning> buildWarnings(OlisFhirConsentDetector.ConsentDetectionResult detection) {
        List<ConsentWarning> warnings = new ArrayList<>();
        if (detection.blocked920()) {
            warnings.add(new ConsentWarning(
                    PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE,
                    PcoiConsentCodes.OLIS_BLOCK_920_NOTICE));
        }
        if (detection.blocked320()) {
            warnings.add(new ConsentWarning(
                    PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE,
                    PcoiConsentCodes.OLIS_BLOCK_320_NOTICE));
        }
        for (String code : detection.warningCodes()) {
            if (!PcoiConsentCodes.OLIS_PATIENT_BLOCK_CODE.equals(code)
                    && !PcoiConsentCodes.OLIS_TEST_REQUEST_BLOCK_CODE.equals(code)) {
                warnings.add(new ConsentWarning(code, "OLIS diagnostic warning code " + code));
            }
        }
        return warnings;
    }

    private static Map<String, Resource> indexBundleResources(Bundle bundle) {
        Map<String, Resource> index = new LinkedHashMap<>();
        for (Bundle.BundleEntryComponent entry : bundle.getEntry()) {
            if (entry == null || !entry.hasResource()) {
                continue;
            }
            Resource res = entry.getResource();
            if (entry.hasFullUrl() && !entry.getFullUrl().isBlank()) {
                index.put(entry.getFullUrl().trim(), res);
            }
            if (res.hasId()) {
                String rawId = res.getIdElement().getIdPart();
                if (rawId != null && !rawId.isBlank()) {
                    index.put(res.fhirType() + "/" + rawId, res);
                    index.put(rawId, res);
                }
            }
        }
        return index;
    }

    private static Map<String, Resource> buildLocalIndex(DomainResource root, Map<String, Resource> bundleIndex) {
        if (!root.hasContained()) {
            return bundleIndex;
        }
        Map<String, Resource> local = new HashMap<>(bundleIndex);
        for (Resource contained : root.getContained()) {
            if (contained != null && contained.hasId()) {
                String idPart = contained.getIdElement().getIdPart();
                if (idPart != null && !idPart.isBlank()) {
                    local.put("#" + idPart, contained);
                    local.put(idPart, contained);
                }
            }
        }
        return local;
    }

    private static <T extends Resource> T resolve(Reference ref, Class<T> type, Map<String, Resource> index) {
        Resource r = resolveAny(ref, index);
        if (type.isInstance(r)) {
            return type.cast(r);
        }
        return null;
    }

    private static Resource resolveAny(Reference ref, Map<String, Resource> index) {
        if (ref == null) {
            return null;
        }
        if (ref.getResource() instanceof Resource direct) {
            return direct;
        }
        if (!ref.hasReference()) {
            return null;
        }
        String key = ref.getReference().trim();
        Resource found = index.get(key);
        if (found != null) {
            return found;
        }
        int slash = key.lastIndexOf('/');
        if (slash > 0) {
            String tail = key.substring(slash + 1);
            int prevSlash = key.lastIndexOf('/', slash - 1);
            if (prevSlash >= 0) {
                found = index.get(key.substring(prevSlash + 1));
                if (found != null) {
                    return found;
                }
            }
            return index.get(tail);
        }
        return null;
    }

    private static Practitioner resolvePractitionerFromRef(Reference ref, Map<String, Resource> index) {
        Resource res = resolveAny(ref, index);
        if (res instanceof Practitioner prac) {
            return prac;
        }
        if (res instanceof PractitionerRole role) {
            return resolve(role.getPractitioner(), Practitioner.class, index);
        }
        return null;
    }

    private static PractitionerInfo toPractitionerInfo(Practitioner prac) {
        String idVal = "";
        String idType = "";
        String jurisdiction = "";
        if (prac.hasIdentifier()) {
            Identifier id = prac.getIdentifierFirstRep();
            idVal = id.hasValue() ? id.getValue().trim() : "";
            String system = id.hasSystem() ? id.getSystem().trim() : "";
            Matcher licence = LICENCE_SYSTEM.matcher(system);
            // The OLIS guide states profession and province in the naming system, and gives no identifier type.
            if (licence.find()) {
                idType = LICENCE_TYPES.getOrDefault(licence.group(2), licence.group(2));
                jurisdiction = licence.group(1).toUpperCase(Locale.ROOT);
            } else {
                // Another naming system is not a register of licences, so its own name stands for the type.
                idType = system.isEmpty() ? extractIdentifierType(id) : system.substring(system.lastIndexOf('/') + 1);
            }
        }
        String last = "";
        String first = "";
        String middle = "";
        String prefix = "";
        String suffix = "";
        String display = "";
        if (prac.hasName()) {
            HumanName hn = prac.getNameFirstRep();
            last = hn.hasFamily() ? hn.getFamily().trim() : "";
            if (hn.hasGiven()) {
                first = hn.getGiven().get(0).getValueNotNull().trim();
                if (hn.getGiven().size() > 1) {
                    middle = hn.getGiven().get(1).getValueNotNull().trim();
                }
            }
            if (hn.hasPrefix()) {
                prefix = hn.getPrefixAsSingleString().trim();
            }
            if (hn.hasSuffix()) {
                suffix = hn.getSuffixAsSingleString().trim();
            }
            if (hn.hasText()) {
                display = hn.getText().trim();
            }
        }
        return new PractitionerInfo(idVal, idType, last, first, middle, prefix, suffix, "", display, jurisdiction);
    }

    private static OrganizationInfo toOrgInfo(Organization org, String role) {
        String id = org.hasIdentifier() && org.getIdentifierFirstRep().hasValue()
                ? org.getIdentifierFirstRep().getValue().trim() : safeId(org);
        String name = org.hasName() ? org.getName().trim() : "";
        return new OrganizationInfo(id, name, role);
    }

    /** Several ranges are alternatives, for example one for each sex, so each is given with what it applies to. */
    private static String extractReferenceRange(Observation obs) {
        if (obs.getReferenceRange().size() == 1) {
            return formatReferenceRange(obs.getReferenceRangeFirstRep());
        }
        List<String> ranges = new ArrayList<>();
        for (Observation.ObservationReferenceRangeComponent rr : obs.getReferenceRange()) {
            String range = formatReferenceRange(rr);
            List<String> labels = new ArrayList<>(List.of(extractConceptDisplay(rr.getType())));
            rr.getAppliesTo().forEach(group -> labels.add(extractConceptDisplay(group)));
            labels.removeIf(String::isBlank);
            if (!range.isEmpty()) {
                ranges.add(labels.isEmpty() ? range : String.join(", ", labels) + ": " + range);
            }
        }
        return String.join("; ", ranges);
    }

    private static String formatReferenceRange(Observation.ObservationReferenceRangeComponent rr) {
        if (rr.hasText()) {
            return rr.getText().trim();
        }
        String low = rr.hasLow() && rr.getLow().hasValue()
                ? rr.getLow().getValue().stripTrailingZeros().toPlainString() : "";
        String high = rr.hasHigh() && rr.getHigh().hasValue()
                ? rr.getHigh().getValue().stripTrailingZeros().toPlainString() : "";
        if (!low.isEmpty() && !high.isEmpty()) {
            return low + "-" + high;
        }
        if (!low.isEmpty()) {
            return ">=" + low;
        }
        if (!high.isEmpty()) {
            return "<=" + high;
        }
        return "";
    }

    private static String extractInterpretationFlag(Observation obs) {
        if (!obs.hasInterpretation()) {
            return "";
        }
        List<String> flags = new ArrayList<>();
        for (CodeableConcept concept : obs.getInterpretation()) {
            String code = extractCodingCode(concept);
            if (!code.isEmpty()) {
                flags.add(code.toUpperCase(Locale.ROOT));
            }
        }
        return String.join("~", flags);
    }

    /** When the result was observed. {@code issued} is not used: it is when the laboratory released the result. */
    private static String extractObservationTimestamp(Observation obs) {
        if (obs.hasEffectiveDateTimeType() && obs.getEffectiveDateTimeType().hasValue()) {
            return obs.getEffectiveDateTimeType().getValueAsString();
        }
        if (obs.hasEffectivePeriod() && obs.getEffectivePeriod().hasStartElement()) {
            return obs.getEffectivePeriod().getStartElement().getValueAsString();
        }
        return "";
    }

    private static String extractObservationPerformerName(Observation obs, Map<String, Resource> localIndex) {
        for (Reference ref : obs.getPerformer()) {
            Resource res = resolveAny(ref, localIndex);
            if (res instanceof Organization org && org.hasName()) {
                return org.getName().trim();
            }
            if (ref != null && ref.hasDisplay()) {
                return ref.getDisplay().trim();
            }
        }
        return "";
    }

    private static String extractSpecimenCollected(Specimen sp) {
        if (sp == null || !sp.hasCollection()) {
            return "";
        }
        if (sp.getCollection().hasCollectedDateTimeType() && sp.getCollection().getCollectedDateTimeType().hasValue()) {
            return sp.getCollection().getCollectedDateTimeType().getValueAsString();
        }
        if (sp.getCollection().hasCollectedPeriod() && sp.getCollection().getCollectedPeriod().hasStartElement()) {
            return sp.getCollection().getCollectedPeriod().getStartElement().getValueAsString();
        }
        return "";
    }

    private static String extractSpecimenReceived(Specimen sp) {
        if (sp == null || !sp.hasReceivedTimeElement() || !sp.getReceivedTimeElement().hasValue()) {
            return "";
        }
        return sp.getReceivedTimeElement().getValueAsString();
    }

    private static String extractSpecimenType(Specimen sp) {
        return sp != null && sp.hasType() ? extractConceptDisplay(sp.getType()) : "";
    }

    private static String extractSpecimenBodySite(Specimen sp) {
        return sp != null && sp.hasCollection() && sp.getCollection().hasBodySite()
                ? extractConceptDisplay(sp.getCollection().getBodySite()) : "";
    }

    private static List<String> collectorComments(Specimen sp) {
        List<String> comments = new ArrayList<>();
        if (sp != null) {
            for (String note : extractAnnotations(sp.getNote())) {
                comments.addAll(OlisNormalizedReport.collectorComment(note));
            }
        }
        return comments;
    }

    /**
     * Returns the laboratory's sort key. The profile names one extension for requests and results, but
     * its own examples also use one of their own for each; they all end the same way.
     */
    private static String extractSortKey(DomainResource resource) {
        for (Extension ext : resource.getExtension()) {
            if (ext.hasUrl() && ext.getUrl().endsWith("sort-key") && ext.getValue() instanceof StringType key
                    && key.hasValue()) {
                return key.getValue();
            }
        }
        return "";
    }

    /**
     * Puts results in the laboratory's order when they all name the same test request. A sort key counts
     * only within its request, and a laboratory starts again for each one. Results of several requests, or
     * of one that is not named, stay in message order: otherwise the antibiotics of two organisms mix.
     */
    private static List<ObservationRecord> arrangeResults(
            List<ObservationRecord> results,
            Map<String, Observation> observationsBySubId,
            Map<String, Resource> localIndex) {
        List<Observation> observations =
                results.stream().map(result -> observationsBySubId.get(result.subId())).toList();
        Set<Object> requests = new HashSet<>();
        for (Observation obs : observations) {
            requests.add(requestOf(obs, localIndex));
        }
        if (requests.size() != 1 || requests.contains(null)) {
            return results;
        }
        return OlisLaboratoryOrder.arrange(
                results, observations.stream().map(OlisFhirBundleParser::extractSortKey).toList());
    }

    /** Returns the one test request that a result names, or its address when it is not in the answer, or null. */
    private static Object requestOf(Observation obs, Map<String, Resource> localIndex) {
        if (obs.getBasedOn().size() != 1) {
            return null;
        }
        Resource request = resolveAny(obs.getBasedOnFirstRep(), localIndex);
        return request != null ? request : obs.getBasedOnFirstRep().getReference();
    }

    private static List<String> extractAnnotations(List<Annotation> annotations) {
        if (annotations == null || annotations.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> notes = new ArrayList<>();
        for (Annotation ann : annotations) {
            if (ann != null && ann.hasText() && !ann.getText().isBlank()) {
                notes.add(ann.getText().trim());
            }
        }
        return notes;
    }

    private static String extractCodingCode(CodeableConcept concept) {
        if (concept == null || !concept.hasCoding()) {
            return "";
        }
        for (Coding c : concept.getCoding()) {
            if (c != null && c.hasCode() && !c.getCode().isBlank()) {
                return c.getCode().trim();
            }
        }
        return "";
    }

    private static String extractCodingSystem(CodeableConcept concept) {
        if (concept == null || !concept.hasCoding()) {
            return "";
        }
        for (Coding c : concept.getCoding()) {
            if (c != null && c.hasSystem() && !c.getSystem().isBlank()) {
                String sys = c.getSystem().trim();
                if (sys.toLowerCase(Locale.ROOT).contains("loinc")) {
                    return "LN";
                }
                return sys;
            }
        }
        return "";
    }

    private static String extractConceptDisplay(CodeableConcept concept) {
        if (concept == null) {
            return "";
        }
        if (concept.hasText() && !concept.getText().isBlank()) {
            return concept.getText().trim();
        }
        if (concept.hasCoding()) {
            for (Coding c : concept.getCoding()) {
                if (c != null && c.hasDisplay() && !c.getDisplay().isBlank()) {
                    return c.getDisplay().trim();
                }
            }
            for (Coding c : concept.getCoding()) {
                if (c != null && c.hasCode() && !c.getCode().isBlank()) {
                    return c.getCode().trim();
                }
            }
        }
        return "";
    }

    private static String extractFirstDisplayOrCode(List<CodeableConcept> concepts) {
        if (concepts == null || concepts.isEmpty()) {
            return "";
        }
        for (CodeableConcept concept : concepts) {
            String display = extractConceptDisplay(concept);
            if (!display.isEmpty()) {
                return display;
            }
        }
        return "";
    }

    private static String extractFirstCode(List<CodeableConcept> concepts) {
        if (concepts == null || concepts.isEmpty()) {
            return "";
        }
        for (CodeableConcept concept : concepts) {
            String code = extractCodingCode(concept);
            if (!code.isEmpty()) {
                return code;
            }
        }
        return "";
    }

    private static String extractIdentifierType(Identifier id) {
        if (id == null || !id.hasType()) {
            return "";
        }
        return extractCodingCode(id.getType()).toUpperCase(Locale.ROOT);
    }

    private static String safeId(Resource res) {
        if (res == null || !res.hasId()) {
            return "";
        }
        String idPart = res.getIdElement().getIdPart();
        return idPart == null ? "" : idPart.trim();
    }

    private static void enforcePayloadBounds(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new OlisParseException("OLIS_FHIR_EMPTY_PAYLOAD", "FHIR payload must not be empty");
        }
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_PAYLOAD_BYTES) {
            throw new OlisParseException(
                    "OLIS_FHIR_PAYLOAD_TOO_LARGE",
                    "FHIR payload exceeds the 4 MiB page size ceiling");
        }
    }

    private static void enforceHardenedXml(String xmlPayload) {
        try {
            SAXParserFactory spf = SAXParserFactory.newInstance();
            spf.setNamespaceAware(true);
            spf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            spf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            spf.setFeature("http://xml.org/sax/features/external-general-entities", false);
            spf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            spf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            spf.setXIncludeAware(false);
            SAXParser parser = spf.newSAXParser();
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            parser.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            XMLReader reader = parser.getXMLReader();
            reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
            reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            reader.setContentHandler(new DefaultHandler());
            reader.parse(new InputSource(new StringReader(xmlPayload)));
        } catch (SAXException e) {
            throw new OlisParseException(
                    "OLIS_FHIR_XML_SECURITY_REJECTED",
                    "FHIR XML payload rejected by hardened XML security parser");
        } catch (ParserConfigurationException | IOException e) {
            throw new OlisParseException(
                    "OLIS_FHIR_XML_PARSER_ERROR",
                    "Hardened XML parser could not validate FHIR XML payload");
        }
    }
}
