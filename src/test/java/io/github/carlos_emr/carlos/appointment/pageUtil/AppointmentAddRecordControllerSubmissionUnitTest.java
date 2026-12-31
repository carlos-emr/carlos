/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.pageUtil;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.test.support.ServiceTransactions;
import io.github.carlos_emr.carlos.appointment.service.AppointmentRecordService;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for the one-booking-per-rendering guard of {@link AppointmentAddRecordController}
 * (issue #4225): a repeated submission of one Add Appointment form books once and ends on the
 * first booking's result page, while a new rendering, a retry after a rolled-back booking and a
 * post without a token still book.
 *
 * @since 2026-10-15
 */
@Tag("unit")
@Tag("appointment")
@DisplayName("AppointmentAddRecordController repeated submissions")
class AppointmentAddRecordControllerSubmissionUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final EventService events = mock(EventService.class);
    private final DemographicMergedDao merges = mock(DemographicMergedDao.class);
    private final WaitingListDao waitingEntries = mock(WaitingListDao.class);
    private final WaitingListNameDao waitingLists = mock(WaitingListNameDao.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private final MockHttpSession session = new MockHttpSession();
    private final AtomicInteger nextId = new AtomicInteger(500);

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<OtherIdManager> otherIds;

    /** A no-op transaction manager that records how each transaction ended. */
    static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        int commits;
        int rollbacks;

        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { commits++; }
        @Override protected void doRollback(DefaultTransactionStatus status) { rollbacks++; }
    }

    @BeforeEach
    void setUpAction() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(OscarAppointmentDao.class, appointments);
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(DemographicMergedDao.class, merges);
        registerMock(WaitingListDao.class, waitingEntries);
        registerMock(WaitingListNameDao.class, waitingLists);
        registerMock(EventService.class, events);
        registerMock(ScheduleManager.class, mock(ScheduleManager.class));

        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(info);
        // OtherIdManager resolves its DAO when the class is first loaded.
        registerMock(OtherIdDAO.class, mock(OtherIdDAO.class));
        otherIds = mockStatic(OtherIdManager.class);

        when(info.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        doAnswer(inv -> {
            inv.<Appointment>getArgument(0).setId(nextId.incrementAndGet());
            return null;
        }).when(appointments).persist(any(Appointment.class));
    }

    @AfterEach
    void tearDownAction() {
        for (MockedStatic<?> mocked : new MockedStatic<?>[]{otherIds, sessions}) {
            if (mocked != null) mocked.close();
        }
    }

    /** One POST of the Add Appointment form, as the browser sends it. */
    private String submit(String token) throws Exception {
        return submit(token, form -> { });
    }

    private String submit(String token, Consumer<MockHttpServletRequest> change) throws Exception {
        request = new MockHttpServletRequest();
        request.setSession(session);
        request.setMethod("POST");
        request.setParameter("provider_no", "999998");
        request.setParameter("appointment_date", "2027-11-20");
        request.setParameter("start_time", "09:00");
        request.setParameter("end_time", "09:14");
        request.setParameter("keyword", "FAKE-PATIENT,Check");
        request.setParameter("reason", "FAKE-REASON double submit");
        request.setParameter("status", "t");
        if (token != null) {
            request.setParameter(FormSubmissionGuard.PARAMETER, token);
        }
        change.accept(request);
        response = new MockHttpServletResponse();
        return PageRequests.call(newController(AppointmentBookingController.class,
                ServiceTransactions.withTransactions(newController(AppointmentRecordService.class), transactions)), "add", request, response);
    }

    private String rendering() {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_ADD, null);
    }

    @Test
    void shouldRejectAnEmptyPost_beforeBooking() throws Exception {
        assertThat(submit(null, MockHttpServletRequest::removeAllParameters)).isNull();
        assertNothingBooked();
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider_no", "appointment_date", "start_time", "end_time"})
    void shouldAllowCorrection_whenARequiredSlotFieldIsMissing(String field) throws Exception {
        String token = rendering();

        assertThat(submit(token, form -> form.removeParameter(field))).isNull();
        assertNothingBooked();

        assertThat(submit(token)).isEqualTo("appointment/appointmentaddarecord");
        verify(appointments).persist(any(Appointment.class));
        verify(events).appointmentCreated(any(), eq("501"), eq("999998"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"appointment_date", "start_time", "end_time"})
    void shouldRefuseAValueThatCannotBeParsed_beforeBooking(String field) throws Exception {
        assertThat(submit(null, form -> form.setParameter(field, "-1"))).isNull();
        assertNothingBooked();
    }

    @Test
    void shouldRejectABlankProvider_beforeBooking() throws Exception {
        assertThat(submit(null, form -> form.setParameter("provider_no", " "))).isNull();
        assertNothingBooked();
    }

    private void assertNothingBooked() {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isZero();
        verify(appointments, never()).persist(any(Appointment.class));
        verify(events, never()).appointmentCreated(any(), anyString(), anyString());
        otherIds.verifyNoInteractions();
    }

    @Test
    void shouldShowTheBooking_whenARepeatHasLostItsSlotFields() throws Exception {
        String token = rendering();
        assertThat(submit(token)).isEqualTo("appointment/appointmentaddarecord");

        assertThat(submit(token, form -> form.removeParameter("start_time"))).isEqualTo("appointment/appointmentaddarecord");
        assertThat(request.getAttribute("apptId")).isEqualTo(501);
        verify(appointments).persist(any(Appointment.class));
        verify(events).appointmentCreated(any(), eq("501"), eq("999998"));
    }

    @Test
    void shouldBookOnce_whenOneRenderingIsSubmittedTwice() throws Exception {
        String token = rendering();

        String first = submit(token);
        Object firstId = request.getAttribute("apptId");
        String repeat = submit(token);

        assertThat(first).isEqualTo("appointment/appointmentaddarecord");
        assertThat(repeat).isEqualTo("appointment/appointmentaddarecord");
        assertThat(request.getAttribute("success")).isEqualTo(true);
        assertThat(request.getAttribute("apptId")).isEqualTo(firstId).isEqualTo(501);
        verify(appointments, times(1)).persist(any(Appointment.class));
        verify(events, times(1)).appointmentCreated(any(), eq("501"), eq("999998"));
    }

    @Test
    void shouldBookAgain_forANewRenderingOfTheForm() throws Exception {
        submit(rendering());
        submit(rendering());

        verify(appointments, times(2)).persist(any(Appointment.class));
    }

    @Test
    void shouldRefuseWithoutBooking_forATokenThisSessionDidNotIssue() throws Exception {
        String foreign = FormSubmissionGuard.issue(new MockHttpSession(), FormSubmissionGuard.Scope.APPOINTMENT_ADD, null);

        String result = submit(foreign);

        assertThat(result).isEqualTo("common/formSubmissionRefused");
        assertThat(response.getStatus()).isEqualTo(409);
        verify(appointments, never()).persist(any(Appointment.class));
        verify(events, never()).appointmentCreated(any(), anyString(), anyString());
    }

    @Test
    void shouldLeaveTheFormSubmittable_whenTheBookingRolledBack() throws Exception {
        String token = rendering();
        doAnswer(inv -> {
            throw new IllegalStateException("database unavailable");
        }).doAnswer(inv -> {
            inv.<Appointment>getArgument(0).setId(777);
            return null;
        }).when(appointments).persist(any(Appointment.class));

        assertThatThrownBy(() -> submit(token)).isInstanceOf(IllegalStateException.class);
        String retry = submit(token);

        assertThat(retry).isEqualTo("appointment/appointmentaddarecord");
        assertThat(request.getAttribute("apptId")).isEqualTo(777);
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
        verify(appointments, times(2)).persist(any(Appointment.class));
    }

    @Test
    void shouldBookAsBefore_whenThePostCarriesNoToken() throws Exception {
        submit(null);
        submit(null);

        verify(appointments, times(2)).persist(any(Appointment.class));
    }

    @Test
    void shouldAskAboutTheWaitingList_forAPatientWhoIsOnOne() throws Exception {
        WaitingListName name = new WaitingListName();
        name.setName("FAKE-LIST");
        WaitingList entry = new WaitingList();
        entry.setListId(3);
        when(waitingLists.countActiveWatingListNames()).thenReturn(1L);
        when(waitingEntries.findByDemographic(42)).thenReturn(List.<Object[]>of(new Object[] {name, entry}));

        submit(null, form -> form.setParameter("demographic_no", "42"));

        assertThat(request.getAttribute("waitingListName")).isEqualTo("FAKE-LIST");
        assertThat(request.getAttribute("waitingListId")).isEqualTo(3);
        assertThat(request.getAttribute("waitingListDemographicNo")).isEqualTo(42);
    }

    @Test
    void shouldBookUnderTheRemainingChart_forAMergedPatient() throws Exception {
        DemographicMerged link = new DemographicMerged();
        link.setDemographicNo(42);
        link.setMergedTo(7);
        when(merges.findCurrentByDemographicNo(42)).thenReturn(List.of(link));

        submit(null, form -> form.setParameter("demographic_no", "42"));

        ArgumentCaptor<Appointment> booked = ArgumentCaptor.forClass(Appointment.class);
        verify(appointments).persist(booked.capture());
        assertThat(booked.getValue().getDemographicNo()).isEqualTo(7);
    }
}
