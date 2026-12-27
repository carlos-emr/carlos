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
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.SchemaBaseValidator;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Which appointments a connected application gets: those partners reported, as reported, and no others. */
@Tag("unit")
@DisplayName("FHIR R4 Appointment read and search")
@ExtendWith(MockInvocationReleaseExtension.class)
class FhirR4AppointmentUnitTest {

    private static final String BASE = "https://emr.example.test/carlos/fhir/r4";

    private static final SmartAuthorizationService.SmartPrincipal USER_TOKEN = token("patient/*.rs user/*.rs", 1);
    private static final SmartAuthorizationService.SmartPrincipal PATIENT_TOKEN = token("patient/*.rs", 1);
    private static final SmartAuthorizationService.SmartPrincipal TOKEN_WITHOUT_PATIENT = token("user/*.rs", null);

    /** The form in which the message service stores what a partner reported. */
    private static final String TWO_VISITS = """
            [{"id":"fake-visit","status":"booked","start":"2027-01-11T14:30:00Z","end":"2027-01-11T15:00:00Z",
              "description":"FAKE first visit","place":"FAKE Clinic, 1 Fake Street","instructions":"FAKE bring your list",
              "comment":"FAKE comment"},
             {"id":"fake-visit-2","status":"cancelled","start":null,"end":null,"description":null,"place":null,
              "instructions":null,"comment":null}]""";
    private static final String ONE_VISIT = """
            [{"id":"fake-visit","status":"booked","start":"2027-02-01T14:30:00Z","end":"2027-02-01T15:00:00Z",
              "description":null,"place":null,"instructions":null,"comment":null}]""";

    private final EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
    private FhirR4RestService rest;

    @BeforeEach
    void setUp() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), any(String.class))).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> !Objects.equals(call.getArgument(1), 3));

        // Two partners may give the same id to different appointments.
        List<EReferralRequest> referrals = List.of(
                referral(11L, 1, "active", "accepted", TWO_VISITS), referral(12L, 2, "active", "accepted", ONE_VISIT),
                referral(13L, 3, "active", "accepted", ONE_VISIT), referral(14L, 1, "active", "rejected", null),
                referral(15L, 1, "booked", "accepted", "[]"));
        referrals.forEach(r -> {
            when(requestDao.find(r.getId())).thenReturn(r);
            when(requestDao.findByFhirServiceRequestId(r.getFhirServiceRequestId())).thenReturn(Optional.of(r));
        });
        when(requestDao.searchActive(any(), anyInt(), anyInt())).thenAnswer(call ->
                referrals.stream()
                        .filter(call.<EReferralRequestCriteria>getArgument(0)::matches)
                        .skip((int) call.getArgument(1)).limit((int) call.getArgument(2)).toList());
        rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario), ReferralTestPolicy.charts(), null, null, requestDao, null, null,
                security, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
    }

    @Test
    @DisplayName("should return exactly the stored appointments of the patient and none for a declined referral")
    void shouldReturnExactlyTheStoredAppointments_forThePatient() {
        for (var token : List.of(USER_TOKEN, PATIENT_TOKEN)) {
            assertThat(ids(search(token, Map.of("patient", "1"))))
                    .containsExactly("appt-11-fake-visit", "appt-11-fake-visit-2");
        }
        assertThat(ids(search(USER_TOKEN, Map.of("patient", "2")))).containsExactly("appt-12-fake-visit");
        assertThat(search(USER_TOKEN, Map.of("based-on", "ServiceRequest/fake-sr-14")).getEntry()).isEmpty();
        assertThat(search(USER_TOKEN, Map.of("based-on", "ServiceRequest/fake-sr-15")).getEntry()).isEmpty();
    }

    @Test
    @DisplayName("should give status, time, place and texts as reported and say that the attendance is not known")
    void shouldGiveTheAppointment_asThePartnerReportedIt() {
        Appointment booked = (Appointment) rest.readResource(USER_TOKEN, "Appointment", "appt-11-fake-visit", "corr");

        assertThat(booked.getStatus()).isEqualTo(Appointment.AppointmentStatus.BOOKED);
        assertThat(booked.getStart()).isEqualTo("2027-01-11T14:30:00Z");
        assertThat(booked.getEnd()).isEqualTo("2027-01-11T15:00:00Z");
        assertThat(booked.getDescription()).isEqualTo("FAKE first visit");
        assertThat(booked.getPatientInstruction()).isEqualTo("FAKE bring your list");
        assertThat(booked.getComment()).isEqualTo("FAKE comment");
        assertThat(booked.getBasedOn()).singleElement().satisfies(referral ->
                assertThat(referral.getReference()).isEqualTo("ServiceRequest/fake-sr-11"));
        assertThat(booked.getParticipant()).hasSize(2).allSatisfy(participant -> {
            assertThat(participant.getStatus()).isNull();
            assertThat(participant.getStatusElement().getExtensionString(
                    "http://hl7.org/fhir/StructureDefinition/data-absent-reason")).isEqualTo("unknown");
        });
        assertThat(booked.getParticipant().get(0).getActor().getReference()).isEqualTo("Patient/1");
        assertThat(booked.getParticipant().get(1).getActor().getDisplay()).isEqualTo("FAKE Clinic, 1 Fake Street");

        Appointment cancelled =
                (Appointment) rest.readResource(USER_TOKEN, "Appointment", "appt-11-fake-visit-2", "corr");
        assertThat(cancelled.getStatus()).isEqualTo(Appointment.AppointmentStatus.CANCELLED);
        assertThat(cancelled.hasStart() || cancelled.hasEnd()).isFalse();
        assertThat(cancelled.getParticipant()).hasSize(1);

        FhirValidator validator = EReferralMessageBundleBuilder.FHIR_R4.newValidator();
        validator.registerValidatorModule(new SchemaBaseValidator(EReferralMessageBundleBuilder.FHIR_R4));
        for (Appointment appointment : List.of(booked, cancelled)) {
            var result = validator.validateWithResult(appointment);
            assertThat(result.isSuccessful()).as("%s", result).isTrue();
        }
    }

    @ParameterizedTest(name = "{0}={1} and {2}={3}")
    @CsvSource({
            "_id, appt-12-fake-visit, patient, 2, appt-12-fake-visit",
            "_id, appt-12-fake-visit, _count, 5, appt-12-fake-visit",
            "_id, appt-12-fake-visit, patient, 1, ",
            "_id, appt-11-fake-visit, status, cancelled, ",
            "_id, appt-13-fake-visit, _count, 5, ",
            "_id, fake-visit, _count, 5, ",
            "_id, appt-11-unknown, _count, 5, ",
            "status, Cancelled, patient, 1, appt-11-fake-visit-2",
            "based-on, ServiceRequest/fake-sr-12, patient, 2, appt-12-fake-visit",
            "based-on, fake-sr-12, patient, 1, ",
            "based-on, fake-sr-11, status, booked, appt-11-fake-visit",
            "based-on, fake-sr-11, _id, appt-12-fake-visit, "})
    @DisplayName("should apply every criterion that the self link names")
    void shouldApplyEveryCriterion_ofTheSearch(
            String first, String firstValue, String second, String secondValue, String expectedId) {
        Bundle found = search(USER_TOKEN, Map.of(first, firstValue, second, secondValue));

        assertThat(ids(found)).isEqualTo(expectedId == null ? List.of() : List.of(expectedId));
        assertThat(found.getTotal()).isEqualTo(found.getEntry().size());
    }

    @Test
    @DisplayName("should return only the appointments of patients whose chart the caller may open")
    void shouldReturnOnlyPermittedPatients_whenNoPatientIsNamed() {
        assertThat(ids(search(TOKEN_WITHOUT_PATIENT, Map.of("status", "booked"))))
                .containsExactly("appt-11-fake-visit", "appt-12-fake-visit");
        assertRefused(404, USER_TOKEN, "appt-13-fake-visit");
        assertRefused(404, PATIENT_TOKEN, "appt-12-fake-visit");
    }

    @ParameterizedTest
    @ValueSource(strings = {"appt-11-unknown", "appt-13-unknown", "appt-99-fake-visit", "appt-fake-sr-11", "fake-visit",
            "appt-14-fake-visit", "appt-99999999999999999999-fake-visit"})
    @DisplayName("should answer 404 for an id under which no appointment is stored")
    void shouldAnswerNotFound_forAnUnknownAppointment(String id) {
        assertRefused(404, USER_TOKEN, id);
    }

    @Test
    @DisplayName("should give no appointment of a referral that was withdrawn")
    void shouldGiveNoAppointment_whenTheReferralIsRevoked() {
        EReferralRequest withdrawn = referral(16L, 1, "revoked", "cancelled", ONE_VISIT);
        withdrawn.setRevoked(true);
        when(requestDao.find(16L)).thenReturn(withdrawn);
        when(requestDao.findByFhirServiceRequestId("fake-sr-16")).thenReturn(Optional.of(withdrawn));

        assertRefused(410, USER_TOKEN, "appt-16-fake-visit");
        assertThat(search(USER_TOKEN, Map.of("_id", "appt-16-fake-visit")).getEntry()).isEmpty();
        assertThat(search(USER_TOKEN, Map.of("based-on", "fake-sr-16")).getEntry()).isEmpty();
    }

    @Test
    @DisplayName("should look past the first batch of referrals")
    void shouldFindTheAppointment_behindManyReferralsWithoutOne() {
        EReferralRequest without = referral(20L, 2, "active", "requested", null);
        EReferralRequest with = referral(21L, 2, "active", "accepted", ONE_VISIT);
        doAnswer(call -> {
            int offset = call.getArgument(1);
            int size = call.getArgument(2);
            return java.util.stream.IntStream.range(offset, Math.min(offset + size, 701))
                    .mapToObj(row -> row == 700 ? with : without).toList();
        }).when(requestDao).searchActive(eq(EReferralRequestCriteria.ofPatient(2)), anyInt(), anyInt());

        assertThat(ids(search(USER_TOKEN, Map.of("patient", "2")))).containsExactly("appt-21-fake-visit");
    }

    private Bundle search(SmartAuthorizationService.SmartPrincipal token, Map<String, String> criteria) {
        return rest.searchResources(token, "Appointment", criteria, BASE, "corr");
    }

    private void assertRefused(int status, SmartAuthorizationService.SmartPrincipal token, String id) {
        assertThatThrownBy(() -> rest.readResource(token, "Appointment", id, "corr"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex ->
                        assertThat(ex.getHttpStatus()).isEqualTo(status));
    }

    private static List<String> ids(Bundle bundle) {
        return bundle.getEntry().stream().map(entry -> entry.getResource().getIdElement().getIdPart()).toList();
    }

    private static EReferralRequest referral(
            long id, int patient, String status, String taskStatus, String appointments) {
        EReferralRequest r = new EReferralRequest();
        r.setId(id);
        r.setFhirServiceRequestId("fake-sr-" + id);
        r.setDemographicNo(patient);
        r.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        r.setStatus(status);
        r.setTaskStatus(taskStatus);
        r.setRevoked(false);
        r.setAppointmentsJson(appointments);
        return r;
    }

    private static SmartAuthorizationService.SmartPrincipal token(String scopes, Integer patient) {
        return new SmartAuthorizationService.SmartPrincipal(
                "g-appt", "smart-app", "999998", 1, patient, null, null, scopes, null, "NATIVE_MFA");
    }
}
