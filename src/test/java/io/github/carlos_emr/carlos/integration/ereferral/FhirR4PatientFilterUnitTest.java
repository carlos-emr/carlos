/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicIdentitySearch;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.OperationOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;

/**
 * Whose records a FHIR search returns. The application was launched on patient 1 and may also see
 * patient 2. A search that names patient 2 must never be answered with patient 1, and the answer
 * must say which criteria the server used (FHIR R4 search, 3.1.1.3, 3.1.1.4.4 and 3.1.1.6).
 */
@Tag("unit")
@DisplayName("FHIR R4 search: patient criterion and self link")
class FhirR4PatientFilterUnitTest {

    private static final String BASE = "https://emr.example.test/carlos/fhir/r4";

    private static final SmartAuthorizationService.SmartPrincipal USER_TOKEN = token("patient/*.rs user/*.rs", 1);
    private static final SmartAuthorizationService.SmartPrincipal PATIENT_TOKEN = token("patient/*.rs", 1);
    private static final SmartAuthorizationService.SmartPrincipal TOKEN_WITHOUT_PATIENT = token("user/*.rs", null);

    private final EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final List<String> audited = new ArrayList<>();
    private final Set<String> rights = new HashSet<>();
    private FhirR4RestService rest;

    @BeforeEach
    void setUp() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        grant("_demographic", true);
        grant("_con", true);
        grant("_edoc", true);
        // "_con" is the right to all patients; "no _con$2" takes it away for patient 2.
        Answer<Boolean> stored = call -> rights.contains(call.<String>getArgument(1))
                && !rights.contains("no " + call.getArgument(1) + "$" + call.getArgument(3));
        when(security.hasPrivilege(any(), any(), eq("r"), nullable(String.class))).thenAnswer(stored);
        when(security.hasPrivilegeReadOnly(any(), any(), eq("r"), any())).thenAnswer(stored);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), any(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> !Objects.equals(call.getArgument(1), 3));

        List<Demographic> patients = List.of(
                patient(1, "FAKE-Alpha", "FAKE-Ann", "9990000001"),
                patient(2, "FAKE-Beta", "FAKE-Bob", "9990000002"),
                patient(3, "FAKE-Closed", "FAKE-Cam", "9990000003"));
        patients.forEach(p -> when(demographicDao.getDemographicById(p.getDemographicNo())).thenReturn(p));
        when(demographicDao.searchByNormalizedHealthCard("9990000002")).thenReturn(List.of(patients.get(1)));
        when(demographicDao.searchByNormalizedHealthCard("9990000001")).thenReturn(List.of(patients.get(0)));
        when(demographicDao.searchByNormalizedHealthCard("9990000003")).thenReturn(List.of(patients.get(2)));
        when(demographicDao.getDemographics(any())).thenAnswer(call -> call.<List<Integer>>getArgument(0)
                .stream().map(demographicDao::getDemographicById).toList());
        when(demographicDao.findNumbersByIdentity(any())).thenAnswer(call -> {
            DemographicIdentitySearch wanted = call.getArgument(0);
            return patients.stream().filter(p -> wanted.among() == null || wanted.among().contains(p.getDemographicNo()))
                    .filter(p -> startsWithOne(p.getLastName(), wanted.lastNames()))
                    .filter(p -> startsWithOne(p.getFirstName(), wanted.firstNames()))
                    .map(Demographic::getDemographicNo).toList();
        });

        List<EReferralRequest> referrals = List.of(referral(11L, 1), referral(12L, 2), referral(13L, 3));
        referrals.forEach(r -> {
            when(requestDao.find(r.getId())).thenReturn(r);
            when(requestDao.findByFhirServiceRequestId(r.getFhirServiceRequestId())).thenReturn(Optional.of(r));
        });
        when(requestDao.searchActive(any(), anyInt(), anyInt())).thenAnswer(call ->
                (int) call.getArgument(1) > 0 ? List.of() : matching(referrals, call.getArgument(0)));
        when(requestDao.countActive(any())).thenAnswer(call ->
                (long) matching(referrals, call.getArgument(0)).size());

        EReferralCommunicationDao communicationDao = mock(EReferralCommunicationDao.class);
        EReferralQuestionnaireResponseDao responseDao = mock(EReferralQuestionnaireResponseDao.class);
        DocumentDao documentDao = mock(DocumentDao.class);
        CtlDocumentDao ctlDocumentDao = mock(CtlDocumentDao.class);
        for (EReferralRequest r : referrals) {
            int patient = r.getDemographicNo();
            EReferralCommunication message = new EReferralCommunication();
            message.setFhirCommunicationId("fake-comm-" + patient);
            message.setEreferralRequestId(r.getId());
            message.setMessageText("FAKE message");
            when(communicationDao.findByEReferralRequestId(r.getId())).thenReturn(List.of(message));
            when(communicationDao.findByFhirCommunicationId("fake-comm-" + patient)).thenReturn(Optional.of(message));

            EReferralQuestionnaireResponse answers = new EReferralQuestionnaireResponse();
            answers.setFhirQrId("fake-qr-" + patient);
            answers.setEreferralRequestId(r.getId());
            answers.setStatus("completed");
            answers.setResponseJson("{\"resourceType\":\"QuestionnaireResponse\",\"id\":\"fake-qr-" + patient
                    + "\",\"status\":\"completed\"}");
            when(responseDao.findByEReferralRequestId(r.getId())).thenReturn(List.of(answers));
            when(responseDao.findByFhirQrId("fake-qr-" + patient)).thenReturn(Optional.of(answers));

            Document document = new Document();
            document.setDocumentNo(500 + patient);
            document.setDocdesc("FAKE document");
            CtlDocument link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", patient, 500 + patient));
            when(documentDao.getDocument(String.valueOf(500 + patient))).thenReturn(document);
            when(documentDao.findActiveByDemographicId(eq(patient), org.mockito.ArgumentMatchers.isNull(), anyInt()))
                    .thenReturn(List.of(document));
            when(ctlDocumentDao.findDemographicLinksByDocumentNos(List.of(500 + patient))).thenReturn(List.of(link));
            when(ctlDocumentDao.findByDocumentNoAndModule(500 + patient, "demographic")).thenReturn(List.of(link));
        }

        ProviderDao providerDao = mock(ProviderDao.class);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        when(providerDao.getProvider("999998")).thenReturn(provider);

        SmartAuditLogDao auditDao = mock(SmartAuditLogDao.class);
        doAnswer(call -> {
            SmartAuditLog row = call.getArgument(0);
            assertThat(row.getCorrelationId()).startsWith("corr");
            audited.add(row.getDemographicNo() + " " + row.getOperation() + " " + row.getOutcome()
                    + (row.getErrorCategory() == null ? "" : " " + row.getErrorCategory()));
            return null;
        }).when(auditDao).persist(any());
        rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario), demographicDao, providerDao, documentDao,
                ctlDocumentDao, null, requestDao, communicationDao, responseDao, security,
                new SmartAuditService(auditDao, null));
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setPatientLabRoutingDao(mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        rest.setQueueDocumentLinkDao(mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ServiceRequest", "Task", "Appointment", "Communication", "QuestionnaireResponse",
            "DocumentReference"})
    @DisplayName("should answer 400 instead of the launch patient's records when a patient value cannot be read")
    void shouldRefuseThePatientValue_thatCannotBeRead(String type) {
        for (String value : List.of("FAKE-Beta", "Group/2", "Patient/2/_history/1", "1,2", "0", "Patient/",
                "https://other.example.test/fhir/r4/Patient/2", BASE + "/Practitioner/2", "9990000002")) {
            for (var token : List.of(USER_TOKEN, PATIENT_TOKEN, TOKEN_WITHOUT_PATIENT)) {
                assertRefused(400, token, type, Map.of("patient", value));
            }
            if (!"Appointment".equals(type)) {
                assertRefused(400, USER_TOKEN, type, Map.of("subject", value));
            }
        }
    }

    @ParameterizedTest(name = "{0}?{1}")
    @CsvSource({"ServiceRequest, patient:Patient, 2", "ServiceRequest, subject:Patient, 2",
            "ServiceRequest, subject:identifier, 9990000002", "ServiceRequest, patient.identifier, 9990000002",
            "ServiceRequest, status:not, active", "Task, patient:Patient, 2", "Task, _id:missing, false",
            "Patient, family:exact, FAKE-Beta", "Patient, identifier:of-type, 9990000002"})
    @DisplayName("should answer 400 for a modifier or a chain on a parameter that is supported without it")
    void shouldRefuseTheModifier_ofASupportedParameter(String type, String parameter, String value) {
        assertRefused(400, USER_TOKEN, type, Map.of(parameter, value));
    }

    @ParameterizedTest(name = "{0}?{1}={2}")
    @CsvSource({
            "Patient, _id, 2, 2",
            "Patient, identifier, 9990000002, 2",
            "ServiceRequest, patient, 2, fake-sr-2",
            "ServiceRequest, patient, Patient/2, fake-sr-2",
            "ServiceRequest, patient, https://emr.example.test/carlos/fhir/r4/Patient/2, fake-sr-2",
            "ServiceRequest, subject, Patient/2, fake-sr-2",
            "ServiceRequest, subject, https://emr.example.test/carlos/fhir/r4/Patient/2, fake-sr-2",
            "ServiceRequest, _id, fake-sr-2, fake-sr-2",
            "Task, patient, https://emr.example.test/carlos/fhir/r4/Patient/2, task-fake-sr-2",
            "Task, subject, Patient/2, task-fake-sr-2",
            "Task, _id, task-fake-sr-2, task-fake-sr-2",
            "Communication, subject, Patient/2, fake-comm-2",
            "Communication, _id, fake-comm-2, fake-comm-2",
            "QuestionnaireResponse, subject, Patient/2, fake-qr-2",
            "QuestionnaireResponse, _id, fake-qr-2, fake-qr-2",
            "DocumentReference, patient, 2, 502",
            "DocumentReference, _id, 502, 502",
            "PractitionerRole, _id, pr-999998, pr-999998"})
    @DisplayName("should return what the caller asks for and repeat only that criterion in the self link")
    void shouldReturnTheNamedRecord_withTheCriterionInTheLink(
            String type, String parameter, String value, String expectedId) {
        assertRefused(400, USER_TOKEN, type, Map.of(parameter, value, "x-added-by-a-proxy", "1"));
        Bundle found = search(USER_TOKEN, type, Map.of(parameter, value));

        assertThat(ids(found)).containsExactly(expectedId);
        assertThat(found.getTotal()).isEqualTo(1);
        assertThat(found.getEntryFirstRep().getSearch().getMode()).isEqualTo(Bundle.SearchEntryMode.MATCH);
        assertThat(selfLink(found)).isEqualTo(BASE + "/" + type + "?" + parameter + "="
                + java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8) + "&_count=20&_offset=0");
    }

    @ParameterizedTest(name = "{0}?_id={1}")
    @CsvSource({"Patient, 99999", "Patient, FAKE-Beta", "Patient, 02", "ServiceRequest, fake-sr-unknown",
            "Task, fake-sr-1", "Communication, fake-comm-unknown", "QuestionnaireResponse, fake-qr-unknown",
            "DocumentReference, 999", "PractitionerRole, 999998", "ServiceRequest, fake-sr-3",
            "Communication, fake-comm-3", "DocumentReference, 503"})
    @DisplayName("should find nothing for an id that does not exist or that the caller may not see")
    void shouldFindNothing_forAnIdWithoutAVisibleRecord(String type, String id) {
        Bundle found = search(USER_TOKEN, type, Map.of("_id", id));

        assertThat(found.getTotal()).isZero();
        assertThat(found.getEntry()).isEmpty();
    }

    @Test
    @DisplayName("should answer 400 for an id or an identifier that is not one")
    void shouldRefuseTheValue_thatIsNoId() {
        assertRefused(400, USER_TOKEN, "Patient", Map.of("_id", "Patient/2"));
        assertRefused(400, USER_TOKEN, "ServiceRequest", Map.of("_id", "fake-sr-1,Patient/2"));
        assertRefused(400, USER_TOKEN, "ServiceRequest", Map.of("identifier", "urn:fake|"));
        assertRefused(400, USER_TOKEN, "ServiceRequest", Map.of("status", " , "));
        assertRefused(400, USER_TOKEN, "Task", Map.of("focus", IntStream.rangeClosed(0, 100)
                .mapToObj(i -> "fake-sr-" + i).collect(Collectors.joining(","))));
    }

    @ParameterizedTest(name = "{0}?{1}={2}")
    @CsvSource(delimiter = ';', value = {
            "Patient; _id; 1,2; 1 2",
            "Patient; _id; 2,99999; 2",
            "Patient; identifier; 9990000001,9990000002; 1 2",
            "Patient; identifier; 9990-000-002; 2",
            "ServiceRequest; _id; fake-sr-1,fake-sr-2,fake-sr-3; fake-sr-1 fake-sr-2",
            "ServiceRequest; status; completed,active; fake-sr-1 fake-sr-2",
            "ServiceRequest; status; completed,on-hold; ''",
            "ServiceRequest; identifier; FAKE/A 1,FAKE\\,B; fake-sr-1 fake-sr-2",
            "ServiceRequest; identifier; FAKEA1,FAKE; ''",
            "Task; _id; task-fake-sr-1,task-fake-sr-2; task-fake-sr-1 task-fake-sr-2",
            "Task; status; rejected,accepted; task-fake-sr-1 task-fake-sr-2",
            "Task; code; process-request-consult,process-request; task-fake-sr-1 task-fake-sr-2",
            "Task; focus; ServiceRequest/fake-sr-1,fake-sr-2; task-fake-sr-1 task-fake-sr-2",
            "Appointment; _id; appt-11-fake-visit,appt-12-fake-visit; appt-11-fake-visit appt-12-fake-visit",
            "Appointment; _id; appt-11-fake-visit,appt-11-other; appt-11-fake-visit",
            "Appointment; based-on; fake-sr-1,ServiceRequest/fake-sr-2; appt-11-fake-visit appt-12-fake-visit",
            "Appointment; status; cancelled,booked; appt-11-fake-visit appt-12-fake-visit",
            "Communication; _id; fake-comm-1,fake-comm-2,fake-comm-3; fake-comm-1 fake-comm-2",
            "Communication; based-on; fake-sr-1,fake-sr-2; fake-comm-1 fake-comm-2",
            "QuestionnaireResponse; _id; fake-qr-1,fake-qr-2,fake-qr-1; fake-qr-1 fake-qr-2",
            "DocumentReference; _id; 501,502,503; 501 502",
            "Practitioner; _id; 999998,777; 999998",
            "PractitionerRole; practitioner; Practitioner/777,Practitioner/999998; pr-999998",
            "PractitionerRole; _id; pr-999998,777; pr-999998",
            "Organization; _id; other,org-carlos-clinic; org-carlos-clinic"})
    @DisplayName("should read a comma between two values as or")
    void shouldFindTheRecordsOfEachValue_inAList(String type, String parameter, String values, String expectedIds) {
        assertThat(String.join(" ", ids(search(TOKEN_WITHOUT_PATIENT, type, Map.of(parameter, values)))))
                .isEqualTo(expectedIds);
    }

    @ParameterizedTest(name = "{0}?{1}")
    @CsvSource({"ServiceRequest, requester, fake-sr-1", "Task, based-on, task-fake-sr-1", "Communication, sender, fake-comm-1",
            "QuestionnaireResponse, author, fake-qr-1", "DocumentReference, type, 501"})
    @DisplayName("should reject unknown parameters and report the launch patient for an unfiltered search")
    void shouldNameTheLaunchPatient_whenTheSearchNamesNone(String type, String unknown, String expectedId) {
        for (var token : List.of(USER_TOKEN, PATIENT_TOKEN)) {
            for (String value : List.of("FAKE-value", "")) {
                assertRefused(400, token, type, Map.of(unknown, value, "patient", ""));
                Bundle found = search(token, type, Map.of("patient", ""));

                assertThat(ids(found)).containsExactly(expectedId);
                assertThat(selfLink(found)).isEqualTo(BASE + "/" + type + "?patient=1&_count=20&_offset=0");
            }
        }
    }

    @Test
    @DisplayName("should say in the self link of a Patient search that only the launch patient was looked at")
    void shouldNameTheLaunchPatient_forAPatientSearchWithoutId() {
        assertRefused(400, USER_TOKEN, "Patient", Map.of("name", "FAKE-Beta"));
        Bundle byName = search(USER_TOKEN, "Patient", Map.of());
        assertThat(ids(byName)).containsExactly("1");
        assertThat(selfLink(byName)).isEqualTo(BASE + "/Patient?_id=1&_count=20&_offset=0");

        Bundle byGiven = search(PATIENT_TOKEN, "Patient", Map.of("given", "FAKE-Bob"));
        assertThat(byGiven.getEntry()).isEmpty();
        assertThat(selfLink(byGiven)).isEqualTo(BASE + "/Patient?_id=1&given=FAKE-Bob&_count=20&_offset=0");
    }

    @Test
    @DisplayName("should not limit a search to a patient when the token has none")
    void shouldNotNameAPatient_whenTheTokenHasNone() {
        Bundle found = search(TOKEN_WITHOUT_PATIENT, "ServiceRequest", Map.of("status", "active"));

        assertThat(ids(found)).containsExactly("fake-sr-1", "fake-sr-2");
        assertThat(selfLink(found)).isEqualTo(BASE + "/ServiceRequest?status=active&_count=20&_offset=0");
    }

    @Test
    @DisplayName("should state the criteria of a POST search in an outcome entry and keep them out of the URL")
    void shouldStateTheCriteriaInAnOutcome_forAPostSearch() {
        Bundle limited = post(USER_TOKEN, "ServiceRequest", Map.of("status", "active"));
        assertThat(ids(limited)).containsExactly("fake-sr-1");
        assertThat(limited.getTotal()).isEqualTo(1);
        assertThat(limited.getLink()).singleElement().satisfies(link ->
                assertThat(link.getUrl()).isEqualTo(BASE + "/ServiceRequest/_search"));
        assertThat(outcome(limited)).isEqualTo("Criteria used: patient, status. The search was limited to the "
                + "patient of the launch: patient=1.");

        Bundle named = post(USER_TOKEN, "Patient", Map.of("identifier", "9990000002", "given", "FAKE-Bob"));
        assertThat(ids(named)).containsExactly("2");
        assertThat(outcome(named)).isEqualTo("Criteria used: given, identifier.");

        assertThat(outcome(post(TOKEN_WITHOUT_PATIENT, "ServiceRequest", Map.of())))
                .isEqualTo("Criteria used: none.");
        assertThatThrownBy(() -> post(USER_TOKEN, "Task", Map.of("patient", "FAKE-Beta")))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex ->
                        assertThat(ex.getHttpStatus()).isEqualTo(400));
    }

    @Test
    @DisplayName("should keep a patient-scoped token to its own patient, however the other one is named")
    void shouldKeepToTheBoundPatient_forAPatientScopedToken() {
        assertThat(search(PATIENT_TOKEN, "Patient", Map.of("_id", "2")).getEntry()).isEmpty();
        assertRefused(403, PATIENT_TOKEN, "ServiceRequest", Map.of("patient", BASE + "/Patient/2"));
        assertRefused(403, PATIENT_TOKEN, "ServiceRequest", Map.of("patient", "1", "subject", "Patient/2"));
        assertThat(search(PATIENT_TOKEN, "Patient", Map.of("identifier", "9990000002")).getEntry()).isEmpty();
        for (var named : List.of(Map.entry("ServiceRequest", "fake-sr-2"), Map.entry("Task", "task-fake-sr-2"),
                Map.entry("Communication", "fake-comm-2"), Map.entry("QuestionnaireResponse", "fake-qr-2"),
                Map.entry("DocumentReference", "502"))) {
            assertThat(search(PATIENT_TOKEN, named.getKey(), Map.of("_id", named.getValue())).getEntry())
                    .as(named.getKey()).isEmpty();
        }
        assertThat(ids(search(PATIENT_TOKEN, "Patient", Map.of("_id", "1")))).containsExactly("1");
    }

    @Test
    @DisplayName("should refuse a named patient whose chart the clinician may not open")
    void shouldRefuseThePatient_withoutChartAccess() {
        assertThat(search(USER_TOKEN, "Patient", Map.of("_id", "3")).getEntry()).isEmpty();
        assertThat(search(USER_TOKEN, "Task", Map.of("subject", "Patient/3")).getEntry()).isEmpty();
    }

    @Test
    @DisplayName("should apply every criterion together")
    void shouldApplyEveryCriterion_whenSeveralAreGiven() {
        assertThat(search(USER_TOKEN, "ServiceRequest", Map.of("patient", "1", "subject", "Patient/2")).getEntry())
                .isEmpty();
        assertThat(search(USER_TOKEN, "ServiceRequest", Map.of("_id", "fake-sr-2", "patient", "1")).getEntry())
                .isEmpty();
        assertThat(search(USER_TOKEN, "ServiceRequest", Map.of("_id", "fake-sr-2", "status", "draft")).getEntry())
                .isEmpty();
        assertThat(search(USER_TOKEN, "Task", Map.of("_id", "task-fake-sr-2", "focus", "ServiceRequest/fake-sr-1"))
                .getEntry()).isEmpty();
        assertThat(search(USER_TOKEN, "Patient", Map.of("_id", "2", "family", "FAKE-Alpha")).getEntry()).isEmpty();
        assertThat(ids(search(USER_TOKEN, "Task",
                Map.of("focus", "ServiceRequest/fake-sr-2", "patient", "2", "status", "accepted"))))
                .containsExactly("task-fake-sr-2");
    }

    @Test
    @DisplayName("should refuse the documents to an application whose user may not open documents")
    void shouldRefuseDocuments_withoutTheDocumentRight() {
        grant("_edoc", false);

        for (var token : List.of(USER_TOKEN, PATIENT_TOKEN, TOKEN_WITHOUT_PATIENT)) {
            assertRefused(403, token, "DocumentReference", Map.of("patient", "1"));
            assertRefused(403, token, "DocumentReference", Map.of("_id", "501"));
            assertReadRefused(token, "DocumentReference", "501");
        }
        assertThat(ids(search(USER_TOKEN, "ServiceRequest", Map.of("patient", "2")))).containsExactly("fake-sr-2");
    }

    @ParameterizedTest(name = "{0}/{1}")
    @CsvSource({"ServiceRequest, fake-sr-1", "Task, task-fake-sr-1", "Appointment, appt-11-fake-visit",
            "Communication, fake-comm-1", "QuestionnaireResponse, fake-qr-1"})
    @DisplayName("should give referral data to a user who may open consultations or eReferrals, and to nobody else")
    void shouldGiveReferralData_byEitherConsultationRight(String type, String id) {
        for (String right : List.of("_con", "_ereferral")) {
            grant("_con", false);
            grant("_ereferral", false);
            grant(right, true);
            assertThat(ids(search(USER_TOKEN, type, Map.of("patient", "1")))).as(right).containsExactly(id);
            assertThat(rest.readResource(PATIENT_TOKEN, type, id, "corr").getIdElement().getIdPart()).isEqualTo(id);
        }

        grant("_con", false);
        grant("_ereferral", false);
        for (var token : List.of(USER_TOKEN, PATIENT_TOKEN, TOKEN_WITHOUT_PATIENT)) {
            assertRefused(403, token, type, Map.of("patient", "1"));
            assertRefused(403, token, type, Map.of("_id", id));
            assertReadRefused(token, type, id);
        }
        assertThat(ids(search(USER_TOKEN, "DocumentReference", Map.of("patient", "1")))).containsExactly("501");
        assertThat(ids(search(USER_TOKEN, "Patient", Map.of("_id", "1")))).containsExactly("1");
    }

    @ParameterizedTest(name = "{0} without {2}")
    @CsvSource({"ServiceRequest, fake-sr-#, _con", "ServiceRequest, fake-sr-#, _ereferral",
            "Task, task-fake-sr-#, _con", "Appointment, appt-1#-fake-visit, _con", "Communication, fake-comm-#, _con",
            "QuestionnaireResponse, fake-qr-#, _con", "DocumentReference, 50#, _edoc"})
    @DisplayName("should hold back the records of the one patient for whom the user's right was taken away")
    void shouldHoldBackTheRecords_ofAPatientWithoutTheRight(String type, String id, String right) {
        String ofFirst = id.replace('#', '1');
        String ofSecond = id.replace('#', '2');
        String read = " FHIR_READ_" + type.toUpperCase(Locale.ROOT);
        String search = " FHIR_SEARCH_" + type.toUpperCase(Locale.ROOT);
        grant("_con", "_con".equals(right));
        grant("_ereferral", "_ereferral".equals(right));
        rights.add("no " + right + "$2");

        assertReadRefused(USER_TOKEN, type, ofSecond);
        assertReadRefused(token("patient/*.rs", 2), type, ofSecond);
        String reason = "_edoc".equals(right) ? "EDOC_PATIENT_PRIVILEGE_DENIED" : "EREFERRAL_PRIVILEGE_DENIED";
        assertThat(takeAudited()).containsExactly("2" + read + " DENIED " + reason, "2" + read + " DENIED " + reason);
        assertThat(search(USER_TOKEN, type, Map.of("patient", "2")).getEntry()).isEmpty();
        assertThat(takeAudited()).containsExactly("2" + search + " DENIED " + reason);

        Bundle named = search(TOKEN_WITHOUT_PATIENT, type, Map.of("_id", ofSecond + "," + ofFirst));
        assertThat(ids(named)).containsExactly(ofFirst);
        assertThat(named.getTotal()).isEqualTo(1);
        assertThat(takeAudited())
                .containsExactlyInAnyOrder("1" + search + " SUCCESS", "2" + search + " DENIED " + reason);
        assertThat(ids(search(USER_TOKEN, "Patient", Map.of("_id", "2")))).as("the chart is open").containsExactly("2");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"ServiceRequest, fake-sr-1", "Task, task-fake-sr-1", "Appointment, appt-11-fake-visit"})
    @DisplayName("should neither show nor count such a patient in a search that names nobody")
    void shouldLeaveOutThePatient_whenTheSearchNamesNobody(String type, String expectedId) {
        rights.add("no _con$2");

        Bundle found = search(TOKEN_WITHOUT_PATIENT, type, Map.of());

        assertThat(ids(found)).containsExactly(expectedId);
        assertThat(found.getTotal()).isEqualTo(1);
    }

    @Test
    @DisplayName("should refuse backend scopes without a clinician")
    void shouldRefuseABackendService_withoutAUser() {
        grant("_con", false);
        grant("_edoc", false);
        var backend = backend();

        assertRefused(403, backend, "ServiceRequest", Map.of("patient", "2"));
        assertRefused(403, backend, "DocumentReference", Map.of("patient", "2"));
    }

    @Test
    @DisplayName("should reach the last patient of a clinic with more than ten thousand of them")
    void shouldGoOnToTheLastPatient_inALargeClinic() {
        doReturn(IntStream.rangeClosed(1, 10_130).boxed().toList()).when(demographicDao).findNumbersByIdentity(any());
        when(demographicDao.getDemographicById(anyInt()))
                .thenAnswer(call -> patient(call.getArgument(0), "FAKE-Many", "FAKE-Given", null));

        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        Bundle page = search(TOKEN_WITHOUT_PATIENT, "Patient", Map.of("family", "FAKE", "_count", "100", "_offset", "9950"));
        assertThat(page.getTotal()).isEqualTo(10_130);
        assertThat(page.getLink("next").getUrl()).endsWith("_offset=10050");

        Bundle last = search(TOKEN_WITHOUT_PATIENT, "Patient", Map.of("family", "FAKE", "_count", "100", "_offset", "10050"));
        assertThat(ids(last)).hasSize(80).startsWith("10051").endsWith("10130");
        assertThat(last.getLink("next")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"Patient, ''", "ServiceRequest, fake-sr-", "Task, task-fake-sr-", "Appointment, 'appt-1#-fake-visit'",
            "Communication, fake-comm-", "QuestionnaireResponse, fake-qr-", "DocumentReference, 50"})
    @DisplayName("should record a read, a search and a refusal under the patient whose record it was")
    void shouldRecordThePatient_whoseRecordWasAskedFor(String type, String idStart) {
        String ofSecond = idStart.contains("#") ? idStart.replace("#", "2") : idStart + "2";
        String ofClosed = idStart.contains("#") ? idStart.replace("#", "3") : idStart + "3";
        String read = " FHIR_READ_" + type.toUpperCase(Locale.ROOT);
        String search = " FHIR_SEARCH_" + type.toUpperCase(Locale.ROOT);

        rest.readResource(USER_TOKEN, type, ofSecond, "corr");
        assertThat(takeAudited()).containsExactly("2" + read + " SUCCESS");
        search(USER_TOKEN, type, Map.of("_id", ofSecond));
        assertThat(takeAudited()).containsExactly("2" + search + " SUCCESS");

        assertReadRefused(USER_TOKEN, type, ofClosed);
        assertThat(takeAudited()).as("locked chart").containsExactly("3" + read + " DENIED CHART_ACCESS_DENIED");
        assertReadRefused(PATIENT_TOKEN, type, ofSecond, "Patient".equals(type) ? 403 : 404);
        assertThat(takeAudited()).as("token of another patient").containsExactly("2" + read + " DENIED CROSS_PATIENT_ACCESS_DENIED");

        var withoutScope = token("user/Practitioner.rs", 1);
        assertReadRefused(withoutScope, type, ofSecond, 403);
        assertThat(takeAudited()).containsExactly("null" + read + " DENIED INSUFFICIENT_SCOPE");
        assertReadRefused(withoutScope, type, "unknown", 403);
        assertThat(takeAudited()).containsExactly("null" + read + " DENIED INSUFFICIENT_SCOPE");

        String patientParameter = "Patient".equals(type) ? "_id" : "patient";
        assertThat(search(USER_TOKEN, type, Map.of(patientParameter, "3")).getEntry()).isEmpty();
        assertThat(takeAudited()).containsExactly("3" + search + " DENIED CHART_ACCESS_DENIED");
        assertRefused(403, withoutScope, type, Map.of(patientParameter, "2"));
        assertThat(takeAudited()).containsExactly("null" + search + " DENIED INSUFFICIENT_SCOPE");
    }

    @Test
    @DisplayName("should record a refusal for lack of the user's own right")
    void shouldRecordTheRefusal_ofAUserWithoutTheRight() {
        grant("_con", false);

        assertReadRefused(USER_TOKEN, "ServiceRequest", "fake-sr-2");
        assertRefused(403, USER_TOKEN, "ServiceRequest", Map.of("patient", "2"));

        assertThat(takeAudited()).containsExactly(
                "2 FHIR_READ_SERVICEREQUEST DENIED EREFERRAL_PRIVILEGE_DENIED",
                "null FHIR_SEARCH_SERVICEREQUEST DENIED EREFERRAL_PRIVILEGE_DENIED");
    }

    @ParameterizedTest(name = "{0}?{1}={2}")
    @CsvSource(delimiter = ';', value = {
            "Patient; _id; 1,2; 1 SUCCESS, 2 SUCCESS",
            "Patient; identifier; 9990000001,9990000003; 1 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "Patient; identifier; 9990009999; null SUCCESS",
            "ServiceRequest; _id; fake-sr-1,fake-sr-2,fake-sr-3; 1 SUCCESS, 2 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "ServiceRequest; status; active; 1 SUCCESS, 2 SUCCESS",
            "ServiceRequest; patient; 2; 2 SUCCESS",
            "ServiceRequest; status; completed; null SUCCESS",
            "Task; focus; fake-sr-3; 3 DENIED CHART_ACCESS_DENIED",
            "Appointment; _id; appt-13-fake-visit,appt-12-fake-visit; 2 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "Communication; _id; fake-comm-3; 3 DENIED CHART_ACCESS_DENIED",
            "Communication; based-on; fake-sr-3,fake-sr-1; 1 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "QuestionnaireResponse; _id; fake-qr-3,fake-qr-2; 2 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "DocumentReference; _id; 501,503; 1 SUCCESS, 3 DENIED CHART_ACCESS_DENIED",
            "Practitioner; _id; 999998; null SUCCESS"})
    @DisplayName("should record each patient of a search once, and those whose named record was held back")
    void shouldRecordEachPatient_ofASearch(String type, String parameter, String values, String expected) {
        search(TOKEN_WITHOUT_PATIENT, type, Map.of(parameter, values));

        assertThat(takeAudited().stream()
                .map(row -> row.replace(" FHIR_SEARCH_" + type.toUpperCase(Locale.ROOT), "")))
                .containsExactlyInAnyOrder(expected.split(", "));
    }

    @Test
    @DisplayName("should record the patient that was asked for when nothing was found")
    void shouldRecordThePatientAskedFor_whenNothingIsFound() {
        search(USER_TOKEN, "ServiceRequest", Map.of("patient", "Patient/2", "status", "completed"));
        search(USER_TOKEN, "ServiceRequest", Map.of("status", "completed"));
        search(PATIENT_TOKEN, "ServiceRequest", Map.of("_id", "fake-sr-2"));

        assertThat(takeAudited()).containsExactly(
                "2 FHIR_SEARCH_SERVICEREQUEST SUCCESS",
                "1 FHIR_SEARCH_SERVICEREQUEST SUCCESS",
                "2 FHIR_SEARCH_SERVICEREQUEST DENIED CROSS_PATIENT_ACCESS_DENIED");
    }

    private List<String> takeAudited() {
        List<String> rows = List.copyOf(audited);
        audited.clear();
        return rows;
    }

    private static SmartAuthorizationService.SmartPrincipal backend() {
        return new SmartAuthorizationService.SmartPrincipal(
                "g-backend", "backend-app", null, null, null, null, null, "system/*.rs", null, "BACKEND_SERVICES");
    }

    private void grant(String securityObject, boolean allowed) {
        if (allowed) {
            rights.add(securityObject);
        } else {
            rights.remove(securityObject);
        }
    }

    private void assertReadRefused(SmartAuthorizationService.SmartPrincipal token, String type, String id) {
        assertReadRefused(token, type, id, 404);
    }

    private void assertReadRefused(SmartAuthorizationService.SmartPrincipal token, String type, String id, int status) {
        assertThatThrownBy(() -> rest.readResource(token, type, id, "corr"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        refusal -> assertThat(refusal.getHttpStatus()).isEqualTo(status));
    }

    @ParameterizedTest(name = "Task?code={0}")
    @CsvSource({
            "process-request, task-fake-sr-1 task-fake-sr-2",
            "https://ehealthontario.ca/fhir/CodeSystem/task-code|process-request, task-fake-sr-1 task-fake-sr-2",
            "process-request-consult, ''",
            "https://ehealthontario.ca/fhir/CodeSystem/task-code|process-request-consult, ''",
            "https://other.example.test/codes|process-request, ''",
            "|process-request, ''",
            "EREFERRAL, ''"})
    @DisplayName("should find a Task by the code it is returned with")
    void shouldFindATask_byItsReturnedCode(String code, String expectedIds) {
        assertThat(String.join(" ", ids(search(TOKEN_WITHOUT_PATIENT, "Task", Map.of("code", code)))))
                .isEqualTo(expectedIds);
        assertThat(search(USER_TOKEN, "Task", Map.of("_id", "task-fake-sr-2", "code", code)).getTotal())
                .isEqualTo(expectedIds.isEmpty() ? 0 : 1);
    }

    private Bundle search(SmartAuthorizationService.SmartPrincipal token, String type, Map<String, String> params) {
        return rest.searchResources(token, type, params, BASE, "corr-filter");
    }

    private Bundle post(SmartAuthorizationService.SmartPrincipal token, String type, Map<String, String> params) {
        return rest.searchResources(token, type, params, BASE, "corr-filter", true);
    }

    private void assertRefused(
            int status, SmartAuthorizationService.SmartPrincipal token, String type, Map<String, String> params) {
        assertThatThrownBy(() -> search(token, type, params))
                .as("%s %s", type, params)
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> {
                    assertThat(ex.getHttpStatus()).isEqualTo(status);
                    // The value may identify a patient, so the message must not repeat it.
                    assertThat(ex.getMessage()).doesNotContain("FAKE", "999000", "example.test");
                });
    }

    private static String selfLink(Bundle bundle) {
        return bundle.getLink("self").getUrl();
    }

    private static List<String> ids(Bundle bundle) {
        return bundle.getEntry().stream()
                .filter(entry -> !(entry.getResource() instanceof OperationOutcome))
                .map(entry -> entry.getResource().getIdElement().getIdPart())
                .toList();
    }

    private static String outcome(Bundle bundle) {
        return bundle.getEntry().stream()
                .filter(entry -> entry.getSearch().getMode() == Bundle.SearchEntryMode.OUTCOME)
                .map(entry -> ((OperationOutcome) entry.getResource()).getIssueFirstRep())
                .peek(issue -> assertThat(issue.getSeverity()).isEqualTo(OperationOutcome.IssueSeverity.INFORMATION))
                .map(OperationOutcome.OperationOutcomeIssueComponent::getDiagnostics)
                .reduce((a, b) -> a + " | " + b).orElse(null);
    }

    private static List<EReferralRequest> matching(List<EReferralRequest> rows, EReferralRequestCriteria wanted) {
        return rows.stream().filter(wanted::matches).toList();
    }

    private static boolean startsWithOne(String name, List<String> beginnings) {
        return beginnings.isEmpty() || beginnings.stream().anyMatch(name::startsWith);
    }

    private static EReferralRequest referral(long id, int patient) {
        EReferralRequest r = new EReferralRequest();
        r.setId(id);
        r.setFhirServiceRequestId("fake-sr-" + patient);
        r.setDemographicNo(patient);
        r.setPlacerIdentifier(patient == 1 ? "FAKE/A 1" : "FAKE,B");
        r.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        r.setStatus("active");
        r.setTaskStatus("accepted");
        r.setRevoked(false);
        r.setAppointmentsJson("[{\"id\":\"fake-visit\",\"status\":\"booked\"}]");
        return r;
    }

    private static Demographic patient(int number, String family, String given, String healthNumber) {
        Demographic d = new Demographic();
        d.setDemographicNo(number);
        d.setLastName(family);
        d.setFirstName(given);
        d.setHcType("ON");
        d.setHin(healthNumber);
        return d;
    }

    private static SmartAuthorizationService.SmartPrincipal token(String scopes, Integer patient) {
        return new SmartAuthorizationService.SmartPrincipal(
                "g-filter", "smart-app", "999998", 1, patient, null, null, scopes, null, "NATIVE_MFA");
    }
}
