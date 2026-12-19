/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The family doctor column a PHS/STAR patient update (ADT A08) writes. The update names the
 * patient's primary care provider (PD1-4), which the handler writes as the referral doctor; the
 * family doctor the record already holds must stay beside it, and the number and the name must
 * come from the same PD1 segment wherever HAPI files it.
 */
@Tag("unit")
@Tag("hl7")
@Tag("demographic")
@DisplayName("PhsStarHandler family doctor")
class PhsStarHandlerFamilyDoctorUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 731;
    private static final String HEADER = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A08|FAKE-CTRL-1|P|2.3\r"
            + "EVN|A08|202610011000\r"
            + "PID|1||TEST-731^^^TEST^MR||FAKE-SYNTHETIC^Patient||19800101|F\r";
    /** Written as {@code <rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd>}: 43 of the column's 80 characters. */
    private static final String PRACTITIONER = "PD1||||12345^FAKE-PR^Pat\r";
    private static final String VISIT = "PV1|1|I\r";
    private static final String INSURANCE = "IN1|1|FAKEPLAN\r";

    private DemographicDao demographicDao;
    private PhsStarHandler handler;

    @BeforeEach
    void setUp() throws Exception {
        demographicDao = createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(OscarAppointmentDao.class);
        createAndRegisterMock(AppointmentArchiveDao.class);
        createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(ProgramDao.class);
        createAndRegisterMock(AdmissionDao.class);
        createAndRegisterMock(DemographicExtDao.class);
        createAndRegisterMock(PhoneOriginalDao.class);
        PlatformTransactionManager transactions = createAndRegisterMock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        handler = spy(new PhsStarHandler());
        doReturn(PATIENT).when(handler).doKeyMatching(anyMap());
    }

    /** Runs an update of {@link #PATIENT}, stored with {@code familyDoctor}, and returns the column saved. */
    private String updateStoredWith(String familyDoctor, String message) throws Exception {
        Demographic stored = new Demographic();
        stored.setDemographicNo(PATIENT);
        stored.setFamilyDoctor(familyDoctor);
        when(demographicDao.findFreshForUpdate(PATIENT)).thenReturn(stored);
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));

        handler.init(message, actor, "127.0.0.1");

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).saveClient(saved.capture());
        return saved.getValue().getFamilyDoctor();
    }

    @Test
    void shouldKeepTheStoredFamilyDoctor_whenAnUpdateNamesTheReferralDoctor() throws Exception {
        String column = updateStoredWith("<rdohip>99999</rdohip><rd>FAKE-OLD, Ref</rd><family_doc>FAKE,Doc</family_doc>",
                HEADER + PRACTITIONER + VISIT);

        assertThat(column).isEqualTo("<rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd><family_doc>FAKE,Doc</family_doc>");
    }

    @Test
    void shouldWriteTheReferralDoctor_whenTheRecordHasNoFamilyDoctor() throws Exception {
        String column = updateStoredWith("", HEADER + PRACTITIONER + VISIT);

        assertThat(column).isEqualTo("<rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd>");
    }

    @Test
    void shouldLeaveOutTheStoredFamilyDoctor_whenItNoLongerFitsBesideTheReferralDoctor() throws Exception {
        String longName = "FAKE-" + "F".repeat(40);
        String column = updateStoredWith("<family_doc>" + longName + "</family_doc>", HEADER + PRACTITIONER + VISIT);

        assertThat(column).isEqualTo("<rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd>");
    }

    @Test
    void shouldReadTheNumberAndNameFromOneSegment_whenThePractitionerFollowsTheInsurance() throws Exception {
        String column = updateStoredWith("<family_doc>FAKE,Doc</family_doc>", HEADER + VISIT + INSURANCE + PRACTITIONER);

        assertThat(column).isEqualTo("<rdohip>12345</rdohip><rd>FAKE-PR, Pat</rd><family_doc>FAKE,Doc</family_doc>");
    }

    @Test
    void shouldLeaveTheColumnAsStored_whenTheMessageNamesNoPractitioner() throws Exception {
        String stored = "<rdohip>99999</rdohip><rd>FAKE-OLD, Ref</rd><family_doc>FAKE,Doc</family_doc>";

        assertThat(updateStoredWith(stored, HEADER + VISIT + INSURANCE)).isEqualTo(stored);
    }

    @Test
    void shouldReadThePractitioner_whenPd1IsInItsStandardPlace() throws Exception {
        doReturn(null).when(handler).doKeyMatching(anyMap());

        handler.init(HEADER + PRACTITIONER + VISIT + INSURANCE);

        assertThat(handler.getPrimaryPractitionerId()).isEqualTo("12345");
        assertThat(handler.getPrimaryPractitionerLastName()).isEqualTo("FAKE-PR");
        assertThat(handler.getPrimaryPractitionerFirstName()).isEqualTo("Pat");
        verify(demographicDao, never()).saveClient(any());
    }
}
