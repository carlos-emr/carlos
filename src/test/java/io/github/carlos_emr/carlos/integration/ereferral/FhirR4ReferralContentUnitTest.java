/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import java.time.LocalDateTime;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.Task;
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

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    @DisplayName("should return the clinical content of the message with the date of the referral")
    void shouldReturnTheClinicalContent_ofTheMessage() {
        JsonNode given = json(referral(MESSAGE));

        assertThat(given.path("id").asText()).isEqualTo("fake-sr");
        assertThat(given.path("status").asText()).isEqualTo("active");
        assertThat(given.path("intent").asText()).isEqualTo("proposal");
        assertThat(given.path("priority").asText()).isEqualTo("urgent");
        assertThat(given.path("code").path("text").asText()).isEqualTo("FAKE cardiology assessment");
        assertThat(given.path("reasonCode").path(0).path("text").asText()).isEqualTo("FAKE chest pain on exertion");
        assertThat(given.path("authoredOn").asText()).isEqualTo("2026-01-05T10:15:00-05:00");
        assertThat(given.path("note").path(0).path("text").asText()).isEqualTo("FAKE please call first");
        assertThat(given.path("note").path(0).path("authorString").asText()).isEqualTo("Dr FAKE-Referrer");
        assertThat(given.path("identifier").path(0).path("value").asText()).isEqualTo("FAKE-PLACER-1");
    }

    @Test
    @DisplayName("should name the referring clinician as requester and never the CARLOS user who received it")
    void shouldNameTheReferringClinician_asTheRequester() {
        JsonNode given = json(referral(MESSAGE));

        assertThat(given.toString()).doesNotContain("999998");
        assertThat(given.path("requester").path("display").asText()).isEqualTo("Dr FAKE-Referrer");
        JsonNode role = contained(given, given.path("requester"));
        assertThat(role.path("resourceType").asText()).isEqualTo("PractitionerRole");
        assertThat(role.path("telecom").path(0).path("value").asText()).isEqualTo("555-0100");
        JsonNode doctor = contained(given, role.path("practitioner"));
        assertThat(doctor.path("name").path(0).path("family").asText()).isEqualTo("FAKE-Referrer");
        assertThat(doctor.path("identifier").path(0).path("value").asText()).isEqualTo("FAKE-111");
        assertThat(contained(given, role.path("organization")).path("name").asText())
                .isEqualTo("FAKE Referring Clinic");
    }

    @Test
    @DisplayName("should give no reference that only works on the server of the sender")
    void shouldGiveNoReference_thatPointsIntoTheMessage() {
        JsonNode given = json(referral(MESSAGE));

        assertThat(given.path("subject").path("reference").asText()).isEqualTo("Patient/7");
        // The whole address of the performer stays valid here, an id without a server does not.
        assertThat(given.path("performer").path(0).path("reference").asText())
                .isEqualTo("https://rms.example.test/fhir/HealthcareService/16770");
        assertThat(given.path("performer").path(1).has("reference")).isFalse();
        assertThat(given.path("performer").path(1).path("display").asText()).isEqualTo("Dr FAKE-Heart");
        assertThat(given.path("supportingInfo")).singleElement().satisfies(info -> {
            assertThat(info.has("reference")).isFalse();
            assertThat(info.path("display").asText()).isEqualTo("FAKE referral form");
        });
        assertThat(given.findValuesAsText("reference")).containsExactlyInAnyOrder("Patient/7",
                "https://rms.example.test/fhir/HealthcareService/16770",
                "#requester", "#requester-practitioner", "#requester-organization");
        assertThat(given.toString()).doesNotContain("urn:uuid", "Organization/9", "unknown-here", "Observation/77",
                "FAKE-Sent", "1970");
    }

    @Test
    @DisplayName("should name the patient of the chart when the patient asked for the referral")
    void shouldNameTheChartPatient_whenThePatientIsTheRequester() {
        JsonNode given = json(referral(MESSAGE.replace(
                "\"requester\": {\"reference\": \"urn:uuid:fake-role\"", "\"requester\": {\"reference\": \"urn:uuid:fake-patient\"")));

        assertThat(given.path("requester").path("reference").asText()).isEqualTo("Patient/7");
        assertThat(given.has("contained")).isFalse();
    }

    @Test
    @DisplayName("should keep a request not to do something recognisable as one")
    void shouldKeepTheModifier_ofARequestNotToPerform() {
        JsonNode given = json(referral(MESSAGE.replace(
                "\"priority\": \"urgent\"", """
                "priority": "urgent", "doNotPerform": true, "modifierExtension": [
                  {"url": "https://ehr.example.test/fake-condition", "valueString": "FAKE only if"}]""")));

        assertThat(given.path("doNotPerform").asBoolean()).isTrue();
        assertThat(given.path("modifierExtension").path(0).path("valueString").asText()).isEqualTo("FAKE only if");
    }

    @Test
    @DisplayName("should not go in circles when a role names itself as its practitioner")
    void shouldStop_whenAResourceRefersToItself() {
        JsonNode given = json(referral(MESSAGE.replace(
                "\"practitioner\": {\"reference\": \"urn:uuid:fake-doctor\"}",
                "\"practitioner\": {\"reference\": \"urn:uuid:fake-role\", \"display\": \"FAKE loop\"}")));

        assertThat(contained(given, given.path("requester")).path("practitioner").path("display").asText())
                .isEqualTo("FAKE loop");
    }

    @Test
    @DisplayName("should say neither who asked nor when, when the message is not known")
    void shouldNotGuessTheRequester_withoutAMessage() {
        JsonNode given = json(referral(null));

        assertThat(given.has("requester")).isFalse();
        assertThat(given.has("authoredOn")).isFalse();
        assertThat(given.path("intent").asText()).isEqualTo("order");
        assertThat(given.path("subject").path("reference").asText()).isEqualTo("Patient/7");
    }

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

    @Test
    @DisplayName("should name the referral of a Task where the guide has it, and where a search by focus finds it")
    void shouldNameTheReferral_inBasedOnAndFocus() {
        Task task = FhirR4RestResourceMapper.toFhirTask(referral(MESSAGE));

        assertThat(task.getBasedOn()).extracting(Reference::getReference).containsExactly("ServiceRequest/fake-sr");
        assertThat(task.getFocus().getReference()).isEqualTo("ServiceRequest/fake-sr");
    }

    /** Answers whose references name records of the sender, some under a number that is another record here. */
    private static final String FORM = """
            {"resourceType": "QuestionnaireResponse", "id": "fake-form",
              "contained": [{"resourceType": "Practitioner", "id": "nurse", "name": [{"family": "FAKE-Nurse"}]}],
              "identifier": {"value": "FAKE-FORM-1", "assigner": {"reference": "Organization/1", "display": "FAKE Clinic"}},
              "basedOn": [{"reference": "urn:uuid:FAKE-SR"}, {"reference": "ServiceRequest/fake-other"}],
              "partOf": [{"reference": "Procedure/3"}],
              "questionnaire": "https://eforms.example.test/Questionnaire/fake", "status": "completed",
              "subject": {"reference": "urn:uuid:FAKE-PATIENT", "display": "FAKE-Sent, FAKE-Name"},
              "encounter": {"reference": "Encounter/5"},
              "author": {"reference": "urn:uuid:fake-role", "display": "Dr FAKE-Referrer"},
              "source": {"reference": "#nurse"},
              "extension": [{"url": "https://ehr.example.test/fake", "valueReference": {"reference": "Location/1"}}],
              "item": [{"linkId": "q1", "text": "FAKE question", "answer": [{"valueString": "FAKE answer"}]},
                {"linkId": "q2", "answer": [{"valueReference": {"reference": "Practitioner/999998"}},
                  {"valueReference": {"reference": "https://rms.example.test/fhir/Observation/77"}},
                  {"valueReference": {"reference": "Patient/8", "identifier": {"value": "FAKE-ID-8"}}}]}]}
            """;

    @Test
    @DisplayName("should give no reference of a form that means another record here")
    void shouldGiveNoReferenceOfAForm_thatMeansAnotherRecordHere() {
        JsonNode given = form(FORM, referral(MESSAGE));

        assertThat(given.path("subject").path("reference").asText()).isEqualTo("Patient/7");
        assertThat(given.path("basedOn").path(0).path("reference").asText()).isEqualTo("ServiceRequest/fake-sr");
        assertThat(given.path("source").path("reference").asText()).isEqualTo("#nurse");
        assertThat(given.path("contained").path(0).path("name").path(0).path("family").asText()).isEqualTo("FAKE-Nurse");
        assertThat(given.findValuesAsText("reference")).containsExactlyInAnyOrder("Patient/7", "ServiceRequest/fake-sr",
                "#nurse", "https://rms.example.test/fhir/Observation/77");
        assertThat(given.path("author").path("display").asText()).isEqualTo("Dr FAKE-Referrer");
        assertThat(given.path("identifier").path("assigner").path("display").asText()).isEqualTo("FAKE Clinic");
        assertThat(given.path("item").path(0).path("answer").path(0).path("valueString").asText()).isEqualTo("FAKE answer");
    }

    @Test
    @DisplayName("should still show that a question was answered with a record of the sender")
    void shouldKeepAnAnswer_whoseRecordCannotBeNamed() {
        JsonNode answers = form(FORM, referral(MESSAGE)).path("item").path(1).path("answer");

        assertThat(answers).hasSize(3);
        assertThat(answers.path(0).path("valueReference").path("type").asText()).isEqualTo("Practitioner");
        assertThat(answers.path(2).path("valueReference").path("identifier").path("value").asText()).isEqualTo("FAKE-ID-8");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        // The message of the referral as it is now need not hold the patient, or can be a later one than the form.
        "Patient/fake-partner-record, Patient/fake-partner-record, Patient/7",
        "https://ehr.example.test/fhir/Patient/8, https://ehr.example.test/fhir/Patient/8, Patient/7",
        "Patient/fake-partner-record, Patient/8, ''",
        "Patient/fake-partner-record, urn:uuid:fake-earlier-message, ''",
        "Patient/fake-partner-record, https://emr.example.test/fhir/r4/Patient/7, https://emr.example.test/fhir/r4/Patient/7"
    })
    @DisplayName("should name the chart in a form only for the patient of the referral")
    void shouldNameTheChartInAForm_onlyForThePatientOfTheReferral(String ofReferral, String ofForm, String given) {
        String message = """
                {"resourceType": "Bundle", "type": "message", "entry": [{"resource": {"resourceType": "ServiceRequest",
                  "id": "fake-sr", "status": "active", "intent": "order", "subject": {"reference": "%s"}}}]}
                """.formatted(ofReferral);
        String form = """
                {"resourceType": "QuestionnaireResponse", "id": "fake-form", "status": "completed",
                  "subject": {"reference": "%s"}}
                """.formatted(ofForm);

        assertThat(form(form, referral(message)).path("subject").path("reference").asText()).isEqualTo(given);
        assertThat(form(form, referral(null)).path("subject").path("reference").asText())
                .as("without the message of the referral").isNotEqualTo("Patient/8").isNotEqualTo("Patient/7");
    }

    private static final String ONTARIO = "{'identifier': {'system': '" + EReferralEventCode.ONTARIO_HCN_SYSTEM + "', 'value': ";
    private static final String ONTARIO_1 = ONTARIO + "'9991112222'}}";
    private static final String ONTARIO_2 = ONTARIO + "'8882223333'}}";
    private static final String ONTARIO_3 = ONTARIO + "'7773334444'}}";

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        // An older referral that names nobody, or only a number, is in the chart of the first Patient of its message.
        "{} | Patient/fake-first | Patient/7",
        "{} | Patient/fake-second | ``",
        "{'identifier': {'system': 'urn:fake-number', 'value': 'FAKE-1'}} | Patient/fake-first | Patient/7",
        "{'identifier': {'system': 'urn:fake-number', 'value': 'FAKE-1'}} | Patient/fake-second | ``",
        "{'identifier': {'system': 'urn:fake-number', 'value': 'FAKE-2'}} | Patient/fake-first | ``",
        "{'identifier': {'system': 'urn:fake-number', 'value': 'FAKE-2'}} | Patient/fake-second | ``",
        "{'identifier': {'system': 'urn:fake-other', 'value': 'FAKE-1'}} | Patient/fake-first | ``",
        // With an Ontario number it is filed with the Patient who has it.
        ONTARIO_1 + " | Patient/fake-first | Patient/7",
        ONTARIO_1 + " | Patient/fake-second | ``",
        ONTARIO_2 + " | Patient/fake-first | ``",
        ONTARIO_2 + " | Patient/fake-second | Patient/7",
        ONTARIO_3 + " | Patient/fake-first | ``"
    })
    @DisplayName("should name the chart in a form also when the request gives no reference to its patient")
    void shouldNameTheChartInAForm_whenRequestDoesNotReferenceItsPatient(String subject, String ofForm, String given) {
        String message = """
                {"resourceType": "Bundle", "type": "message", "entry": [
                  {"resource": {"resourceType": "ServiceRequest", "id": "fake-sr", "subject": %s}},
                  {"resource": {"resourceType": "Patient", "id": "fake-first",
                    "identifier": [{"system": "urn:fake-number", "value": "FAKE-1"},
                      {"system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn", "value": "9991112222"}]}},
                  {"resource": {"resourceType": "Patient", "id": "fake-second",
                    "identifier": [{"system": "urn:fake-number", "value": "FAKE-2"},
                      {"system": "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn", "value": "8882223333"}]}}]}
                """.formatted(subject.replace('\'', '"'));
        String form = """
                {"resourceType": "QuestionnaireResponse", "id": "fake-form", "subject": {"reference": "%s"}}
                """.formatted(ofForm);

        assertThat(form(form, referral(message)).path("subject").path("reference").asText()).isEqualTo(given);
    }

    private static JsonNode form(String stored, EReferralRequest referral) {
        EReferralQuestionnaireResponse row = new EReferralQuestionnaireResponse();
        row.setFhirQrId("fake-form");
        row.setResponseJson(stored);
        JsonNode given = tree(FhirR4RestResourceMapper.toFhirQuestionnaireResponse(row, referral));
        assertThat(row.getResponseJson()).as("the stored form stays as it was sent").isEqualTo(stored);
        return given;
    }

    private static JsonNode json(EReferralRequest referral) {
        return tree(FhirR4RestResourceMapper.toFhirServiceRequest(referral));
    }

    private static JsonNode tree(Resource given) {
        String sent = EReferralMessageBundleBuilder.encode(given);
        try {
            return JSON.readTree(sent);
        } catch (JsonProcessingException notJson) {
            throw new AssertionError(notJson);
        }
    }

    private static JsonNode contained(JsonNode resource, JsonNode reference) {
        for (JsonNode candidate : resource.path("contained")) {
            if (reference.path("reference").asText().equals("#" + candidate.path("id").asText())) {
                return candidate;
            }
        }
        throw new AssertionError("not contained: " + reference);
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
