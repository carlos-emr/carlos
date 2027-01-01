/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hl7.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.GregorianCalendar;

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
 * Unit tests for strict date conversion in {@link BasePhsStarHandler#convertToDate(String)}
 * and null-DOB guarding in {@link PhsStarHandler}.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("hl7")
@DisplayName("PhsStarHandler strict date conversion and null-DOB guards")
class PhsStarHandlerDateAndDobUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 742;

    private DemographicDao demographicDao;
    private PhsStarHandler handler;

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
    }

    private static LoggedInInfo actor() {
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));
        return actor;
    }

    private static Date atLocal(int year, int month, int day, int hour, int minute, int second) {
        return Date.from(LocalDateTime.of(year, month, day, hour, minute, second)
                .atZone(ZoneId.systemDefault()).toInstant());
    }

    @Test
    void shouldParseStrict8And12And14DigitDates_whenValidAndRejectImpossible() {
        assertThat(handler.convertToDate("20260615")).isEqualTo(atLocal(2026, 6, 15, 0, 0, 0));
        assertThat(handler.convertToDate("202606151430")).isEqualTo(atLocal(2026, 6, 15, 14, 30, 0));
        assertThat(handler.convertToDate("20260615143045")).isEqualTo(atLocal(2026, 6, 15, 14, 30, 45));
        assertThat(handler.convertToDate("20240229")).isEqualTo(atLocal(2024, 2, 29, 0, 0, 0));

        assertThat(handler.convertToDate(null)).isNull();
        assertThat(handler.convertToDate("")).isNull();
        assertThat(handler.convertToDate("20260230")).isNull();
        assertThat(handler.convertToDate("20230229")).isNull();
        assertThat(handler.convertToDate("20260600")).isNull();
        assertThat(handler.convertToDate("20260615250000")).isNull();
        assertThat(handler.convertToDate("20260615143099")).isNull();
        assertThat(handler.convertToDate("20260615XYZ")).isNull();
    }

    @Test
    void shouldCreatePatientWithoutNpe_whenBirthDateIsInvalidOrMissing() throws Exception {
        doReturn(null).when(handler).doKeyMatching(anyMap());
        doAnswer(invocation -> {
            invocation.<Demographic>getArgument(0).setDemographicNo(PATIENT);
            return null;
        }).when(demographicDao).saveClient(any());

        String message = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A14|FAKE-CTRL-1|P|2.3\r"
                + "EVN|A14|202610011000\r"
                + "PID|1||TEST-742^^^TEST^MR||FAKE-SYNTHETIC^Patient||19800230|F\r"
                + "PV1|1|I\r";

        handler.init(message, actor(), "127.0.0.1");

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).saveClient(saved.capture());
        assertThat(saved.getValue().getLastName()).isEqualTo("FAKE-SYNTHETIC");
        assertThat(saved.getValue().getYearOfBirth()).isNull();
    }

    @Test
    void shouldKeepExistingBirthDateWithoutNpe_whenUpdateCarriesUnparseableDob() throws Exception {
        doReturn(PATIENT).when(handler).doKeyMatching(anyMap());
        Demographic stored = new Demographic();
        stored.setDemographicNo(PATIENT);
        stored.setLastName("FAKE-BEFORE");
        stored.setBirthDay(new GregorianCalendar(1980, 0, 2));
        when(demographicDao.findFreshForUpdate(PATIENT)).thenReturn(stored);

        String message = "MSH|^~\\&|TEST|CLINIC|CARLOS|CLINIC|202610011000||ADT^A08|FAKE-CTRL-2|P|2.3\r"
                + "EVN|A08|202610011000\r"
                + "PID|1||TEST-742^^^TEST^MR||FAKE-UPDATED^Patient||19800230|F\r"
                + "PV1|1|I\r";

        handler.init(message, actor(), "127.0.0.1");

        ArgumentCaptor<Demographic> saved = ArgumentCaptor.forClass(Demographic.class);
        verify(demographicDao).saveClient(saved.capture());
        assertThat(saved.getValue().getLastName()).isEqualTo("FAKE-UPDATED");
        assertThat(saved.getValue().getYearOfBirth()).isEqualTo("1980");
        assertThat(saved.getValue().getMonthOfBirth()).isEqualTo("01");
        assertThat(saved.getValue().getDateOfBirth()).isEqualTo("02");
    }
}
