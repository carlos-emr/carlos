/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.appointment.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlotLoader;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.rest.util.RestForbiddenException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("unit")
@Tag("appointment")
@DisplayName("Appointments of a group of providers: addresses, rights and one save per page")
class AppointmentGroupControllerUnitTest {
    private static final String PAGE = "/appointment/appointmentgrouprecords";
    private static final String RESULT = "/WEB-INF/jsp/appointment/appointmentGroupResult.jsp";
    private static final String REFUSED = "/WEB-INF/jsp/common/formSubmissionRefused.jsp";

    private final MockHttpSession session = new MockHttpSession();
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AppointmentGroupService groups = mock(AppointmentGroupService.class);
    private final AppointmentGroupSlotLoader slots = mock(AppointmentGroupSlotLoader.class);
    private final AtomicInteger runs = new AtomicInteger();
    private PageServletFixture servlet;
    private MockHttpServletRequest last;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        PageServletFixture.signIn(session);
        servlet = PageServletFixture.with(rights, AppointmentGroupController.class, () -> new AppointmentGroupController(groups, slots));
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE-group");
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        onAction(stored -> {
            stored.run();
            return true;
        });
    }

    @AfterEach
    void stopServlet() {
        servlet.close();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    /** What the service does for each of the four actions; it gets the report that something is stored. */
    private interface Action {
        boolean run(Runnable storageStarted) throws Exception;
    }

    private void onAction(Action action) {
        Answer<Boolean> answer = call -> {
            runs.incrementAndGet();
            return action.run(call.getArgument(call.getArguments().length - 1));
        };
        // A call inside when(..) would carry out the answer that is there already.
        doAnswer(answer).when(groups).add(any(), any(), anyList(), anyInt(), any());
        doAnswer(answer).when(groups).update(any(), any(), anyList(), anyInt(), any());
        doAnswer(answer).when(groups).cancel(any(), any(), anyList(), any());
        doAnswer(answer).when(groups).delete(any(), any(), anyList(), any());
    }

    private MockHttpServletRequest request(String method, String address, String token) {
        MockHttpServletRequest request = servlet.request(method, address);
        request.setSession(session);
        request.setParameter("appointment_no", "61");
        request.setParameter("demographic_no", "42");
        request.setParameter("one0", "0");
        request.setParameter("provider_no0", "101");
        request.setParameter("appointment_no0", "7");
        request.setParameter("appointment_version0", "5000");
        if (token != null) {
            request.setParameter(FormSubmissionGuard.PARAMETER, token);
        }
        return request;
    }

    private MockHttpServletResponse press(String operation, String token) throws Exception {
        last = request("POST", PAGE + operation, token);
        return servlet.send(last);
    }

    private String issue() {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null);
    }

    private FormSubmissionGuard.Verdict verdictOf(String token) {
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(session, token,
                FormSubmissionGuard.Scope.APPOINTMENT_GROUP, null, 0);
        if (attempt.claim() != null) {
            attempt.claim().close();
        }
        return attempt.verdict();
    }

    private void assertRefused(MockHttpServletResponse response, String messageKey) {
        assertThat(response.getForwardedUrl()).isEqualTo(REFUSED);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(last.getAttribute("formSubmissionMessageKey")).isEqualTo(messageKey);
    }

    @Test
    void shouldShowThePageWithoutUsingItsToken_forTheFormThatOpensIt() throws Exception {
        String token = issue();
        AppointmentGroupSlot slot = new AppointmentGroupSlot("2031-05-14", "09:00", "09:14", "FAKE-Patient,Pat", List.of());
        when(slots.load(any(), eq("FAKE-group"))).thenReturn(slot);

        MockHttpServletResponse response = press("", token);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/appointment/appointmentgrouprecords.jsp");
        assertThat(last.getAttribute("slot")).isSameAs(slot);
        assertThat(verdictOf(token)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        verifyNoInteractions(groups);
    }

    @Test
    void shouldRefuseTheFieldThatNamedTheAction_atTheAddressOfThePage() throws Exception {
        MockHttpServletRequest request = request("POST", PAGE, null);
        request.setParameter("groupappt", "Group Delete");

        assertThat(servlet.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @CsvSource({"GET,", "HEAD,", "GET,Add", "HEAD,Add", "GET,Update", "GET,Cancel", "GET,Delete", "HEAD,Delete"})
    void shouldAnswer405AndLeaveTheTokenFree_withoutAPost(String method, String operation) throws Exception {
        String token = issue();

        MockHttpServletResponse response = servlet.send(
                request(method, PAGE + (operation == null ? "" : operation), token));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(verdictOf(token)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Add", "Update", "Cancel", "Delete"})
    void shouldRefuseEverybody_whoMayOnlyReadTheSchedule(String operation) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> "r".equals(call.getArgument(2)));

        assertThat(press(operation, issue()).getStatus()).isEqualTo(403);
        verifyNoInteractions(groups);
    }

    @Test
    void shouldHandOverTheTickedRowsAndTheForm_forTheUserAndTheirProgram() throws Exception {
        session.setAttribute("programId_oscarView", "10016");
        last = request("POST", PAGE + "Update", null);
        last.setParameter("two3", "3");
        last.setParameter("provider_no3", "104");
        last.setParameter("provider_no4", "105");
        last.setParameter("appointment_no4", "9");

        servlet.send(last);

        verify(groups).update(any(LoggedInInfo.class), eq(formOf(61, 42)), eq(List.of(
                new AppointmentGroupRow(true, "101", 7, "5000"), new AppointmentGroupRow(false, "104", null, null))),
                eq(10016), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Add", "Update"})
    void shouldBookWithoutAProgram_forAUserWhoHasChosenNone(String operation) throws Exception {
        press(operation, issue());

        if (operation.equals("Add")) {
            verify(groups).add(any(), any(), anyList(), eq(0), any());
        } else {
            verify(groups).update(any(), any(), anyList(), eq(0), any());
        }
    }

    private static AppointmentForm formOf(int appointment, int patient) {
        return new AppointmentForm(appointment, null, null, patient, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    @Test
    void shouldAnswer400_forANumberThatIsNone() throws Exception {
        last = request("POST", PAGE + "Delete", null);
        last.setParameter("appointment_no0", "7 OR 1=1");

        assertThat(servlet.send(last).getStatus()).isEqualTo(400);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Add", "Update", "Cancel", "Delete"})
    void shouldSayWhatWasStoredAndUseTheToken_onTheFirstPress(String operation) throws Exception {
        String token = issue();

        MockHttpServletResponse response = press(operation, token);

        assertThat(response.getForwardedUrl()).isEqualTo(RESULT);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(last.getAttribute("stored")).isEqualTo(true);
        assertThat(verdictOf(token)).isEqualTo(FormSubmissionGuard.Verdict.ALREADY_SAVED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Add", "Update", "Cancel", "Delete"})
    void shouldAnswerWithTheFirstResultAndStoreNothing_whenTheSameButtonIsPressedAgain(String operation) throws Exception {
        String token = issue();
        press(operation, token);

        MockHttpServletResponse repeat = press(operation, token);

        assertThat(repeat.getForwardedUrl()).isEqualTo(RESULT);
        assertThat(repeat.getStatus()).isEqualTo(200);
        assertThat(last.getAttribute("stored")).isEqualTo(true);
        assertThat(runs).hasValue(1);
    }

    @Test
    void shouldAnswerWithTheFirstResult_whenTheSecondPressArrivesWhileTheFirstIsStillSaving() throws Exception {
        String token = issue();
        CountDownLatch firstIsWriting = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        onAction(stored -> {
            stored.run();
            firstIsWriting.countDown();
            return releaseFirst.await(10, TimeUnit.SECONDS);
        });
        MockHttpServletRequest first = request("POST", PAGE + "Update", token);
        MockHttpServletRequest second = request("POST", PAGE + "Update", token);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            Future<MockHttpServletResponse> firstAnswer = threads.submit(() -> servlet.send(first));
            assertThat(firstIsWriting.await(10, TimeUnit.SECONDS)).isTrue();
            Future<MockHttpServletResponse> secondAnswer = threads.submit(() -> servlet.send(second));
            // The second press waits for the outcome of the first; it neither stores nor is refused.
            Thread.sleep(300);
            assertThat(secondAnswer.isDone()).isFalse();
            releaseFirst.countDown();

            assertThat(firstAnswer.get(10, TimeUnit.SECONDS).getForwardedUrl()).isEqualTo(RESULT);
            assertThat(secondAnswer.get(10, TimeUnit.SECONDS).getForwardedUrl()).isEqualTo(RESULT);
        } finally {
            releaseFirst.countDown();
            threads.shutdownNow();
        }
        assertThat(second.getAttribute("stored")).isEqualTo(true);
        assertThat(runs).hasValue(1);
    }

    @Test
    void shouldRefuseAsOutOfDate_whenAnotherButtonOfAUsedPageIsPressed() throws Exception {
        String token = issue();
        press("Update", token);

        assertRefused(press("Cancel", token), "global.formSubmission.stale");
        assertThat(runs).hasValue(1);
    }

    @Test
    void shouldAnswerWithTheConflictPageEachTime_whenAnAppointmentChangedSince() throws Exception {
        String token = issue();
        onAction(_ -> {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        });

        for (int press = 0; press < 2; press++) {
            MockHttpServletResponse response = press("Update", token);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/appointment/appointmentEditConflict.jsp");
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(last.getAttribute("appointmentConflictNo")).isEqualTo("61");
        }
        assertThat(runs).as("nothing was stored, so the token stayed free").hasValue(2);
    }

    @Test
    void shouldCarryOutTheActionAgain_afterItsTransactionWasRolledBack() throws Exception {
        String token = issue();
        onAction(stored -> {
            TransactionSynchronizationManager.initSynchronization();
            try {
                stored.run();
                for (TransactionSynchronization part : TransactionSynchronizationManager.getSynchronizations()) {
                    part.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
                }
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
            throw new IllegalStateException("rolled back");
        });
        assertThat(press("Delete", token).getStatus()).isEqualTo(500);
        onAction(stored -> {
            stored.run();
            return true;
        });

        assertThat(press("Delete", token).getForwardedUrl()).isEqualTo(RESULT);
        assertThat(verdictOf(token)).isEqualTo(FormSubmissionGuard.Verdict.ALREADY_SAVED);
    }

    /** Add stores one booking after the other: after a failure some may exist, so a repeat must not book again. */
    @Test
    void shouldAskToCheckTheSchedule_afterAFailureInTheMiddleOfAdd() throws Exception {
        String token = issue();
        onAction(stored -> {
            stored.run();
            throw new IllegalStateException("second booking failed");
        });
        assertThat(press("Add", token).getStatus()).isEqualTo(500);

        assertRefused(press("Add", token), "global.formSubmission.unconfirmed");
        assertThat(runs).hasValue(1);
    }

    @Test
    void shouldLeaveTheTokenFreeAndSayNothingWasStored_whenNobodyIsTicked() throws Exception {
        String token = issue();
        onAction(_ -> false);

        assertThat(press("Add", token).getForwardedUrl()).isEqualTo(RESULT);
        assertThat(last.getAttribute("stored")).isEqualTo(false);
        assertThat(verdictOf(token)).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldRefuseATokenOfAnotherFormOrSession_andStoreNothing() throws Exception {
        String ofTheAddForm = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.APPOINTMENT_ADD, null);

        assertRefused(press("Add", ofTheAddForm), "global.formSubmission.stale");
        assertRefused(press("Delete", UUID.randomUUID().toString()), "global.formSubmission.stale");
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Add", "Update", "Cancel", "Delete"})
    void shouldCarryOutEachRequest_withoutAToken(String operation) throws Exception {
        assertThat(press(operation, null).getForwardedUrl()).isEqualTo(RESULT);
        assertThat(press(operation, null).getForwardedUrl()).isEqualTo(RESULT);

        assertThat(runs).hasValue(2);
    }

    @Test
    void shouldAnswer403_forAPatientTheUserMayNotOpen() throws Exception {
        onAction(_ -> {
            throw new RestForbiddenException("Appointment access denied");
        });

        assertThat(press("Delete", issue()).getStatus()).isEqualTo(403);
    }
}
