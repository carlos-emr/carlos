/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.schedule.service.ScheduleViewAuditService.View;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The audit rows of an open schedule (#7452): one when a person opens a view, one for patients who
 * appear in it later, and none for a refresh that shows nobody new.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleViewAuditService")
class ScheduleViewAuditServiceUnitTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);

    private final ScheduleViewAuditService service = new ScheduleViewAuditService();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private final MockHttpSession session = new MockHttpSession();
    /** Each row as "contentId | data". */
    private final List<String> rows = new ArrayList<>();
    private MockedStatic<LogAction> log;
    /** What writing a row fails with, or {@code null}. */
    private RuntimeException failure;

    @BeforeEach
    void setUp() {
        log = mockStatic(LogAction.class);
        log.when(() -> LogAction.addLogStrictInNewTransaction(eq(info), eq("read"), eq("schedule"), any(), isNull(), any()))
                .thenAnswer(call -> {
                    if (failure != null) {
                        throw failure;
                    }
                    return rows.add(call.getArgument(3) + " | " + call.getArgument(5));
                });
    }

    @AfterEach
    void tearDown() {
        log.close();
    }

    private HttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/schedule/workspace/events");
        request.setSession(session);
        return request;
    }

    private static View day(LocalDate date, String... providers) {
        return new View("workspace", "day", date, date, List.of(providers));
    }

    private void open(View view, Integer... patients) {
        service.recordOpened(request("GET"), info, view, Arrays.asList(patients));
    }

    private void refresh(View view, Integer... patients) {
        service.recordRefreshed(request("GET"), info, view, Arrays.asList(patients));
    }

    @Test
    @DisplayName("an opened view names its dates, its providers and each patient once, and no unassigned booking")
    void shouldWriteOneRow_forAnOpenedView() {
        open(day(MONDAY, "999998", "101"), 5002, 5001, 5002, 0, null);
        open(new View("workspace", "week", MONDAY, MONDAY.plusDays(6), List.of("101")), 5001);

        assertThat(rows).containsExactly(
                "day 2026-12-21 | schedule=workspace; providers=999998,101; demographicIds=5001,5002",
                "week 2026-12-21 to 2026-12-27 | schedule=workspace; providers=101; demographicIds=5001");
        assertThat(rows).allSatisfy(row -> assertThat(row.indexOf(" | ")).isLessThanOrEqualTo(80));
    }

    @Test
    @DisplayName("an opened view without a patient is recorded too: bookings can hold a name and no record")
    void shouldWriteRow_forAnOpenedViewWithoutPatients() {
        open(day(MONDAY, "999998"));

        assertThat(rows).containsExactly("day 2026-12-21 | schedule=workspace; providers=999998");
    }

    @Test
    @DisplayName("reading the same view again records only patients it did not show before")
    void shouldRecordOnlyNewPatients_whenTheViewIsReadAgain() {
        View monday = day(MONDAY, "999998");
        open(monday, 5001);

        refresh(monday, 5001);
        open(monday, 5001);
        assertThat(rows).hasSize(1);

        refresh(monday, 5001, 5002);
        open(monday, 5001, 5002, 5003);
        refresh(monday, 5003);
        assertThat(rows.subList(1, rows.size())).containsExactly(
                "day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5002",
                "day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5003");
    }

    @Test
    @DisplayName("a view opened again after another one is a new row with everyone in it")
    void shouldWriteRow_whenAPersonComesBackToAView() {
        View monday = day(MONDAY, "999998");
        open(monday, 5001);
        open(day(MONDAY.plusDays(1), "999998"), 5002);
        open(monday, 5001);

        assertThat(rows).hasSize(3).last()
                .isEqualTo("day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5001");
    }

    @Test
    @DisplayName("the two schedules do not count as leaving each other")
    void shouldKeepSchedulesApart_whenBothAreOpen() {
        View legacy = new View("legacy", "day", MONDAY, MONDAY, List.of("999998"));
        open(day(MONDAY, "999998"), 5001);
        open(legacy, 5001);
        open(day(MONDAY, "999998"), 5001);
        open(legacy, 5001);

        assertThat(rows).containsExactly(
                "day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5001",
                "day 2026-12-21 | schedule=legacy; providers=999998; demographicIds=5001");
    }

    @Test
    @DisplayName("asking for the refresh instead of the view does not avoid the row")
    void shouldRecordPatients_whenARefreshShowsAViewNobodyOpened() {
        refresh(day(MONDAY, "101"), 5001);
        refresh(day(MONDAY.plusDays(1), "101"));

        assertThat(rows).containsExactly("day 2026-12-21 | schedule=workspace; providers=101; demographicIds=5001",
                "day 2026-12-22 | schedule=workspace; providers=101");
        refresh(day(MONDAY.plusDays(1), "101"));
        assertThat(rows).hasSize(2);
    }

    @Test
    @DisplayName("a row that was not written is written by the view's next read, opened again or refreshed")
    void shouldWriteRowOnTheNextRead_whenItWasNotWritten() {
        View monday = day(MONDAY, "999998");
        View tuesday = day(MONDAY.plusDays(1), "999998");
        String mondayRow = "day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5001,5002";
        try (LogCapture logged = LogCapture.forLogger(ScheduleViewAuditService.class)) {
            failure = new DataAccessResourceFailureException("FAKE no connection");
            open(monday, 5001);
            refresh(monday, 5001);
            assertThat(rows).isEmpty();
            assertThat(logged.events()).hasSize(2);
            assertThat(logged.messages()).noneMatch(message -> message.contains("5001"));
        }
        failure = null;
        refresh(monday, 5001, 5002);
        refresh(monday, 5001, 5002);
        assertThat(rows).containsExactly(mondayRow);

        failure = new DataAccessResourceFailureException("FAKE no connection");
        open(tuesday);
        failure = null;
        open(tuesday);
        open(tuesday);
        assertThat(rows).containsExactly(mondayRow, "day 2026-12-22 | schedule=workspace; providers=999998");
    }

    @Test
    @DisplayName("new patients whose row was not written are recorded later, and the schedule is shown meanwhile")
    void shouldRecordNewPatientsLater_whenTheirRowWasNotWritten() {
        View monday = day(MONDAY, "999998");
        open(monday, 5001);
        failure = new IllegalStateException("FAKE");
        assertThatCode(() -> refresh(monday, 5001, 5002)).doesNotThrowAnyException();
        failure = null;
        rows.clear();

        refresh(monday, 5001, 5002);

        assertThat(rows).singleElement().asString().endsWith("demographicIds=5001,5002");
    }

    @Test
    @DisplayName("a row that was not written fails nothing without a session or after it ended")
    void shouldNotFail_whenTheRowIsNotWrittenWithoutASession() {
        failure = new DataAccessResourceFailureException("FAKE no connection");
        assertThatCode(() -> service.recordOpened(new MockHttpServletRequest("GET", "/x"), info,
                day(MONDAY, "999998"), List.of(5001))).doesNotThrowAnyException();

        HttpServletRequest ended = request("GET");
        log.when(() -> LogAction.addLogStrictInNewTransaction(any(), any(), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    session.invalidate();
                    throw failure;
                });
        assertThatCode(() -> service.recordOpened(ended, info, day(MONDAY, "999998"), List.of(5001)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("a refresh of a background tab is no visit to its view, so the tab in front stays the open one")
    void shouldNotChangeTheOpenView_whenAnotherTabRefreshes() {
        View monday = day(MONDAY, "999998");
        View tuesday = day(MONDAY.plusDays(1), "999998");
        open(monday, 5001);
        open(tuesday, 5002);

        refresh(monday, 5001);
        open(tuesday, 5002);

        assertThat(rows).hasSize(2);
    }

    @Test
    @DisplayName("the session keeps the views looked at last, and forgets only the one looked at longest ago")
    void shouldForgetTheOldestView_whenThereAreTooMany() {
        View first = day(MONDAY, "999998");
        View second = day(MONDAY.plusDays(1), "999998");
        open(first, 5001);
        open(second, 5002);
        for (int i = 2; i < ScheduleViewAuditService.REMEMBERED_VIEWS; i++) {
            open(day(MONDAY.plusDays(i), "999998"), 5000);
        }
        refresh(first, 5001);
        open(day(MONDAY.plusDays(100), "999998"), 5000);
        rows.clear();

        refresh(first, 5001);
        assertThat(rows).isEmpty();
        refresh(second, 5002);
        assertThat(rows).containsExactly("day 2026-12-22 | schedule=workspace; providers=999998; demographicIds=5002");
    }

    @Test
    @DisplayName("without a session, or when it ends meanwhile, every read is recorded")
    void shouldWriteRow_withoutASession() {
        MockHttpServletRequest none = new MockHttpServletRequest("GET", "/carlos/schedule/workspace/poll");
        service.recordRefreshed(none, info, day(MONDAY, "999998"), List.of(5001));
        assertThat(none.getSession(false)).isNull();

        HttpServletRequest ending = request("GET");
        session.invalidate();
        HttpServletRequest ended = mock(HttpServletRequest.class);
        org.mockito.Mockito.when(ended.getMethod()).thenReturn(ending.getMethod());
        org.mockito.Mockito.when(ended.getSession(false)).thenReturn(session);
        service.recordOpened(ended, info, day(MONDAY, "999998"), List.of(5002));

        assertThat(rows).containsExactly("day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5001",
                "day 2026-12-21 | schedule=workspace; providers=999998; demographicIds=5002");
    }

    @Test
    @DisplayName("a HEAD, or a view without a provider, shows nobody")
    void shouldWriteNothing_whenNothingIsShown() {
        service.recordOpened(request("HEAD"), info, day(MONDAY, "999998"), List.of(5001));
        open(day(MONDAY), Collections.emptyList().toArray(new Integer[0]));

        assertThat(rows).isEmpty();
    }

    @Test
    @DisplayName("what the session remembers survives a container that stores its sessions")
    void shouldRemember_afterTheSessionIsStored() throws Exception {
        View monday = day(MONDAY, "999998");
        open(monday, 5001);
        ByteArrayOutputStream stored = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(stored)) {
            out.writeObject(session.serializeState());
        }
        session.clearAttributes();
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(stored.toByteArray()))) {
            session.deserializeState((java.io.Serializable) in.readObject());
        }

        refresh(monday, 5001);

        assertThat(rows).hasSize(1);
    }
}
