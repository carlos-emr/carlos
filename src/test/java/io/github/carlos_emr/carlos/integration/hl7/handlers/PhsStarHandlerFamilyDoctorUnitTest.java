/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.uhn.hl7v2.HL7Exception;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The family doctor column a PHS/STAR patient message writes. The message names the patient's
 * primary care provider (PD1-4), which the handler writes as the referral doctor when the PD1
 * arrives after the insurance segments (HAPI files it under INSURANCE). The number and the name
 * must come from that one segment, the family doctor the record already holds must stay beside
 * them, and a practitioner who does not fit the column must not cost the rest of the update.
 * A PD1 in its standard place has never been written, and still is not.
 */
@Tag("unit")
@Tag("hl7")
@Tag("demographic")
@DisplayName("PhsStarHandler family doctor")
class PhsStarHandlerFamilyDoctorUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 731;
    private static final String STORED =
            "<rdohip>99999</rdohip><rd>FAKE-OLD, Ref</rd><family_doc>FAKE,Doc</family_doc>";
    /** Written as {@link #REFERRAL}: 43 of the column's 80 characters. */
    private static final String PRACTITIONER = "12345^FAKE-PR^Pat";
    private static final String REFERRAL = "<rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd>";

    private DemographicDao demographicDao;
    private PhsStarHandler handler;

    /** An ADT message of {@code event} for the FAKE patient, with {@code segments} after PID. */
    private static String message(String event, String segments) {
        return "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^" + event + "|FAKE-CTRL-1|P|2.3\r"
                + "EVN|" + event + "|202610011000\r"
                + "PID|1||TEST-731^^^TEST^MR||FAKE-SYNTHETIC^Patient||19800101|F\r"
                + segments;
    }

    /** A PD1 sent after the insurance segments, naming {@code practitioner} as {@code number^family^given}. */
    private static String afterInsurance(String practitioner) {
        return "PV1|1|I\rIN1|1|FAKEPLAN\rPD1||||" + practitioner + "\r";
    }

    @BeforeEach
    void setUp() throws Exception {
        demographicDao = createAndRegisterMock(DemographicDao.class);
        OscarAppointmentDao appointmentDao = createAndRegisterMock(OscarAppointmentDao.class);
        AppointmentArchiveDao appointmentArchiveDao = createAndRegisterMock(AppointmentArchiveDao.class);
        ProviderDao providerDao = createAndRegisterMock(ProviderDao.class);
        ProgramDao programDao = createAndRegisterMock(ProgramDao.class);
        createAndRegisterMock(AdmissionDao.class);
        DemographicExtDao demographicExtDao = createAndRegisterMock(DemographicExtDao.class);
        DemographicArchiveDao demographicArchiveDao = createAndRegisterMock(DemographicArchiveDao.class);
        DemographicExtArchiveDao demographicExtArchiveDao = createAndRegisterMock(DemographicExtArchiveDao.class);
        PhoneOriginalDao phoneOriginalDao = createAndRegisterMock(PhoneOriginalDao.class);
        PlatformTransactionManager transactions = createAndRegisterMock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        handler = spy(new PhsStarHandler(demographicDao, appointmentDao, appointmentArchiveDao, providerDao,
                programDao, transactions, demographicExtDao, demographicArchiveDao, demographicExtArchiveDao,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                phoneOriginalDao,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao.class)));
        doReturn(PATIENT).when(handler).doKeyMatching(anyMap());
    }

    /** Runs an update of {@link #PATIENT}, stored with {@code familyDoctor}, and returns the row saved. */
    private Demographic updateStoredWith(String familyDoctor, String message) throws Exception {
        Demographic stored = new Demographic();
        stored.setDemographicNo(PATIENT);
        stored.setLastName("FAKE-BEFORE");
        stored.setFamilyDoctor(familyDoctor);
        when(demographicDao.findFreshForUpdate(PATIENT)).thenReturn(stored);

        handler.init(message, actor(), "127.0.0.1");

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).saveClient(saved.capture());
        return saved.getValue();
    }

    /** Runs a pending admit (ADT A14) for a patient the clinic does not have, and returns the row created. */
    private Demographic create(String message) throws Exception {
        doReturn(null).when(handler).doKeyMatching(anyMap());
        doAnswer(invocation -> {
            invocation.<Demographic>getArgument(0).setDemographicNo(PATIENT);
            return null;
        }).when(demographicDao).saveClient(any());

        handler.init(message, actor(), "127.0.0.1");

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).saveClient(saved.capture());
        return saved.getValue();
    }

    private static LoggedInInfo actor() {
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));
        return actor;
    }

    @Test
    void shouldKeepTheStoredFamilyDoctor_whenAnUpdateNamesTheReferralDoctor() throws Exception {
        Demographic saved = updateStoredWith(STORED, message("A08", afterInsurance(PRACTITIONER)));

        assertThat(saved.getFamilyDoctor()).isEqualTo(REFERRAL + "<family_doc>FAKE,Doc</family_doc>");
    }

    @Test
    void shouldWriteTheNameFromThePractitionersSegment_whenTheRecordHasNoFamilyDoctor() throws Exception {
        Demographic saved = updateStoredWith("", message("A08", afterInsurance(PRACTITIONER)));

        // OSCAR 19 read the names from the empty PD1 in its standard place: "<rd>, </rd>".
        assertThat(saved.getFamilyDoctor()).isEqualTo(REFERRAL);
    }

    @Test
    void shouldLeaveOutTheStoredFamilyDoctor_whenItNoLongerFitsBesideTheReferralDoctor() throws Exception {
        String longName = "FAKE-" + "F".repeat(40);

        Demographic saved = updateStoredWith("<family_doc>" + longName + "</family_doc>",
                message("A08", afterInsurance(PRACTITIONER)));

        assertThat(saved.getFamilyDoctor()).isEqualTo(REFERRAL);
    }

    @Test
    void shouldSaveTheRestAndLeaveTheColumnAsStored_whenThePractitionerDoesNotFitTheColumn() throws Exception {
        String longPractitioner = "12345^FAKE-" + "F".repeat(40) + "^Patricia-Anne";

        Demographic saved = updateStoredWith(STORED, message("A08", afterInsurance(longPractitioner)));

        assertThat(saved.getFamilyDoctor()).isEqualTo(STORED);
        assertThat(saved.getLastName()).isEqualTo("FAKE-SYNTHETIC");
    }

    @Test
    void shouldLeaveTheColumnAsStored_whenTheMessageNamesNoPractitioner() throws Exception {
        Demographic saved = updateStoredWith(STORED, message("A08", "PV1|1|I\rIN1|1|FAKEPLAN\r"));

        assertThat(saved.getFamilyDoctor()).isEqualTo(STORED);
    }

    @Test
    void shouldLeaveTheColumnAsStored_whenThePractitionerIsInItsStandardPlace() throws Exception {
        Demographic saved = updateStoredWith(STORED, message("A08", "PD1||||" + PRACTITIONER + "\rPV1|1|I\r"));

        assertThat(saved.getFamilyDoctor()).isEqualTo(STORED);
        assertThat(handler.getPrimaryPractitionerId()).isEmpty();
        assertThat(handler.getPrimaryPractitionerLastName()).isEmpty();
        assertThat(handler.getPrimaryPractitionerFirstName()).isEmpty();
    }

    @Test
    void shouldLeaveTheColumnAsStored_whenHapiReportsTheInsuranceSegmentAsMissing() throws Exception {
        // HAPI 2.x reports a missing group or repetition as a RuntimeException around an HL7Exception.
        doThrow(new RuntimeException(new HL7Exception("FAKE: no such repetition")))
                .when(handler).extractOrEmpty("/INSURANCE/PD1-4-1");

        Demographic saved = updateStoredWith(STORED, message("A08", afterInsurance(PRACTITIONER)));

        assertThat(saved.getFamilyDoctor()).isEqualTo(STORED);
        assertThat(saved.getLastName()).isEqualTo("FAKE-SYNTHETIC");
    }

    @Test
    void shouldFailTheUpdate_whenReadingThePractitionerFailsForAnotherReason() throws Exception {
        // Only an HAPI access failure reads as "no practitioner"; a programming error is not hidden.
        IllegalStateException failure = new IllegalStateException("FAKE: not an HL7 access failure");
        doThrow(failure).when(handler).extractOrEmpty("/INSURANCE/PD1-4-1");
        Demographic stored = new Demographic();
        stored.setDemographicNo(PATIENT);
        stored.setFamilyDoctor(STORED);
        when(demographicDao.findFreshForUpdate(PATIENT)).thenReturn(stored);

        assertThatThrownBy(() -> handler.init(message("A08", afterInsurance(PRACTITIONER)), actor(), "127.0.0.1"))
                .isSameAs(failure);
        verify(demographicDao, never()).saveClient(any());
    }

    @Test
    void shouldWriteTheReferralDoctor_whenAPendingAdmitCreatesThePatient() throws Exception {
        Demographic created = create(message("A14", afterInsurance(PRACTITIONER)));

        assertThat(created.getFamilyDoctor()).isEqualTo(REFERRAL);
        assertThat(created.getLastName()).isEqualTo("FAKE-SYNTHETIC");
    }

    @Test
    void shouldCreateThePatientWithoutAReferralDoctor_whenThePractitionerDoesNotFitTheColumn() throws Exception {
        Demographic created = create(message("A14", afterInsurance("12345^FAKE-" + "F".repeat(60) + "^Pat")));

        assertThat(created.getFamilyDoctor()).isEmpty();
        assertThat(created.getLastName()).isEqualTo("FAKE-SYNTHETIC");
    }
}
