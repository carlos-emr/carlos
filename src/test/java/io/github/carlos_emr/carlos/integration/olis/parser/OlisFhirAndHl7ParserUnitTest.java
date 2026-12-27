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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisObservationTime;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PractitionerInfo;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.SourceTransport;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/**
 * Unit tests for {@link OlisFhirBundleParser}, {@link OlisFhirToHl7Converter},
 * {@link OlisHl7v251ResponseParser}, and {@link OlisHl7EscapeCodec}. Uses synthetic {@code FAKE-*}
 * fixtures only.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10b — OLIS FHIR R4 & HL7 v2.5.1 Parsers and Converter")
class OlisFhirAndHl7ParserUnitTest {

    private static final String FAKE_FHIR_MICRO_BUNDLE_JSON = """
            {
              "resourceType": "Bundle",
              "type": "searchset",
              "link": [
                {"relation": "next", "url": "https://olis.fake.invalid/fhir/DiagnosticReport?page=2"}
              ],
              "entry": [
                {
                  "fullUrl": "urn:uuid:oo-320",
                  "resource": {
                    "resourceType": "OperationOutcome",
                    "issue": [
                      {
                        "severity": "warning",
                        "code": "suppressed",
                        "details": {
                          "coding": [{"system": "http://ehealthontario.ca/fhir/CodeSystem/olis-error", "code": "320"}],
                          "text": "Test request level block applied"
                        }
                      }
                    ]
                  }
                },
                {
                  "fullUrl": "urn:uuid:pat-1",
                  "resource": {
                    "resourceType": "Patient",
                    "id": "pat-1",
                    "identifier": [
                      {
                        "type": {"coding": [{"code": "JHN"}]},
                        "system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn",
                        "value": "9999999999AB"
                      },
                      {
                        "type": {"coding": [{"code": "MR"}]},
                        "system": "urn:oid:2.16.840.1.113883.3.239.23.99",
                        "value": "FAKE-MRN-100"
                      }
                    ],
                    "name": [{"family": "FAKE-PATIENT", "given": ["FAKE-GIVEN", "FAKE-MID"]}],
                    "gender": "female",
                    "birthDate": "1985-04-12"
                  }
                },
                {
                  "fullUrl": "urn:uuid:prac-1",
                  "resource": {
                    "resourceType": "Practitioner",
                    "id": "prac-1",
                    "identifier": [{"type": {"coding": [{"code": "MDL"}]}, "value": "55555"}],
                    "name": [{"family": "FAKE-ORDERING", "given": ["FAKE-DOC"], "prefix": ["Dr."]}]
                  }
                },
                {
                  "fullUrl": "urn:uuid:org-rep",
                  "resource": {
                    "resourceType": "Organization",
                    "id": "org-rep",
                    "identifier": [{"value": "4040"}],
                    "name": "FAKE-REPORTING-LAB"
                  }
                },
                {
                  "fullUrl": "urn:uuid:org-perf",
                  "resource": {
                    "resourceType": "Organization",
                    "id": "org-perf",
                    "identifier": [{"value": "4041"}],
                    "name": "FAKE-PERFORMING-LAB"
                  }
                },
                {
                  "fullUrl": "urn:uuid:spec-1",
                  "resource": {
                    "resourceType": "Specimen",
                    "id": "spec-1",
                    "type": {"text": "Urine"},
                    "receivedTime": "2026-12-19T14:30:00Z",
                    "collection": {
                      "collectedDateTime": "2026-12-19T12:15:00Z",
                      "bodySite": {"text": "Midstream"}
                    }
                  }
                },
                {
                  "fullUrl": "urn:uuid:sr-1",
                  "resource": {
                    "resourceType": "ServiceRequest",
                    "id": "sr-1",
                    "extension": [
                      {
                        "url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block",
                        "valueBoolean": false
                      }
                    ],
                    "requisition": {"value": "FAKE-PGN-2026-01"},
                    "identifier": [{"type": {"coding": [{"code": "FILL"}]}, "value": "FAKE-FILL-2026-01"}],
                    "code": {"coding": [{"system": "http://loinc.org", "code": "TR10400-1", "display": "Urine Culture"}]},
                    "requester": {"reference": "urn:uuid:prac-1"},
                    "note": [{"text": "FAKE-REQ-NOTE"}]
                  }
                },
                {
                  "fullUrl": "urn:uuid:obs-org",
                  "resource": {
                    "resourceType": "Observation",
                    "id": "obs-org",
                    "status": "final",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "630-4", "display": "Bacteria identified"}]},
                    "valueString": "FAKE-ORGANISM-ECOLI",
                    "interpretation": [{"coding": [{"code": "CR"}]}],
                    "effectiveDateTime": "2026-12-19T16:00:00Z",
                    "performer": [{"reference": "urn:uuid:org-perf"}],
                    "note": [{"text": "Colony count > 100 x 10^6 CFU/L"}],
                    "hasMember": [
                      {"reference": "urn:uuid:obs-susc-1"},
                      {"reference": "urn:uuid:obs-susc-2"}
                    ]
                  }
                },
                {
                  "fullUrl": "urn:uuid:obs-susc-1",
                  "resource": {
                    "resourceType": "Observation",
                    "id": "obs-susc-1",
                    "status": "final",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "18864-9", "display": "Ampicillin Susceptibility"}]},
                    "valueCodeableConcept": {"coding": [{"code": "R", "display": "Resistant"}]},
                    "interpretation": [{"coding": [{"code": "AB"}]}],
                    "performer": [{"reference": "urn:uuid:org-perf"}]
                  }
                },
                {
                  "fullUrl": "urn:uuid:obs-susc-2",
                  "resource": {
                    "resourceType": "Observation",
                    "id": "obs-susc-2",
                    "status": "final",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "18908-4", "display": "Ciprofloxacin Susceptibility"}]},
                    "valueQuantity": {"value": 0.25, "unit": "ug/mL", "comparator": "<="},
                    "referenceRange": [{"low": {"value": 0.0}, "high": {"value": 1.0}}],
                    "interpretation": [{"coding": [{"code": "N"}]}]
                  }
                },
                {
                  "fullUrl": "urn:uuid:dr-1",
                  "resource": {
                    "resourceType": "DiagnosticReport",
                    "id": "dr-1",
                    "status": "final",
                    "issued": "2026-12-19T17:00:00Z",
                    "category": [{"text": "MICROBIOLOGY"}],
                    "code": {"coding": [{"system": "http://loinc.org", "code": "TR10400-1", "display": "Urine Culture"}]},
                    "subject": {"reference": "urn:uuid:pat-1"},
                    "basedOn": [{"reference": "urn:uuid:sr-1"}],
                    "specimen": [{"reference": "urn:uuid:spec-1"}],
                    "performer": [{"reference": "urn:uuid:org-rep"}],
                    "result": [{"reference": "urn:uuid:obs-org"}]
                  }
                }
              ]
            }
            """;

    @Test
    void shouldParseFhirBundleWithMicrobiologyHierarchyAnd320Warning_whenValidJsonProvided() {
        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.findRequestNameByCode("TR10400-1"))
                .thenReturn(Optional.of("Urine Culture and Susceptibility (Nomenclature)"));
        when(nomenclature.findResultNameByCode("630-4"))
                .thenReturn(Optional.of("Organism Identified"));
        when(nomenclature.findResultNameByCode("18864-9")).thenReturn(Optional.empty());
        when(nomenclature.findResultNameByCode("18908-4")).thenReturn(Optional.empty());

        OlisFhirBundleParser parser = new OlisFhirBundleParser(new OlisFhirConsentDetector(), nomenclature);
        OlisFhirBundleParser.OlisFhirBundleParseResult parsed = parser.parseJson(FAKE_FHIR_MICRO_BUNDLE_JSON);

        assertThat(parsed.nextPageUrl()).isEqualTo("https://olis.fake.invalid/fhir/DiagnosticReport?page=2");
        assertThat(parsed.consentDetection().blocked320()).isTrue();
        assertThat(parsed.warnings()).anyMatch(w -> "320".equals(w.code()));
        assertThat(parsed.reports()).hasSize(1);

        OlisNormalizedReport report = parsed.reports().get(0);
        assertThat(report.sourceTransport()).isEqualTo(SourceTransport.FHIR_R4);
        assertThat(report.placerGroupNumber()).isEqualTo("FAKE-PGN-2026-01");
        assertThat(report.fillerOrderNumber()).isEqualTo("FAKE-FILL-2026-01");
        assertThat(report.reportStatus()).isEqualTo(ReportStatus.FINAL);
        assertThat(report.discipline()).isEqualTo("MICROBIOLOGY");
        assertThat(report.patient().hin()).isEqualTo("9999999999");
        assertThat(report.patient().hinVersion()).isEqualTo("AB");
        assertThat(report.patient().mrn()).isEqualTo("FAKE-MRN-100");
        assertThat(report.patient().lastName()).isEqualTo("FAKE-PATIENT");
        assertThat(report.orderingProvider().formattedName()).isEqualTo("Dr. FAKE-DOC FAKE-ORDERING");
        assertThat(report.reportingLab().name()).isEqualTo("FAKE-REPORTING-LAB");
        assertThat(report.hasCriticalObservation()).isTrue();
        assertThat(report.hasAbnormalObservation()).isTrue();
        assertThat(report.finalObservationCount()).isEqualTo(3);

        TestRequestRecord req = report.testRequests().get(0);
        assertThat(req.requestName()).isEqualTo("Urine Culture and Susceptibility (Nomenclature)");
        assertThat(req.specimenType()).isEqualTo("Urine");
        assertThat(req.specimenSourceSite()).isEqualTo("Midstream");
        assertThat(req.observations()).hasSize(1);

        ObservationRecord organism = req.observations().get(0);
        assertThat(organism.observationName()).isEqualTo("Organism Identified");
        assertThat(organism.isCritical()).isTrue();
        assertThat(organism.childObservations()).hasSize(2);
        assertThat(organism.childObservations().get(0).value()).isEqualTo("Resistant");
        assertThat(organism.childObservations().get(0).isAbnormal()).isTrue();
        assertThat(organism.childObservations().get(1).value()).isEqualTo("<=0.25");
        assertThat(organism.childObservations().get(1).units()).isEqualTo("ug/mL");
        assertThat(organism.childObservations().get(1).referenceRange()).isEqualTo("0-1");
    }

    /** FHIR R4 has no issue code {@code information}, but the published OLIS guide prints it for every warning. */
    @ParameterizedTest(name = "warning {0}")
    @ValueSource(strings = {"320", "920", "924"})
    @DisplayName("should read the warnings of an answer with the issue code the OLIS guide prints")
    void shouldReadWarning_withTheIssueCodeOfTheGuide(String warning) {
        String json = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"resource": {"resourceType": "DiagnosticReport", "id": "FAKE-DR-1", "status": "final"}},
                  {"resource": {"resourceType": "OperationOutcome", "issue": [{"severity": "warning",
                    "code": "information", "details": {"coding": [{"code": "%s"}]}}]}}]}
                """.formatted(warning);
        String xml = """
                <OperationOutcome xmlns="http://hl7.org/fhir"><issue><severity value="warning"/><code value="information"/>
                  <details><coding><code value="%s"/></coding></details></issue></OperationOutcome>
                """.formatted(warning);
        OlisFhirBundleParser parser = new OlisFhirBundleParser();

        OlisFhirBundleParser.OlisFhirBundleParseResult fromJson = parser.parseJson(json);

        assertThat(fromJson.reports()).hasSize(1);
        assertThat(fromJson.consentDetection().warningCodes()).containsExactly(warning);
        assertThat(parser.parseXml(xml).consentDetection().warningCodes()).containsExactly(warning);
    }

    @Test
    @DisplayName("should still refuse a report whose status is not a published one")
    void shouldRefusePayload_whenReportStatusIsInvalid() {
        assertThatThrownBy(() -> new OlisFhirBundleParser().parseJson(
                "{\"resourceType\": \"Bundle\", \"type\": \"searchset\", \"entry\": [{\"resource\": "
                        + "{\"resourceType\": \"DiagnosticReport\", \"status\": \"information\"}}]}"))
                .isInstanceOf(OlisParseException.class)
                .hasMessageContaining("could not be parsed");
    }

    /**
     * OLIS leaves out what the caller may not see. A result that it sends with the published mark on its request
     * (ZBR-1 in HL7) was released to a practitioner named on the order: it is shown, and called sensitive
     * (OLIS04.10). Ontario Health's own examples write the address of the mark in both of these ways.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block",
            "http://ehealthontario.ca/fhir/StructureDefinition//ca-on-lab-ext-record-block"})
    @DisplayName("should show the results of a request with the block mark, and say that they are sensitive")
    void shouldShowResultsAsSensitive_whenTheirRequestHasTheBlockMark(String address) throws Exception {
        String json = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"fullUrl": "urn:uuid:sr", "resource": {"resourceType": "ServiceRequest", "id": "sr",
                    "requisition": {"value": "FAKE-PGN-BLK"},
                    "code": {"coding": [{"code": "TR99999-1", "display": "FAKE Sensitive Panel"}]},
                    "extension": [{"url": "%s", "valueBoolean": true}]}},
                  {"fullUrl": "urn:uuid:obs", "resource": {"resourceType": "Observation", "id": "obs", "status": "final",
                    "code": {"coding": [{"code": "718-7", "display": "Hemoglobin"}]},
                    "valueString": "FAKE-RELEASED-VALUE"}},
                  {"fullUrl": "urn:uuid:dr", "resource": {"resourceType": "DiagnosticReport", "id": "dr",
                    "status": "final", "basedOn": [{"reference": "urn:uuid:sr"}],
                    "result": [{"reference": "urn:uuid:obs"}]}}]}
                """.formatted(address);

        OlisFhirBundleParser.OlisFhirBundleParseResult result = new OlisFhirBundleParser().parseJson(json);

        assertThat(result.consentDetection().hasConsentBlock())
                .as("only the warnings 320 and 920 say that something is missing").isFalse();
        assertThat(result.warnings()).isEmpty();
        OlisNormalizedReport report = result.reports().get(0);
        assertThat(report.consentWarnings()).isEmpty();
        assertThat(report.containsBlockedData()).isFalse();
        assertThat(report.testRequests()).singleElement().satisfies(request -> {
            assertThat(request.testRequestBlocked()).isFalse();
            assertThat(request.observations().get(0).displayValue()).isEqualTo("FAKE-RELEASED-VALUE");
            assertThat(request.displayNotes()).containsExactly(OlisNormalizedReport.CONSENT_BLOCK_MARK);
        });
        assertThat(pdfText(new OlisLabPdfComposer().compose(report, null)))
                .contains("FAKE-RELEASED-VALUE").contains(squeeze(OlisNormalizedReport.CONSENT_BLOCK_MARK));

        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        assertThat(copy).contains("\rZBR|Y|");
        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(copy);
        assertThat(chart.isTestResultBlocked(0, 0)).isTrue();
        assertThat(chart.getOBXResult(0, 0)).isEqualTo("FAKE-RELEASED-VALUE");
        assertThat(chart.getOBRComment(0, 0)).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);
        assertThat(chart.getOBRCommentCount(0)).isEqualTo(1);
    }

    @Test
    @DisplayName("should mark a request that lists or names a result of a marked request")
    void shouldMarkTheRequest_whenItShowsAResultOfAMarkedOne() {
        String json = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"resource": {"resourceType": "ServiceRequest", "id": "marked",
                    "code": {"coding": [{"code": "FAKE-1", "display": "FAKE Culture"}]},
                    "extension": [{"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block",
                      "valueBoolean": true}]}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "group",
                    "code": {"coding": [{"code": "FAKE-2", "display": "FAKE Group"}]}}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "panel",
                    "code": {"coding": [{"code": "FAKE-3", "display": "FAKE Sensitivity"}]},
                    "reasonReference": [{"reference": "Observation/organism"}]}},
                  {"resource": {"resourceType": "ServiceRequest", "id": "plain",
                    "code": {"coding": [{"code": "FAKE-4", "display": "FAKE Plain"}]}}},
                  {"resource": {"resourceType": "Observation", "id": "heading", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/group"}], "code": {"text": "FAKE Heading"},
                    "hasMember": [{"reference": "Observation/organism"}]}},
                  {"resource": {"resourceType": "Observation", "id": "organism", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/marked"}], "code": {"text": "FAKE Organism"},
                    "valueCodeableConcept": {"coding": [{"code": "FAKE-ORG", "display": "FAKE Bacterium"}]}}},
                  {"resource": {"resourceType": "Observation", "id": "drug", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/panel"}], "code": {"text": "FAKE Drug"},
                    "valueString": "RESISTANT"}},
                  {"resource": {"resourceType": "Observation", "id": "other", "status": "final",
                    "basedOn": [{"reference": "ServiceRequest/plain"}], "code": {"text": "FAKE Other"},
                    "valueString": "FAKE-OTHER"}},
                  {"resource": {"resourceType": "DiagnosticReport", "id": "dr", "status": "final",
                    "result": [{"reference": "Observation/organism"}, {"reference": "Observation/heading"},
                               {"reference": "Observation/drug"}, {"reference": "Observation/other"}]}}]}
                """;

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(json).reports().get(0);

        assertThat(report.testRequests()).extracting(TestRequestRecord::heading, TestRequestRecord::sensitivityMarked)
                .containsExactly(tuple("FAKE Culture", true), tuple("FAKE Group", true),
                        tuple("FAKE Sensitivity - FAKE Bacterium", true), tuple("FAKE Plain", false));
        assertThat(report.testRequests().get(1).observations().get(0).childObservations())
                .extracting(ObservationRecord::displayValue).containsExactly("FAKE Bacterium");
        assertThat(report.containsBlockedData()).isFalse();
    }

    @Test
    void shouldHandlePatientLevel920OperationOutcomeWithoutThrowing_whenZeroDiagnosticReportsReturned() {
        String xml920 = """
                <Bundle xmlns="http://hl7.org/fhir">
                  <type value="searchset"/>
                  <entry>
                    <resource>
                      <OperationOutcome>
                        <issue>
                          <severity value="warning"/>
                          <code value="suppressed"/>
                          <details>
                            <coding>
                              <code value="920"/>
                            </coding>
                            <text value="Patient level consent block"/>
                          </details>
                        </issue>
                      </OperationOutcome>
                    </resource>
                  </entry>
                </Bundle>
                """;

        OlisFhirBundleParser parser = new OlisFhirBundleParser();
        OlisFhirBundleParser.OlisFhirBundleParseResult result = parser.parseXml(xml920);

        assertThat(result.consentDetection().blocked920()).isTrue();
        assertThat(result.reports()).isEmpty();
        assertThat(result.warnings()).anyMatch(w -> "920".equals(w.code()));
    }

    @Test
    void shouldRejectXxeDoctypeAndOversizedFhirPayloads_withoutLeakingPhi() {
        OlisFhirBundleParser parser = new OlisFhirBundleParser();
        String xxePayload = "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>"
                + "<Bundle xmlns=\"http://hl7.org/fhir\"><id value=\"FAKE-SECRET-PATIENT\"/></Bundle>";

        assertThatThrownBy(() -> parser.parseXml(xxePayload))
                .isInstanceOf(OlisParseException.class)
                .hasMessageNotContaining("FAKE-SECRET-PATIENT");

        String oversized = "{" + " ".repeat(OlisFhirBundleParser.MAX_PAYLOAD_BYTES + 16) + "}";
        assertThatThrownBy(() -> parser.parseJson(oversized))
                .isInstanceOf(OlisParseException.class)
                .extracting(e -> ((OlisParseException) e).getErrorCode())
                .isEqualTo("OLIS_FHIR_PAYLOAD_TOO_LARGE");
    }

    @ParameterizedTest
    @CsvSource({
            "http://ehealthontario.ca/fhir/NamingSystem/lab/report-id-lab-license-4004, 2.16.840.1.113883.3.59.1:4004",
            "http://example.org/fhir/FAKE-placer-group, ''"})
    void shouldKeepTheLaboratoryThatNumberedTheReport_fromFhirToStorage(String system, String assigner) {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson("""
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-assigned", "status": "final",
                  "identifier": [{"system": "%s", "value": "FAKE-PGN-9"}],
                  "contained": [{"resourceType": "Observation", "id": "result", "status": "final",
                    "code": {"coding": [{"code": "90001-1", "display": "FAKE Result"}]}, "valueString": "FAKE-VALUE"}],
                  "result": [{"reference": "#result"}]}}]}
                """.formatted(system)).reports().getFirst();

        assertThat(report.placerGroupAssigner()).isEqualTo(assigner);
        OlisNormalizedReport stored = new OlisHl7v251ResponseParser().parseSingleReport(
                new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(stored.placerGroupNumber()).isEqualTo("FAKE-PGN-9");
        assertThat(stored.placerGroupAssigner()).isEqualTo(assigner);
    }

    @ParameterizedTest
    @CsvSource({
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician, MDL, ON",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-nurse, NPL, ON",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-mb-license-physician, MDL, MB",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-provider-upi, ca-on-provider-upi, ''"})
    void shouldKeepProfessionAndProvinceOfALicence_fromFhirToStorage(String system, String type, String province) {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson("""
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-licence", "status": "final",
                  "identifier": [{"value": "FAKE-PGN-10"}],
                  "contained": [
                    {"resourceType": "Practitioner", "id": "orderer", "name": [{"family": "FAKE-ORDERER"}],
                     "identifier": [{"system": "%s", "value": "60001"}]},
                    {"resourceType": "ServiceRequest", "id": "request", "requester": {"reference": "#orderer"},
                     "code": {"coding": [{"code": "TR10101-1"}]}}],
                  "basedOn": [{"reference": "#request"}]}}]}
                """.formatted(system)).reports().getFirst();

        assertThat(report.orderingProvider())
                .extracting(PractitionerInfo::identifier, PractitionerInfo::identifierType, PractitionerInfo::jurisdiction)
                .containsExactly("60001", type, province);
        assertThat(new OlisHl7v251ResponseParser().parseSingleReport(
                new OlisFhirToHl7Converter().toHl7v251OruR01(report)).orderingProvider())
                .extracting(PractitionerInfo::identifier, PractitionerInfo::identifierType, PractitionerInfo::jurisdiction)
                .containsExactly("60001", type, province);
    }

    @Test
    void shouldConvertFhirReportDeterministicallyToHl7v251AndRoundTrip_preservingHierarchyAndMetadata() {
        OlisFhirBundleParser fhirParser = new OlisFhirBundleParser();
        OlisNormalizedReport fhirReport = fhirParser.parseJson(FAKE_FHIR_MICRO_BUNDLE_JSON).reports().get(0);

        OlisFhirToHl7Converter converter = new OlisFhirToHl7Converter();
        String er7First = converter.toHl7v251OruR01(fhirReport);
        String er7Second = converter.toHl7v251OruR01(fhirReport);

        assertThat(er7First).isEqualTo(er7Second);
        assertThat(er7First).contains("ORU^R01^ORU_R01").contains("|2.5.1|");
        assertThat(er7First).contains("FAKE-PGN-2026-01").contains("FAKE-FILL-2026-01");

        OlisHl7v251ResponseParser hl7Parser = new OlisHl7v251ResponseParser();
        OlisNormalizedReport roundTripped = hl7Parser.parseSingleReport(er7First);

        assertThat(roundTripped.placerGroupNumber()).isEqualTo("FAKE-PGN-2026-01");
        assertThat(roundTripped.fillerOrderNumber()).isEqualTo("FAKE-FILL-2026-01");
        assertThat(roundTripped.patient().hin()).isEqualTo("9999999999");
        assertThat(roundTripped.patient().hinVersion()).isEqualTo("AB");
        assertThat(roundTripped.testRequests()).hasSize(1);
        ObservationRecord parent = roundTripped.testRequests().get(0).observations().get(0);
        assertThat(parent.observationCode()).isEqualTo("630-4");
        assertThat(parent.childObservations()).hasSize(2);
        assertThat(parent.childObservations().get(0).observationCode()).isEqualTo("18864-9");
        assertThat(parent.childObservations().get(1).observationCode()).isEqualTo("18908-4");
    }

    @Test
    void shouldParseHl7RspK11WithZSegmentsErrWarningsAndDscPointer_preservingMicrobiologyAndEscapes() {
        String rspK11 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB^4040|CARLOS|CARLOS|20261219180000||RSP^K11^RSP_K11|FAKE-MSG-900|P|2.5.1",
                "MSA|AA|FAKE-QRY-1",
                "ERR|||0|W|320^Test Request Block",
                "QAK|FAKE-QRY-1|OK",
                "PID|1||9999999998^^^ON^JHN^CD~FAKE-MRN-2^^^HOSP^MR||FAKE-SURNAME^FAKE-FIRST||1979|M",
                "ZPD|1|N|N",
                "NTE|1|L|Patient note line 1\\.br\\Pipe \\F\\ Caret \\S\\ Amp \\T\\ Tilde \\R\\ Backslash \\E\\F\\",
                "PV1|1|O|||||12345^FAKE-ATTEND^DR",
                "ZRP|1|FAKE-REPORT-ORG^4040",
                "ORC|RE|FAKE-PLAC-1|FAKE-FILL-900|FAKE-PGN-900||||||||67890^FAKE-ORDER^DOC",
                "OBR|1|FAKE-PLAC-1|FAKE-FILL-900|TR10101-1^CBC Panel^LN|S||20261219|||||||202612191200|Blood^Venous|67890^FAKE-ORDER^DOC||||||||HEMATOLOGY|P|||11111^FAKE-CC^DR",
                "ZBR|1|FAKE-COLLECT-LAB|FAKE-PERF-LAB|FAKE-REPORT-ORG|FAKE-DEST-LAB",
                "ZCT|1|202612191000|FAKE-COLLECT-LAB",
                "NTE|1|L|Specimen hemolyzed slightly",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|142|g/L|120-160|N|||F|||202612191500|FAKE-PERF-LAB",
                "OBX|2|ST|630-4^Culture^LN|2|FAKE-STAPH|||CR|||P|||202612191530|FAKE-PERF-LAB",
                "OBX|3|ST|18864-9^Penicillin^LN|2.1|Resistant|||AB|||P|||202612191530|FAKE-PERF-LAB",
                "ZBX|3|2.1|N|N",
                "DSC|FAKE-DSC-TOKEN-PAGE2|I");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = parser.parse(rspK11);

        assertThat(parsed.acknowledgementCode()).isEqualTo("AA");
        assertThat(parsed.queryResponseStatus()).isEqualTo("OK");
        assertThat(parsed.errorCodes()).contains("320");
        assertThat(parsed.consentWarnings()).anyMatch(w -> "320".equals(w.code()));
        assertThat(parsed.continuationPointer()).isEqualTo("FAKE-DSC-TOKEN-PAGE2");
        assertThat(parsed.reports()).hasSize(1);

        OlisNormalizedReport report = parsed.reports().get(0);
        // Preliminary results must NEVER falsely mark the entire report as FINAL
        assertThat(report.reportStatus()).isEqualTo(ReportStatus.PARTIAL);
        assertThat(report.reportStatus().isFinal()).isFalse();
        assertThat(report.patient().dob()).isEqualTo("1979");
        assertThat(report.patient().hin()).isEqualTo("9999999998");
        assertThat(report.patient().hinVersion()).isEqualTo("CD");
        assertThat(report.patient().patientNotes().get(0))
                .isEqualTo("Patient note line 1<br />Pipe | Caret ^ Amp & Tilde ~ Backslash \\F\\");
        assertThat(report.collectingLab().name()).isEqualTo("FAKE-COLLECT-LAB");
        assertThat(report.performingLab().name()).isEqualTo("FAKE-PERF-LAB");
        assertThat(report.reportingLab().name()).isEqualTo("FAKE-REPORT-ORG");
        assertThat(report.destinationLab().name()).isEqualTo("FAKE-DEST-LAB");
        assertThat(report.copiedToProviders()).hasSize(1);

        TestRequestRecord req = report.testRequests().get(0);
        assertThat(req.observations()).hasSize(2);
        assertThat(req.observations().get(1).childObservations()).hasSize(1);
        assertThat(req.observations().get(1).childObservations().get(0).observationCode()).isEqualTo("18864-9");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "PID|1|9999999997^^^BC^JHN|", "PID|1||9999999997^^^CA-BC^JHN",
            "PID|1||9999999997^^^BC&1.2.3&ISO^JHN", "PID|1||9999999997^^^LAB^JHN^^^^BC",
            "PID|1||9999999997^^^BC^JHN~9999999997^^^^JHN",
            "PID|1||9999999997^^^BC^JHN~9999-999-997^^^^JHN",
            "PID|1|9999999997^^^BC^JHN|9999999997^^^^JHN",
            "PID|1|9999-999-997AB^^^BC^HC|9999999997^^^^JHN",
            "PID|1||9999999997^^^BC^JHN~9999999974^^^ON^JHN~9999999997^^^^JHN",
            "PID|1||9999999997^^^^JHN~9999999997^^^BC",
            "PID|1||9999999997^^^BC^JHN~9999999997^^^OT^JHN",
            "PID|1|9999999997^^^ON^MR|9999999997^^^BC^JHN",
            "PID|1|9999999974^^^ON^JHN|9999999997^^^BC^JHN"
    })
    void shouldKeepTheIssuer_whenReadingAHealthCardFromEitherPatientIdField(String identifiers) {
        String message = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261219180000||ORU^R01|FAKE-MSG|P|2.5.1",
                identifiers + "||FAKE-LAST^FAKE-FIRST||19800101|F",
                "ORC|RE||FAKE-FILL|FAKE-PGN",
                "OBR|1||FAKE-FILL|TR10101-1^CBC^LN|||202612191000",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|135|g/L|120-160|N|||F");

        var patient = new OlisHl7v251ResponseParser().parseSingleReport(message).patient();

        assertThat(patient.hin()).isEqualTo("9999999997");
        assertThat(patient.hinProvince()).isEqualTo("BC");
    }

    @Test
    void shouldNotMarkCancelledReportAsFinal_whenAllObservationsAreCancelled() {
        String cancelledEr7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261219180000||ORU^R01|FAKE-CANC-1|P|2.5.1",
                "PID|1||9999999997^^^ON^JHN||FAKE-LAST^FAKE-FIRST||19800101|F",
                "ORC|RE||FAKE-FILL-CANC|FAKE-PGN-CANC",
                "OBR|1||FAKE-FILL-CANC|TR10101-1^CBC^LN|||202612191000||||||||||||||||||X",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|135|g/L|120-160|H|||X");

        OlisNormalizedReport report = new OlisHl7v251ResponseParser().parseSingleReport(cancelledEr7);

        assertThat(report.reportStatus()).isEqualTo(ReportStatus.CANCELLED);
        assertThat(report.reportStatus().isFinal()).isFalse();
        assertThat(report.reportStatus().isAmendmentOrCancellation()).isTrue();
        assertThat(report.finalObservationCount()).isZero();
        assertThat(report.hasAbnormalObservation()).isFalse();
    }

    @Test
    void shouldDecodeHl7EscapesInSinglePass_withoutDoubleUnescapingBackslashes() {
        assertThat(OlisHl7EscapeCodec.unescape("A\\F\\B\\S\\C\\T\\D\\R\\E\\E\\F\\E\\\\.br\\Line2"))
                .isEqualTo("A|B^C&D~E\\F\\<br />Line2");
        assertThat(OlisHl7EscapeCodec.escapeText("A|B^C&D~E\\F\nLine2"))
                .isEqualTo("A\\F\\B\\S\\C\\T\\D\\R\\E\\E\\F\\.br\\Line2");
    }

    @Test
    void shouldClearBlockedMetadata_whenAnEarlierCopyHasNoOverride() {
        String err920Message = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||RSP^K11|FAKE-ERR-920|P|2.5.1",
                "MSA|AA|FAKE-QRY-920",
                "QAK|FAKE-QRY-920|OK|Z01",
                "PID|1||9999999910^^^ON^JHN^AB||FAKE-BLK920^FAKE-PT||19840101|F",
                "ZPD|1|Y|N",
                "ORC|RE|FAKE-P920|FAKE-F920|FAKE-PGN-920",
                "OBR|1|FAKE-P920|FAKE-F920|TR10101-1^CBC^LN|||202612200900||||||||||||||||||F",
                "OBX|1|NM|2823-3^Potassium^LN|1|6.8|mmol/L|3.5-5.1|HH|||F");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisHl7v251ResponseParser.OlisHl7ParseResult parsed920 = parser.parse(err920Message);

        assertThat(parsed920.reports()).hasSize(1);
        OlisNormalizedReport report920 = parsed920.reports().get(0);
        assertThat(report920.consentWarnings()).extracting(w -> w.code()).containsExactly("920");
        assertThat(report920.patient().patientLevelBlocked()).isTrue();
        assertThat(report920.containsBlockedData()).isTrue();
        ObservationRecord obs920 = report920.testRequests().get(0).observations().get(0);
        assertThat(obs920.blocked()).isTrue();
        assertThat(obs920.value()).isEqualTo(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        assertThat(obs920.units()).isEmpty();
        assertThat(obs920.referenceRange()).isEmpty();
        assertThat(obs920.abnormalFlag()).isEmpty();

        String err320Message = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||RSP^K11|FAKE-ERR-320|P|2.5.1",
                "MSA|AA|FAKE-QRY-320",
                "QAK|FAKE-QRY-320|OK|Z01",
                "PID|1||9999999911^^^ON^JHN^AB||FAKE-BLK320^FAKE-PT||19840101|F",
                "ORC|RE|FAKE-P320|FAKE-F320|FAKE-PGN-320",
                "OBR|1|FAKE-P320|FAKE-F320|TR10101-1^CBC^LN|||202612200900||||||||||||||||||F",
                "OBX|1|NM|2823-3^Potassium^LN|1|5.9|mmol/L|3.5-5.1|H|||F",
                "ZBX|1|1|Y|N");

        OlisNormalizedReport report320 = parser.parse(err320Message).reports().get(0);
        assertThat(report320.consentWarnings()).extracting(w -> w.code()).containsExactly("320");
        assertThat(report320.containsBlockedData()).isTrue();
        ObservationRecord obs320 = report320.testRequests().get(0).observations().get(0);
        assertThat(obs320.value()).isEqualTo(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        assertThat(obs320.units()).isEmpty();
        assertThat(obs320.referenceRange()).isEmpty();
        assertThat(obs320.abnormalFlag()).isEmpty();
    }

    @Test
    void shouldPreventStackOverflow_whenHl7ContainsCyclicZbxParentReferences() {
        String cyclicEr7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|FAKE-CYC-1|P|2.5.1",
                "PID|1||9999999912^^^ON^JHN^AB||FAKE-CYC^FAKE-PT||19840101|F",
                "ORC|RE|FAKE-PC|FAKE-FC|FAKE-PGN-CYC",
                "OBR|1|FAKE-PC|FAKE-FC|TR20010-5^Culture^LN|||202612200900||||||||||||||||||F",
                "OBX|1|ST|630-4^Organism A^LN|1|FAKE-ORG-A||||||F",
                "ZBX|1|1|N|N||2",
                "OBX|2|ST|18864-9^Susceptibility B^LN|2|Resistant||||||F",
                "ZBX|2|2|N|N||1");

        OlisNormalizedReport report = new OlisHl7v251ResponseParser().parseSingleReport(cyclicEr7);

        assertThat(report.testRequests()).hasSize(1);
        assertThat(report.testRequests().get(0).observations()).isNotEmpty();
    }

    @Test
    void shouldMapMultiServiceRequestObservationsAndPropagateOperationOutcome320_whenGranularExtensionOmitted() {
        String multiSrJson = """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "entry": [
                    {
                      "fullUrl": "urn:uuid:oo-320-only",
                      "resource": {
                        "resourceType": "OperationOutcome",
                        "issue": [
                          {
                            "severity": "warning",
                            "code": "suppressed",
                            "details": {
                              "coding": [{"code": "320"}],
                              "text": "Test request consent block 320"
                            }
                          }
                        ]
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:pt-multi",
                      "resource": {
                        "resourceType": "Patient",
                        "id": "pt-multi",
                        "identifier": [{"system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn", "value": "9999999913"}],
                        "name": [{"family": "FAKE-MULTI", "given": ["FAKE-PT"]}],
                        "birthDate": "1982-02-02",
                        "gender": "female"
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:sr-1",
                      "resource": {
                        "resourceType": "ServiceRequest",
                        "id": "sr-1",
                        "status": "completed",
                        "intent": "order",
                        "code": {"coding": [{"system": "https://fhir.infoway-inforoute.ca/CodeSystem/olistr", "code": "TR10001-1", "display": "Glucose Panel"}]},
                        "subject": {"reference": "Patient/pt-multi"}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:sr-2",
                      "resource": {
                        "resourceType": "ServiceRequest",
                        "id": "sr-2",
                        "status": "completed",
                        "intent": "order",
                        "code": {"coding": [{"system": "https://fhir.infoway-inforoute.ca/CodeSystem/olistr", "code": "TR10002-2", "display": "Electrolytes Panel"}]},
                        "subject": {"reference": "Patient/pt-multi"}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:obs-sr1",
                      "resource": {
                        "resourceType": "Observation",
                        "id": "obs-sr1",
                        "status": "final",
                        "basedOn": [{"reference": "ServiceRequest/sr-1"}],
                        "code": {"coding": [{"system": "http://loinc.org", "code": "14749-6", "display": "Glucose"}]},
                        "valueQuantity": {"value": 8.2, "unit": "mmol/L"},
                        "referenceRange": [{"text": "3.6 - 6.0"}],
                        "interpretation": [{"coding": [{"code": "H"}]}]
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:obs-sr2",
                      "resource": {
                        "resourceType": "Observation",
                        "id": "obs-sr2",
                        "status": "final",
                        "basedOn": [{"reference": "ServiceRequest/sr-2"}],
                        "code": {"coding": [{"system": "http://loinc.org", "code": "2823-3", "display": "Potassium"}]},
                        "valueQuantity": {"value": 6.5, "unit": "mmol/L"},
                        "referenceRange": [{"text": "3.5 - 5.1"}],
                        "interpretation": [{"coding": [{"code": "HH"}]}]
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:dr-multi",
                      "resource": {
                        "resourceType": "DiagnosticReport",
                        "id": "dr-multi",
                        "status": "final",
                        "subject": {"reference": "Patient/pt-multi"},
                        "basedOn": [{"reference": "ServiceRequest/sr-1"}, {"reference": "ServiceRequest/sr-2"}],
                        "result": [{"reference": "Observation/obs-sr1"}, {"reference": "Observation/obs-sr2"}]
                      }
                    }
                  ]
                }
                """;

        OlisFhirBundleParser.OlisFhirBundleParseResult parsed = new OlisFhirBundleParser().parseJson(multiSrJson);
        assertThat(parsed.reports()).hasSize(1);

        OlisNormalizedReport report = parsed.reports().get(0);
        assertThat(report.consentWarnings()).extracting(w -> w.code()).containsExactly("320");
        assertThat(report.containsBlockedData()).isFalse();
        assertThat(report.testRequests()).hasSize(2);
        assertThat(report.testRequests()).allMatch(request -> !request.testRequestBlocked());
        assertThat(report.testRequests().get(0).requestCode()).isEqualTo("TR10001-1");
        assertThat(report.testRequests().get(1).requestCode()).isEqualTo("TR10002-2");
        assertThat(report.testRequests().get(0).observations())
                .extracting(ObservationRecord::observationCode, ObservationRecord::value, ObservationRecord::units,
                        ObservationRecord::referenceRange, ObservationRecord::abnormalFlag, ObservationRecord::blocked)
                .containsExactly(tuple("14749-6", "8.2", "mmol/L", "3.6 - 6.0", "H", false));
        assertThat(report.testRequests().get(1).observations())
                .extracting(ObservationRecord::observationCode, ObservationRecord::value, ObservationRecord::units,
                        ObservationRecord::referenceRange, ObservationRecord::abnormalFlag, ObservationRecord::blocked)
                .containsExactly(tuple("2823-3", "6.5", "mmol/L", "3.5 - 5.1", "HH", false));
    }

    /**
     * A report in the layout Ontario Health publishes: every resource is contained in the report, only
     * the results name their test request, and OLIS marks two of the requests as restricted.
     */
    private static final String FAKE_CONTAINED_CULTURE_JSON = """
            {
              "resourceType": "Bundle",
              "type": "searchset",
              "entry": [
                {
                  "fullUrl": "https://olis.fake.invalid/fhir/DiagnosticReport/fake-culture",
                  "resource": {
                    "resourceType": "DiagnosticReport",
                    "contained": [
                      {"resourceType": "Patient", "id": "patient",
                       "identifier": [{"type": {"coding": [{"code": "JHN"}]}, "value": "9999999999"}],
                       "name": [{"family": "FAKE-PATIENT", "given": ["FAKE-GIVEN"]}]},
                      {"resourceType": "Organization", "id": "lab",
                       "identifier": [{"value": "9001"}], "name": "FAKE-REPORTING-LAB"},
                      {"resourceType": "Practitioner", "id": "orderer",
                       "identifier": [{"value": "900100"}],
                       "name": [{"family": "FAKE-ORDERING", "given": ["FAKE-DOC"]}]},
                      {"resourceType": "Practitioner", "id": "pathologist",
                       "identifier": [{"value": "900200"}],
                       "name": [{"family": "FAKE-PATHOLOGIST", "given": ["FAKE-LABDOC"]}]},
                      {"resourceType": "PractitionerRole", "id": "orderer-role",
                       "practitioner": {"reference": "#orderer"}},
                      {"resourceType": "ServiceRequest", "id": "culture",
                       "extension": [{"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block", "valueBoolean": true}],
                       "identifier": [{"type": {"coding": [{"code": "PLAC"}]}, "value": "FAKE-ORDER-1"}],
                       "requisition": {"value": "FAKE-REQUISITION"},
                       "status": "unknown", "intent": "order", "priority": "stat",
                       "code": {"coding": [{"code": "TR90001-1", "display": "FAKE Culture"}]},
                       "requester": {"reference": "#orderer-role"}},
                      {"resourceType": "ServiceRequest", "id": "panel-1",
                       "extension": [{"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-record-block", "valueBoolean": true}],
                       "identifier": [{"type": {"coding": [{"code": "PLAC"}]}, "value": "FAKE-ORDER-2"}],
                       "requisition": {"value": "FAKE-REQUISITION"},
                       "status": "unknown", "intent": "order", "priority": "routine",
                       "code": {"coding": [{"code": "TR90002-2", "display": "FAKE Sensitivity"}]},
                       "requester": {"reference": "#orderer-role"}},
                      {"resourceType": "ServiceRequest", "id": "panel-2",
                       "identifier": [{"type": {"coding": [{"code": "PLAC"}]}, "value": "FAKE-ORDER-3"}],
                       "requisition": {"value": "FAKE-REQUISITION"},
                       "status": "unknown", "intent": "order", "priority": "routine",
                       "code": {"coding": [{"code": "TR90002-2", "display": "FAKE Sensitivity"}]},
                       "requester": {"reference": "#orderer-role"}},
                      {"resourceType": "ServiceRequest", "id": "waiting",
                       "identifier": [{"type": {"coding": [{"code": "PLAC"}]}, "value": "FAKE-ORDER-4"}],
                       "requisition": {"value": "FAKE-REQUISITION"},
                       "status": "unknown",
                       "_status": {"extension": [{"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status", "valueCoding": {"code": "I"}}]},
                       "intent": "order", "priority": "routine",
                       "code": {"coding": [{"code": "TR90003-3", "display": "FAKE Fungal Culture"}]},
                       "requester": {"reference": "#orderer-role"}},
                      {"resourceType": "Observation", "id": "organism", "status": "final",
                       "basedOn": [{"reference": "#culture"}],
                       "code": {"coding": [{"code": "90001-1", "display": "FAKE Organism"}]},
                       "valueString": "FAKE-ORGANISM"},
                      {"resourceType": "Observation", "id": "drug-1", "status": "final",
                       "basedOn": [{"reference": "#panel-1"}],
                       "code": {"coding": [{"code": "90002-2", "display": "FAKE Antibiotic"}]},
                       "valueString": "RESISTANT"},
                      {"resourceType": "Observation", "id": "drug-2", "status": "final",
                       "basedOn": [{"reference": "#panel-2"}],
                       "code": {"coding": [{"code": "90002-2", "display": "FAKE Antibiotic"}]},
                       "valueString": "SUSCEPTIBLE"}
                    ],
                    "id": "fake-culture",
                    "identifier": [{"type": {"coding": [{"code": "ACSN"}]}, "value": "FAKE-ACCESSION"}],
                    "status": "final",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "11502-2", "display": "Laboratory Report"}]},
                    "subject": {"reference": "#patient"},
                    "issued": "2026-12-17T22:30:00-05:00",
                    "performer": [{"reference": "#lab"}],
                    "result": [{"reference": "#organism"}, {"reference": "#drug-1"}, {"reference": "#drug-2"}]
                  }
                }
              ]
            }
            """;

    @Test
    void shouldKeepEveryTestRequestAndTheOrderingDoctor_whenOnlyTheResultsNameTheirRequest() throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser()
                .parseJson(FAKE_CONTAINED_CULTURE_JSON).reports().get(0);

        assertThat(report.testRequests()).extracting(TestRequestRecord::requestName)
                .containsExactly("FAKE Culture", "FAKE Sensitivity", "FAKE Sensitivity", "FAKE Fungal Culture");
        assertThat(report.testRequests()).extracting(req -> req.observations().stream()
                        .map(ObservationRecord::value).toList())
                .containsExactly(List.of("FAKE-ORGANISM"), List.of("RESISTANT"), List.of("SUSCEPTIBLE"), List.of());
        assertThat(report.testRequests()).extracting(TestRequestRecord::resultStatus)
                .as("a request still waiting for results is not final").containsExactly("F", "F", "F", "I");
        assertThat(report.testRequests().get(0).priority()).isEqualTo("stat");
        assertThat(report.orderingProvider().formattedName()).isEqualTo("FAKE-DOC FAKE-ORDERING");
        assertThat(report.reportingLab().name()).isEqualTo("FAKE-REPORTING-LAB");
        assertThat(report.accessionNumber()).isEqualTo("FAKE-ACCESSION");

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(chart.getHeaders()).containsExactly("FAKE Culture", "FAKE Sensitivity", "FAKE Fungal Culture");
        assertThat(chart.getOBRCount()).isEqualTo(4);
        assertThat(chart.getOBXResult(1, 0)).isEqualTo("RESISTANT");
        assertThat(chart.getOBXResult(2, 0)).isEqualTo("SUSCEPTIBLE");
        assertThat(chart.getDocName()).isEqualTo("FAKE-DOC FAKE-ORDERING");
    }

    /** The systems are those of the identifier list in Ontario Health's guide. */
    @ParameterizedTest
    @CsvSource({
        "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn, 9999999944, ON",
        "https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id, 9999999944, BC",
        "https://fhir.infoway-inforoute.ca/NamingSystem/ca-nl-patient-healthcare-id, 999999994412, NL"
    })
    void shouldKeepTheProvinceOfTheHealthNumber_inTheStoredCopy(String system, String number, String province)
            throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(FAKE_CONTAINED_CULTURE_JSON.replace(
                "\"value\": \"9999999999\"",
                "\"system\": \"" + system + "\", \"value\": \"" + number + "\"")).reports().get(0);

        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(copy);

        assertThat(copy).contains("PID|1||" + number + "^^^" + province + "^JHN");
        assertThat(chart.getHealthNum()).isEqualTo(number);
        assertThat(chart.getHealthNumVersion()).isEmpty();
        assertThat(chart.getNormalizedReport().patient().hinProvince()).isEqualTo(province);
    }

    @ParameterizedTest
    @CsvSource({"'', ca-bc-patient-healthcare-id, BC", "HC, ca-bc-patient-healthcare-id, BC",
            "PHN, ca-bc-patient-healthcare-id, BC", "OHIP, ca-on-patient-hcn, ON"})
    void shouldReadTheIssuingProvince_whenTheRegisteredSystemNamesAHealthCard(String type, String system, String province) {
        String coding = type.isEmpty() ? "" : "\"type\": {\"coding\": [{\"code\": \"" + type + "\"}]}, ";
        String bundle = FAKE_CONTAINED_CULTURE_JSON.replace(
                "\"type\": {\"coding\": [{\"code\": \"JHN\"}]}",
                coding + "\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/" + system + "\"");

        var patient = new OlisFhirBundleParser().parseJson(bundle).reports().getFirst().patient();

        assertThat(patient.hin()).isEqualTo("9999999999");
        assertThat(patient.hinProvince()).isEqualTo(province);
    }

    @Test
    void shouldKeepTheIssuer_whenTheSameNumberAlsoHasABareIdentifier() {
        String bare = "{\"type\": {\"coding\": [{\"code\": \"JHN\"}]}, \"value\": \"9999999999\"}";
        String provincial = "{\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id\","
                + " \"value\": \"9999999999\"}";
        String formatted = bare.replace("9999999999", "9999-999-999");
        for (String identifiers : List.of(bare + "," + provincial, provincial + "," + bare,
                formatted + "," + provincial, provincial + "," + formatted)) {
            String bundle = FAKE_CONTAINED_CULTURE_JSON.replace(bare, identifiers);
            var patient = new OlisFhirBundleParser().parseJson(bundle).reports().getFirst().patient();

            assertThat(patient.hin()).isEqualTo("9999999999");
            assertThat(patient.hinProvince()).isEqualTo("BC");
        }
    }

    @Test
    void shouldReadAllTypeCodings_whenTheLaboratoryAlsoSuppliesALocalCode() {
        String bare = "{\"type\": {\"coding\": [{\"code\": \"JHN\"}]}, \"value\": \"9999999999\"}";
        String local = "{\"system\":\"https://lab.example/types\",\"code\":\"PHN\"}";
        String jhn = "{\"code\":\"JHN\"}";
        for (String types : List.of(local + "," + jhn, jhn + "," + local)) {
            String bc = "{\"system\":\"https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id\","
                    + "\"type\":{\"coding\":[" + types + "]}, \"value\":\"9999999999\"}";
            for (String ids : List.of(bare + "," + bc, bc + "," + bare)) {
                String bundle = FAKE_CONTAINED_CULTURE_JSON.replace(bare, ids);
                var patient = new OlisFhirBundleParser().parseJson(bundle).reports().getFirst().patient();
                assertThat(patient.hin()).isEqualTo("9999999999");
                assertThat(patient.hinProvince()).isEqualTo("BC");
            }
            String medicalRecord = bc.replace(jhn, "{\"code\":\"MR\"}");
            var record = new OlisFhirBundleParser().parseJson(FAKE_CONTAINED_CULTURE_JSON.replace(bare, medicalRecord))
                    .reports().getFirst().patient();
            assertThat(record.hin()).isEmpty();
            assertThat(record.mrn()).isEqualTo("9999999999");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "A", "AB"})
    void shouldRefuseAnAmbiguousCard_whenTwoRegisteredSystemsDisagree(String version) {
        String bare = "{\"type\": {\"coding\": [{\"code\": \"JHN\"}]}, \"value\": \"9999999999\"}";
        String on = "{\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn\","
                + " \"value\": \"9999999999" + version + "\"}";
        String bc = bare.replace("{\"type\"", "{\"system\": "
                + "\"https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id\", \"type\"");
        for (String identifiers : List.of(on + "," + bc, bc + "," + on)) {
            String bundle = FAKE_CONTAINED_CULTURE_JSON.replace(bare, identifiers);
            assertThatThrownBy(() -> new OlisFhirBundleParser().parseJson(bundle))
                    .isInstanceOfSatisfying(OlisParseException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo("OLIS_CARD_ISSUER_CONFLICT"));
        }
    }

    @Test
    void shouldKeepOnlyTheSelectedCardsDetails_whenOtherIdentifiersIntervene() {
        String bare = "{\"type\": {\"coding\": [{\"code\": \"JHN\"}]}, \"value\": \"9999999999\"}";
        String old = bare.replace("9999999999", "9999999974AB");
        String provincial = "{\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id\","
                + " \"value\": \"9999-999-999\"}";
        for (String identifiers : List.of(old + "," + provincial + "," + bare,
                provincial + "," + old + "," + bare, old + "," + bare + "," + provincial)) {
            String bundle = FAKE_CONTAINED_CULTURE_JSON.replace(bare, identifiers);
            var patient = new OlisFhirBundleParser().parseJson(bundle).reports().getFirst().patient();

            assertThat(patient.hin()).isEqualTo("9999999999");
            assertThat(patient.hinProvince()).isEqualTo("BC");
            assertThat(patient.hinVersion()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"MR", "MRN"})
    void shouldLeaveTheHealthNumberEmpty_whenTheIdentifierExplicitlyNamesAMedicalRecord(String type) {
        String bundle = FAKE_CONTAINED_CULTURE_JSON.replace("\"JHN\"", "\"" + type + "\"")
                .replace("\"value\": \"9999999999\"",
                        "\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/ca-bc-patient-healthcare-id\", "
                                + "\"value\": \"9999999999\"");

        var patient = new OlisFhirBundleParser().parseJson(bundle).reports().getFirst().patient();

        assertThat(patient.hin()).isEmpty();
        assertThat(patient.mrn()).isEqualTo("9999999999");
    }

    /** The profile puts the version code on the value of the identifier; some senders put it on the identifier. */
    @ParameterizedTest
    @ValueSource(strings = {
        "\"value\": \"9999999999\", \"_value\": {\"extension\": [%s]}",
        "\"value\": \"9999999999\", \"extension\": [%s]"
    })
    void shouldKeepTheVersionOfTheHealthNumber_forPublishedExtension(String identifier) throws Exception {
        String version = """
                {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ext-id-health-card-version-code",
                 "valueString": "HN"}""";
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(FAKE_CONTAINED_CULTURE_JSON.replace(
                "\"value\": \"9999999999\"",
                "\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn\", "
                        + identifier.formatted(version))).reports().get(0);

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));

        assertThat(report.patient().hinVersion()).isEqualTo("HN");
        assertThat(chart.getHealthNum()).isEqualTo("9999999999");
        assertThat(chart.getHealthNumVersion()).isEqualTo("HN");
    }

    @Test
    void shouldFileEachResultUnderItsOwnRequest_whenTheReportNamesOnlyOneRequest() {
        String oneNamed = FAKE_CONTAINED_CULTURE_JSON.replace("\"subject\": {",
                "\"basedOn\": [{\"reference\": \"#panel-2\"}], \"subject\": {");

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(oneNamed).reports().get(0);

        assertThat(report.testRequests()).extracting(req -> req.requestName() + "=" + req.observations().stream()
                        .map(ObservationRecord::value).toList())
                .containsExactlyInAnyOrder("FAKE Culture=[FAKE-ORGANISM]", "FAKE Sensitivity=[RESISTANT]",
                        "FAKE Sensitivity=[SUSCEPTIBLE]", "FAKE Fungal Culture=[]");
    }

    @Test
    void shouldNotGuessTheRequest_whenAResultNamesNoneOfSeveral() {
        String unlinked = FAKE_CONTAINED_CULTURE_JSON.replace("\"basedOn\": [{\"reference\": \"#panel-2\"}],", "");

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(unlinked).reports().get(0);

        assertThat(report.testRequests()).extracting(req -> req.requestName() + "=" + req.observations().stream()
                        .map(ObservationRecord::value).toList())
                .containsExactly("FAKE Culture=[FAKE-ORGANISM]", "FAKE Sensitivity=[RESISTANT]",
                        "FAKE Sensitivity=[]", "FAKE Fungal Culture=[]", "Laboratory Report=[SUSCEPTIBLE]");
    }

    @Test
    void shouldShowReleasedResultsAndSayTheyAreSensitive_whenOlisMarksTheRequestRestricted() throws Exception {
        OlisFhirBundleParser.OlisFhirBundleParseResult parsed =
                new OlisFhirBundleParser().parseJson(FAKE_CONTAINED_CULTURE_JSON);

        assertThat(parsed.consentDetection().blocked320()).isFalse();
        OlisNormalizedReport report = parsed.reports().get(0);
        assertThat(report.containsBlockedData()).isFalse();
        assertThat(report.testRequests()).noneMatch(TestRequestRecord::testRequestBlocked);
        assertThat(report.testRequests().get(0).observations().get(0).displayValue()).isEqualTo("FAKE-ORGANISM");
        assertThat(report.testRequests()).extracting(TestRequestRecord::sensitivityMarked)
                .containsExactly(true, true, false, false);
        assertThat(report.testRequests().get(0).displayNotes())
                .containsExactly(OlisNormalizedReport.CONSENT_BLOCK_MARK);
        assertThat(report.testRequests().get(2).displayNotes()).isEmpty();

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(chart.isTestResultBlocked(0, 0)).isTrue();
        assertThat(chart.isTestResultBlocked(2, 0)).isFalse();
        assertThat(chart.getOBXResult(0, 0)).isEqualTo("FAKE-ORGANISM");
        assertThat(chart.getOBRComment(0, 0)).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);
    }

    @Test
    void shouldTakeTheOrderingDoctorFromTheRequest_whenAPersonPerformedTheReport() {
        String performedByPerson = FAKE_CONTAINED_CULTURE_JSON.replace("\"performer\": [{\"reference\": \"#lab\"}]",
                "\"performer\": [{\"reference\": \"#lab\"}, {\"reference\": \"#pathologist\"}]");
        String noRequester = performedByPerson.replace("\"requester\": {\"reference\": \"#orderer-role\"}",
                "\"doNotPerform\": false");

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(performedByPerson).reports().get(0);
        assertThat(report.orderingProvider().identifier()).isEqualTo("900100");
        assertThat(report.reportingLab().name()).isEqualTo("FAKE-REPORTING-LAB");
        assertThat(new OlisFhirBundleParser().parseJson(noRequester).reports().get(0).orderingProvider())
                .as("nobody is named as the ordering doctor when the request names nobody").isNull();
    }

    @Test
    void shouldKeepTheStatusOfTheReport_whenItsRequestsHaveTheirOwn() throws Exception {
        assertThat(chartStatus("partial", "final", "I", "final")).isEqualTo("P [F, I]");
        assertThat(chartStatus("partial", "final", "O", "final")).isEqualTo("P [F, O]");
        assertThat(chartStatus("partial", "cancelled", "I", "")).isEqualTo("P [X, I]");
        assertThat(chartStatus("partial", "final", "final", "final")).isEqualTo("P [F, F]");
        assertThat(chartStatus("partial", "final", "I", "cancelled"))
                .as("the only result so far could not be obtained, the other request still waits").isEqualTo("P [F, I]");
        assertThat(chartStatus("partial", "partial", "final", "final")).isEqualTo("P [P, F]");
        assertThat(chartStatus("partial", "partial", "final", "corrected"))
                .as("a correction does not end the wait for the other results").isEqualTo("P [P, F]");
        assertThat(chartStatus("preliminary", "final", "O", "cancelled")).isEqualTo("P [F, O]");
        assertThat(chartStatus("registered", "cancelled", "I", "")).isEqualTo("I [X, I]");
        assertThat(chartStatus("corrected", "final", "final", "final")).isEqualTo("C [F, F]");
        assertThat(chartStatus("corrected", "final", "final", "entered-in-error"))
                .as("the correction withdrew the only result").isEqualTo("C [F, F]");
        assertThat(chartStatus("entered-in-error", "final", "final", "final")).isEqualTo("X [F, F]");
        assertThat(chartStatus("cancelled", "final", "final", "final")).isEqualTo("X [F, F]");
        assertThat(chartStatus("final", "final", "I", "final")).isEqualTo("F [F, I]");
        assertThat(chartStatus("final", "final", "final", "final")).isEqualTo("F [F, F]");
        assertThat(chartStatus("final", "final", "final", "cancelled"))
                .as("no result could be obtained, in a final report").isEqualTo("F [F, F]");
    }

    /**
     * The status the chart reads from the stored copy, then those of its two requests. The first request
     * has a result with the given status, or none when that is empty.
     */
    private static String chartStatus(String report, String first, String second, String result) throws Exception {
        String request = """
                {"resourceType": "ServiceRequest", "id": "%1$s", "status": "unknown",
                 "_status": {"extension": [{
                   "url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status",
                   "valueCoding": {"code": "%2$s"}}]},
                 "intent": "order", "code": {"coding": [{"code": "FAKE-%1$s", "display": "FAKE Test %1$s"}]}}
                """;
        String observation = result.isEmpty() ? "" : """
                , {"resourceType": "Observation", "id": "result", "status": "%s",
                 "basedOn": [{"reference": "#first"}],
                 "code": {"coding": [{"code": "90001-1", "display": "FAKE Result"}]}, "valueString": "FAKE-VALUE"}
                """.formatted(result);
        String bundle = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-status", "status": "%s",
                  "identifier": [{"value": "FAKE-STATUS-ACC"}],
                  "contained": [%s, %s %s],
                  "result": [%s]}}]}
                """.formatted(report, request.formatted("first", first), request.formatted("second", second),
                observation, result.isEmpty() ? "" : "{\"reference\": \"#result\"}");
        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(
                new OlisFhirBundleParser().parseJson(bundle).reports().get(0)));
        return chart.getOrderStatus() + " " + chart.getNormalizedReport().testRequests().stream()
                .map(TestRequestRecord::resultStatus).toList();
    }

    /** One contained request with the given results, with report notes, copied doctors and a coded reason. */
    private static String attachmentReport(String... observations) {
        StringBuilder contained = new StringBuilder();
        StringBuilder results = new StringBuilder();
        for (int i = 0; i < observations.length; i++) {
            contained.append(", {\"resourceType\": \"Observation\", \"id\": \"result-").append(i)
                    .append("\", \"basedOn\": [{\"reference\": \"#request\"}], \"code\": {\"coding\": [{\"code\": \"9000")
                    .append(i).append("-1\", \"display\": \"FAKE Result ").append(i).append("\"}]}, ")
                    .append(observations[i]).append("}");
            results.append(i == 0 ? "" : ", ").append("{\"reference\": \"#result-").append(i).append("\"}");
        }
        return """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "entry": [{"resource": {
                    "resourceType": "DiagnosticReport",
                    "id": "fake-attachment",
                    "extension": [
                      {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-note",
                       "extension": [
                         {"url": "source", "valueCodeableConcept": {"coding": [{"code": "L"}]}},
                         {"url": "annotation", "valueAnnotation": {"text": "FAKE specimen partly spilled\\\\.br\\\\FAKE repeat advised"}}]},
                      {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-note",
                       "extension": [{"url": "annotation", "valueAnnotation": {"text": "FAKE second report note"}}]}
                    ],
                    "contained": [
                      {"resourceType": "Practitioner", "id": "copied-1",
                       "identifier": [{"value": "900301"}],
                       "name": [{"family": "FAKE-COPIED", "given": ["FAKE-ONE"]}]},
                      {"resourceType": "Practitioner", "id": "copied-2",
                       "identifier": [{"value": "900302"}],
                       "name": [{"family": "FAKE-COPIED", "given": ["FAKE-TWO"]}]},
                      {"resourceType": "ServiceRequest", "id": "request",
                       "extension": [
                         {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-cc-list", "valueReference": {"reference": "#copied-1"}},
                         {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-cc-list", "valueReference": {"reference": "#copied-2"}},
                         {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-cc-list", "valueReference": {"reference": "#copied-1"}}
                       ],
                       "status": "unknown", "intent": "order",
                       "code": {"coding": [{"code": "TR90004-4", "display": "FAKE Pathology"}]},
                       "reasonCode": [{"coding": [{"code": "Z99.9", "display": "FAKE reason"}]}]}
                      %s
                    ],
                    "identifier": [{"value": "FAKE-ATTACHMENT-ACC"}],
                    "status": "final",
                    "code": {"coding": [{"code": "11502-2", "display": "Laboratory Report"}]},
                    "result": [%s]
                  }}]
                }
                """.formatted(contained, results);
    }

    private static String attachedResult(String url, String contentType, byte[] content) {
        return "\"status\": \"final\", \"extension\": [{\"url\": \"" + url + "\", \"valueAttachment\": {\"contentType\": \""
                + contentType + "\", \"data\": \"" + Base64.getEncoder().encodeToString(content) + "\"}}]";
    }

    private static byte[] fakePdf(String text) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(text));
        }
        return out.toByteArray();
    }

    private static String readablePdfText(byte[] pdf) throws Exception {
        StringBuilder text = new StringBuilder();
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(extractor.getTextFromPage(page)).append(' ');
            }
        }
        return text.toString().replaceAll("\\s+", " ");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://hl7.org/fhir/3.0/StructureDefinition/extension-Observation.value",
            "http://hl7.org/fhir/3.0/StructureDefinition/extension-Observation.value[x]"})
    void shouldKeepAnAttachedPdf_inTheChartAndThePrintedReport(String extensionUrl) throws Exception {
        byte[] attached = fakePdf("FAKE FINDINGS INSIDE");

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(attachmentReport(
                attachedResult(extensionUrl, "application/pdf", attached))).reports().get(0);

        ObservationRecord result = report.testRequests().get(0).observations().get(0);
        assertThat(result.valueType()).isEqualTo("ED");
        assertThat(result.value()).startsWith("^TEXT^PDF^Base64^");
        assertThat(result.observationNotes()).isEmpty();

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(chart.isOBXEmbeddedDocument(0, 0)).isTrue();
        EmbeddedLabDocumentLoader.Document opened = EmbeddedLabDocumentLoader.load(chart, 0, 0, 0);
        assertThat(opened.status()).isEqualTo(EmbeddedLabDocumentLoader.Status.PDF);
        assertThat(opened.bytes()).isEqualTo(attached);

        Instant printedAt = Instant.parse("2026-12-20T15:30:00Z");
        for (byte[] printed : List.of(new OlisLabPdfComposer().compose(report, printedAt),
                new OlisLabPdfComposer().composeFromHandler(chart, printedAt))) {
            assertThat(readablePdfText(printed)).contains("FAKE Pathology", "FAKE FINDINGS INSIDE", "appended");
        }
    }

    @Test
    void shouldKeepReportNotesReasonAndCopiedDoctors_forPublishedExtensions() throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(attachmentReport(
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"")).reports().get(0);

        assertThat(report.patient().patientNotes())
                .containsExactly("FAKE specimen partly spilled\nFAKE repeat advised", "FAKE second report note");
        assertThat(report.copiedToProviders()).extracting(PractitionerInfo::identifier)
                .containsExactly("900301", "900302");
        assertThat(report.testRequests().get(0).requestNotes()).containsExactly("Reason for test: Z99.9 FAKE reason");

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(chart.getNteForPID())
                .contains("FAKE specimen partly spilled<br />FAKE repeat advised", "FAKE second report note");
        assertThat(chart.getCCDocs()).contains("FAKE-ONE FAKE-COPIED", "FAKE-TWO FAKE-COPIED");
        assertThat(chart.getOBRComment(0, 0)).isEqualTo("Reason for test: Z99.9 FAKE reason");
        assertThat(readablePdfText(new OlisLabPdfComposer().compose(report, Instant.parse("2026-12-20T15:30:00Z"))))
                .contains("FAKE repeat advised", "FAKE second report note", "FAKE-ONE FAKE-COPIED", "Z99.9 FAKE reason");
    }

    @Test
    void shouldSayContentIsNotDisplayed_whenAResultHasNoReadableValue() throws Exception {
        String url = "http://hl7.org/fhir/3.0/StructureDefinition/extension-Observation.value";
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(attachmentReport(
                "\"status\": \"final\"",
                "\"status\": \"final\", \"valueSampledData\": {\"origin\": {\"value\": 0}, \"period\": 1, \"dimensions\": 1, \"data\": \"1 2\"}",
                attachedResult(url, "image/tiff", "FAKE-IMAGE".getBytes(StandardCharsets.US_ASCII)),
                "\"status\": \"final\", \"extension\": [{\"url\": \"" + url + "\", \"valueAttachment\": {\"contentType\": \"application/pdf\"}}]",
                "\"status\": \"final\", \"valueTime\": \"21:15:00\"",
                "\"status\": \"cancelled\"",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"")).reports().get(0);

        List<ObservationRecord> results = report.testRequests().get(0).observations();
        assertThat(results).extracting(ObservationRecord::value).element(4).isEqualTo("21:15:00");
        assertThat(results).extracting(ObservationRecord::valueType).element(2).isEqualTo("ED");

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        String printed = readablePdfText(new OlisLabPdfComposer().compose(report, Instant.parse("2026-12-20T15:30:00Z")));
        assertThat(printed.split("CONTENT NOT DISPLAYED", -1)).hasSize(5);
        for (int i = 0; i < results.size(); i++) {
            if (i < 4) {
                assertThat(results.get(i).observationNotes()).singleElement().asString()
                        .startsWith("CONTENT NOT DISPLAYED");
                assertThat(chart.getOBXComment(0, i, 0)).startsWith("CONTENT NOT DISPLAYED");
            } else {
                assertThat(results.get(i).observationNotes()).isEmpty();
            }
        }
    }

    /** Ontario Health uses the conclusion to say whether a COVID-19 result is positive or negative. */
    @Test
    void shouldShowTheConclusionOfTheReport_inTheChartAndThePrintedReport() throws Exception {
        OlisNormalizedReport report = reportWith("\"conclusion\": \"Positive\"",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"");

        assertThat(report.testRequests().get(0).requestNotes())
                .containsExactly("Conclusion of the report: Positive", "Reason for test: Z99.9 FAKE reason");
        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(chart.getOBRComment(0, 0)).isEqualTo("Conclusion of the report: Positive");
        assertThat(printed(report)).contains("Conclusion of the report: Positive");
        assertThat(report.contentFingerprint()).isNotEqualTo(reportWith("\"conclusion\": \"Negative\"",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"").contentFingerprint());
    }

    @Test
    void shouldShowTheDocumentOfTheWholeReport_inTheChart() throws Exception {
        byte[] attached = fakePdf("FAKE WHOLE REPORT");
        OlisNormalizedReport report = reportWith("\"presentedForm\": [{\"contentType\": \"application/pdf\", \"data\": \""
                        + Base64.getEncoder().encodeToString(attached) + "\"}, {\"contentType\": \"text/html\"}]",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"");

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));

        assertThat(chart.getHeaders()).containsExactly("FAKE Pathology", "Laboratory Report");
        assertThat(chart.getOBXResult(0, 0)).isEqualTo("FAKE-VALUE");
        assertThat(EmbeddedLabDocumentLoader.load(chart, 1, 0, 0).bytes()).isEqualTo(attached);
        assertThat(chart.getOBXComment(1, 1, 0)).startsWith("CONTENT NOT DISPLAYED");
    }

    /** The conclusion and the document of a report can repeat a result that OLIS masked. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldWithholdConclusionAndDocument_untilTheMaskedResultIsReleased(boolean released) {
        String json = withReportPart("\"conclusion\": \"FAKE-POSITIVE\", \"presentedForm\": [{\"title\": \"FAKE-FORM\"}]",
                attachmentReport("\"status\": \"final\", \"valueString\": \"FAKE-VALUE\", "
                        + "\"dataAbsentReason\": {\"coding\": [{\"code\": \"masked\"}]}"));

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(json, released).reports().get(0);

        assertThat(report.testRequests().get(0).requestNotes().contains("Conclusion of the report: FAKE-POSITIVE"))
                .isEqualTo(released);
        assertThat(report.testRequests()).hasSize(released ? 2 : 1);
    }

    @Test
    void shouldSayThatAResultIsMissing_whenOlisNamesItWithoutSendingIt() throws Exception {
        String json = attachmentReport(
                "\"status\": \"final\", \"hasMember\": [{\"reference\": \"#result-1\"}, {\"reference\": \"#not-sent\"}]",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"")
                .replace("{\"reference\": \"#result-1\"}]\n", "{\"reference\": \"#not-sent-either\"}]\n");
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(json).reports().get(0);

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));

        assertThat(chart.getOBRComment(0, 0)).startsWith("RESULT MISSING");
        assertThat(chart.getOBXComment(0, 0, 0)).startsWith("RESULT MISSING");
        assertThat(chart.getOBXResult(0, 1)).isEqualTo("FAKE-VALUE");
        assertThat(chart.getOBXCommentCount(0, 1)).isZero();
        assertThat(printed(report).split("RESULT MISSING", -1)).hasSize(3);
    }

    @Test
    void shouldShowEveryPart_whenAResultIsGivenInComponents() throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(attachmentReport("""
                "status": "final", "effectiveDateTime": "2026-12-18T07:00:13-05:00", "component": [
                  {"code": {"coding": [{"code": "90010-1", "display": "FAKE Systolic"}]},
                   "valueQuantity": {"value": 181, "unit": "mmHg"},
                   "interpretation": [{"coding": [{"code": "H"}]}], "referenceRange": [{"high": {"value": 140}}]},
                  {"code": {"coding": [{"code": "90011-1", "display": "FAKE Diastolic"}]},
                   "valueQuantity": {"value": 111, "unit": "mmHg"}}]""")).reports().get(0);

        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));

        String observed = OlisObservationTime.storedText("2026-12-18T07:00:13-05:00");
        assertThat(IntStream.range(0, chart.getOBXCount(0)).mapToObj(i -> String.join("|", chart.getOBXName(0, i),
                chart.getOBXResult(0, i), chart.getOBXUnits(0, i), chart.getOBXReferenceRange(0, i),
                chart.getOBXAbnormalFlag(0, i), chart.getOBXResultStatus(0, i), chart.getTimeStamp(0, i))))
                .containsExactly("FAKE Result 0|||||F|" + observed, "FAKE Systolic|181|mmHg|<=140|H|F|" + observed,
                        "FAKE Diastolic|111|mmHg|||F|" + observed);
        assertThat(chart.getOBXCommentCount(0, 0)).isZero();
        assertThat(printed(report)).contains("FAKE Systolic", "181", "FAKE Diastolic", "111");
    }

    @Test
    void shouldShowEveryReferenceRange_withTheGroupItAppliesTo() {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(attachmentReport("""
                "status": "final", "valueQuantity": {"value": 4.1}, "referenceRange": [
                  {"low": {"value": 3.5}, "high": {"value": 5.0},
                   "appliesTo": [{"coding": [{"code": "F", "display": "Female"}]}]},
                  {"text": "4.5 - 6.0", "appliesTo": [{"text": "Male"}]},
                  {"type": {"text": "Critical"}, "high": {"value": 9}},
                  {"appliesTo": [{"text": "Child"}]}]""",
                "\"status\": \"final\", \"valueQuantity\": {\"value\": 4.1}, \"referenceRange\": "
                        + "[{\"low\": {\"value\": 3.5}, \"appliesTo\": [{\"text\": \"Female\"}]}]")).reports().get(0);

        assertThat(report.testRequests().get(0).observations()).extracting(ObservationRecord::referenceRange)
                .containsExactly("Female: 3.5-5; Male: 4.5 - 6.0; Critical: <=9", ">=3.5");
    }

    private static OlisNormalizedReport reportWith(String reportPart, String... observations) {
        return new OlisFhirBundleParser().parseJson(withReportPart(reportPart, attachmentReport(observations)))
                .reports().get(0);
    }

    private static String withReportPart(String reportPart, String json) {
        return json.replace("\"id\": \"fake-attachment\",", "\"id\": \"fake-attachment\", " + reportPart + ",");
    }

    private static String printed(OlisNormalizedReport report) throws Exception {
        return readablePdfText(new OlisLabPdfComposer().compose(report, Instant.parse("2026-12-20T15:30:00Z")));
    }

    @Test
    void shouldNotMarkAPanelHeadingAsUnreadable_whenItsMembersCarryTheValues() {
        String panel = attachmentReport(
                "\"status\": \"final\", \"hasMember\": [{\"reference\": \"#result-1\"}]",
                "\"status\": \"final\", \"valueString\": \"FAKE-VALUE\"");

        ObservationRecord heading = new OlisFhirBundleParser().parseJson(panel).reports().get(0)
                .testRequests().get(0).observations().get(0);

        assertThat(heading.observationNotes()).isEmpty();
        assertThat(heading.childObservations()).extracting(ObservationRecord::value).containsExactly("FAKE-VALUE");
    }

    @Test
    void shouldOmitRawHl7MessageFromJsonAndRedactPhiInToString_forNormalizedReport() throws Exception {
        String rawEr7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|FAKE-JSON-1|P|2.5.1",
                "PID|1||9999999914^^^ON^JHN^AB||FAKE-SECRET-LAST^FAKE-SECRET-FIRST||19830303|F",
                "ORC|RE|FAKE-PJ|FAKE-FJ|FAKE-PGN-JSON",
                "OBR|1|FAKE-PJ|FAKE-FJ|TR10101-1^CBC^LN|||202612200900||||||||||||||||||F",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|FAKE-VAL-999|g/L|120-160|N|||F");

        OlisNormalizedReport report = new OlisHl7v251ResponseParser().parseSingleReport(rawEr7);
        assertThat(report.rawHl7Message()).contains("FAKE-SECRET-LAST");

        String serializedJson = new ObjectMapper().writeValueAsString(report);
        assertThat(serializedJson).doesNotContain("rawHl7Message");
        assertThat(serializedJson).doesNotContain("MSH|^~\\&");

        PatientSnapshot patient = report.patient();
        ObservationRecord obs = report.testRequests().get(0).observations().get(0);
        assertThat(report.toString())
                .doesNotContain("9999999914")
                .doesNotContain("FAKE-SECRET-LAST")
                .doesNotContain("FAKE-VAL-999")
                .doesNotContain("MSH|^~\\&");
        assertThat(patient.toString())
                .doesNotContain("9999999914")
                .doesNotContain("FAKE-SECRET-LAST")
                .doesNotContain("FAKE-SECRET-FIRST")
                .doesNotContain("1983-03-03");
        assertThat(obs.toString())
                .contains("718-7")
                .doesNotContain("FAKE-VAL-999");
    }

    private static final String UNKNOWN_ORGANISM =
            " (organism unknown: the report does not link this test to a named organism)";

    @Test
    void shouldNameOrganismOnEachSensitivityPanel_forPublishedHl7() throws Exception {
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(readFixture("hl7-published-two-organisms.hl7"));

        // The culture and its colony count share sub-id 2, and a second culture also has a result 630-4 / 2.
        assertPanelHeadings(page, 2);
        assertThat(page.getOBRName(1)).isEqualTo("Culture");
    }

    @Test
    void shouldNameOrganismOnEachSensitivityPanel_forFhirAndItsStoredCopy() throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser()
                .parseJson(readFixture("fhir-two-organisms.json")).reports().getFirst();
        String pdf = pdfText(new OlisLabPdfComposer().compose(report, null));
        assertThat(pdf)
                .contains(squeeze("Antibiotic Sensitivity - Staphylococcus aureus (organism) (TR10695-5)"))
                .contains(squeeze("Antibiotic Sensitivity - Escherichia coli (organism) (TR10695-5)"))
                .contains(squeeze("Antibiotic Sensitivity" + UNKNOWN_ORGANISM));

        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        assertThat(copy)
                .contains("|630-4&Bacteria identified in Urine by Culture&LN^1^Staphylococcus aureus (organism)|")
                .contains("|FAKE-CULT-A^FAKE-CULT-A-F\r");
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(copy);
        assertPanelHeadings(page, 1);
    }

    @Test
    void shouldNotNameOrganism_whenCultureIsWithheld() throws Exception {
        // A copy that an earlier build stored of a culture it took for blocked, opened under an override.
        String stored = new OlisFhirToHl7Converter().toHl7v251OruR01(new OlisFhirBundleParser()
                .parseJson(readFixture("fhir-two-organisms.json"), true).reports().getFirst())
                .replaceFirst("(OBR\\|1\\|[^\r]*\r)", "$1ZCO|1|Y|Y\r");
        OlisNormalizedReport overridden = new OlisHl7v251ResponseParser().parseSingleReport(stored);
        assertThat(overridden.testRequests().get(0).testRequestBlocked()).isTrue();
        assertThat(overridden.testRequests().get(1).heading()).contains("Staphylococcus aureus");
        ObjectNode masked = (ObjectNode) new ObjectMapper().readTree(readFixture("fhir-two-organisms.json"));
        for (JsonNode entry : masked.get("entry")) {
            if (entry.get("resource").path("id").asText().startsWith("org")) {
                ObjectNode organism = (ObjectNode) entry.get("resource");
                organism.remove("valueCodeableConcept");
                organism.putObject("dataAbsentReason").putArray("coding").addObject().put("code", "masked");
            }
        }

        for (OlisNormalizedReport withheld : List.of(overridden.withOverrideApplied(false),
                new OlisFhirBundleParser().parseJson(masked.toString(), false).reports().getFirst())) {
            String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(withheld);
            assertThat(copy).doesNotContain("Staphylococcus").doesNotContain("Escherichia");
            assertThat(new OlisHl7v251ResponseParser().parseSingleReport(copy).testRequests().get(1).heading())
                    .isEqualTo("Antibiotic Sensitivity - " + OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
            assertThat(pdfText(new OlisLabPdfComposer().compose(withheld, null)))
                    .contains("SUSCEPTIBLE").doesNotContain("Staphylococcus").doesNotContain("Escherichia");
        }
    }

    @ParameterizedTest
    @CsvSource({"unknown,Staphylococcus aureus (organism)", "masked,[BLOCKED - Patient Consent Required]"})
    void shouldFollowLinkToAnotherReport_withItsMaskedGroup(String absent, String organism) throws Exception {
        ObjectNode bundle = (ObjectNode) new ObjectMapper().readTree(readFixture("fhir-two-organisms.json"));
        ArrayNode entries = (ArrayNode) bundle.get("entry");
        ArrayNode results = (ArrayNode) entries.get(entries.size() - 1).get("resource").get("result");
        results.remove(0);
        results.remove(0);
        entries.addObject().set("resource", new ObjectMapper().readTree("""
                {"resourceType": "Observation", "id": "group", "status": "final", "code": {"text": "Culture"},
                 "dataAbsentReason": {"coding": [{"code": "%s"}]},
                 "hasMember": [{"reference": "Observation/org1"}, {"reference": "Observation/org2"}]}
                """.formatted(absent)));

        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(bundle.toString()).reports().getFirst();
        assertThat(report.testRequests().get(1).heading()).isEqualTo("Antibiotic Sensitivity - " + organism);
        // The culture is not in the copy, so the copy names the organism only when it may be shown.
        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        assertThat(new OlisHl7v251ResponseParser().parseSingleReport(copy).testRequests().get(1).heading())
                .isEqualTo("Antibiotic Sensitivity" + ("masked".equals(absent) ? UNKNOWN_ORGANISM : " - " + organism));
    }

    @Test
    void shouldSayOrganismIsUnknown_whenLinkLeadsToText() throws Exception {
        ObjectNode bundle = (ObjectNode) new ObjectMapper().readTree(readFixture("fhir-two-organisms.json"));
        for (JsonNode entry : bundle.get("entry")) {
            if ("org1".equals(entry.get("resource").path("id").asText())) {
                ObjectNode result = (ObjectNode) entry.get("resource");
                result.remove("valueCodeableConcept");
                result.put("valueString", "50-100 CFU/L FAKE growth");
            }
        }
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(bundle.toString()).reports().getFirst();
        assertThat(report.testRequests().get(1).heading()).isEqualTo("Antibiotic Sensitivity" + UNKNOWN_ORGANISM);
        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        assertThat(new OlisHl7v251ResponseParser().parseSingleReport(copy).testRequests().get(1).heading())
                .isEqualTo("Antibiotic Sensitivity" + UNKNOWN_ORGANISM);
    }

    @Test
    void shouldNameOrganism_whenTextSharesItsCodeAndSubId() throws Exception {
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(readFixture("hl7-published-two-organisms.hl7").replaceFirst("OBX\\|2\\|CE\\|",
                "OBX|9|TX|630-4^BACTERIA IDENTIFIED:PRID:PT:URINE:NOM:CULTURE^HL79902|2|Light growth||||||F\r$0"));

        assertThat(page.getOBXResult(0, 1)).isEqualTo("Light growth");
        assertPanelHeadings(page, 2);
    }

    @Test
    void shouldShowCommentMethodAndLaboratoryOrder_forPublishedHl7() throws Exception {
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(readFixture("hl7-published-comment-method-order.hl7"));

        assertCommentMethodAndLaboratoryOrder(page);
        assertCommentMethodAndLaboratoryOrder(pdfText(new OlisLabPdfComposer().composeFromHandler(page, null)));
        // What the page reads from the message itself has to follow the new order too.
        assertThat(List.of(page.getRequestDate(0), page.getRequestDate(1))).containsExactly("2026-12-16", "2026-12-17");
        for (int j = 0; j < page.getOBXCount(1); j++) {
            assertThat(page.getOBXSegment(1, j).encode()).contains("|" + page.getOBXResult(1, j) + "|");
        }
    }

    @Test
    void shouldShowCommentMethodAndLaboratoryOrder_forFhirAndItsStoredCopy() throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser()
                .parseJson(readFixture("fhir-comment-method-order.json")).reports().getFirst();
        assertCommentMethodAndLaboratoryOrder(pdfText(new OlisLabPdfComposer().compose(report, null)));

        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        assertThat(copy).contains("|&Urine^^^^&Catheter Urine|").contains("|&Cervix|");
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(copy);
        assertCommentMethodAndLaboratoryOrder(page);
        assertCommentMethodAndLaboratoryOrder(pdfText(new OlisLabPdfComposer().composeFromHandler(page, null)));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true"})
    void shouldKeepAntibioticsBelowTheirOrganism_whenResultsOfSeveralRequestsShareHeading(
            boolean cultureRequestInAnswer, boolean grouped) throws Exception {
        ObjectNode bundle = bundleWithResults(
                "cult K000 ESCHERICHIA", "sens1 K010 AMPICILLIN-S", "sens1 K020 CIPROFLOXACIN-R",
                "cult K030 STAPHYLOCOCCUS", "sens2 K010 AMPICILLIN-R", "sens2 K020 CIPROFLOXACIN-S");
        ArrayNode entries = (ArrayNode) bundle.get("entry");
        ObjectNode report = (ObjectNode) entries.get(0).get("resource");
        if (cultureRequestInAnswer) {
            report.putArray("basedOn").addObject().put("reference", "ServiceRequest/cult");
            entries.addObject().putObject("resource").put("resourceType", "ServiceRequest").put("id", "cult")
                    .putObject("code").put("text", "Culture");
        }
        if (grouped) {
            ObjectNode group = entries.addObject().putObject("resource").put("resourceType", "Observation")
                    .put("id", "group").put("status", "final");
            group.putObject("code").put("text", "Culture and Sensitivity");
            group.set("hasMember", report.get("result"));
            report.putArray("result").addObject().put("reference", "Observation/group");
        }

        assertResultOrder(bundle,
                "ESCHERICHIA", "AMPICILLIN-S", "CIPROFLOXACIN-R", "STAPHYLOCOCCUS", "AMPICILLIN-R", "CIPROFLOXACIN-S");
    }

    @Test
    void shouldSortResults_whenAllNameTheSameRequest() throws Exception {
        assertResultOrder(bundleWithResults("cult K020 SECOND", "cult K010 FIRST"), "FIRST", "SECOND");
        // Without the name of its request, a result cannot be placed among the others.
        assertResultOrder(bundleWithResults("cult K020 SECOND", "- K010 UNNAMED"), "SECOND", "UNNAMED");
        assertResultOrder(bundleWithResults("- K020 UNNAMED", "- K010 ALSO"), "UNNAMED", "ALSO");
    }

    /** Builds a report with one result for each "request sort-key value"; the requests are not in the answer. */
    private static ObjectNode bundleWithResults(String... results) {
        ObjectNode bundle = new ObjectMapper().createObjectNode().put("resourceType", "Bundle").put("type", "searchset");
        ArrayNode entries = bundle.putArray("entry");
        ObjectNode report = entries.addObject().putObject("resource")
                .put("resourceType", "DiagnosticReport").put("id", "dr").put("status", "final");
        report.putObject("code").put("text", "Laboratory Report");
        ArrayNode references = report.putArray("result");
        for (String result : results) {
            String[] parts = result.split(" ");
            String id = "o" + references.size();
            references.addObject().put("reference", "Observation/" + id);
            ObjectNode observation = entries.addObject().putObject("resource")
                    .put("resourceType", "Observation").put("id", id).put("status", "final").put("valueString", parts[2]);
            observation.putObject("code").put("text", "FAKE Test");
            observation.putArray("extension").addObject()
                    .put("url", "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-lab-ext-sort-key")
                    .put("valueString", parts[1]);
            if (!"-".equals(parts[0])) {
                observation.putArray("basedOn").addObject().put("reference", "ServiceRequest/" + parts[0]);
            }
        }
        return bundle;
    }

    /** Checks the PDF of the search result, and the lab page of the copy that CARLOS stores. */
    private static void assertResultOrder(ObjectNode bundle, String... values) throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson(bundle.toString()).reports().getFirst();
        assertThat(report.testRequests()).hasSize(1);
        assertThat(pdfText(new OlisLabPdfComposer().compose(report, null))).containsSubsequence(values);

        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        assertThat(IntStream.range(0, page.getOBXCount(0)).mapToObj(j -> page.getOBXResult(0, j))
                .filter(value -> !value.isBlank())).containsExactly(values);
    }

    private static void assertCommentMethodAndLaboratoryOrder(OlisHl7DisplayHandler page) {
        assertThat(page.getHeaders()).containsExactly("Chlamydia", "Urinalysis");
        assertThat(page.getOBRCommentCount(0)).isEqualTo(1);
        assertThat(page.getOBRComment(0, 0)).isEqualTo("Collector's comment: Patient may not have fasted for test");
        assertThat(page.getOBRCommentCount(1)).isZero();
        assertThat(page.getOBXCommentCount(0, 0)).isEqualTo(1);
        assertThat(page.getOBXComment(0, 0, 0)).isEqualTo("Method: PCR");
        // A result without a sort key keeps its place in the message.
        assertThat(IntStream.range(0, page.getOBXCount(1)).mapToObj(j -> page.getOBXResult(1, j)))
                .containsExactly("FIRST", "UNKEYED", "SECOND", "THIRD");
    }

    private static void assertCommentMethodAndLaboratoryOrder(String pdf) {
        assertThat(pdf).containsSubsequence(
                squeeze("Test Request: Chlamydia"), squeeze("Specimen: Cervix"),
                squeeze("Collector's comment: Patient may not have fasted for test"),
                "NEGATIVE", squeeze("Method: PCR"),
                squeeze("Test Request: Urinalysis"), squeeze("Specimen: Urine (Catheter Urine)"),
                "FIRST", "UNKEYED", "SECOND", "THIRD");
    }

    private static void assertPanelHeadings(OlisHl7DisplayHandler page, int firstPanel) throws Exception {
        List<String> headings = List.of(
                "Antibiotic Sensitivity - Staphylococcus aureus (organism)",
                "Antibiotic Sensitivity - Escherichia coli (organism)",
                "Antibiotic Sensitivity" + UNKNOWN_ORGANISM);
        assertThat(page.getHeaders()).containsAll(headings);
        List<String> results = List.of("SUSCEPTIBLE", "RESISTANT", "INTERMEDIATE");
        String pdf = pdfText(new OlisLabPdfComposer().composeFromHandler(page, null));
        for (int i = 0; i < headings.size(); i++) {
            assertThat(page.getOBRName(firstPanel + i)).isEqualTo(headings.get(i));
            assertThat(page.getObservationHeader(firstPanel + i, 0)).isEqualTo(headings.get(i));
            assertThat(page.getOBXResult(firstPanel + i, 0)).isEqualTo(results.get(i));
            assertThat(pdf).contains(squeeze("Test Request: " + headings.get(i)));
        }
    }

    private static String pdfText(byte[] pdf) throws IOException {
        StringBuilder text = new StringBuilder();
        try (PdfReader reader = new PdfReader(pdf)) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int number = 1; number <= reader.getNumberOfPages(); number++) {
                text.append(extractor.getTextFromPage(number));
            }
        }
        return squeeze(text.toString());
    }

    /** Table cells carry no reliable spacing in extracted PDF text, so compare it without white space. */
    private static String squeeze(String text) {
        return text.replaceAll("\\s+", "");
    }

    private static String readFixture(String name) throws IOException {
        try (InputStream in = OlisFhirAndHl7ParserUnitTest.class.getResourceAsStream("/olis/conformance/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
