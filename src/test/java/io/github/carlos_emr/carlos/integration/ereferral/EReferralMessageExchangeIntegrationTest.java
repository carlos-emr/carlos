/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralAppointments;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader.ChangedValue;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader.WaitingCorrection;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferralForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.FhirProcessMessageDispatcher;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrectionForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestController;
import io.github.carlos_emr.carlos.integration.ereferral.web.RevokeEReferralRequestForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailForm;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService.SmartPrincipal;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.BooleanType;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.DateTimeType;
import org.hl7.fhir.r4.model.DateType;
import org.hl7.fhir.r4.model.Identifier;
import org.hl7.fhir.r4.model.InstantType;
import org.hl7.fhir.r4.model.MessageHeader;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.hl7.fhir.r4.model.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Lets a partner system and a clinician work on the same referral, with the messages stored in real tables: what a
 * message may change, what waits for a decision and what the partner is told.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("ereferral")
@DisplayName("eReferral message exchange")
@ExtendWith(MockInvocationReleaseExtension.class)
class EReferralMessageExchangeIntegrationTest {

    private static final String SR = "fake-sr-1";
    private static final String SAMS_SR = "fake-sr-sam";
    private static final String PARTNER = "https://partner.example.test/fhir/r4";
    private static final String CARLOS = "https://emr.example.test/carlos/fhir/r4";
    private static final String HCN = "9991112222";
    private static final String OTHER_HCN = "8882223333";
    private static final String UNKNOWN_HCN = "7773334444";
    private static final int CHART = 1001;
    private static final int OTHER_CHART = 2002;
    private static final String EVERY_SCOPE =
            "user/ServiceRequest.cruds user/Appointment.cu user/Task.cu user/Communication.c";

    private SessionFactory factory;
    private Session session;
    private Instant now = Instant.parse("2027-01-04T14:30:00Z");
    private Clock clock;
    private final Map<Integer, Demographic> charts = new TreeMap<>();

    private final EReferralRequestDao requestDao = new EReferralRequestDao();
    private final EReferralMessageLogDao messageLogDao = new EReferralMessageLogDao();
    private final EReferralCommunicationDao communicationDao = new EReferralCommunicationDao();
    private final EReferralQuestionnaireResponseDao qrDao = new EReferralQuestionnaireResponseDao();
    private final SmartFeatureAvailability availability = mock(SmartFeatureAvailability.class);
    private final EReferralConfigDao configDao = mock(EReferralConfigDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final SmartAuditService audit = mock(SmartAuditService.class);
    private EReferralDirectMessagingService messaging;
    private final EReferralConfig config = new EReferralConfig();
    private final EReferralOutboundTransport transport = mock(EReferralOutboundTransport.class);
    private EReferralRevocationService revocation;
    private EReferralRetryWorkerService delivery;

    @BeforeEach
    void setUp() {
        factory = new Configuration()
                .addAnnotatedClass(EReferralRequest.class)
                .addAnnotatedClass(EReferralMessageLog.class)
                .addAnnotatedClass(EReferralCommunication.class)
                .addAnnotatedClass(EReferralQuestionnaireResponse.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:ereferralExchange;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        session = factory.openSession();
        session.beginTransaction();
        for (Object dao : List.of(requestDao, messageLogDao, communicationDao, qrDao)) {
            ReflectionTestUtils.setField(dao, "entityManager", session);
        }

        when(availability.isOntarioBillingRegion()).thenReturn(true);
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setFhirBaseUrl(CARLOS);
        config.setPccgEndpointUrl(PARTNER);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));

        lenient().when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        lenient().when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        chart(CHART, "FAKE-DOE", "JANE", "1980-02-03", HCN);
        chart(OTHER_CHART, "FAKE-ROE", "SAM", "1975-11-30", OTHER_HCN);
        lenient().when(demographicDao.getDemographicById(any())).thenAnswer(call -> charts.get(call.getArgument(0)));
        lenient().when(demographicDao.findOntarioHealthCardCandidates(anyString())).thenAnswer(call -> charts.values().stream()
                .filter(chart -> call.getArgument(0).equals(chart.getHin())).toList());
        lenient().when(demographicDao.getDemographicWithLastFirstDOBExact(any(), any(), any(), any(), any()))
                .thenAnswer(call -> charts.values().stream()
                        .filter(chart -> chart.getLastName().equalsIgnoreCase(call.getArgument(0))
                                && chart.getFirstName().equalsIgnoreCase(call.getArgument(1))
                                && chart.getYearOfBirth().equals(call.getArgument(2))
                                && chart.getMonthOfBirth().equals(call.getArgument(3))
                                && chart.getDateOfBirth().equals(call.getArgument(4)))
                        .toList());

        clock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return now;
            }
        };
        revocation = new EReferralRevocationService(requestDao, communicationDao, qrDao, null, clock);
        revocation.setMessageLogDao(messageLogDao);
        revocation.setConfigDao(configDao);
        lenient().when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenReturn(
                new EReferralOutboundTransport.DeliveryResult(true, 200, "FAKE", "corr", null, null, false));
        delivery = new EReferralRetryWorkerService(availability, configDao, messageLogDao, null, clock);
        delivery.setRetryDeliveryHandler(
                new EReferralOutboundRetryDeliveryHandler(transport, configDao, requestDao, communicationDao,
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class)));
        messaging = new EReferralDirectMessagingService(availability, configDao, requestDao, messageLogDao,
                communicationDao, qrDao, revocation, new SdcQuestionnaireService(), null, null, null,
                security, audit, clock);
        messaging.setDemographicDao(demographicDao);
        var shared = new SmartPlatformConfig();
        shared.setFhirBaseUrl(CARLOS);
        var smartConfigDao = mock(SmartPlatformConfigDao.class);
        lenient().when(smartConfigDao.findSingleton()).thenReturn(Optional.of(shared));
        messaging.setSmartPlatformConfigDao(smartConfigDao);
    }

    @AfterEach
    void tearDown() {
        session.getTransaction().rollback();
        session.close();
        factory.close();
    }

    // ---- a later message about the referral, and whose it is -------------------------------------------------------

    @ParameterizedTest
    @CsvSource({
        "NOTIFY_UPDATE_SERVICE_REQUEST, " + OTHER_HCN,
        "NOTIFY_DATA_CORRECTION, " + OTHER_HCN,
        // Known by name and birth date only, under the record number the partner gave for the first patient.
        "NOTIFY_UPDATE_SERVICE_REQUEST, ",
        "NOTIFY_DATA_CORRECTION, "
    })
    void shouldRefuseMessage_whenPatientHasAnotherChart(EReferralEventCode event, String hcn) {
        receiveReferral();

        var refusal = refused(event, "mh-2", referral("FAKE other reason"),
                patient("FAKE-ROE", "SAM", "1975-11-30", hcn), answers("fake-qr-roe", "FAKE answer of Sam Roe"));

        assertThat(refusal.getHttpStatus()).isEqualTo(409);
        assertThat(stored().getPayloadJson()).contains("FAKE first reason").doesNotContain("FAKE other reason");
        assertThat(stored().getPendingCorrectionAt()).isNull();
        assertThat(qrDao.findByEReferralRequestId(stored().getId()))
                .as("the answers of the other patient are not kept with this referral")
                .extracting(EReferralQuestionnaireResponse::getFhirQrId).containsExactly("fake-qr-1");
    }

    @ParameterizedTest
    @MethodSource("referencesToSam")
    void shouldRefuseAnswers_whenTheyAreAboutAnotherPatientOfThisClinic(Reference sam) {
        QuestionnaireResponse answers = answers("fake-qr-roe", "FAKE answer of Sam Roe");
        answers.setSubject(sam);
        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-0", referral("FAKE first reason"), jane(HCN), answers)
                .getHttpStatus()).isEqualTo(409);
        assertThat(requestDao.findByFhirServiceRequestId(SR)).isEmpty();
        receiveReferral();

        var refusal = refused(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2",
                referral("FAKE second reason"), jane(HCN), answers);

        assertThat(refusal.getHttpStatus()).isEqualTo(409);
        assertThat(qrDao.findByFhirQrId("fake-qr-roe")).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("referencesToSam")
    void shouldRefuseUpdate_whenItsSubjectIsAnotherPatientOfThisClinic(Reference sam) {
        receiveReferral();
        ServiceRequest referral = referral("FAKE second reason");
        referral.setSubject(sam);

        assertThat(refused(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral, null).getHttpStatus())
                .isEqualTo(409);
        assertThat(refused(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-3", referral, jane(HCN)).getHttpStatus())
                .as("whatever other patient the message holds").isEqualTo(409);
    }

    /** Ways to name a patient of this clinic without a Patient in the message. */
    static Stream<Reference> referencesToSam() {
        return Stream.of(
                new Reference(CARLOS + "/Patient/" + OTHER_CHART),
                new Reference().setIdentifier(
                        new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(OTHER_HCN)));
    }

    @Test
    void shouldApplyUpdate_whenPatientIsTheSame() {
        receiveReferral();

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE second reason"), jane(HCN));
        assertThat(stored().getPayloadJson()).contains("FAKE second reason");

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-3", referral("FAKE third reason"), jane(null));
        assertThat(stored().getPayloadJson()).as("no number, same name and birth date").contains("FAKE third reason");

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-4", referral("FAKE fourth reason"), null);
        assertThat(stored().getPayloadJson()).as("no patient named").contains("FAKE fourth reason");
        assertThat(stored().getPendingCorrectionAt()).isNull();
    }

    @Test
    void shouldApplyUpdate_whenSubjectIsWrittenInAnotherCase() {
        receiveReferral();
        ServiceRequest update = referral("FAKE second reason");
        update.setSubject(new Reference("urn:uuid:7f7ad826-f47b-4c18-9d4a-bd3d0988ad3b"));
        Patient jane = jane(HCN);
        jane.setId("7F7AD826-F47B-4C18-9D4A-BD3D0988AD3B");

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", update, jane);

        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
    }

    @Test
    void shouldApplyUpdate_whenItReferencesTheSamePatient() {
        // The chart was found by the number; the partner spells the name in its own way.
        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"),
                patient("FAKE-DOE-SMITH", "JANE", "1980-02-03", HCN));

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE second reason"),
                patient("FAKE-DOE-SMITH", "JANE", "1980-02-03", null));
        assertThat(stored().getPayloadJson()).as("the record known, with the same name").contains("FAKE second reason");

        ServiceRequest byRecord = referral("FAKE third reason");
        byRecord.setSubject(new Reference("Patient/fake-partner-record"));
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-3", byRecord,
                patient("FAKE-DOE-SMITH", "JANE", "1980-02-03", HCN));
        assertThat(stored().getPayloadJson()).as("a Patient of the message").contains("FAKE third reason");

        ServiceRequest withoutPatient = referral("FAKE fourth reason");
        withoutPatient.setSubject(new Reference("Patient/fake-partner-record"));
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-4", withoutPatient, null);
        assertThat(stored().getPayloadJson()).as("only the record known").contains("FAKE fourth reason");

        ServiceRequest byNumber = referral("FAKE fifth reason");
        byNumber.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(HCN);
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-5", byNumber, null);
        assertThat(stored().getPayloadJson()).as("the number of the chart").contains("FAKE fifth reason");
        assertThat(stored().getPendingCorrectionAt()).isNull();
    }

    @Test
    void shouldLetUpdateWait_whenPatientCannotBeConfirmed() {
        receiveReferral();

        String reply = send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2",
                referral("FAKE second reason"), jane(UNKNOWN_HCN), answers("fake-qr-2", "FAKE second answer"));

        assertThat(stored().getPayloadJson()).contains("FAKE first reason", HCN).doesNotContain(UNKNOWN_HCN);
        assertThat(stored().getPendingCorrectionJson()).contains("FAKE second reason", UNKNOWN_HCN);
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isEmpty();
        assertThat(reply).contains("clinician").doesNotContain("ServiceRequest updated");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("patientsNobodyKnows")
    void shouldLetUpdateWait_whenItsPatientIsNotTheOneKnown(
            String what, Reference subject, Patient patient, Reference subjectOfAnswers) throws Exception {
        receiveReferral();
        ServiceRequest referral = referral("FAKE second reason");
        referral.setSubject(subject);
        QuestionnaireResponse answers = answers("fake-qr-2", "FAKE second answer");
        answers.setSubject(subjectOfAnswers);

        String reply = send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral, patient, answers);

        assertThat(stored().getPayloadJson()).contains("FAKE first reason").doesNotContain("FAKE second reason");
        assertThat(stored().getPendingCorrectionJson()).contains("FAKE second reason");
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isEmpty();
        assertThat(reply).contains("clinician");
        assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).changes())
                .as("the page says what is unclear about the patient").extracting(ChangedValue::labelKey)
                .containsAnyOf("ereferral.correction.otherPatient", "ereferral.correction.healthCard",
                        "ereferral.correction.name", "ereferral.col.dob");
    }

    @Test
    void shouldShowWhoMessageNames_whenItsPatientIsNotInIt() throws Exception {
        receiveReferral();
        QuestionnaireResponse answers = answers("fake-qr-2", "FAKE second answer");
        answers.setSubject(new Reference("Patient/someone-else").setDisplay("FAKE-ROE, SAM"));

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE first reason"), jane(HCN), answers);

        WaitingCorrection shown = (WaitingCorrection) openDetails().getAttribute("ereferralCorrection");
        assertThat(shown.changes()).anySatisfy(change -> assertThat(change.proposed())
                .contains("FAKE-ROE, SAM", "Patient/someone-else"));
    }

    @Test
    void shouldShowOtherPerson_whenFormIsAboutSecondPatientOfMessage() throws Exception {
        receiveReferral();

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referralOfJane(), jane(HCN),
                stranger(), answersOfStranger("fake-qr-2"));
        assertThat(otherPatientsShown()).singleElement().asString()
                .contains("FAKE-STRANGER, PAT", "1960-06-06", UNKNOWN_HCN).doesNotContain("FAKE-DOE", HCN);

        // Accepted once, the same person is just as much a reason to look at the next message.
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-3", referralOfJane(), jane(HCN),
                stranger(), answersOfStranger("fake-qr-3"));
        assertThat(otherPatientsShown()).singleElement().asString().contains("FAKE-STRANGER, PAT");
    }

    @Test
    void shouldShowOtherPerson_whenOnlyTheirRecordNumberIsGiven() throws Exception {
        receiveReferral();
        Patient unnamed = new Patient();
        unnamed.setId("fake-stranger");

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referralOfJane(), jane(HCN),
                unnamed, answersOfStranger("fake-qr-2"));

        assertThat(otherPatientsShown()).containsExactly("Patient/fake-stranger");
    }

    @Test
    void shouldShowNumber_whenSubjectGivesAnotherThanItsPatient() throws Exception {
        receiveReferral();
        ServiceRequest referral = referralOfJane();
        referral.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(UNKNOWN_HCN);

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral, jane(HCN));

        assertThat(otherPatientsShown()).singleElement().asString().contains(UNKNOWN_HCN);
    }

    @Test
    void shouldNameNobodyElse_whenWholeMessageIsAboutOnePatient() throws Exception {
        receiveReferral();
        ServiceRequest referral = referralOfJane();
        referral.getSubject().setDisplay("FAKE Jane").getIdentifier()
                .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991-112-222");
        QuestionnaireResponse answers = answers("fake-qr-2", "FAKE second answer");
        answers.setSubject(new Reference("Patient/fake-partner-record"));

        send(EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-2", referral, jane(HCN), jane(HCN), answers);

        assertThat(stored().getPendingCorrectionAt()).isNotNull();
        assertThat(otherPatientsShown()).isEmpty();
    }

    static Stream<Arguments> patientsNobodyKnows() {
        Patient ofThisServer = patient("FAKE-STRANGER", "JANE", "1980-02-03", null);
        ofThisServer.setId(CARLOS + "/Patient/" + CHART);
        Reference stranger = new Reference("Patient/someone-else").setDisplay("FAKE-ROE, SAM");
        Patient insideTheForm = stranger();
        insideTheForm.setId((String) null);
        return Stream.of(
                Arguments.of("the record known, with another name",
                        null, patient("FAKE-STRANGER", "JANE", "1980-02-03", null), null),
                Arguments.of("the record known, with another birth date",
                        null, patient("FAKE-DOE", "JANE", "1981-02-03", null), null),
                Arguments.of("the address of the chart, with another name", null, ofThisServer, null),
                Arguments.of("a reference to a record that is not in the message",
                        new Reference("Patient/unknown-partner-record"), null, new Reference("Patient/unknown-partner-record")),
                Arguments.of("a number that no chart holds", new Reference().setIdentifier(
                        new Identifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(UNKNOWN_HCN)), null, null),
                Arguments.of("only a name", new Reference().setDisplay("FAKE-ROE, SAM"), null, null),
                Arguments.of("answers of somebody who is not in the message", null, jane(HCN), stranger),
                Arguments.of("answers of somebody whose record is inside the form",
                        null, jane(HCN), new Reference(insideTheForm)));
    }

    @Test
    void shouldKeepReferral_untilClinicianDecidesOnCorrection() throws Exception {
        receiveReferral();
        report("mh-task", Task.TaskStatus.ACCEPTED);

        receiveCorrection();

        assertThat(stored().getPayloadJson()).contains("FAKE first reason", HCN).doesNotContain(UNKNOWN_HCN);
        assertThat(stored().getStatus()).as("the status of the referral itself").isEqualTo("active");
        assertThat(stored().getPendingCorrectionAt()).isEqualTo(LocalDateTime.ofInstant(now, ZoneOffset.UTC));
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isEmpty();
        WaitingCorrection shown = (WaitingCorrection) openDetails().getAttribute("ereferralCorrection");
        assertThat(shown.changes()).extracting(ChangedValue::current, ChangedValue::proposed).contains(
                org.assertj.core.groups.Tuple.tuple(HCN, UNKNOWN_HCN),
                org.assertj.core.groups.Tuple.tuple("FAKE-DOE, JANE", "FAKE-DOE, JANET"),
                org.assertj.core.groups.Tuple.tuple("FAKE first reason", "FAKE corrected reason"));
        assertThat(shown.toString()).doesNotContain(HCN, UNKNOWN_HCN, "FAKE");
    }

    @Test
    void shouldTakeCorrectionOver_whenClinicianAccepts() throws Exception {
        receiveReferral();
        report("mh-task", Task.TaskStatus.ONHOLD);
        receiveCorrection();
        long messages = messageLogDao.findRecent(100).size();

        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE corrected reason", UNKNOWN_HCN);
        assertThat(stored().getPendingCorrectionJson()).isNull();
        assertThat(stored().getPendingCorrectionAt()).isNull();
        assertThat(stored().getTaskStatus()).as("the decision is not a status report").isEqualTo("on-hold");
        assertThat(stored().getStatus()).isEqualTo("active");
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isPresent();
        assertThat(messageLogDao.findRecent(100))
                .as("the partner's own message is not sent back to the partner").hasSize((int) messages);
        assertThat(openDetails().getAttribute("ereferralCorrection")).isNull();
    }

    @Test
    void shouldKeepStatus_whenAcceptedUpdateReportsNoOther() throws Exception {
        receiveReferral();
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE second reason"), jane(UNKNOWN_HCN));
        report("mh-task", Task.TaskStatus.COMPLETED);

        assertThat(statusShownAsChange()).isEmpty();
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
        assertThat(stored().getTaskStatus()).isEqualTo("completed");
        assertThat(stored().getStatus()).isEqualTo("active");
        assertThat(requestDao.findForWorkqueue(null, true, null, null, 10))
                .as("the finished referral is not reopened").hasSize(1);
    }

    @Test
    void shouldShowNewStatus_beforeClinicianAcceptsIt() throws Exception {
        receiveReferral();
        ServiceRequest paused = referral("FAKE second reason");
        paused.setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", paused, jane(UNKNOWN_HCN));

        assertThat(statusShownAsChange()).extracting(ChangedValue::current, ChangedValue::proposed)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("active", "on-hold"));
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getStatus()).isEqualTo("on-hold");
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "keep"})
    void shouldTellApplications_whileCorrectionWaits(String decision) throws Exception {
        receiveReferral();
        assertThat(statusForApplications()).isEqualTo(ServiceRequest.ServiceRequestStatus.ACTIVE);

        receiveCorrection();
        assertThat(statusForApplications()).as("its content may no longer be right")
                .isEqualTo(ServiceRequest.ServiceRequestStatus.ONHOLD);

        decide(decision, stored().getPendingCorrectionAt());
        assertThat(statusForApplications()).isEqualTo(ServiceRequest.ServiceRequestStatus.ACTIVE);
    }

    @Test
    void shouldKeepPresentValues_whenClinicianDeclinesCorrection() throws Exception {
        receiveReferral();
        receiveCorrection();

        assertThat(decide("keep", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE first reason", HCN).doesNotContain(UNKNOWN_HCN);
        assertThat(stored().getPendingCorrectionAt()).isNull();
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isEmpty();
    }

    @Test
    void shouldRefuseDecision_whenAnotherCorrectionWaitsOrNone() throws Exception {
        receiveReferral();
        assertThat(decide("accept", LocalDateTime.of(2027, 1, 4, 9, 0)).getStatus()).isEqualTo(409);

        receiveCorrection();
        LocalDateTime seen = stored().getPendingCorrectionAt();
        now = now.plus(Duration.ofMinutes(5));
        send(EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-newer", referral("FAKE newest reason"), jane(UNKNOWN_HCN));

        assertThat(decide("accept", seen).getStatus()).isEqualTo(409);
        assertThat(stored().getPayloadJson()).contains("FAKE first reason");
        assertThat(stored().getPendingCorrectionJson()).contains("FAKE newest reason");

        assertThat(decide("something", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(400);
        assertThat(decide("accept", stored().getPendingCorrectionAt(), "FAKE time").getStatus()).isEqualTo(400);
        assertThat(stored().getPendingCorrectionAt()).isNotNull();
    }

    @Test
    void shouldKeepCorrectionWaiting_acrossLaterMessages() {
        receiveReferral();
        receiveCorrection();
        LocalDateTime waitingSince = stored().getPendingCorrectionAt();

        now = now.plus(Duration.ofHours(1));
        report("mh-task-1", Task.TaskStatus.INPROGRESS);
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-update", referral("FAKE second reason"), jane(HCN));
        ServiceRequest routed = referral("FAKE routed");
        routed.setId("fake-sr-routed");
        routed.addBasedOn(new Reference("ServiceRequest/" + SR));
        send(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-routed", routed, null);
        report("mh-task-2", Task.TaskStatus.COMPLETED);

        assertThat(stored().getPendingCorrectionAt()).isEqualTo(waitingSince);
        assertThat(stored().getPendingCorrectionJson()).contains("FAKE corrected reason");
        assertThat(stored().getTaskStatus()).isEqualTo("completed");
        assertThat(requestDao.findForWorkqueue(null, false, null, null, 10))
                .as("a completed referral stays on the open list while a correction waits")
                .extracting(EReferralRequest::getFhirServiceRequestId).containsExactly(SR);
        assertThat(requestDao.findForWorkqueue(null, true, null, null, 10)).isEmpty();
    }

    @Test
    void shouldSayThatPresentValuesAreNewer_whenUpdateArrivedAfterCorrection() throws Exception {
        receiveReferral();
        receiveCorrection();
        assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).newerContent()).isNull();

        now = now.plus(Duration.ofHours(1));
        receiveUpdate("mh-update", "FAKE second reason", ServiceRequest.ServiceRequestStatus.ACTIVE);

        WaitingCorrection shown = (WaitingCorrection) openDetails().getAttribute("ereferralCorrection");
        assertThat(shown.newerContent()).as("on the clinic's clock").isEqualTo(DateTimeFormatter
                .ofPattern("yyyy-MM-dd HH:mm z", Locale.CANADA).format(now.atZone(ZoneId.systemDefault())));
        assertThat(decide("accept", stored().getPendingCorrectionAt(), stored().getContentAppliedAt()).getStatus())
                .as("the clinician saw both").isEqualTo(303);
        assertThat(stored().getPayloadJson()).contains("FAKE corrected reason");
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "keep"})
    void shouldRefuseDecision_whenValuesChangedAfterPageWasOpened(String decision) throws Exception {
        receiveReferral();
        receiveCorrection();
        LocalDateTime correctionSeen = stored().getPendingCorrectionAt();
        LocalDateTime contentSeen = stored().getContentAppliedAt();

        now = now.plus(Duration.ofMinutes(5));
        receiveUpdate("mh-update", "FAKE second reason", ServiceRequest.ServiceRequestStatus.ACTIVE);

        assertThat(decide(decision, correctionSeen, contentSeen).getStatus())
                .isEqualTo(409);
        assertThat(decide(decision, correctionSeen, null).getStatus())
                .as("a page without the time").isEqualTo(409);
        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
        assertThat(stored().getPendingCorrectionJson()).as("still waits").contains("FAKE corrected reason");
    }

    @Test
    void shouldNotTakeStatusBackUnseen_whenRepairedUpdateFollowsHeldOne() throws Exception {
        receiveReferral();
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-held", referral("FAKE second reason"),
                jane(UNKNOWN_HCN));
        LocalDateTime correctionSeen = stored().getPendingCorrectionAt();
        LocalDateTime contentSeen = stored().getContentAppliedAt();
        now = now.plus(Duration.ofMinutes(5));
        receiveUpdate("mh-repaired", "FAKE second reason", ServiceRequest.ServiceRequestStatus.COMPLETED);

        assertThat(decide("accept", correctionSeen, contentSeen).getStatus())
                .isEqualTo(409);

        assertThat(stored().getStatus()).isEqualTo("completed");
        assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).newerContent()).isNotNull();
        assertThat(statusShownAsChange()).extracting(ChangedValue::current, ChangedValue::proposed)
                .contains(org.assertj.core.groups.Tuple.tuple("completed", "active"));
    }

    @Test
    void shouldStillAskForDecision_whenReferralIsOlderThanTheTimeOfItsContent() throws Exception {
        receiveReferral();
        receiveCorrection();
        EReferralRequest before = stored();
        before.setContentAppliedAt(null);
        requestDao.merge(before);

        assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).newerContent()).isNull();
        assertThat(decide("accept", stored().getPendingCorrectionAt(), null).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE corrected reason");
        assertThat(stored().getContentAppliedAt())
                .as("a data correction does not say when the requester reported the status").isNull();
    }

    @Test
    void shouldEraseWaitingCorrection_whenReferralIsRevoked() throws Exception {
        receiveReferral();
        receiveCorrection();
        LocalDateTime seen = stored().getPendingCorrectionAt();

        send(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-revoke", referral("FAKE"), null);

        assertThat(stored().isRevoked()).isTrue();
        assertThat(stored().getPendingCorrectionJson()).isNull();
        assertThat(stored().getPendingCorrectionAt()).isNull();
        assertThat(decide("accept", seen).getStatus()).isEqualTo(409);
        assertThat(stored().getPayloadJson()).isNull();
    }

    @Test
    void shouldKeepFirstRevocation_whenReferralIsRevokedAgain() {
        receiveReferral();
        LocalDateTime firstTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        assertThat(revocation.revokeAndErasePhi(SR, "999998", null, "corr-1", true).revokedAt()).isEqualTo(firstTime);
        List<EReferralMessageLog> firstNotice = notices();

        now = now.plus(Duration.ofMinutes(3));
        assertThat(revocation.revokeAndErasePhi(SR, "999997", null, "corr-2", true).revokedAt())
                .as("a second tab").isEqualTo(firstTime);
        send(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-revoke", referral("FAKE"), null);

        assertThat(stored().getRevokedAt()).isEqualTo(firstTime);
        assertThat(stored().getLastUpdateUser()).as("who revoked it").isEqualTo("999998");
        assertThat(firstNotice).hasSize(1);
        assertThat(notices()).as("the partner is told once").extracting(EReferralMessageLog::getMessageHeaderId)
                .containsExactly(firstNotice.getFirst().getMessageHeaderId());
    }

    @Test
    void shouldSendQueuedNoticeInOwnName_whenReferralCameFromPartner() {
        receiveReferral();
        EReferralMessageLog notice = new EReferralMessageLog();
        notice.setMessageHeaderId("mh-update-fake");
        notice.setEventCode(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode());
        notice.setServiceRequestRef(SR);

        new EReferralOutboundRetryDeliveryHandler(transport, configDao, requestDao, communicationDao,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class))
                .attemptRedelivery(notice);

        ArgumentCaptor<Bundle> sent = ArgumentCaptor.forClass(Bundle.class);
        verify(transport).redeliverViaDirectPartnerWithoutLogging(any(), any(), sent.capture(), any());
        MessageHeader header = (MessageHeader) sent.getValue().getEntryFirstRep().getResource();
        assertThat(header.getIdElement().getIdPart()).as("not the partner's own message").isEqualTo("mh-update-fake");
        assertThat(header.getSource().getEndpoint()).isEqualTo(CARLOS);
        assertThat(EReferralMessageBundleBuilder.encode(sent.getValue()))
                .contains("FAKE first reason", HCN, "FAKE first answer").doesNotContain("mh-1\"");
    }

    @Test
    void shouldTellNewPartnerOnlyTheReferralId_whenAnotherPartnerSentTheConsult() throws Exception {
        ServiceRequest consult = referral("FAKE first reason");
        consult.addCategory(new CodeableConcept().addCoding(new Coding().setCode("econsult")));
        Patient jane = jane(HCN);
        consult.setSubject(new Reference("Patient/" + jane.getIdElement().getIdPart()));
        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", consult, jane);
        config.setPccgEndpointUrl("https://another-partner.example.test/$process-message");
        convertOnPage();

        delivery.processDueRetries();

        ArgumentCaptor<Bundle> sent = ArgumentCaptor.forClass(Bundle.class);
        verify(transport).redeliverViaDirectPartnerWithoutLogging(any(), any(), sent.capture(), any());
        assertThat(sent.getValue().getEntry()).extracting(entry -> entry.getResource().fhirType())
                .containsExactly("MessageHeader", "Task");
        assertThat(EReferralMessageBundleBuilder.encode(sent.getValue()))
                .contains("ServiceRequest/" + SR).doesNotContain("FAKE first reason", "FAKE-DOE", HCN);
    }

    // ---- telling the partner that this clinic revoked a referral ---------------------------------------------------

    @Test
    void shouldKeepNoticeForAdministrator_whenMessagingIsOffAtRevocation() throws Exception {
        receiveReferral();
        config.setDirectMessagingEnabled(false);
        String pageThatSaysSo = "/ereferral/viewDetail?serviceRequestId=" + SR;

        assertThat(revokeOnPage()).isEqualTo(pageThatSaysSo);
        assertThat(revokeOnPage()).as("a second tab").isEqualTo(pageThatSaysSo);
        assertThat(openDetails().getAttribute("ereferralPartnerNotTold")).isEqualTo(true);

        config.setDirectMessagingEnabled(true);
        now = now.plus(Duration.ofDays(200));
        assertThat(sentTo()).as("months later, without anybody deciding on it").isEmpty();
        assertThat(messageLogDao.findDeadLettered(50)).extracting(EReferralMessageLog::getServiceRequestRef)
                .as("on the administrator's list").containsExactly(SR);

        assertThat(requeueNotice()).isTrue();
        assertThat(sentTo()).containsExactly(PARTNER);
        assertThat(openDetails().getAttribute("ereferralPartnerNotTold")).isEqualTo(false);
    }

    @Test
    void shouldNeverSendNoticeElsewhere_whenPartnerAddressChanges() throws Exception {
        receiveReferral();
        assertThat(revokeOnPage()).as("it can be sent").isEqualTo("/ereferral/viewWorkqueue");
        assertThat(messageLogDao.findOutbound(notices().getFirst().getMessageHeaderId())).isPresent();
        assertThat(openDetails().getAttribute("ereferralPartnerNotTold")).isEqualTo(false);

        config.setPccgEndpointUrl("https://another-partner.example.test/fhir/r4");

        assertThat(sentTo()).isEmpty();
        assertThat(notices().getFirst().getErrorCategory()).isEqualTo("PARTNER_ADDRESS_CHANGED");
        assertThat(openDetails().getAttribute("ereferralPartnerNotTold")).isEqualTo(true);
        assertThat(requeueNotice()).as("not by the administrator either").isFalse();
        assertThat(sentTo()).isEmpty();

        config.setPccgEndpointUrl(PARTNER);
        assertThat(requeueNotice()).isTrue();
        assertThat(sentTo()).containsExactly(PARTNER);
    }

    @Test
    void shouldSendNoticeWhereAdministratorDecides_whenNoAddressWasKnown() throws Exception {
        receiveReferral();
        config.setPccgEndpointUrl(null);
        assertThat(revokeOnPage()).startsWith("/ereferral/viewDetail");
        assertThat(requeueNotice()).as("there is still nowhere to send it").isFalse();

        config.setPccgEndpointUrl(PARTNER);
        assertThat(sentTo()).isEmpty();
        assertThat(requeueNotice()).isTrue();
        config.setPccgEndpointUrl("https://another-partner.example.test/fhir/r4");

        assertThat(sentTo()).as("the administrator saw the other address").isEmpty();
    }

    @Test
    void shouldNotSendNotice_whenItWasQueuedWithoutAnAddress() {
        receiveReferral();
        revocation.revokeAndErasePhi(SR, "999998", null, "corr", true);
        session.createMutationQuery("update EReferralMessageLog set sourceEndpoint = '', deadLettered = false,"
                + " outcome = 'RETRY_PENDING', nextRetryAt = createdAt where direction = 'OUTBOUND'").executeUpdate();
        session.clear();

        assertThat(sentTo()).isEmpty();
        assertThat(notices().getFirst().getErrorCategory()).isEqualTo("PARTNER_ADDRESS_UNKNOWN");
        assertThat(notices().getFirst().isDeadLettered()).isTrue();
    }

    // ---- whose a new referral is, when its message holds two patients ----------------------------------------------

    private static final String PATIENT_ID = "7f7ad826-f47b-4c18-9d4a-bd3d0988ad3b";
    private static final String PATIENT_URN = "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b11";
    private static final String PATIENT_URL = PARTNER + "/Patient/" + PATIENT_ID;

    /** The ways a request can name its patient, each with the patient as the first and as the second of the message. */
    static Stream<Arguments> subjectsInTheMessage() {
        return Stream.of(
                        Arguments.of(PATIENT_URN, PATIENT_URN),
                        Arguments.of(PATIENT_URN, "urn:uuid:0C9C6B5E-6A7E-4B53-9D1F-0D0D8A3F6B11"),
                        // As in samples of the guide: the id of the resource, whose entry has another address.
                        Arguments.of(PATIENT_URN, "urn:uuid:" + PATIENT_ID),
                        Arguments.of(PATIENT_URN, "Patient/" + PATIENT_ID),
                        Arguments.of(PATIENT_URN, "Patient/" + PATIENT_ID + "/_history/3"),
                        Arguments.of(PATIENT_URL, "Patient/" + PATIENT_ID),
                        Arguments.of(PATIENT_URL, PATIENT_URL),
                        Arguments.of(PATIENT_URL, PATIENT_URL + "/_history/3"))
                .flatMap(form -> Stream.of(true, false)
                        .map(first -> Arguments.of(form.get()[0], form.get()[1], first)));
    }

    @ParameterizedTest(name = "entry {0}, subject {1}, first: {2}")
    @MethodSource("subjectsInTheMessage")
    void shouldFileReferralWithItsSubject_whenMessageHoldsTwoPatients(String address, String subject, boolean first) {
        receive(referralAbout(subject, address, sam(), jane(HCN), first), app(EVERY_SCOPE));

        assertThat(stored().getDemographicNo()).isEqualTo(OTHER_CHART);
        assertThat(EReferralMessageBundleBuilder.encode(FhirR4RestResourceMapper.toFhirServiceRequest(stored())))
                .as("what an application gets").contains("Patient/" + OTHER_CHART)
                .doesNotContain("FAKE-DOE", HCN, "Patient/" + CHART);
    }

    @ParameterizedTest(name = "entry {0}, subject {1}, first: {2}")
    @MethodSource("subjectsInTheMessage")
    void shouldRefuseReferral_whenItsSubjectHasNoChartButAnotherPatientHas(
            String address, String subject, boolean first) {
        var refusal = refused(referralAbout(subject, address, stranger(), jane(HCN), first), app(EVERY_SCOPE));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertNothingFiled(refusal);
    }

    @ParameterizedTest(name = "{0}, first: {1}")
    @CsvSource({
        ", true", ", false",
        "Patient/fake-nobody, true", "Patient/fake-nobody, false",
        "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b99, true", "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b99, false",
        // The same number at somebody else's server.
        "https://other.example.test/fhir/Patient/" + PATIENT_ID + ", true",
        "https://other.example.test/fhir/Patient/" + PATIENT_ID + ", false"
    })
    void shouldRefuseReferral_whenItDoesNotSayWhichPatientItIsAbout(String subject, boolean first) {
        var refusal = refused(referralAbout(subject, PATIENT_URL, sam(), jane(HCN), first), app(EVERY_SCOPE));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertThat(refusal).hasMessageContaining("ServiceRequest.subject");
        assertNothingFiled(refusal);
    }

    /** Two systems can give the same number to two people. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTellPatientsApart_whenTwoServersGaveThemOneNumber(boolean first) {
        Patient jane = jane(HCN);
        jane.setId("7");
        String atOther = "https://other.example.test/fhir/Patient/7";
        Patient sam = sam();
        sam.setId("7");
        Bundle message = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), null);
        message.addEntry().setFullUrl(first ? PARTNER + "/Patient/7" : atOther).setResource(first ? sam : jane);
        message.addEntry().setFullUrl(first ? atOther : PARTNER + "/Patient/7").setResource(first ? jane : sam);

        assertNothingFiled(refused(withSubject(message, "Patient/7"), app(EVERY_SCOPE)));

        receive(withSubject(message, PARTNER + "/Patient/7"), app(EVERY_SCOPE));
        assertThat(stored().getDemographicNo()).isEqualTo(OTHER_CHART);
    }

    private static final String OTHER_SERVER = "https://other.example.test/fhir";

    /** FHIR reads a relative reference at the server of the entry that holds it. */
    @ParameterizedTest(name = "{0}, first: {1}")
    @CsvSource({
        "ADD_SERVICE_REQUEST, true", "ADD_SERVICE_REQUEST, false",
        "NOTIFY_UPDATE_SERVICE_REQUEST, true", "NOTIFY_UPDATE_SERVICE_REQUEST, false",
        "NOTIFY_DATA_CORRECTION, true", "NOTIFY_DATA_CORRECTION, false"
    })
    void shouldReadRelativeSubjectAtItsServer_whenAnotherServerGaveTheSameNumber(
            EReferralEventCode event, boolean first) throws Exception {
        if (event != EReferralEventCode.ADD_SERVICE_REQUEST) {
            receiveReferral();
        }
        Bundle message = fromPartner(event, "7", jane(HCN), "7", sam(), first);
        QuestionnaireResponse form = answers("fake-qr-7", "FAKE answer of Jane");
        form.setSubject(new Reference("Patient/7"));
        form.addItem().setLinkId("q2").addAnswer().setValue(new Reference(OTHER_SERVER + "/Patient/7"));
        message.addEntry().setFullUrl(PARTNER + "/QuestionnaireResponse/fake-qr-7").setResource(form);

        receive(message);

        if (event == EReferralEventCode.NOTIFY_DATA_CORRECTION) {
            assertThat(otherPatientsShown()).singleElement().asString().startsWith("FAKE-ROE, SAM").doesNotContain("DOE");
            assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).changes())
                    .extracting(ChangedValue::labelKey)
                    .doesNotContain("ereferral.correction.name", "ereferral.correction.healthCard", "ereferral.col.dob");
            decide("accept", stored().getPendingCorrectionAt());
        }
        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(stored().getPendingCorrectionAt()).isNull();
        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
        QuestionnaireResponse given = readForm("fake-qr-7");
        assertThat(given.getSubject().getReference()).isEqualTo("Patient/" + CHART);
        assertThat(given.getItem().get(1).getAnswerFirstRep().getValueReference().getReference())
                .as("Sam, whom the form mentions, is not Jane").isEqualTo(OTHER_SERVER + "/Patient/7");
    }

    @ParameterizedTest
    @CsvSource({"p8, p7, true", "p8, p7, false", "8, 7, true", "8, 7, false"})
    void shouldRefuseReferral_whenItsRelativeSubjectIsOnlyAtAnotherServer(String own, String other, boolean first) {
        Bundle message = fromPartner(EReferralEventCode.ADD_SERVICE_REQUEST, own, jane(HCN), other, sam(), first);
        partOf(message, ServiceRequest.class).setSubject(new Reference("Patient/" + other));

        var refusal = refused(message, app(EVERY_SCOPE));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertNothingFiled(refusal);
    }

    /** Both servers have a Patient 7, and the form is not at the server of the referral. */
    @ParameterizedTest
    @ValueSource(strings = {OTHER_SERVER + "/QuestionnaireResponse/fake-qr-7", "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6c01"})
    void shouldRefuseReferral_whenOneOfItsFormsCanBeAboutThePatientOfAnotherServer(String address) {
        Bundle message = fromPartner(EReferralEventCode.ADD_SERVICE_REQUEST, "7", jane(HCN), "7", sam(), true);
        QuestionnaireResponse form = answers("fake-qr-7", "FAKE answer of Sam");
        form.setSubject(new Reference("Patient/7"));
        message.addEntry().setFullUrl(address).setResource(form);

        assertNothingFiled(refused(message, app(EVERY_SCOPE)));
        assertThat(qrDao.findByFhirQrId("fake-qr-7")).isEmpty();
    }

    /** Jane is Patient/7 at the partner, and Sam is Patient/7 at the server of the form. */
    @ParameterizedTest(name = "first: {0}, a later message without the form: {1}")
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void shouldNotNameTheChart_whenAFormMentionsThePatientOfItsOwnServer(boolean first, boolean later) {
        Bundle message = fromPartner(EReferralEventCode.ADD_SERVICE_REQUEST, "7", jane(HCN), "7", sam(), first);
        message.addEntry().setFullUrl(OTHER_SERVER + "/QuestionnaireResponse/fake-qr-7")
                .setResource(formNaming(PARTNER + "/Patient/7", "Patient/7"));
        receive(message);
        if (later) {
            Patient jane = jane(HCN);
            jane.setId("7");
            ServiceRequest referral = referral("FAKE third reason");
            referral.setSubject(new Reference("Patient/7"));
            Bundle update = message(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-3", referral, null);
            update.getEntry().get(1).setFullUrl(PARTNER + "/ServiceRequest/" + SR);
            update.addEntry().setFullUrl(PARTNER + "/Patient/7").setResource(jane);
            receive(update);
        }

        assertThat(stored().getPayloadJson()).contains(later ? "FAKE third reason" : "FAKE second reason");
        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(readForm("fake-qr-7").getSubject().getReference()).isEqualTo("Patient/" + CHART);
        assertThat(mentionedIn(readForm("fake-qr-7")).getReference())
                .as("Sam, whom the form mentions, is not Jane").isEqualTo(OTHER_SERVER + "/Patient/7");
    }

    @Test
    void shouldNotNameTheChart_whenAnAcceptedFormIsAboutThePatientOfItsOwnServer() throws Exception {
        receiveReferral();
        Bundle message = fromPartner(
                EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "7", jane(HCN), "7", stranger(), true);
        message.addEntry().setFullUrl(OTHER_SERVER + "/QuestionnaireResponse/fake-qr-7")
                .setResource(formNaming("Patient/7", "Patient/7"));
        receive(message);
        assertThat(otherPatientsShown()).singleElement().asString().startsWith("FAKE-STRANGER, PAT");

        decide("accept", stored().getPendingCorrectionAt());

        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
        QuestionnaireResponse response = readForm("fake-qr-7");
        assertThat(response.hasSubject()).isFalse();
        assertThat(response.hasItem()).isFalse();
        assertThat(response.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
        assertThat(qrDao.findByFhirQrId("fake-qr-7").orElseThrow().getResponseJson())
                .as("the partner's patient reference is preserved in storage").contains(OTHER_SERVER + "/Patient/7");
    }

    /** The address of the form names no server, so its Patient/7 can be the one of either. */
    @Test
    void shouldNotNameTheChart_whenAFormLeavesOpenWhomItMentions() {
        Bundle message = fromPartner(EReferralEventCode.ADD_SERVICE_REQUEST, "7", jane(HCN), "7", sam(), true);
        message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6c01")
                .setResource(formNaming(PARTNER + "/Patient/7", "Patient/7"));
        receive(message);

        assertThat(readForm("fake-qr-7").getSubject().getReference()).isEqualTo("Patient/" + CHART);
        assertThat(mentionedIn(readForm("fake-qr-7")).hasReference()).isFalse();
        assertThat(mentionedIn(readForm("fake-qr-7")).getType()).isEqualTo("Patient");
    }

    /** The referral is about the Patient/7 of the other server, where its form is as well. */
    @Test
    void shouldNameTheChartInTheForm_whenItsPatientIsAtTheServerOfTheForm() {
        Bundle message = fromPartner(EReferralEventCode.ADD_SERVICE_REQUEST, "7", sam(), "7", jane(HCN), true);
        partOf(message, ServiceRequest.class).setSubject(new Reference(OTHER_SERVER + "/Patient/7"));
        message.addEntry().setFullUrl(OTHER_SERVER + "/QuestionnaireResponse/fake-qr-7")
                .setResource(formNaming("Patient/7", PARTNER + "/Patient/7"));
        receive(message);

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(readForm("fake-qr-7").getSubject().getReference()).isEqualTo("Patient/" + CHART);
        assertThat(mentionedIn(readForm("fake-qr-7")).getReference()).isEqualTo(PARTNER + "/Patient/7");
    }

    @Test
    void shouldNotShowAnAnswerAsChanged_whenAWaitingMessageRepeatsIt() throws Exception {
        for (EReferralEventCode event : List.of(
                EReferralEventCode.ADD_SERVICE_REQUEST, EReferralEventCode.NOTIFY_DATA_CORRECTION)) {
            Bundle message = fromPartner(event, "7", jane(HCN), "7", sam(), true);
            message.addEntry().setFullUrl(OTHER_SERVER + "/QuestionnaireResponse/fake-qr-7")
                    .setResource(formNaming(PARTNER + "/Patient/7", "Patient/7"));
            ((MessageHeader) message.getEntryFirstRep().getResource()).setId("mh-" + event.getCode());
            receive(message);
        }

        assertThat(stored().getPendingCorrectionAt()).isNotNull();
        assertThat(((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).changes())
                .extracting(ChangedValue::label).doesNotContain("mother");
    }

    private static QuestionnaireResponse formNaming(String subject, String mother) {
        QuestionnaireResponse form = answers("fake-qr-7", "FAKE answer");
        form.setSubject(new Reference(subject));
        form.addItem().setLinkId("mother").addAnswer().setValue(new Reference(mother));
        return form;
    }

    private static Reference mentionedIn(QuestionnaireResponse form) {
        return form.getItem().get(1).getAnswerFirstRep().getValueReference();
    }

    /** A message from the partner's server about its own patient, with a patient of another server in it. */
    private static Bundle fromPartner(
            EReferralEventCode event, String ownId, Patient own, String otherId, Patient other, boolean ownFirst) {
        ServiceRequest referral = referral("FAKE second reason");
        referral.setSubject(new Reference("Patient/" + ownId));
        own.setId(ownId);
        other.setId(otherId);
        Bundle message = message(event, "mh-2", referral, null);
        message.getEntry().get(1).setFullUrl(PARTNER + "/ServiceRequest/" + SR);
        List<Bundle.BundleEntryComponent> patients = List.of(
                new Bundle.BundleEntryComponent().setFullUrl(PARTNER + "/Patient/" + ownId).setResource(own),
                new Bundle.BundleEntryComponent().setFullUrl(OTHER_SERVER + "/Patient/" + otherId).setResource(other));
        (ownFirst ? patients : patients.reversed()).forEach(message::addEntry);
        return message;
    }

    @ParameterizedTest
    @CsvSource({OTHER_HCN + ", true", OTHER_HCN + ", false", OTHER_HCN + "AB, true", OTHER_HCN + "-AB, false"})
    void shouldFileReferralByTheNumberOfItsSubject_whenThereIsNoReference(String number, boolean first) {
        ServiceRequest referral = referral("FAKE first reason");
        referral.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(number);
        Patient sam = sam();
        sam.setId(PATIENT_ID);

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, first ? sam : jane(HCN), first ? jane(HCN) : sam);

        assertThat(stored().getDemographicNo()).isEqualTo(OTHER_CHART);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNameTheChartInTheForm_whenReferralGivesOnlyTheNumberOfItsPatient(boolean first) {
        ServiceRequest referral = referral("FAKE first reason");
        referral.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(HCN);
        QuestionnaireResponse form = answers("fake-qr-1", "FAKE first answer");
        form.setSubject(new Reference("Patient/fake-partner-record"));

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, first ? jane(HCN) : sam(),
                first ? sam() : jane(HCN), form);

        assertThat(readForm("fake-qr-1").getSubject().getReference()).isEqualTo("Patient/" + CHART);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient/fake-nobody", "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b99",
        "https://other.example.test/fhir/Patient/fake-nobody"})
    void shouldRefuseReferralWithTheOnlyPatient_whenItsSubjectLeadsNowhere(String subject) {
        ServiceRequest referral = referral("FAKE first reason");
        referral.setSubject(new Reference(subject).setDisplay("FAKE Jane"));
        QuestionnaireResponse answers = answers("fake-qr-1", "FAKE first answer");
        answers.setSubject(new Reference(subject));

        var failure = refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, jane(HCN), answers);
        assertThat(failure.getErrorCategory()).isEqualTo("PATIENT_SUBJECT_MISMATCH");
        assertNothingFiled(failure);
        assertThat(qrDao.findByFhirQrId("fake-qr-1")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {UNKNOWN_HCN, HCN + " A"})
    void shouldRefuseReferral_whenItsSubjectGivesADifferentOrMalformedNumber(String number) {
        ServiceRequest referral = referralOfJane();
        referral.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(number);

        var refusal = refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, jane(HCN));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertNothingFiled(refusal);
    }

    /** The version code belongs to the card and changes with it; the number stays the one of the patient. */
    @ParameterizedTest
    @ValueSource(strings = {HCN + "AB", HCN + "-ab", HCN + " AB", "9991-112-222"})
    void shouldFileReferral_whenItsSubjectGivesTheNumberInAnotherForm(String number) {
        ServiceRequest referral = referralOfJane();
        referral.getSubject().getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(number);
        QuestionnaireResponse form = answers("fake-qr-1", "FAKE first answer");
        form.setSubject(new Reference("Patient/fake-partner-record"));

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, jane(HCN), form);

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(readForm("fake-qr-1").getSubject().getReference()).isEqualTo("Patient/" + CHART);
    }

    /** Patients fill in forms themselves, so that a name need not be written as in the referral. */
    @ParameterizedTest
    @CsvSource({"FAKE-DOE, JANIE", "FAKE-DOE, J.", "Fake-Doé, Jané", "FAKE-MAIDEN, JANE", "FAKE-DOE, "})
    void shouldFileReferral_whenAFormWritesTheNameOfItsPatientInAnotherWay(String family, String given) {
        Patient insideTheForm = patient(family, given, "1980-02-03", HCN);
        insideTheForm.setId((String) null);
        QuestionnaireResponse form = answers("fake-qr-1", "FAKE first answer");
        form.setSubject(new Reference(insideTheForm));

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referralOfJane(), jane(HCN), form);

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(qrDao.findByFhirQrId("fake-qr-1")).isPresent();
    }

    /** Nobody looks at the forms of a new referral before they are in the chart. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("formsOfSomebodyElse")
    void shouldRefuseReferral_whenOneOfItsFormsIsAboutSomebodyElse(String what, Reference subject, Patient other) {
        QuestionnaireResponse answers = answers("fake-qr-2", "FAKE answer of the stranger");
        answers.setSubject(subject);
        List<Resource> others = other == null ? List.of(answers) : List.of(other, answers);

        var refusal = refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referralOfJane(), jane(HCN),
                others.toArray(Resource[]::new));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertNothingFiled(refusal);
        assertThat(qrDao.findByFhirQrId("fake-qr-2")).isEmpty();
    }

    static Stream<Arguments> formsOfSomebodyElse() {
        Patient unnamed = new Patient();
        unnamed.setId("fake-stranger");
        Patient insideTheForm = stranger();
        insideTheForm.setId((String) null);
        Patient withoutNumber = patient("FAKE-STRANGER", "PAT", "1960-06-06", null);
        withoutNumber.setId((String) null);
        Patient born = patient("FAKE-DOE", "JANE", "1980-03-02", null);
        born.setId((String) null);
        Patient twin = patient("FAKE-DOE", "PAT", "1980-02-03", null);
        twin.setId((String) null);
        Patient relative = patient("FAKE-DOE", "JOHN", "1980-02-03", null);
        relative.setId((String) null);
        relative.setBirthDate(null);
        return Stream.of(
                Arguments.of("the same name with another birth date", new Reference(born), null),
                Arguments.of("a twin", new Reference(twin), null),
                Arguments.of("the same family name without a birth date", new Reference(relative), null),
                Arguments.of("the second Patient", new Reference("Patient/fake-stranger"), stranger()),
                Arguments.of("a Patient without a name", new Reference("Patient/fake-stranger"), unnamed),
                Arguments.of("nobody of two Patients", new Reference("Patient/fake-nobody"), stranger()),
                Arguments.of("a record inside the form", new Reference(insideTheForm), null),
                Arguments.of("a record without a number inside the form", new Reference(withoutNumber), null),
                Arguments.of("a number that no chart holds", new Reference().setIdentifier(new Identifier()
                        .setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(UNKNOWN_HCN)), null));
    }

    @Test
    void shouldRefuseReferral_whenOneOfItsFormsBelongsToTheReferralOfSomebodyElse() {
        ServiceRequest other = referral("FAKE reason of the stranger");
        other.setId("fake-sr-stranger");
        other.setSubject(new Reference("Patient/fake-stranger"));
        QuestionnaireResponse answers = answers("fake-qr-2", "FAKE answer of the stranger");
        answers.addBasedOn(new Reference("ServiceRequest/fake-sr-stranger"));

        var refusal = refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referralOfJane(), jane(HCN),
                stranger(), other, answers);

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertNothingFiled(refusal);
    }

    @Test
    void shouldFileTheFormsOfItsPatient_whenMessageHoldsAnotherOneToo() {
        QuestionnaireResponse named = answers("fake-qr-2", "FAKE second answer");
        named.setSubject(new Reference("Patient/fake-partner-record"));
        QuestionnaireResponse ofItsReferral = answers("fake-qr-3", "FAKE third answer");
        ofItsReferral.addBasedOn(new Reference("ServiceRequest/" + SR));

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referralOfJane(), stranger(), jane(HCN),
                answers("fake-qr-1", "FAKE first answer"), named, ofItsReferral);

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(qrDao.findByEReferralRequestId(stored().getId()))
                .extracting(EReferralQuestionnaireResponse::getFhirQrId)
                .containsExactlyInAnyOrder("fake-qr-1", "fake-qr-2", "fake-qr-3");
        assertThat(readForm("fake-qr-2").getSubject().getReference()).isEqualTo("Patient/" + CHART);
    }

    @ParameterizedTest
    @CsvSource({
        "NOTIFY_UPDATE_SERVICE_REQUEST, true", "NOTIFY_UPDATE_SERVICE_REQUEST, false",
        "NOTIFY_DATA_CORRECTION, true", "NOTIFY_DATA_CORRECTION, false"
    })
    void shouldRefuseLaterMessage_whenItDoesNotSayWhichPatientItIsAbout(EReferralEventCode event, boolean janeFirst) {
        receiveReferral();

        var refusal = refused(event, "mh-2", referral("FAKE second reason"),
                janeFirst ? jane(HCN) : stranger(), janeFirst ? stranger() : jane(HCN));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertThat(stored().getPayloadJson()).contains("FAKE first reason");
        assertThat(stored().getPendingCorrectionAt()).isNull();
    }

    private void assertNothingFiled(EReferralMessageValidationException refusal) {
        assertThat(refusal.getMessage()).as("the reason names nobody").doesNotContain(
                "FAKE-DOE", "JANE", "FAKE-ROE", "SAM", "FAKE-STRANGER", HCN, OTHER_HCN, UNKNOWN_HCN, PATIENT_ID);
        assertThat(requestDao.findByFhirServiceRequestId(SR)).isEmpty();
    }

    /** A new referral as a partner writes it, with two patients of whom the given address belongs to its own. */
    private static String referralAbout(String subject, String address, Patient own, Patient other, boolean ownFirst) {
        own.setId(PATIENT_ID);
        if (subject != null && subject.endsWith("/_history/3")) {
            own.getMeta().setVersionId("3");
        }
        Bundle message = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), null);
        if (!ownFirst) {
            message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b12").setResource(other);
        }
        message.addEntry().setFullUrl(address).setResource(own);
        if (ownFirst) {
            message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b12").setResource(other);
        }
        return withSubject(message, subject);
    }

    /** The FHIR library would shorten the reference when it writes it. */
    private static String withSubject(Bundle message, String subject) {
        ServiceRequest referral = partOf(message, ServiceRequest.class);
        referral.setSubject(subject == null ? null : new Reference("Patient/fake-placeholder"));
        return EReferralMessageBundleBuilder.encode(message)
                .replace("Patient/fake-placeholder", Objects.toString(subject, ""));
    }

    // ---- which referral a message is about, when it holds two ------------------------------------------------------

    private static final String REFERRAL_URN = "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a02";

    @ParameterizedTest
    @ValueSource(strings = {
        REFERRAL_URN, "urn:uuid:" + SR, "ServiceRequest/" + SR, "ServiceRequest/" + SR + "/_history/3"
    })
    void shouldFileTheReferralTheHeaderNames_whenMessageHoldsAnotherOneToo(String focus) {
        receive(aboutSecondReferral(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", focus), app(EVERY_SCOPE));

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR)).isEmpty();
        assertThat(EReferralMessageBundleBuilder.encode(FhirR4RestResourceMapper.toFhirServiceRequest(stored())))
                .contains("FAKE second reason").doesNotContain("FAKE reason of Sam", "FAKE-ROE", OTHER_HCN);
    }

    @ParameterizedTest
    @ValueSource(strings = {REFERRAL_URN, "ServiceRequest/" + SR})
    void shouldChangeTheReferralTheHeaderNames_whenMessageHoldsAnotherOneToo(String focus) {
        receiveReferral();
        receiveReferralOfSam();

        receive(aboutSecondReferral(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", focus), app(EVERY_SCOPE));
        assertThat(stored().getPayloadJson()).contains("FAKE second reason");

        receive(aboutSecondReferral(EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-3", focus), app(EVERY_SCOPE));
        assertThat(stored().getPendingCorrectionAt()).isNotNull();

        receive(aboutSecondReferral(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-4", focus), app(EVERY_SCOPE));
        assertThat(stored().getCentralIntakeRoutingId()).isEqualTo(SR);

        receive(aboutSecondReferral(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-5", focus), app(EVERY_SCOPE));
        assertThat(stored().isRevoked()).isTrue();

        EReferralRequest sams = requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow();
        assertThat(sams.isRevoked()).isFalse();
        assertThat(sams.getPendingCorrectionAt()).isNull();
        assertThat(sams.getCentralIntakeRoutingId()).isNull();
        assertThat(sams.getPayloadJson()).contains("FAKE reason of Sam").doesNotContain("FAKE second reason");
    }

    /** As in the guide's sample of a service record: the header names the Task, and the Task the request. */
    @Test
    void shouldRecordTheRouting_whenHeaderNamesTheTaskOfTheReferral() {
        receiveReferral();
        receiveReferralOfSam();
        Bundle message = message(EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD, "mh-2", referralOfSam(), null);
        Task task = new Task().addBasedOn(new Reference(REFERRAL_URN));
        task.setId("fake-task");
        message.addEntry().setFullUrl("urn:uuid:fake-task").setResource(task);
        message.addEntry().setFullUrl(REFERRAL_URN).setResource(referralOfJane());
        ((MessageHeader) message.getEntryFirstRep().getResource()).setFocus(List.of(new Reference("urn:uuid:fake-task")));

        receive(message);

        assertThat(stored().getCentralIntakeRoutingId()).isEqualTo(SR);
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getCentralIntakeRoutingId()).isNull();
    }

    /** The guide's event for a referral that was split names every record. In its sample one is based on itself. */
    @ParameterizedTest(name = "other record based on {0}, first: {1}, with the referral: {2}")
    @CsvSource({
        SR + ", false, false", SR + ", false, true",
        "fake-record-b, false, false", "fake-record-b, true, false", "fake-record-b, true, true"
    })
    void shouldRecordTheRouting_whenReferralWasSplit(String otherBasedOn, boolean otherFirst, boolean withReferral) {
        receiveReferral();
        receiveReferralOfSam();
        ServiceRequest record = recordOf(SR, "fake-record-a").setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        ServiceRequest other = recordOf(otherBasedOn, "fake-record-b");
        Bundle message = message(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-2",
                otherFirst ? other : record, jane(HCN), otherFirst ? record : other);
        if (withReferral) {
            message.addEntry().setResource(referral("FAKE first reason"));
        }

        String reply = receive(naming(message, otherFirst ? other : record, otherFirst ? record : other));

        assertThat(replyOf(reply).getBasedOnFirstRep().getReference()).endsWith(SR);
        assertThat(stored().getCentralIntakeRoutingId()).isEqualTo("fake-record-a");
        assertThat(stored().getStatus()).isEqualTo("on-hold");
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getCentralIntakeRoutingId()).isNull();
    }

    @Test
    void shouldRefuseRouting_whenTheRecordsBelongToTwoReferrals() {
        receiveReferral();
        receiveReferralOfSam();
        ServiceRequest janes = recordOf(SR, "fake-record-a");
        ServiceRequest sams = recordOf(SAMS_SR, "fake-record-b");

        var refusal = refused(naming(message(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-2", janes, jane(HCN), sams),
                janes, sams), app(EVERY_SCOPE));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertThat(stored().getCentralIntakeRoutingId()).isNull();
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getCentralIntakeRoutingId()).isNull();
    }

    @Test
    void shouldAnswerUnknown_whenNoRecordOfASplitReferralIsKnown() {
        ServiceRequest one = recordOf("fake-sr-unknown", "fake-record-a");
        ServiceRequest other = recordOf("fake-sr-unknown", "fake-record-b");

        assertThat(refused(naming(message(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, "mh-2", one, jane(HCN), other),
                one, other), app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(404);
    }

    private static ServiceRequest recordOf(String basedOn, String id) {
        ServiceRequest record = referral("FAKE " + id);
        record.setId(id);
        return record.addBasedOn(new Reference("ServiceRequest/" + basedOn));
    }

    private static Bundle naming(Bundle message, ServiceRequest... named) {
        ((MessageHeader) message.getEntryFirstRep().getResource()).setFocus(Stream.of(named)
                .map(request -> new Reference("ServiceRequest/" + request.getIdPart())).toList());
        return message;
    }

    /** CARLOS keeps a referral under its id alone and later reads the message again. */
    @ParameterizedTest
    @EnumSource(value = EReferralEventCode.class, names = {"ADD_SERVICE_REQUEST", "NOTIFY_UPDATE_SERVICE_REQUEST",
        "NOTIFY_DATA_CORRECTION"})
    void shouldRefuseMessage_whenTwoReferralsInItHaveOneId(EReferralEventCode event) {
        if (event != EReferralEventCode.ADD_SERVICE_REQUEST) {
            receiveReferral();
        }
        ServiceRequest sams = referralOfSam();
        sams.setId(SR);
        ServiceRequest janes = referralOfJane();
        Bundle message = message(event, "mh-2", sams, sam(), jane(HCN));
        message.addEntry().setFullUrl(REFERRAL_URN).setResource(janes);
        ((MessageHeader) message.getEntryFirstRep().getResource()).setFocus(List.of(new Reference(REFERRAL_URN)));

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        assertThat(requestDao.findByFhirServiceRequestId(SR).map(EReferralRequest::getPayloadJson).orElse(""))
                .doesNotContain("FAKE reason of Sam");
    }

    @ParameterizedTest
    @EnumSource(value = EReferralEventCode.class, names = {"ADD_SERVICE_REQUEST", "NOTIFY_UPDATE_SERVICE_REQUEST",
        "NOTIFY_DATA_CORRECTION", "NOTIFY_ADD_SERVICE_RECORD", "REVOKE_SERVICE_REQUEST"})
    void shouldRefuseMessage_whenItHoldsTwoReferralsAndNamesNeither(EReferralEventCode event) {
        if (event != EReferralEventCode.ADD_SERVICE_REQUEST) {
            receiveReferral();
            receiveReferralOfSam();
        }

        var refusal = refused(aboutSecondReferral(event, "mh-2", "Patient/fake-partner-record"), app(EVERY_SCOPE));

        assertThat(refusal.getHttpStatus()).isEqualTo(422);
        assertThat(refusal).hasMessageContaining("MessageHeader.focus");
        List<EReferralRequest> kept = requestDao.findForWorkqueue(null, true, null, null, 10);
        assertThat(kept).as("nothing revoked").isEmpty();
        assertThat(requestDao.findForWorkqueue(null, false, null, null, 10))
                .hasSize(event == EReferralEventCode.ADD_SERVICE_REQUEST ? 0 : 2)
                .allSatisfy(referral -> {
                    assertThat(referral.getPayloadJson()).doesNotContain("FAKE second reason");
                    assertThat(referral.getPendingCorrectionAt()).isNull();
                    assertThat(referral.getCentralIntakeRoutingId()).isNull();
                });
    }

    /** What is erased cannot be brought back, so header and content must agree. */
    @Test
    void shouldNotRevoke_whenHeaderNamesAnotherReferralThanTheMessageHolds() {
        receiveReferral();
        Bundle message = message(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-2", referral("FAKE first reason"), null);
        ((MessageHeader) message.getEntryFirstRep().getResource())
                .setFocus(List.of(new Reference("ServiceRequest/" + SAMS_SR)));

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        assertThat(stored().isRevoked()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(classes = {Task.class, Appointment.class, Communication.class})
    void shouldRefusePart_whenItNamesNoneOfTwoReferrals(Class<? extends Resource> kind) {
        receiveReferral();
        receiveReferralOfSam();
        Bundle message = withTwoReferrals(kind == Task.class ? taskOf("mh-part", Task.TaskStatus.ACCEPTED, null, null)
                : kind == Appointment.class
                        ? appointmentMessage("mh-part", Appointment.AppointmentStatus.BOOKED, null)
                        : communication("mh-part", "fake-comm-1", "FAKE text about somebody"));
        switch (partOf(message, kind)) {
            case Task task -> task.setFocus(null).setBasedOn(null);
            case Appointment appointment -> appointment.setBasedOn(null);
            case Communication communication -> communication.setBasedOn(null);
            default -> throw new IllegalArgumentException(kind.getName());
        }

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        EReferralRequest sams = requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow();
        assertThat(sams.getTaskStatus()).isEqualTo("received");
        assertThat(sams.getAppointmentsJson()).isNull();
        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-1")).isEmpty();
    }

    @Test
    void shouldRecordTheTaskAndTextTheHeaderNames_whenMessageHoldsOlderOnesToo() {
        receiveReferral();
        receiveReferralOfSam();
        Bundle task = taskOf("mh-task", Task.TaskStatus.ACCEPTED, null, null);
        Task older = new Task().setStatus(Task.TaskStatus.REJECTED).addBasedOn(new Reference("ServiceRequest/" + SAMS_SR));
        older.setId("fake-task-older");
        task.getEntry().add(1, new Bundle.BundleEntryComponent().setFullUrl("urn:uuid:fake-task-older").setResource(older));
        Bundle text = communication("mh-comm", "fake-comm-2", "FAKE answer about Jane");
        Communication question = new Communication().addBasedOn(new Reference("ServiceRequest/" + SAMS_SR));
        question.setId("fake-comm-1");
        question.addPayload().setContent(new StringType("FAKE question about Sam"));
        text.getEntry().add(1, new Bundle.BundleEntryComponent().setFullUrl("urn:uuid:fake-comm-1").setResource(question));

        receive(task);
        receive(text);

        assertThat(stored().getTaskStatus()).isEqualTo("accepted");
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getTaskStatus()).isEqualTo("received");
        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-2").orElseThrow().getEreferralRequestId())
                .isEqualTo(stored().getId());
        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-1")).isEmpty();
    }

    @Test
    void shouldKnowThePatientOfTheReferral_whenItsMessageHoldsAnotherReferralFirst() {
        receive(aboutSecondReferral(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", "ServiceRequest/" + SR),
                app(EVERY_SCOPE));
        ServiceRequest update = referralOfJane();
        update.getReasonCodeFirstRep().setText("FAKE third reason");

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", update, null);

        assertThat(stored().getPayloadJson()).as("the record number is the one of Jane").contains("FAKE third reason");
        assertThat(stored().getPendingCorrectionAt()).isNull();
    }

    private static ServiceRequest referralOfSam() {
        ServiceRequest referral = referral("FAKE reason of Sam");
        referral.setId(SAMS_SR);
        referral.setSubject(new Reference("Patient/fake-partner-sam"));
        return referral;
    }

    /** A message about the referral of Jane that holds the one of Sam before it. */
    private static String aboutSecondReferral(EReferralEventCode event, String headerId, String focus) {
        ServiceRequest janes = referralOfJane();
        janes.getReasonCodeFirstRep().setText("FAKE second reason");
        Bundle message = message(event, headerId, referralOfSam(), sam());
        message.addEntry().setFullUrl(REFERRAL_URN).setResource(janes);
        message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6b12").setResource(jane(HCN));
        ((MessageHeader) message.getEntryFirstRep().getResource())
                .setFocus(List.of(new Reference("Patient/fake-placeholder")));
        return EReferralMessageBundleBuilder.encode(message).replace("Patient/fake-placeholder", focus);
    }

    // ---- which referral a Task is about ----------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
        "ServiceRequest/" + SR, "ServiceRequest/" + SR + "/_history/2", PARTNER + "/ServiceRequest/" + SR, "urn:uuid:" + SR
    })
    void shouldApplyTask_whenOnlyBasedOnNamesTheReferral(String reference) {
        receiveReferral();
        Bundle message = taskOf("mh-task", Task.TaskStatus.ACCEPTED, null, null);
        Task task = taskIn(message);
        task.setFocus(null).setBasedOn(List.of(new Reference(reference)));

        receive(message);

        assertThat(stored().getTaskStatus()).isEqualTo("accepted");
    }

    /** The second form is the one in samples of guide 1.0.0: the id of the referral, whose entry has another address. */
    @ParameterizedTest
    @ValueSource(strings = {"urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a02", "urn:uuid:" + SR})
    void shouldApplyTaskToItsOwnReferral_whenMessageHoldsAnotherOneToo(String reference) {
        receiveReferral();
        receiveReferralOfSam();
        Bundle message = withTwoReferrals(taskOf("mh-task", Task.TaskStatus.ACCEPTED, null, null));
        taskIn(message).setFocus(null).setBasedOn(List.of(new Reference(reference)));

        receive(message);

        assertThat(stored().getTaskStatus()).isEqualTo("accepted");
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getTaskStatus()).isEqualTo("received");
    }

    @ParameterizedTest
    @ValueSource(strings = {"urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a02", "urn:uuid:" + SR})
    void shouldRefuseTask_whenOnlyAnotherReferralOfTheMessageIsKnown(String reference) {
        receiveReferralOfSam();
        Bundle message = withTwoReferrals(taskOf("mh-task", Task.TaskStatus.ACCEPTED, null, null));
        taskIn(message).setFocus(null).setBasedOn(List.of(new Reference(reference)));

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(404);
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getTaskStatus()).isEqualTo("received");
    }

    @Test
    void shouldFileAppointmentWithItsReferral_whenMessageHoldsAnotherOneToo() {
        receiveReferral();
        receiveReferralOfSam();
        Bundle message = withTwoReferrals(appointmentMessage("mh-a", Appointment.AppointmentStatus.BOOKED, null));
        message.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(Appointment.class::isInstance).map(Appointment.class::cast)
                .forEach(booked -> booked.setBasedOn(List.of(new Reference("urn:uuid:" + SR))));

        receive(message);

        assertThat(appointmentStatus()).isEqualTo("booked");
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getAppointmentsJson()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "ServiceRequest/" + SR, "urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a02", "urn:uuid:" + SR
    })
    void shouldFileTextWithItsReferral_whenMessageHoldsAnotherOneToo(String reference) {
        receiveReferral();
        receiveReferralOfSam();
        Bundle message = withTwoReferrals(communication("mh-comm", "fake-comm-1", "FAKE text about Jane"));
        partOf(message, Communication.class).setBasedOn(List.of(new Reference(reference)));

        receive(message);

        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-1").orElseThrow().getEreferralRequestId())
                .isEqualTo(stored().getId());
    }

    /** The other referral in the message is a stored one of another patient, so a guess would file the part there. */
    @ParameterizedTest
    @ValueSource(classes = {Task.class, Appointment.class, Communication.class})
    void shouldRefusePart_whenItsReferralIsUnknownButAnotherIsInTheMessage(Class<? extends Resource> kind) {
        receiveReferralOfSam();
        Bundle message = kind == Task.class ? taskOf("mh-part", Task.TaskStatus.ACCEPTED, null, null)
                : kind == Appointment.class
                        ? appointmentMessage("mh-part", Appointment.AppointmentStatus.BOOKED, null)
                        : communication("mh-part", "fake-comm-1", "FAKE text about somebody else");
        List<Reference> unknown = List.of(new Reference("urn:uuid:fake-sr-unknown"));
        switch (partOf(message, kind)) {
            case Task task -> task.setFocus(null).setBasedOn(unknown);
            case Appointment appointment -> appointment.setBasedOn(unknown);
            case Communication communication -> communication.setBasedOn(unknown);
            default -> throw new IllegalArgumentException(kind.getName());
        }
        ServiceRequest sams = referral("FAKE reason of Sam");
        sams.setId(SAMS_SR);
        message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a01").setResource(sams);

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        EReferralRequest kept = requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow();
        assertThat(kept.getTaskStatus()).isEqualTo("received");
        assertThat(kept.getAppointmentsJson()).isNull();
        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-1")).isEmpty();
    }

    @Test
    void shouldRefuseMessage_whenOneOfItsAppointmentsNamesAnUnknownReferral() {
        receiveReferral();
        Bundle message = appointmentMessage("mh-a", Appointment.AppointmentStatus.BOOKED, null);
        Appointment second = appointment(Appointment.AppointmentStatus.BOOKED);
        second.setId("fake-appt-unknown");
        second.setBasedOn(List.of(new Reference("urn:uuid:fake-sr-unknown")));
        message.addEntry().setFullUrl(PARTNER + "/Appointment/fake-appt-unknown").setResource(second);

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        assertThat(stored().getAppointmentsJson()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ServiceRequest/" + SR, "urn:uuid:" + SR})
    void shouldRecordTheRouting_whateverFormNamesTheReferral(String reference) {
        receiveReferral();
        Bundle message = messageAbout(EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD, SR);
        partOf(message, ServiceRequest.class).setBasedOn(List.of(new Reference(reference)));

        receive(message);

        assertThat(stored().getCentralIntakeRoutingId()).isEqualTo("fake-sr-routed");
    }

    private static <T extends Resource> T partOf(Bundle message, Class<T> kind) {
        return message.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(kind::isInstance).map(kind::cast).findFirst().orElseThrow();
    }

    @Test
    void shouldAnswerAlike_whenUuidNamesReferralUnknownOrNotPermitted() {
        receiveReferralOfSam();
        when(security.isAllowedAccessToPatientRecord(any(), eq(OTHER_CHART))).thenReturn(false);
        Bundle unknown = taskOf("mh-task-1", Task.TaskStatus.ACCEPTED, null, null);
        taskIn(unknown).setFocus(null).setBasedOn(List.of(new Reference("urn:uuid:fake-sr-unknown")));
        Bundle notPermitted = taskOf("mh-task-2", Task.TaskStatus.ACCEPTED, null, null);
        taskIn(notPermitted).setFocus(null).setBasedOn(List.of(new Reference("urn:uuid:" + SAMS_SR)));

        var answer = refused(unknown, app(EVERY_SCOPE));

        assertThat(refused(notPermitted, app(EVERY_SCOPE)))
                .hasMessage(answer.getMessage())
                .extracting(EReferralMessageValidationException::getHttpStatus).isEqualTo(answer.getHttpStatus());
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getTaskStatus()).isEqualTo("received");
    }

    /** Adds the referral of the other patient and then the one the message is about. */
    private static Bundle withTwoReferrals(Bundle message) {
        ServiceRequest other = referral("FAKE reason of Sam");
        other.setId(SAMS_SR);
        message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a01").setResource(other);
        message.addEntry().setFullUrl("urn:uuid:0c9c6b5e-6a7e-4b53-9d1f-0d0d8a3f6a02")
                .setResource(referral("FAKE first reason"));
        return message;
    }

    @Test
    void shouldRefuseTask_whenItNamesNoReferral() {
        receiveReferral();
        Bundle message = taskOf("mh-task", Task.TaskStatus.ACCEPTED, null, null);
        taskIn(message).setFocus(new Reference("Patient/fake-partner-record")).setBasedOn(null);

        assertThat(refused(message, app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(422);
        assertThat(stored().getTaskStatus()).isNotEqualTo("accepted");
    }

    // ---- what happens to a queued message while it is being sent ---------------------------------------------------

    @ParameterizedTest
    @ValueSource(ints = {503, 400})
    void shouldLeaveMessageCancelled_whenReferralIsRevokedWhileItIsSent(int answer) {
        receiveReferral();
        queue("mh-out-1");
        whenSent(() -> revocation.revokeAndErasePhi(SR, "999998", null, "corr", false), answer);

        var sweep = delivery.processDueRetries();

        assertThat(outbound("mh-out-1").getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_CANCELLED);
        assertThat(outbound("mh-out-1").getErrorCategory()).isEqualTo("SERVICE_REQUEST_REVOKED");
        assertThat(outbound("mh-out-1").getNextRetryAt()).isNull();
        assertThat(messageLogDao.findDeadLettered(50)).as("nothing for the administrator to look into").isEmpty();
        assertThat(sweep.rescheduled() + sweep.deadLettered()).isZero();
    }

    @Test
    void shouldRecordMessageAsSent_whenPartnerTookItBeforeRevocation() {
        receiveReferral();
        queue("mh-out-1");
        whenSent(() -> revocation.revokeAndErasePhi(SR, "999998", null, "corr", false), 200);

        assertThat(delivery.processDueRetries().delivered()).isEqualTo(1);

        assertThat(outbound("mh-out-1").getOutcome()).as("the partner has it").isEqualTo(EReferralMessageLog.OUTCOME_SENT);
        assertThat(outbound("mh-out-1").getErrorCategory()).isNull();
    }

    @Test
    void shouldKeepResultOfOtherServer_whenItTookTheMessageOver() {
        receiveReferral();
        queue("mh-out-1");
        EReferralRetryWorkerService otherServer = otherServer();
        AtomicInteger sends = new AtomicInteger();
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenAnswer(call -> {
            if (sends.incrementAndGet() > 1) {
                return answered(200);
            }
            // This server stands still for longer than its reservation lasts.
            now = now.plus(Duration.ofMinutes(6));
            session.clear();
            assertThat(otherServer.processDueRetries().delivered()).isEqualTo(1);
            return answered(503);
        });

        delivery.processDueRetries();

        assertThat(outbound("mh-out-1").getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_SENT);
        assertThat(outbound("mh-out-1").getRetryCount()).isZero();
    }

    @Test
    void shouldLeaveTheReservation_whenOtherServerIsStillSending() {
        receiveReferral();
        queue("mh-out-1");
        LocalDateTime[] otherReservation = new LocalDateTime[1];
        whenSent(() -> {
            // This server stands still for longer than its reservation lasts, and the other one starts to send.
            now = now.plus(Duration.ofMinutes(6));
            LocalDateTime claimedAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
            otherReservation[0] = claimedAt.plusMinutes(5);
            assertThat(messageLogDao.claimForDelivery(
                    messageLogDao.findOutbound("mh-out-1").orElseThrow().getId(), claimedAt, otherReservation[0]))
                    .isEqualTo(1);
        }, 503);

        assertThat(delivery.processDueRetries().rescheduled()).isZero();

        EReferralMessageLog taken = outbound("mh-out-1");
        assertThat(taken.getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_IN_FLIGHT);
        assertThat(taken.getNextRetryAt()).as("the time of the other server").isEqualTo(otherReservation[0]);
        assertThat(taken.getRetryCount()).isZero();
    }

    @Test
    void shouldSendEachMessageOnce_whenOtherServerLooksDuringALongRun() {
        receiveReferral();
        List<String> queued = IntStream.rangeClosed(1, 10).mapToObj(i -> "mh-out-" + i).toList();
        queued.forEach(this::queue);
        EReferralRetryWorkerService otherServer = otherServer();
        List<String> sent = new ArrayList<>();
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenAnswer(call -> {
            sent.add(call.<Bundle>getArgument(2).getEntryFirstRep().getResource().getIdElement().getIdPart());
            now = now.plusSeconds(40);
            if (sent.size() == queued.size()) {
                session.clear();
                otherServer.processDueRetries();
            }
            return answered(200);
        });

        assertThat(delivery.processDueRetries().delivered()).isEqualTo(queued.size());

        assertThat(sent).containsExactlyInAnyOrderElementsOf(queued);
    }

    @Test
    void shouldWaitTheFullTime_whenPartnerWasSlowToFail() {
        receiveReferral();
        queue("mh-out-1");
        now = Instant.parse("2027-01-04T14:30:00.123456789Z");
        whenSent(() -> now = now.plusSeconds(40), 503);

        assertThat(delivery.processDueRetries().rescheduled()).isEqualTo(1);

        EReferralMessageLog tried = outbound("mh-out-1");
        assertThat(tried.getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        assertThat(tried.getRetryCount()).isEqualTo(1);
        assertThat(tried.getNextRetryAt()).as("a minute after the attempt ended")
                .isEqualTo(LocalDateTime.parse("2027-01-04T14:31:40.123"));
    }

    // ---- one message twice, and two messages with one id -----------------------------------------------------------

    @Test
    void shouldRepeatFirstAnswer_whenMessageArrivesTwice() {
        Bundle message = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), jane(HCN));
        String first = receive(message);
        now = now.plus(Duration.ofMinutes(1));

        assertThat(receive(message)).isEqualTo(first);
        assertThat(messageLogDao.findRecent(100)).hasSize(1);
    }

    @Test
    void shouldRefuseMessage_whenItsHeaderIdBelongsToAnotherMessage() {
        receiveReferral();

        assertThat(refused(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-1", referral("FAKE"), null).getHttpStatus())
                .as("never answered as revoked while the referral is still here").isEqualTo(409);
        assertThat(stored().isRevoked()).isFalse();

        ServiceRequest other = referral("FAKE other reason");
        other.setId("fake-sr-2");
        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", other, jane(HCN)).getHttpStatus())
                .isEqualTo(409);
        assertThat(requestDao.findByFhirServiceRequestId("fake-sr-2")).isEmpty();
    }

    @Test
    void shouldProcessResentMessage_whenItsBundleIsNew() {
        receiveReferral();

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE second reason"), jane(HCN));
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE third reason"), jane(HCN));

        assertThat(stored().getPayloadJson()).contains("FAKE third reason");
        assertThat(messageLogDao.findRecent(100)).hasSize(2);
    }

    @Test
    void shouldKeepPartnersApart_whenTheyUseTheSameHeaderId() {
        receiveReferral();
        Bundle revocation = message(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-1", referral("FAKE"), null);
        ((MessageHeader) revocation.getEntryFirstRep().getResource()).getSource()
                .setEndpoint("https://another-partner.example.test/fhir/r4");

        receive(revocation);

        assertThat(stored().isRevoked()).as("one gateway client carries both partners").isTrue();
    }

    @Test
    void shouldProcessMessage_whenThisClinicSentOneWithTheSameHeaderId() {
        receiveReferral();
        EReferralMessageLog sent = new EReferralMessageLog();
        sent.setMessageHeaderId("mh-2");
        sent.setEventCode(EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER.getCode());
        sent.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        sent.setServiceRequestRef(SR);
        sent.setCorrelationId("corr");
        sent.setOutcome(EReferralMessageLog.OUTCOME_SENT);
        sent.setCreatedAt(LocalDateTime.of(2027, 1, 4, 14, 0));
        sent.setLastUpdateDate(LocalDateTime.of(2027, 1, 4, 14, 0));
        messageLogDao.persist(sent);

        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referral("FAKE second reason"), jane(HCN));

        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
    }

    @Test
    void shouldRefuseSecondReferral_whenItsIdIsTakenByOtherContent() {
        receiveReferral();

        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-2", referral("FAKE other reason"), jane(HCN))
                .getHttpStatus()).as("not answered as recorded").isEqualTo(409);

        assertThat(send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-3", referral("FAKE first reason"), jane(HCN)))
                .contains("already recorded");
        assertThat(messageLogDao.findRecent(100)).hasSize(2);
    }

    // ---- who may change a referral ---------------------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(EReferralEventCode.class)
    void shouldRefuseEveryEvent_whenClinicianMayNotWriteConsultations(EReferralEventCode event) {
        receiveReferral();
        when(security.hasPrivilege(any(), eq("_con"), eq("w"), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_ereferral"), eq("w"), any())).thenReturn(false);

        assertThat(refused(messageAbout(event, SR), app(EVERY_SCOPE)).getHttpStatus()).isEqualTo(403);

        assertThat(messageLogDao.findRecent(100)).hasSize(1);
    }

    @Test
    void shouldRejectEvent_whenSystemWithoutClinicianSendsIt() {
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);
        SmartPrincipal system = new SmartPrincipal(
                "grant-1", "client-1", null, null, null, null, null, "system/ServiceRequest.cruds", null, "NATIVE_MFA");

        Bundle request = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), jane(HCN));
        assertThat(refused(request, system).getHttpStatus()).isEqualTo(403);
        assertThat(messageLogDao.findRecent(100)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "ADD_SERVICE_REQUEST, user/Bundle.c, false",
        "ADD_SERVICE_REQUEST, user/ServiceRequest.c, true",
        "ADD_SERVICE_REQUEST, user/ServiceRequest.d, false",
        "NOTIFY_ADD_APPOINTMENT, user/Bundle.c, false",
        "NOTIFY_ADD_APPOINTMENT, user/Appointment.c, true",
        "SEND_COMMUNICATION_FROM_PROVIDER, user/ServiceRequest.c, false",
        "SEND_COMMUNICATION_FROM_PROVIDER, user/Communication.c, true",
        "NOTIFY_ADD_PROCESS_REQUEST, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_ADD_PROCESS_REQUEST, user/ServiceRequest.u, false",
        "NOTIFY_ADD_PROCESS_REQUEST, user/Task.c, true",
        "NOTIFY_ADD_SERVICE_RECORD, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_ADD_SERVICE_RECORD, user/ServiceRequest.u, true",
        "NOTIFY_UPDATE_SERVICE_REQUEST, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_UPDATE_SERVICE_REQUEST, user/ServiceRequest.u, true",
        "NOTIFY_DATA_CORRECTION, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_DATA_CORRECTION, user/ServiceRequest.u, true",
        "NOTIFY_UPDATE_SERVICE_RECORD, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_UPDATE_PROCESS_REQUEST, user/Bundle.c user/ServiceRequest.crs, false",
        "NOTIFY_UPDATE_PROCESS_REQUEST, user/ServiceRequest.u, false",
        "NOTIFY_UPDATE_PROCESS_REQUEST, user/Task.u, true",
        "REVOKE_SERVICE_REQUEST, user/Bundle.c user/ServiceRequest.crs, false",
        "REVOKE_SERVICE_REQUEST, user/ServiceRequest.u, false",
        "REVOKE_SERVICE_REQUEST, user/ServiceRequest.d, true"
    })
    void shouldDecideOnEvent_byScopeOfApp(EReferralEventCode event, String scopes, boolean accepted) {
        receiveReferral();
        Bundle message = messageAbout(event, SR);

        if (accepted) {
            receive(message, app(scopes));
            assertThat(messageLogDao.findRecent(100)).hasSize(2);
        } else {
            assertThat(refused(message, app(scopes)).getHttpStatus()).isEqualTo(403);
            assertThat(stored().isRevoked()).isFalse();
        }
    }

    @Test
    void shouldRefuseChangedAppointment_whenAppMayOnlyCreate() {
        receiveReferral();
        SmartPrincipal creator = app("user/Appointment.c");
        receive(appointmentMessage("mh-a", Appointment.AppointmentStatus.BOOKED, null), creator);
        receive(appointmentMessage("mh-b", Appointment.AppointmentStatus.BOOKED, null), creator);

        assertThat(refused(appointmentMessage("mh-c", Appointment.AppointmentStatus.CANCELLED, null), creator)
                .getHttpStatus()).isEqualTo(403);
        assertThat(appointmentStatus()).isEqualTo("booked");

        receive(appointmentMessage("mh-c", Appointment.AppointmentStatus.CANCELLED, null), app("user/Appointment.u"));
        assertThat(appointmentStatus()).isEqualTo("cancelled");
    }

    @Test
    void shouldLimitUpdateToLaunchPatient_whenOnlyPatientScopeAllowsIt() {
        receiveReferralOfSam();
        Bundle update = messageAbout(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, SAMS_SR);

        assertThat(refused(update, app("user/ServiceRequest.c patient/ServiceRequest.u")).getHttpStatus()).isEqualTo(404);

        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().getPayloadJson())
                .contains("FAKE reason of Sam");
    }

    // ---- the id a partner gives a referral ------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ON:2026", "a b", "FAKE-\u00c9t\u00e9-1", "v1|2", "fake_sr_2", "OTHERCLINIC/" + SR,
        "0123456789-0123456789-0123456789-0123456789-0123456789-0123456789"})
    void shouldRefuseReferral_whenItsIdBreaksTheFhirRule(String id) {
        receiveReferral();

        for (EReferralEventCode event : List.of(
                EReferralEventCode.ADD_SERVICE_REQUEST, EReferralEventCode.REVOKE_SERVICE_REQUEST)) {
            for (String sent : List.of(withServiceRequestId(event, id),
                    withServiceRequestAddress(event, PARTNER + "/ServiceRequest/" + id))) {
                var refusal = catchThrowableOfType(EReferralMessageValidationException.class,
                        () -> messaging.processInboundMessage(sent, app(EVERY_SCOPE), "corr"));

                assertThat(refusal).as(event + " is refused").isNotNull();
                assertThat(refusal.getHttpStatus()).isEqualTo(422);
                assertThat(refusal.getErrorCategory()).isEqualTo("INVALID_SERVICE_REQUEST_ID");
                assertThat(refusal.getMessage()).as("says what an id looks like").contains("64").doesNotContain(id);
            }
        }

        assertThat(stored().isRevoked()).as("the referral of somebody else").isFalse();
        assertThat(messageLogDao.findRecent(100)).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
        "https://partner.example.test/fhir/r4/ServiceRequest/fake-sr-2/_history/3, fake-sr-2",
        "urn:uuid:7f7ad826-f47b-4c18-9d4a-bd3d0988ad3b, 7f7ad826-f47b-4c18-9d4a-bd3d0988ad3b"})
    void shouldTakeIdFromAddress_whenReferralCarriesNone(String address, String id) {
        messaging.processInboundMessage(
                withServiceRequestAddress(EReferralEventCode.ADD_SERVICE_REQUEST, address), app(EVERY_SCOPE), "corr");

        assertThat(requestDao.findByFhirServiceRequestId(id)).isPresent();
    }

    @Test
    void shouldLetPartnerWithdrawReferral_whenItsIdWasAcceptedEarlier() {
        receiveReferral();
        session.createMutationQuery("update EReferralRequest set fhirServiceRequestId = 'ON:2026'").executeUpdate();
        session.clear();
        String withdrawal = withServiceRequestId(EReferralEventCode.REVOKE_SERVICE_REQUEST, "ON:2026")
                .replace("ServiceRequest/fake-placeholder", "ServiceRequest/ON:2026");

        when(security.isAllowedAccessToPatientRecord(any(), eq(CHART))).thenReturn(false);
        assertThat(catchThrowableOfType(EReferralMessageValidationException.class,
                () -> messaging.processInboundMessage(withdrawal, app(EVERY_SCOPE), "corr")).getHttpStatus())
                .as("does not tell that the referral exists").isEqualTo(422);

        when(security.isAllowedAccessToPatientRecord(any(), eq(CHART))).thenReturn(true);
        messaging.processInboundMessage(withdrawal, app(EVERY_SCOPE), "corr");

        assertThat(requestDao.findByFhirServiceRequestId("ON:2026").orElseThrow().isRevoked()).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = EReferralEventCode.class, names = {"NOTIFY_UPDATE_PROCESS_REQUEST", "NOTIFY_ADD_APPOINTMENT",
        "SEND_COMMUNICATION_FROM_PROVIDER", "NOTIFY_ADD_SERVICE_RECORD"})
    void shouldFindReferral_whenReferenceNamesItsVersion(EReferralEventCode event) {
        receiveReferral();

        messaging.processInboundMessage(withVersionedReferences(messageAbout(event, SR)), app(EVERY_SCOPE), "corr");

        assertThat(messageLogDao.findRecent(100)).hasSize(2)
                .extracting(EReferralMessageLog::getServiceRequestRef).containsOnly(SR);
    }

    @Test
    void shouldWithdrawReferral_whenOnlyFocusNamesItsVersion() {
        receiveReferral();
        Bundle withdrawal = messageAbout(EReferralEventCode.REVOKE_SERVICE_REQUEST, SR);
        withdrawal.getEntry().removeIf(entry -> entry.getResource() instanceof ServiceRequest);

        messaging.processInboundMessage(withVersionedReferences(withdrawal), app(EVERY_SCOPE), "corr");

        assertThat(stored().isRevoked()).isTrue();
    }

    // ---- what the audit keeps of a refused or repeated message ------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = EReferralEventCode.class, mode = EnumSource.Mode.EXCLUDE, names = "ADD_SERVICE_REQUEST")
    void shouldAuditTheRefusal_underThePatientOfTheReferral(EReferralEventCode event) {
        receiveReferralOfSam();
        when(security.isAllowedAccessToPatientRecord(any(), eq(OTHER_CHART))).thenReturn(false);

        // The sender is told that the referral is unknown, or that its withdrawal was noted.
        catchThrowable(() -> receive(messageAbout(event, SAMS_SR)));

        verifyRefusalAudited(event, OTHER_CHART, "CHART_ACCESS_DENIED");
    }

    @ParameterizedTest
    @EnumSource(EReferralEventCode.class)
    void shouldAuditTheRefusal_ofACallerWithoutPermissionOrRight(EReferralEventCode event) {
        refused(messageAbout(event, SR), app("user/Patient.rs"));
        verifyRefusalAudited(event, null, "INSUFFICIENT_SCOPE");

        when(security.hasPrivilege(any(), eq("_con"), eq("w"), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_ereferral"), eq("w"), any())).thenReturn(false);
        refused(messageAbout(event, SR), app(EVERY_SCOPE));
        verifyRefusalAudited(event, null, "CONSULTATION_ACCESS_DENIED");
    }

    @Test
    void shouldAuditARepeatedMessage_underThePatientOfTheReferral() {
        receiveReferralOfSam();
        Bundle update = messageAbout(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, SAMS_SR);

        receive(update);
        receive(update);

        verify(audit).recordInTransaction(eq("999998"), eq(OTHER_CHART), contains("notify-update-service-request"), any(),
                eq("client-1"), eq("SUCCESS"), eq("corr"), isNull());
        verify(audit).recordInTransaction(eq("999998"), eq(OTHER_CHART), contains("notify-update-service-request"), any(),
                eq("client-1"), eq("IDEMPOTENT_REPLAY"), eq("corr"), isNull());
    }

    @Test
    void shouldAuditTheRefusal_ofAnUnreadMessage() {
        var request = new MockHttpServletRequest("POST", "/carlos/fhir/r4/$process-message");

        assertThatThrownBy(() -> new FhirProcessMessageDispatcher(messaging).handle(
                request, new MockHttpServletResponse(), app("user/Patient.rs"), "/$process-message", "corr"))
                .isInstanceOf(SmartProtocolException.class);

        verify(audit).record(eq("999998"), isNull(), eq("FHIR_PROCESS_MESSAGE:UNREAD"), isNull(), eq("client-1"),
                eq("DENIED"), eq("corr"), eq("INSUFFICIENT_SCOPE"));
    }

    private void verifyRefusalAudited(EReferralEventCode event, Integer chart, String reason) {
        verify(audit).record(eq("999998"), eq(chart), eq("FHIR_PROCESS_MESSAGE:" + event.getCode()), any(),
                eq("client-1"), eq("DENIED"), eq("corr"), eq(reason));
    }

    // ---- referrals the sender may not know about -------------------------------------------------------------------

    @ParameterizedTest
    @EnumSource(value = EReferralEventCode.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"ADD_SERVICE_REQUEST", "REVOKE_SERVICE_REQUEST"})
    void shouldAnswerAlike_whenReferralIsUnknownOrNotPermitted(EReferralEventCode event) {
        receiveReferralOfSam();
        when(security.isAllowedAccessToPatientRecord(any(), eq(OTHER_CHART))).thenReturn(false);

        var unknown = refused(messageAbout(event, "fake-sr-unknown"), app(EVERY_SCOPE));
        var notPermitted = refused(messageAbout(event, SAMS_SR), app(EVERY_SCOPE));

        assertThat(notPermitted.getHttpStatus()).isEqualTo(404).isEqualTo(unknown.getHttpStatus());
        assertThat(notPermitted.getMessage()).isEqualTo(unknown.getMessage());
        assertThat(notPermitted.getErrorCategory()).isEqualTo(unknown.getErrorCategory());
    }

    @Test
    void shouldAnswerWithdrawalAlike_whenReferralIsUnknownOrNotPermitted() {
        receiveReferralOfSam();
        when(security.isAllowedAccessToPatientRecord(any(), eq(OTHER_CHART))).thenReturn(false);

        Task unknown = replyOf(receive(messageAbout(EReferralEventCode.REVOKE_SERVICE_REQUEST, "fake-sr-unknown")));
        Task notPermitted = replyOf(receive(messageAbout(EReferralEventCode.REVOKE_SERVICE_REQUEST, SAMS_SR)));

        assertThat(unknown.getStatus()).as("nothing was cancelled").isNotEqualTo(Task.TaskStatus.CANCELLED);
        assertThat(unknown.getStatusReason().getText()).contains("recorded", "nothing was erased");
        assertThat(notPermitted.getStatus()).isEqualTo(unknown.getStatus());
        assertThat(notPermitted.getStatusReason().getText()).isEqualTo(unknown.getStatusReason().getText());
        assertThat(requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow().isRevoked()).isFalse();
        verify(audit, never()).record(any(), any(), contains("revoke-service-request"), any(), any(), eq("SUCCESS"), any(), any());
    }

    @Test
    void shouldRefuseReferral_whenItsSenderHasWithdrawnIt() {
        receive(messageAbout(EReferralEventCode.REVOKE_SERVICE_REQUEST, SR));

        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-late", referral("FAKE first reason"), jane(HCN))
                .getHttpStatus()).isEqualTo(409);
        assertThat(requestDao.findByFhirServiceRequestId(SR)).isEmpty();

        Bundle ofAnother = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-late", referral("FAKE first reason"), jane(HCN));
        ((MessageHeader) ofAnother.getEntryFirstRep().getResource()).getSource()
                .setEndpoint("https://another-partner.example.test/fhir/r4");
        receive(ofAnother);
        assertThat(stored().isRevoked()).as("nobody else can block a referral by its id").isFalse();
    }

    @Test
    void shouldEraseReferral_whenWithdrawalIsSentAgainAndNowPermitted() {
        receiveReferralOfSam();
        Bundle withdrawal = messageAbout(EReferralEventCode.REVOKE_SERVICE_REQUEST, SAMS_SR);
        SmartPrincipal fromJane = openedFrom(CHART, "patient/ServiceRequest.cruds");
        SmartPrincipal fromSam = openedFrom(OTHER_CHART, "patient/ServiceRequest.cruds");
        String first = receive(withdrawal, fromJane);
        assertThat(receive(withdrawal, fromJane)).as("still closed to the sender").isEqualTo(first);

        assertThat(replyOf(receive(withdrawal, fromSam)).getStatus()).isEqualTo(Task.TaskStatus.CANCELLED);

        EReferralRequest erased = requestDao.findByFhirServiceRequestId(SAMS_SR).orElseThrow();
        assertThat(erased.isRevoked()).isTrue();
        assertThat(erased.getPayloadJson()).isNull();
        assertThat(replyOf(receive(withdrawal, fromSam)).getStatus())
                .as("from now on this answer is repeated").isEqualTo(Task.TaskStatus.CANCELLED);
    }

    // ---- the state the performer reports ---------------------------------------------------------------------------

    @Test
    void shouldKeepNewerStatus_whenOlderTaskArrivesLate() {
        receiveReferral();
        receive(taskOf("mh-a", Task.TaskStatus.COMPLETED, "2027-01-04T12:00:00Z", null));

        String late = receive(taskOf("mh-b", Task.TaskStatus.INPROGRESS, "2027-01-04T11:00:00Z", null));

        assertThat(stored().getTaskStatus()).isEqualTo("completed");
        assertThat(replyOf(late).getStatus()).isEqualTo(Task.TaskStatus.COMPLETED);
        assertThat(messageLogDao.findRecent(100)).as("the late message is recorded").hasSize(3);

        receive(taskOf("mh-c", Task.TaskStatus.INPROGRESS, "2027-01-04T13:00:00Z", null));
        assertThat(stored().getTaskStatus()).as("a newer message may reopen").isEqualTo("in-progress");
        assertThat(requestDao.findForWorkqueue(null, false, null, null, 10)).hasSize(1);
    }

    @Test
    void shouldOrderTasksByMessageTime_whenTheyCarryNoTimeOfTheirOwn() {
        receiveReferral();
        receive(taskOf("mh-a", Task.TaskStatus.COMPLETED, null, "2027-01-04T12:00:00Z"));

        receive(taskOf("mh-b", Task.TaskStatus.INPROGRESS, null, "2027-01-04T11:00:00Z"));

        assertThat(stored().getTaskStatus()).isEqualTo("completed");
    }

    @Test
    void shouldStoreCancelledAppointment_whenItsTaskIsOlderThanTheLastOne() {
        receiveReferral();
        receive(appointmentMessage("mh-a", Appointment.AppointmentStatus.BOOKED, "2027-01-04T09:00:00Z"));
        receive(taskOf("mh-b", Task.TaskStatus.COMPLETED, "2027-01-04T11:00:00Z", null));

        Bundle news = taskOf("mh-c", Task.TaskStatus.INPROGRESS, "2027-01-04T10:30:00Z", "2027-01-04T12:00:00Z");
        news.addEntry().setResource(appointment(Appointment.AppointmentStatus.CANCELLED));
        receive(news);

        assertThat(appointmentStatus()).as("the message is the newest").isEqualTo("cancelled");
        assertThat(stored().getTaskStatus()).as("its Task is not").isEqualTo("completed");
    }

    @Test
    void shouldKeepNewerAppointment_whenOlderReportArrivesLate() {
        receiveReferral();
        receive(appointmentMessage("mh-a", Appointment.AppointmentStatus.CANCELLED, "2027-01-04T12:00:00Z"));

        String late = receive(appointmentMessage("mh-b", Appointment.AppointmentStatus.BOOKED, "2027-01-04T11:00:00Z"));

        assertThat(appointmentStatus()).isEqualTo("cancelled");
        assertThat(replyOf(late).getStatusReason().getText()).contains("newer");

        receive(appointmentMessage("mh-c", Appointment.AppointmentStatus.BOOKED, "2027-01-04T13:00:00Z"));
        assertThat(appointmentStatus()).as("a newer message may book it again").isEqualTo("booked");
    }

    @Test
    void shouldKeepTaskStatus_whenAcceptedUpdateChangesTheRequest() throws Exception {
        receiveReferral();
        ServiceRequest paused = referral("FAKE second reason");
        paused.setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        Bundle update = message(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", paused, jane(UNKNOWN_HCN));
        update.setTimestampElement(new InstantType("2027-01-04T10:00:00Z"));
        receive(update);
        receive(taskOf("mh-task", Task.TaskStatus.COMPLETED, "2027-01-04T11:00:00Z", null));

        assertThat(statusShownAsChange()).extracting(ChangedValue::current, ChangedValue::proposed)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("active", "on-hold"));
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE second reason");
        assertThat(stored().getStatus()).as("the one who asked paused the request").isEqualTo("on-hold");
        assertThat(stored().getTaskStatus()).as("the specialist had finished by then").isEqualTo("completed");
        assertThat(requestDao.findForWorkqueue(null, true, null, null, 10)).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(value = Task.TaskStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "NULL")
    void shouldLeaveRequestStatus_whateverTheTaskReports(Task.TaskStatus status) {
        receiveReferral();
        ServiceRequest paused = referral("FAKE first reason");
        paused.setStatus(ServiceRequest.ServiceRequestStatus.ONHOLD);
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-hold", paused, jane(HCN));

        report("mh-task", status);

        assertThat(FhirR4RestResourceMapper.toFhirServiceRequest(stored()).getStatus())
                .as("the status an application reads belongs to the one who asked")
                .isEqualTo(ServiceRequest.ServiceRequestStatus.ONHOLD);
        assertThat(FhirR4RestResourceMapper.toFhirTask(stored()).getStatus()).isEqualTo(status);
        assertThat(stored().getStatus()).isEqualTo("on-hold");
        assertThat(stored().getPayloadJson()).isNotNull();
        boolean closed = status == Task.TaskStatus.CANCELLED || status == Task.TaskStatus.COMPLETED;
        assertThat(requestDao.findForWorkqueue(null, closed, null, null, 10)).hasSize(1);
        assertThat(requestDao.findForWorkqueue(null, !closed, null, null, 10)).isEmpty();
    }

    // ---- the forms of a referral, as an application reads them -----------------------------------------------------

    @Test
    void shouldNameTheChart_whenPartnersPatientNumberIsAnotherChartHere() {
        Patient jane = jane(HCN);
        jane.setId(String.valueOf(OTHER_CHART));
        ServiceRequest referral = referral("FAKE first reason");
        referral.setSubject(new Reference("Patient/" + OTHER_CHART));
        QuestionnaireResponse answers = answers("fake-qr-1", "FAKE first answer");
        answers.setSubject(new Reference("Patient/" + OTHER_CHART)).addBasedOn(new Reference("ServiceRequest/" + SR));
        Bundle bundle = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral, jane, answers);
        for (var entry : bundle.getEntry()) {
            Resource resource = entry.getResource();
            if (!(resource instanceof MessageHeader)) {
                entry.setFullUrl(PARTNER + "/" + resource.fhirType() + "/" + resource.getIdElement().getIdPart());
            }
        }
        ((MessageHeader) bundle.getEntryFirstRep().getResource()).getFocusFirstRep()
                .setReference(PARTNER + "/ServiceRequest/" + SR);
        receive(bundle);
        String storedAnswers = qrDao.findByFhirQrId("fake-qr-1").orElseThrow().getResponseJson();

        QuestionnaireResponse read = readForm("fake-qr-1");

        assertThat(read.getSubject().getReference()).as("not the chart of somebody else")
                .isEqualTo("Patient/" + CHART);
        assertThat(read.getBasedOnFirstRep().getReference()).isEqualTo("ServiceRequest/" + SR);
        assertThat(read.getItemFirstRep().getAnswerFirstRep().getValueStringType().getValue()).isEqualTo("FAKE first answer");
        assertThat(qrDao.findByFhirQrId("fake-qr-1").orElseThrow().getResponseJson())
                .as("reading the form leaves the stored answers intact").isEqualTo(storedAnswers);
        assertThat(stored().getPayloadJson()).as("the original reference from the partner")
                .contains("Patient/" + OTHER_CHART);
    }

    @Test
    void shouldNotNameTheChart_whenFormIsAboutSomebodyElse() throws Exception {
        receiveReferral();
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-2", referralOfJane(), jane(HCN),
                stranger(), answersOfStranger("fake-qr-2"));
        decide("accept", stored().getPendingCorrectionAt());

        assertThat(readForm("fake-qr-2").getSubject().hasReference()).isFalse();
    }

    // ---- a patient the specialist wants to see ---------------------------------------------------------------------

    @Test
    void shouldKeepCompletedConsultOpen_untilSpecialistReportsAgain() {
        receiveReferral();

        receive(consultAnswer("mh-answer", "2027-01-04T12:00:00Z", true));

        assertThat(stored().getTaskStatus()).as("the published form of this answer").isEqualTo("completed");
        assertThat(workqueue(false)).as("somebody still has to act").containsExactly(SR);
        assertThat(workqueue(true)).isEmpty();

        // Both reports were written before the first one arrived here.
        receive(taskOf("mh-later", Task.TaskStatus.COMPLETED, "2027-01-04T12:05:00Z", null));

        assertThat(communicationDao.findNeedsToBeSeen(List.of(stored().getId()))).as("the answer is kept").hasSize(1);
        assertThat(workqueue(true)).containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    @Test
    void shouldCloseCompletedConsult_whenPatientNeedNotBeSeen() {
        receiveReferral();
        receive(consultAnswer("mh-yes", "2027-01-04T12:00:00Z", true));

        receive(consultAnswer("mh-no", "2027-01-04T12:05:00Z", false));

        assertThat(workqueue(true)).containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldApplyLatestLateAnswer_regardlessOfArrivalOrder(boolean yesFirst) {
        receiveReferral();
        receive(taskOf("mh-report", Task.TaskStatus.COMPLETED, "2027-01-04T12:00:00Z", null));
        Bundle yes = consultAnswer("mh-yes", "2027-01-04T10:00:00Z", true);
        Bundle no = consultAnswer("mh-no", "2027-01-04T11:00:00Z", false);
        receive(yesFirst ? yes : no);
        assertThat(workqueue(!yesFirst)).containsExactly(SR);

        receive(yesFirst ? no : yes);

        assertThat(communicationDao.findNeedsToBeSeen(List.of(stored().getId()))).isEmpty();
        assertThat(workqueue(false)).isEmpty();
        assertThat(workqueue(true)).containsExactly(SR);
    }

    @Test
    void shouldKeepCompletedConsultOpen_whenItsAnswerArrivesLate() {
        receiveReferral();
        receive(taskOf("mh-later", Task.TaskStatus.COMPLETED, "2027-01-04T12:05:00Z", null));
        assertThat(workqueue(true)).containsExactly(SR);

        receive(consultAnswer("mh-answer", "2027-01-04T12:00:00Z", true));

        assertThat(workqueue(false)).as("nobody here has seen the answer yet").containsExactly(SR);
        assertThat(workqueue(true)).isEmpty();

        // Sent before the late answer arrived locally, but after both earlier reports.
        receive(taskOf("mh-latest", Task.TaskStatus.COMPLETED, "2027-01-04T12:10:00Z", null));
        assertThat(workqueue(false)).isEmpty();
        assertThat(workqueue(true)).containsExactly(SR);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldTakeLateAnswer_whenItIsNewerThanTheOneKnown(boolean bothLate) {
        receiveReferral();
        Bundle no = consultAnswer("mh-no", "2027-01-04T10:00:00Z", false);
        Bundle report = taskOf("mh-report", Task.TaskStatus.COMPLETED, "2027-01-04T12:00:00Z", null);
        for (Bundle message : bothLate ? List.of(report, no) : List.of(no, report)) {
            receive(message);
        }
        assertThat(workqueue(true)).containsExactly(SR);

        receive(consultAnswer("mh-yes", "2027-01-04T11:00:00Z", true));

        assertThat(communicationDao.findNeedsToBeSeen(List.of(stored().getId()))).hasSize(1);
        assertThat(workqueue(false)).containsExactly(SR);

        receive(consultAnswer("mh-older", "2027-01-04T09:00:00Z", false));
        assertThat(workqueue(false)).as("an older answer changes nothing").containsExactly(SR);
    }

    @Test
    void shouldKeepCompletedConsultOpen_whenItsAnswerGivesNoTime() {
        receiveReferral();

        receive(consultAnswer("mh-answer", null, true));

        assertThat(stored().getTaskAppliedAt()).isNull();
        assertThat(workqueue(false)).containsExactly(SR);
    }

    @Test
    void shouldReopenCompletedConsult_whenClinicianConvertsIt() throws Exception {
        receiveReferral();
        receiveConsultTask(taskOf("mh-consult", Task.TaskStatus.COMPLETED, "2027-01-04T12:00:00Z", null));
        assertThat(workqueue(true)).containsExactly(SR);
        now = now.plus(Duration.ofMinutes(10));

        convertOnPage();

        assertThat(workqueue(false)).as("the new referral has to be arranged").containsExactly(SR);
        assertThat(workqueue(true)).isEmpty();
        assertThat(openDetails().getAttribute("ereferralNeedsToBeSeen"))
                .as("the specialist did not say so").isEqualTo(false);

        now = now.plus(Duration.ofDays(1));
        receive(taskOf("mh-visit", Task.TaskStatus.COMPLETED, "2027-01-05T12:00:00Z", null));
        assertThat(workqueue(true)).containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    /** The guide lets the one who asked confirm the finished consult; the visit is then a new referral of its own. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCloseConsult_whenRequesterCompletesItAfterwards(boolean convertedHere) throws Exception {
        receiveReferral();
        finishConsultToBeSeen(convertedHere);
        now = now.plus(Duration.ofDays(1));
        receiveUpdate("mh-news", "FAKE second reason", ServiceRequest.ServiceRequestStatus.ACTIVE);
        assertThat(workqueue(false)).as("an update alone finishes nothing").containsExactly(SR);

        now = now.plus(Duration.ofDays(20));
        receiveUpdate("mh-done", "FAKE second reason", ServiceRequest.ServiceRequestStatus.COMPLETED);

        assertThat(workqueue(true)).containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepConsultOpen_whenRequesterHadCompletedItBefore(boolean convertedHere) throws Exception {
        receiveReferral();
        receiveUpdate("mh-done", "FAKE first reason", ServiceRequest.ServiceRequestStatus.COMPLETED);
        assertThat(workqueue(true)).containsExactly(SR);
        now = now.plus(Duration.ofDays(1));

        finishConsultToBeSeen(convertedHere);

        assertThat(workqueue(false)).as("nobody has acted on this yet").containsExactly(SR);
        assertThat(workqueue(true)).isEmpty();

        stored().setContentAppliedAt(null);
        assertThat(workqueue(false)).as("stored before CARLOS kept the time").containsExactly(SR);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldKeepConsultOpen_whenDataCorrectionIsAccepted(boolean convertedHere, boolean timeKnown) throws Exception {
        receiveReferral();
        receiveUpdate("mh-done", "FAKE first reason", ServiceRequest.ServiceRequestStatus.COMPLETED);
        now = now.plus(Duration.ofDays(1));
        finishConsultToBeSeen(convertedHere);
        if (!timeKnown) {
            stored().setContentAppliedAt(null);
        }
        now = now.plus(Duration.ofDays(1));
        receiveCorrection();
        now = now.plus(Duration.ofHours(1));

        assertThat(statusShownAsChange()).isEmpty();
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getPayloadJson()).contains("FAKE corrected reason");
        assertThat(stored().getStatus()).isEqualTo("completed");
        assertThat(workqueue(false)).as("the patient still has to be seen").containsExactly(SR);
        assertThat(workqueue(true)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldCountAcceptedCompletion_fromItsArrival(boolean convertedHere, boolean arrivedBefore) throws Exception {
        receiveReferral();
        if (!arrivedBefore) {
            finishConsultToBeSeen(convertedHere);
            now = now.plus(Duration.ofDays(1));
        }
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, "mh-done",
                referral("FAKE second reason").setStatus(ServiceRequest.ServiceRequestStatus.COMPLETED), jane(UNKNOWN_HCN));
        now = now.plus(Duration.ofDays(1));
        if (arrivedBefore) {
            finishConsultToBeSeen(convertedHere);
            now = now.plus(Duration.ofDays(1));
        }

        assertThat(statusShownAsChange()).extracting(ChangedValue::current, ChangedValue::proposed)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("active", "completed"));
        assertThat(decide("accept", stored().getPendingCorrectionAt()).getStatus()).isEqualTo(303);

        assertThat(stored().getStatus()).isEqualTo("completed");
        assertThat(workqueue(!arrivedBefore)).as("completed before somebody has to act: still open").containsExactly(SR);
        assertThat(workqueue(arrivedBefore)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCloseConsultCompletedBefore_whenSpecialistReportsProgress(boolean convertedHere) throws Exception {
        receiveReferral();
        receiveUpdate("mh-done", "FAKE first reason", ServiceRequest.ServiceRequestStatus.COMPLETED);
        now = now.plus(Duration.ofDays(1));
        finishConsultToBeSeen(convertedHere);
        now = now.plus(Duration.ofDays(1));

        receive(taskOf("mh-progress", Task.TaskStatus.INPROGRESS, "2027-01-06T12:00:00Z", null));

        assertThat(workqueue(true)).as("the specialist acts on it, and the requester had completed it")
                .containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCloseReferral_whenItIsRevokedAfterTheAnswer(boolean convertedHere) throws Exception {
        receiveReferral();
        finishConsultToBeSeen(convertedHere);

        revokeOnPage();

        assertThat(workqueue(true)).containsExactly(SR);
        assertThat(workqueue(false)).isEmpty();
    }

    // ---- messages between the clinicians ---------------------------------------------------------------------------

    @Test
    void shouldRefuseCommunication_whenItNamesMessageThisClinicWrote() {
        receiveReferral();
        EReferralCommunication own = new EReferralCommunication();
        own.setFhirCommunicationId("fake-comm-own");
        own.setEreferralRequestId(stored().getId());
        own.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        own.setSenderRole("REQUESTER");
        own.setMessageText("FAKE text of this clinic");
        own.setSentAt(LocalDateTime.of(2027, 1, 4, 14, 0));
        own.setLastUpdateDate(LocalDateTime.of(2027, 1, 4, 14, 0));
        communicationDao.persist(own);
        session.flush();

        assertThat(refused(communication("mh-c", "fake-comm-own", "FAKE replaced"), app(EVERY_SCOPE)).getHttpStatus())
                .isEqualTo(409);

        EReferralCommunication kept = communicationDao.findByFhirCommunicationId("fake-comm-own").orElseThrow();
        assertThat(kept.getMessageText()).isEqualTo("FAKE text of this clinic");
        assertThat(kept.getDirection()).isEqualTo(EReferralMessageLog.DIRECTION_OUTBOUND);
    }

    @Test
    void shouldKeepEarlierTexts_untilReferralIsRevoked() {
        receiveReferral();
        receive(communication("mh-c1", "fake-comm-1", "FAKE first text"));
        receive(communication("mh-c2", "fake-comm-1", "FAKE second text"));
        receive(communication("mh-c3", "fake-comm-1", "FAKE second text"));
        receive(communication("mh-c4", "fake-comm-1", "FAKE third text"));

        EReferralCommunication amended = communicationDao.findByFhirCommunicationId("fake-comm-1").orElseThrow();
        assertThat(amended.getMessageText()).isEqualTo("FAKE third text");
        assertThat(amended.getEarlierTextsJson()).containsOnlyOnce("FAKE first text")
                .containsOnlyOnce("FAKE second text").doesNotContain("FAKE third text");

        send(EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-revoke", referral("FAKE"), null);
        session.clear();
        assertThat(communicationDao.findByFhirCommunicationId("fake-comm-1").orElseThrow().getEarlierTextsJson()).isNull();
    }

    // ---- patients without an Ontario health card number ------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {
        "http://ehealthontario.ca/fhir/StructureDefinition/ext-reason-for-no-HCN",
        "http://fhir.infoway-inforoute.ca/io/CA-eReC/StructureDefinition/CA-eReC-reason-for-no-HCN-EXT",
        "https://fhir.infoway-inforoute.ca/NamingSystem/ca-qc-patient-healthcare-id",
        "urn:oid:2.16.840.1.113883.4.50"
    })
    void shouldAcceptReferral_whenMessageSaysWhyNoOntarioNumber(String reasonOrSystem) {
        // The app was opened from the first of the two charts.
        chart(3003, "FAKE-DOE", "JANE", "1980-02-03", "");

        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), withoutHcn(reasonOrSystem));

        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
    }

    @Test
    void shouldFindChartByNameAndBirthDate_whenNoChartIsNamed() {
        SmartPrincipal unbound = new SmartPrincipal(
                "grant-1", "client-1", "999998", 42, null, null, null, "user/ServiceRequest.cruds", null, "NATIVE_MFA");
        Bundle message = message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"),
                withoutHcn("urn:oid:2.16.840.1.113883.4.50"));
        assertThat(refused(message, unbound).getHttpStatus()).as("the chart holds another number").isEqualTo(422);

        chart(CHART, "FAKE-DOE", "JANE", "1980-02-03", "");
        chart(3003, "FAKE-DOE", "JANE", "1980-02-03", "FAKE12345678");
        assertThat(refused(message, unbound).getHttpStatus()).as("two charts fit").isEqualTo(422);

        charts.remove(3003);
        receive(message, unbound);
        assertThat(stored().getDemographicNo()).isEqualTo(CHART);
    }

    @Test
    void shouldRefuseReferral_whenPatientWithoutNumberCannotBeConfirmed() {
        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), jane(null))
                .getHttpStatus()).as("no reason given").isEqualTo(422);

        Patient stranger = withoutHcn("urn:oid:2.16.840.1.113883.4.50");
        stranger.setId(String.valueOf(CHART));
        stranger.getNameFirstRep().setFamily("FAKE-STRANGER");
        assertThat(refused(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), stranger)
                .getHttpStatus()).as("an id that looks like a chart number proves nothing").isEqualTo(422);
        assertThat(requestDao.findByFhirServiceRequestId(SR)).isEmpty();
    }

    // ---- what the tests are written in -----------------------------------------------------------------------------

    private void chart(int demographicNo, String lastName, String firstName, String birthDate, String hcn) {
        Demographic chart = new Demographic();
        chart.setDemographicNo(demographicNo);
        chart.setLastName(lastName);
        chart.setFirstName(firstName);
        chart.setYearOfBirth(birthDate.substring(0, 4));
        chart.setMonthOfBirth(birthDate.substring(5, 7));
        chart.setDateOfBirth(birthDate.substring(8));
        chart.setHcType("ON");
        chart.setHin(hcn);
        charts.put(demographicNo, chart);
    }

    private static Patient jane(String hcn) {
        return patient("FAKE-DOE", "JANE", "1980-02-03", hcn);
    }

    private static Patient patient(String lastName, String firstName, String birthDate, String hcn) {
        Patient patient = new Patient();
        patient.setId("fake-partner-record");
        patient.addName().setFamily(lastName).addGiven(firstName);
        patient.setBirthDateElement(new DateType(birthDate));
        if (hcn != null) {
            patient.addIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(hcn);
        }
        return patient;
    }

    private static Patient sam() {
        Patient sam = patient("FAKE-ROE", "SAM", "1975-11-30", OTHER_HCN);
        sam.setId("fake-partner-sam");
        return sam;
    }

    /** Somebody no chart here belongs to. */
    private static Patient stranger() {
        Patient stranger = patient("FAKE-STRANGER", "PAT", "1960-06-06", UNKNOWN_HCN);
        stranger.setId("fake-stranger");
        return stranger;
    }

    private static QuestionnaireResponse answersOfStranger(String id) {
        QuestionnaireResponse answers = answers(id, "FAKE answer of the stranger");
        answers.setSubject(new Reference("Patient/fake-stranger"));
        return answers;
    }

    private static ServiceRequest referralOfJane() {
        ServiceRequest referral = referral("FAKE first reason");
        referral.setSubject(new Reference("Patient/fake-partner-record"));
        return referral;
    }

    private static ServiceRequest referral(String reason) {
        ServiceRequest referral = new ServiceRequest();
        referral.setId(SR);
        referral.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        referral.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        referral.addReasonCode(new CodeableConcept().setText(reason));
        return referral;
    }

    private static QuestionnaireResponse answers(String id, String answer) {
        QuestionnaireResponse answers = new QuestionnaireResponse();
        answers.setId(id);
        answers.setQuestionnaire("https://eforms.example.test/Questionnaire/fake");
        answers.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        answers.addItem().setLinkId("q1").setText("FAKE question").addAnswer().setValue(new StringType(answer));
        return answers;
    }

    private void receiveReferral() {
        send(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-1", referral("FAKE first reason"), jane(HCN),
                answers("fake-qr-1", "FAKE first answer"));
    }

    private void receiveCorrection() {
        send(EReferralEventCode.NOTIFY_DATA_CORRECTION, "mh-correction", referral("FAKE corrected reason"),
                patient("FAKE-DOE", "JANET", "1980-02-03", UNKNOWN_HCN), answers("fake-qr-2", "FAKE second answer"));
    }

    private void report(String headerId, Task.TaskStatus status) {
        receive(EReferralMessageBundleBuilder.buildTaskBundle(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST,
                headerId, null, PARTNER, CARLOS, SR, status, EReferralRequest.WORKFLOW_EREFERRAL, null, false));
    }

    /** A Task of an eConsult, which marks the referral as one. */
    private void receiveConsultTask(Bundle task) {
        taskIn(task).setCode(new CodeableConcept().addCoding(
                new Coding().setSystem(EReferralEventCode.TASK_CODE_SYSTEM).setCode(EReferralEventCode.TASK_CODE_ECONSULT)));
        receive(task);
    }

    /** The finished consult with the specialist's answer whether the patient needs to be seen in person. */
    private static Bundle consultAnswer(String headerId, String lastModified, boolean toBeSeen) {
        Bundle answer = taskOf(headerId, Task.TaskStatus.COMPLETED, lastModified, null);
        taskIn(answer).addExtension(EReferralEventCode.NEED_TO_BE_SEEN_EXTENSION_URL, new BooleanType(toBeSeen));
        return answer;
    }

    /** A finished consult whose patient has to be seen: a clinician here decides so, or the specialist answers it. */
    private void finishConsultToBeSeen(boolean convertedHere) throws Exception {
        if (convertedHere) {
            receiveConsultTask(taskOf("mh-consult", Task.TaskStatus.COMPLETED, "2027-01-04T12:00:00Z", null));
            convertOnPage();
        } else {
            receive(consultAnswer("mh-answer", "2027-01-04T12:00:00Z", true));
        }
    }

    private List<String> workqueue(boolean closed) {
        session.flush();
        session.clear();
        return requestDao.findForWorkqueue(null, closed, null, null, 10).stream()
                .map(EReferralRequest::getFhirServiceRequestId).toList();
    }

    private void receiveReferralOfSam() {
        ServiceRequest referral = referral("FAKE reason of Sam");
        referral.setId(SAMS_SR);
        receive(message(EReferralEventCode.ADD_SERVICE_REQUEST, "mh-sam", referral,
                patient("FAKE-ROE", "SAM", "1975-11-30", OTHER_HCN)), openedFrom(OTHER_CHART, EVERY_SCOPE));
    }

    private static Patient withoutHcn(String reasonOrSystem) {
        Patient patient = jane(null);
        if (reasonOrSystem.contains("StructureDefinition")) {
            // The guide has it on the identifier that gives no number.
            patient.addIdentifier().setType(new CodeableConcept().setText("FAKE no health card"))
                    .addExtension(reasonOrSystem, new CodeableConcept(new Coding().setCode("no-HC")));
        } else {
            patient.addIdentifier().setSystem(reasonOrSystem).setValue("FAKE12345678");
        }
        return patient;
    }

    private static Bundle taskOf(String headerId, Task.TaskStatus status, String lastModified, String sent) {
        Bundle message = EReferralMessageBundleBuilder.buildTaskBundle(
                EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST, headerId, null, PARTNER, CARLOS, SR, status,
                EReferralRequest.WORKFLOW_EREFERRAL, null, false);
        message.setTimestampElement(sent == null ? null : new InstantType(sent));
        message.getEntry().stream().map(Bundle.BundleEntryComponent::getResource)
                .filter(Task.class::isInstance).map(Task.class::cast)
                .forEach(task -> task.setLastModifiedElement(lastModified == null ? null : new DateTimeType(lastModified)));
        return message;
    }

    private static Appointment appointment(Appointment.AppointmentStatus status) {
        Appointment appointment = new Appointment();
        appointment.setId("fake-appointment");
        appointment.setStatus(status);
        return appointment;
    }

    private static Bundle appointmentMessage(String headerId, Appointment.AppointmentStatus status, String sent) {
        Bundle message = EReferralMessageBundleBuilder.buildAppointmentBundle(
                headerId, PARTNER, CARLOS, SR, appointment(status));
        message.setTimestampElement(sent == null ? null : new InstantType(sent));
        return message;
    }

    private String appointmentStatus() {
        return EReferralAppointments.read(stored().getAppointmentsJson()).getFirst().status();
    }

    private static Bundle communication(String headerId, String id, String text) {
        Communication communication = new Communication();
        communication.setId(id);
        communication.setStatus(Communication.CommunicationStatus.COMPLETED);
        communication.addPayload().setContent(new StringType(text));
        return EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER, headerId, PARTNER, CARLOS, SR, communication, null);
    }

    /** A complete message of any kind about one referral. */
    private static Bundle messageAbout(EReferralEventCode event, String serviceRequestId) {
        String headerId = "mh-" + event + "-" + serviceRequestId;
        return switch (event.getBundleFamily()) {
            case TASK -> EReferralMessageBundleBuilder.buildTaskBundle(event, headerId, null, PARTNER, CARLOS,
                    serviceRequestId, Task.TaskStatus.ACCEPTED, EReferralRequest.WORKFLOW_EREFERRAL, null, false);
            case APPOINTMENT -> EReferralMessageBundleBuilder.buildAppointmentBundle(
                    headerId, PARTNER, CARLOS, serviceRequestId, appointment(Appointment.AppointmentStatus.BOOKED));
            case COMMUNICATION -> {
                Communication communication = new Communication();
                communication.setId("fake-comm-any");
                communication.addPayload().setContent(new StringType("FAKE text"));
                yield EReferralMessageBundleBuilder.buildCommunicationBundle(
                        event, headerId, PARTNER, CARLOS, serviceRequestId, communication, null);
            }
            case SERVICE_REQUEST -> {
                ServiceRequest referral = referral("FAKE first reason");
                referral.setId(serviceRequestId);
                if (event == EReferralEventCode.NOTIFY_ADD_SERVICE_RECORD
                        || event == EReferralEventCode.NOTIFY_UPDATE_SERVICE_RECORD) {
                    referral.setId("fake-sr-routed");
                    referral.addBasedOn(new Reference("ServiceRequest/" + serviceRequestId));
                }
                yield message(event, headerId, referral,
                        event == EReferralEventCode.ADD_SERVICE_REQUEST ? jane(HCN) : null);
            }
        };
    }

    /** A message as a partner writes it: the FHIR library would shorten an id that breaks the rule. */
    private static String withServiceRequestId(EReferralEventCode event, String id) {
        String json = EReferralMessageBundleBuilder.encode(messageAbout(event, "fake-placeholder"));
        String asSent = json.replaceFirst("\"id\":\\s*\"fake-placeholder\"", "\"id\":\"" + id + "\"");
        assertThat(asSent).isNotEqualTo(json);
        return asSent;
    }

    /** The same without an id, so that the receiver takes it from the address of the entry. */
    private static String withServiceRequestAddress(EReferralEventCode event, String address) {
        Bundle message = messageAbout(event, "fake-no-id");
        ((MessageHeader) message.getEntryFirstRep().getResource()).setFocus(List.of(new Reference("urn:fake-placeholder")));
        message.getEntry().stream().filter(entry -> entry.getResource() instanceof ServiceRequest)
                .forEach(entry -> entry.setFullUrl("urn:fake-placeholder"));
        String asSent = EReferralMessageBundleBuilder.encode(message)
                .replaceFirst("\"id\":\\s*\"fake-no-id\",", "")
                .replace("urn:fake-placeholder", address);
        assertThat(asSent).contains(address).doesNotContain("\"fake-no-id\"");
        return asSent;
    }

    /** The FHIR library leaves the version out when it writes a reference; partners need not. */
    private static String withVersionedReferences(Bundle message) {
        String json = EReferralMessageBundleBuilder.encode(message);
        String asSent = json.replace("\"ServiceRequest/" + SR + "\"", "\"ServiceRequest/" + SR + "/_history/3\"");
        assertThat(asSent).isNotEqualTo(json);
        return asSent;
    }

    private static Task replyOf(String reply) {
        return taskIn(EReferralMessageBundleBuilder.parseBundle(reply));
    }

    private static Task taskIn(Bundle message) {
        return message.getEntry().stream()
                .map(Bundle.BundleEntryComponent::getResource)
                .filter(Task.class::isInstance).map(Task.class::cast).findFirst().orElseThrow();
    }

    private static Bundle message(
            EReferralEventCode event, String headerId, ServiceRequest referral, Patient patient, Resource... others) {
        return EReferralMessageBundleBuilder.buildServiceRequestBundle(
                event, headerId, PARTNER, CARLOS, referral, patient, List.of(others));
    }

    private String send(
            EReferralEventCode event, String headerId, ServiceRequest referral, Patient patient, Resource... others) {
        return receive(message(event, headerId, referral, patient, others));
    }

    private String receive(Bundle message) {
        return receive(message, app(EVERY_SCOPE));
    }

    private String receive(Bundle message, SmartPrincipal app) {
        return receive(EReferralMessageBundleBuilder.encode(message), app);
    }

    private String receive(String message, SmartPrincipal app) {
        String reply = messaging.processInboundMessage(message, app, "corr").responseJson();
        session.flush();
        session.clear();
        return reply;
    }

    private EReferralMessageValidationException refused(
            EReferralEventCode event, String headerId, ServiceRequest referral, Patient patient, Resource... others) {
        return refused(message(event, headerId, referral, patient, others), app(EVERY_SCOPE));
    }

    private EReferralMessageValidationException refused(Bundle message, SmartPrincipal app) {
        return refused(EReferralMessageBundleBuilder.encode(message), app);
    }

    private EReferralMessageValidationException refused(String message, SmartPrincipal app) {
        var refusal = catchThrowableOfType(EReferralMessageValidationException.class, () -> receive(message, app));
        // The container rolls the transaction back; what had not been written yet must not be written later.
        session.clear();
        assertThat(refusal).as("the message is refused").isNotNull();
        return refusal;
    }

    /** An app that a clinician opened from the chart of the referral's patient. */
    private static SmartPrincipal app(String scopes) {
        return openedFrom(CHART, scopes);
    }

    private static SmartPrincipal openedFrom(int chart, String scopes) {
        return new SmartPrincipal("grant-1", "client-1", "999998", 1, chart, null, null, scopes, null, "NATIVE_MFA");
    }

    private EReferralRequest stored() {
        session.flush();
        session.clear();
        return requestDao.findByFhirServiceRequestId(SR).orElseThrow();
    }

    /** The notices to the partner that this clinic revoked the referral. */
    private List<EReferralMessageLog> notices() {
        session.flush();
        session.clear();
        return messageLogDao.findByServiceRequestRef(SR).stream()
                .filter(entry -> EReferralMessageLog.DIRECTION_OUTBOUND.equals(entry.getDirection()))
                .filter(entry -> EReferralEventCode.REVOKE_SERVICE_REQUEST.getCode().equals(entry.getEventCode()))
                .toList();
    }

    /** A form as an application gets it by its id, which must be what it finds by a search. */
    private QuestionnaireResponse readForm(String id) {
        var rest = new FhirR4RestService(ReferralTestPolicy.enabled(availability), demographicDao, null, null,
                requestDao, communicationDao, qrDao, security, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        when(security.hasPrivilegeReadOnly(any(), any(), any(), any())).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        SmartPrincipal app = app("launch/patient user/QuestionnaireResponse.rs");
        Resource read = rest.readResource(app, "QuestionnaireResponse", id, "corr");
        Bundle found = rest.searchResources(
                app, "QuestionnaireResponse", Map.of("patient", String.valueOf(CHART), "_id", id), CARLOS, "corr");
        assertThat(found.getEntryFirstRep().getResource().equalsDeep(read)).isTrue();
        return (QuestionnaireResponse) read;
    }

    private ServiceRequest.ServiceRequestStatus statusForApplications() {
        return FhirR4RestResourceMapper.toFhirServiceRequest(stored()).getStatus();
    }

    private void receiveUpdate(String headerId, String reason, ServiceRequest.ServiceRequestStatus status) {
        send(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST, headerId, referral(reason).setStatus(status), jane(HCN));
    }

    /** Decides on a page that shows the present values. */
    private MockHttpServletResponse decide(String decision, LocalDateTime correctionReceived) throws Exception {
        return decide(decision, correctionReceived, stored().getContentAppliedAt());
    }

    private MockHttpServletResponse decide(
            String decision, LocalDateTime correctionReceived, Object contentApplied) throws Exception {
        var action = new ReconcileEReferralCorrectionController(
                security, availability, providerOf(requestDao), providerOf(messaging), providerOf(audit), providerOf(mock(EReferralWorkflowService.class)), registered(CaseManagementManager.class));
        ReconcileEReferralCorrectionForm form = new ReconcileEReferralCorrectionForm();
        form.setServiceRequestId(SR);
        form.setDecision(decision);
        form.setCorrectionReceived(correctionReceived.toString());
        form.setContentApplied(Objects.toString(contentApplied, ""));
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(action, form, new MockHttpServletRequest("POST", "/ereferral/reconcileCorrection"), response);
        return response;
    }

    private MockHttpServletRequest openDetails() throws Exception {
        var action = newController(ViewEReferralDetailController.class,
                security, availability, requestDao, communicationDao, qrDao, messageLogDao, demographicDao,
                configDao, new SdcQuestionnaireService());
        ViewEReferralDetailForm form = new ViewEReferralDetailForm();
        form.setServiceRequestId(SR);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ereferral/viewDetail");
        assertThat(run(action, form, request, new MockHttpServletResponse())).isEqualTo("success");
        return request;
    }

    /** Whom the page names beside the patient of the referral when a message waits. */
    private List<String> otherPatientsShown() throws Exception {
        return ((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).changes().stream()
                .filter(change -> "ereferral.correction.otherPatient".equals(change.labelKey()))
                .map(ChangedValue::proposed).toList();
    }

    /** What the page says about the status when a message waits. */
    private List<ChangedValue> statusShownAsChange() throws Exception {
        return ((WaitingCorrection) openDetails().getAttribute("ereferralCorrection")).changes().stream()
                .filter(change -> "ereferral.col.status".equals(change.labelKey())
                        || change.proposed() != null && change.proposed().contains("ServiceRequest.status"))
                .toList();
    }

    /** Presses Revoke and returns the page that follows. */
    private String revokeOnPage() throws Exception {
        var action = new RevokeEReferralRequestController(security, availability, providerOf(requestDao), providerOf(revocation), registered(CaseManagementManager.class));
        RevokeEReferralRequestForm form = new RevokeEReferralRequestForm();
        form.setServiceRequestId(SR);
        MockHttpServletResponse response = new MockHttpServletResponse();
        run(action, form, new MockHttpServletRequest("POST", "/ereferral/revokeRequest"), response);
        session.flush();
        session.clear();
        return response.getHeader("Location");
    }

    /** Presses "Convert to eReferral". */
    private void convertOnPage() throws Exception {
        var action = new ConvertEConsultToReferralController(security, availability, providerOf(requestDao),
                providerOf(new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService(requestDao, configDao, messageLogDao, audit, clock)), registered(CaseManagementManager.class));
        ConvertEConsultToReferralForm form = new ConvertEConsultToReferralForm();
        form.setServiceRequestId(SR);
        run(action, form, new MockHttpServletRequest("POST", "/ereferral/convertToReferral"), new MockHttpServletResponse());
        assertThat(stored().getWorkflowKind()).isEqualTo(EReferralRequest.WORKFLOW_EREFERRAL);
    }

    private boolean requeueNotice() {
        boolean queued = delivery.requeueDeadLetterMessage(notices().getFirst().getId(), "999998", "corr");
        session.flush();
        session.clear();
        return queued;
    }

    /** Puts a status notice to the partner into the queue. */
    private void queue(String headerId) {
        LocalDateTime queuedAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        EReferralMessageLog notice = new EReferralMessageLog();
        notice.setMessageHeaderId(headerId);
        notice.setEventCode(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST.getCode());
        notice.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        notice.setServiceRequestRef(SR);
        notice.setCorrelationId("corr");
        notice.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        notice.setNextRetryAt(queuedAt);
        notice.setCreatedAt(queuedAt);
        notice.setLastUpdateDate(queuedAt);
        messageLogDao.persist(notice);
        session.flush();
        session.clear();
    }

    private EReferralMessageLog outbound(String headerId) {
        session.flush();
        session.clear();
        return messageLogDao.findOutbound(headerId).orElseThrow();
    }

    /** Lets something happen while a message is on its way, and then the partner answer. */
    private void whenSent(Runnable meanwhile, int httpStatus) {
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenAnswer(call -> {
            meanwhile.run();
            session.flush();
            session.clear();
            return answered(httpStatus);
        });
    }

    private static EReferralOutboundTransport.DeliveryResult answered(int httpStatus) {
        boolean accepted = httpStatus == 200;
        return new EReferralOutboundTransport.DeliveryResult(
                accepted, httpStatus, "FAKE", "corr", null, accepted ? null : "FAKE_REFUSED", false);
    }

    /** A second server on the same database. */
    private EReferralRetryWorkerService otherServer() {
        var other = new EReferralRetryWorkerService(availability, configDao, messageLogDao, null, clock);
        other.setRetryDeliveryHandler(
                new EReferralOutboundRetryDeliveryHandler(transport, configDao, requestDao, communicationDao,
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class)));
        return other;
    }

    /** Runs the delivery once and returns the addresses it sent something to. */
    private List<String> sentTo() {
        ArgumentCaptor<String> address = ArgumentCaptor.forClass(String.class);
        clearInvocations(transport);
        delivery.processDueRetries();
        session.flush();
        session.clear();
        verify(transport, atLeast(0))
                .redeliverViaDirectPartnerWithoutLogging(address.capture(), any(), any(), any());
        verifyNoMoreInteractions(transport);
        return address.getAllValues();
    }

    private static String run(PageSupport action, Object form, MockHttpServletRequest request,
                              MockHttpServletResponse response)
            throws Exception {
        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        return PageRequests.call(action, "execute", request, response, form);
    }
}
