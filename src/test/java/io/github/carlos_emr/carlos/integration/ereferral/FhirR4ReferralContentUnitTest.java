/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.time.LocalDateTime;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What an application reads about a referral that a partner sent to CARLOS. */
@Tag("unit")
@DisplayName("FHIR R4 ServiceRequest and Task: content of a received referral")
class FhirR4ReferralContentUnitTest {

    private static final String TASK_CODES = "https://ehealthontario.ca/fhir/CodeSystem/task-code";

    /** A message as in the examples of the Ontario guide: every reference points into the message. */
    private static final String MESSAGE = """
            {"resourceType": "Bundle", "type": "message", "entry": [
              {"fullUrl": "urn:uuid:FAKE-SR", "resource": {"resourceType": "ServiceRequest", "id": "fake-sr",
                "status": "active", "intent": "proposal", "priority": "urgent",
                "category": [{"coding": [{"system": "http://snomed.info/sct", "code": "103696004",
                              "display": "Patient referral to specialist"}]}],
                "code": {"text": "FAKE cardiology assessment"},
                "subject": {"reference": "urn:uuid:fake-patient", "display": "FAKE-Sent, FAKE-Name"},
                "authoredOn": "2026-01-05T10:15:00-05:00",
                "requester": {"reference": "urn:uuid:fake-role", "display": "Dr FAKE-Referrer"},
                "performer": [{"reference": "https://rms.example.test/fhir/HealthcareService/16770"},
                              {"reference": "PractitionerRole/unknown-here", "display": "Dr FAKE-Heart"}],
                "reasonCode": [{"text": "FAKE chest pain on exertion"}],
                "supportingInfo": [{"reference": "urn:uuid:fake-form", "display": "FAKE referral form"},
                                   {"reference": "Observation/77"}],
                "note": [{"authorReference": {"reference": "urn:uuid:fake-role", "display": "Dr FAKE-Referrer"},
                          "text": "FAKE please call first"}]}},
              {"fullUrl": "urn:uuid:fake-patient", "resource": {"resourceType": "Patient", "id": "fake-patient",
                "name": [{"family": "FAKE-Sent"}]}},
              {"fullUrl": "urn:uuid:fake-role", "resource": {"resourceType": "PractitionerRole", "id": "fake-role",
                "practitioner": {"reference": "urn:uuid:fake-doctor"},
                "organization": {"reference": "urn:uuid:fake-org", "display": "FAKE Referring Clinic"},
                "location": [{"reference": "urn:uuid:fake-place"}],
                "telecom": [{"system": "phone", "value": "555-0100"}]}},
              {"fullUrl": "urn:uuid:fake-doctor", "resource": {"resourceType": "Practitioner", "id": "fake-doctor",
                "identifier": [{"system": "http://infoway-inforoute.ca/fhir/NamingSystem/ca-on-license-physician",
                                "value": "FAKE-111", "assigner": {"reference": "Organization/9", "display": "FAKE College"}}],
                "name": [{"family": "FAKE-Referrer", "given": ["FAKE-Dora"]}], "birthDate": "1970-01-01"}},
              {"fullUrl": "urn:uuid:fake-org", "resource": {"resourceType": "Organization", "id": "fake-org",
                "name": "FAKE Referring Clinic"}}]}
            """;

    @Test
    @DisplayName("should return the category the partner sent")
    void shouldReturnTheCategory_ofTheMessage() {
        ServiceRequest given = FhirR4RestResourceMapper.toFhirServiceRequest(referral(MESSAGE));

        assertThat(given.getCategory()).singleElement().satisfies(category ->
                assertThat(category.getCodingFirstRep().getCode()).isEqualTo("103696004"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not a message", "{\"resourceType\": \"Bundle\", \"type\": \"message\"}"})
    @DisplayName("should leave the category out when no message says one")
    void shouldLeaveTheCategoryOut_withoutAMessageThatSaysOne(String stored) {
        ServiceRequest given = FhirR4RestResourceMapper.toFhirServiceRequest(referral(stored));

        assertThat(given.hasCategory()).isFalse();
        assertThat(given.getIdElement().getIdPart()).isEqualTo("fake-sr");
        assertThat(given.getSubject().getReference()).isEqualTo("Patient/7");
        assertThat(FhirR4RestResourceMapper.toFhirHealthcareService(null).hasCategory()).isFalse();
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource({"EREFERRAL, process-request", "ECONSULT, process-request-consult"})
    @DisplayName("should say in the Task, in the code system of the guide, which workflow it is")
    void shouldNameTheWorkflow_inTheTaskCode(String workflow, String code) {
        EReferralRequest referral = referral(MESSAGE);
        referral.setWorkflowKind(workflow);

        assertThat(FhirR4RestResourceMapper.toFhirTask(referral).getCode().getCoding()).singleElement()
                .satisfies(coding -> {
                    assertThat(coding.getSystem()).isEqualTo(TASK_CODES);
                    assertThat(coding.getCode()).isEqualTo(code);
                });
    }


    private static EReferralRequest referral(String message) {
        EReferralRequest r = new EReferralRequest();
        r.setId(11L);
        r.setFhirServiceRequestId("fake-sr");
        r.setDemographicNo(7);
        r.setProviderNo("999998");
        r.setPlacerIdentifier("FAKE-PLACER-1");
        r.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        r.setStatus("active");
        r.setTaskStatus("received");
        r.setRevoked(false);
        r.setCreatedAt(LocalDateTime.of(2026, 1, 9, 12, 0));
        r.setPayloadJson(message);
        return r;
    }
}
