/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosSendJobClient.Answer;
import io.github.carlos_emr.carlos.integration.patientportal.PortalUploadRequestClosingService.Outcome;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/**
 * {@link PortalUploadRequestClosingService} with a FAKE portal and a mocked request table: which requests it
 * closes, which it leaves, how it moves the cursor, and that its counts survive the transaction owner running
 * the work again.
 *
 * @since 2026-12-16
 */
@Tag("unit")
@Tag("patient-portal")
class PortalUploadRequestClosingServiceUnitTest {
    private static final String CLINIC = "clinic-FAKE";
    private static final long NOW = 1_800_000_000L;
    private static final long CREATED = NOW - 86_400;
    private static final long EXPIRES = NOW + 86_400;

    private final PortalUploadRequestDao requests = mock(PortalUploadRequestDao.class);
    private final List<String> calls = new ArrayList<>();
    private final List<Answer> answers = new ArrayList<>();
    private int depth;
    private int runsOfEachWork = 1;
    private boolean enabled = true;
    /** CARLOS's clock in epoch seconds: inside the requests' time unless a test moves it. */
    private long clock = NOW;

    private final PortalMyCarlosSendCollectionService.Transactions transactions =
            new PortalMyCarlosSendCollectionService.Transactions() {
                @Override
                public <T> T inTransaction(Supplier<T> work) {
                    depth++;
                    try {
                        T result = null;
                        for (int run = 0; run < runsOfEachWork; run++) {
                            result = work.get();
                        }
                        return result;
                    } finally {
                        depth--;
                    }
                }
            };

    private final PortalMyCarlosSendJobClient client = new PortalMyCarlosSendJobClient((method, path, token, body) -> {
        assertThat(depth).as("the portal is called outside any transaction").isZero();
        calls.add(new String(body, java.nio.charset.StandardCharsets.UTF_8));
        return answers.remove(0);
    });

    private PortalUploadRequestClosingService service() {
        return new PortalUploadRequestClosingService(CLINIC, client, requests, transactions, () -> enabled, () -> clock);
    }

    private static String ref(int n) {
        return String.format("FAKEref_%014d", n);
    }

    private void page(long after, Object... closed) {
        try {
            answers.add(new Answer(200, "application/json",
                    new ObjectMapper().writeValueAsBytes(Map.of("requests", List.of(closed), "after", after))));
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static Map<String, Object> closed(int ref, String state, long closedAt, long seq) {
        return Map.of("request_ref", ref(ref), "state", state, "closed_at", closedAt, "seq", seq);
    }

    private PortalUploadRequestDao.Row row(int ref, String state) {
        PortalUploadRequestDao.Row row = new PortalUploadRequestDao.Row(100 + ref, CLINIC, ref(ref), 7, "recipient-FAKE",
                "999998", "FAKE need", "FAKE why", 5, 10_000_000, CREATED, EXPIRES, "kid-FAKE", "FAKE.signed",
                new byte[32], state, null, "999998", CREATED, 3);
        // doAnswer: a when(...) call would run the default stub's answer, which checks for a transaction.
        doAnswer(inTransaction(Optional.of(row))).when(requests).findByRefForUpdate(CLINIC, ref(ref));
        return row;
    }

    private <T> org.mockito.stubbing.Answer<T> inTransaction(T value) {
        return invocation -> {
            assertThat(depth).as("read under the page's transaction").isPositive();
            return value;
        };
    }

    @BeforeEach
    void cursorAt4() {
        when(requests.closedThrough(CLINIC)).thenReturn(4L);
        when(requests.advanceClosedThrough(eq(CLINIC), anyLong(), anyLong())).thenAnswer(inTransaction(true));
        when(requests.findByRefForUpdate(eq(CLINIC), anyString())).thenAnswer(inTransaction(Optional.empty()));
        when(requests.closeOpen(any(), anyString(), anyLong())).thenAnswer(inTransaction(true));
    }

    @Test
    @DisplayName("should close open requests as declined or expired, at the portal's time, and move the cursor first")
    void shouldCloseOpenRequests_asThePortalSays() throws IOException {
        PortalUploadRequestDao.Row declined = row(1, PortalUploadRequestDao.OPEN);
        PortalUploadRequestDao.Row expired = row(2, PortalUploadRequestDao.OPEN);
        page(9, closed(1, "declined", NOW, 5), closed(2, "expired", EXPIRES, 9));

        assertThat(service().runOnce()).containsExactlyInAnyOrderEntriesOf(Map.of(Outcome.DECLINED, 1, Outcome.EXPIRED, 1));

        assertThat(calls).containsExactly("{\"after\":4,\"limit\":100}");
        InOrder order = inOrder(requests);
        order.verify(requests).advanceClosedThrough(CLINIC, 4, 9);
        order.verify(requests).closeOpen(declined, PortalUploadRequestDao.DECLINED, NOW);
        order.verify(requests).closeOpen(expired, PortalUploadRequestDao.EXPIRED, EXPIRES);
    }

    @Test
    @DisplayName("should leave a withdrawn, answered or already closed request as it is")
    void shouldLeaveTheClinicsOwnStates_alone() throws IOException {
        row(1, PortalUploadRequestDao.WITHDRAWN);
        row(2, PortalUploadRequestDao.ANSWERED);
        row(3, PortalUploadRequestDao.ANSWER_REFUSED);
        row(4, PortalUploadRequestDao.DECLINED);
        page(8, closed(1, "declined", NOW, 5), closed(2, "expired", EXPIRES, 6), closed(3, "declined", NOW, 7),
                closed(4, "declined", NOW, 8));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.ALREADY_CLOSED, 4));
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
        verify(requests).advanceClosedThrough(CLINIC, 4, 8);
    }

    // A guard, not a path seen in use: the row is read FOR UPDATE before closeOpen, so nothing can change it in
    // between. This pins that a refused closeOpen is never counted as a close, should the locking change.
    @Test
    @DisplayName("should count a request that changed under it as already closed")
    void shouldCountALostCloseRace_asAlreadyClosed() throws IOException {
        PortalUploadRequestDao.Row raced = row(1, PortalUploadRequestDao.OPEN);
        doAnswer(inTransaction(false)).when(requests).closeOpen(raced, PortalUploadRequestDao.DECLINED, NOW);
        page(5, closed(1, "declined", NOW, 5));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.ALREADY_CLOSED, 1));
    }

    @Test
    @DisplayName("should leave open a close whose time does not fit a request still in its time, and count an unknown reference")
    void shouldLeaveOpen_whenTheTimeDoesNotFit() throws IOException {
        // CARLOS's clock one second before the requests' own deadline.
        clock = EXPIRES - 1;
        row(1, PortalUploadRequestDao.OPEN);
        row(2, PortalUploadRequestDao.OPEN);
        row(3, PortalUploadRequestDao.OPEN);
        page(9, closed(1, "expired", EXPIRES - 1, 5), closed(2, "expired", EXPIRES + 1, 6),
                closed(3, "declined", EXPIRES + 1, 7), closed(9, "declined", NOW, 9));

        assertThat(service().runOnce())
                .containsExactlyInAnyOrderEntriesOf(Map.of(Outcome.MISMATCHED, 3, Outcome.UNKNOWN, 1));
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
        verify(requests).advanceClosedThrough(CLINIC, 4, 9);
    }

    @Test
    @DisplayName("should end as expired, at its own deadline, a request whose close does not fit once that deadline has passed")
    void shouldExpireAtItsOwnDeadline_whenTheTimeDoesNotFitAfterIt() throws IOException {
        // CARLOS's clock exactly at the requests' own deadline: it has passed.
        clock = EXPIRES;
        PortalUploadRequestDao.Row early = row(1, PortalUploadRequestDao.OPEN);
        PortalUploadRequestDao.Row late = row(2, PortalUploadRequestDao.OPEN);
        PortalUploadRequestDao.Row lateDecline = row(3, PortalUploadRequestDao.OPEN);
        page(7, closed(1, "expired", EXPIRES - 1, 5), closed(2, "expired", EXPIRES + 1, 6),
                closed(3, "declined", EXPIRES + 1, 7));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.EXPIRED, 3));
        verify(requests).closeOpen(early, PortalUploadRequestDao.EXPIRED, EXPIRES);
        verify(requests).closeOpen(late, PortalUploadRequestDao.EXPIRED, EXPIRES);
        verify(requests).closeOpen(lateDecline, PortalUploadRequestDao.EXPIRED, EXPIRES);
    }

    @Test
    @DisplayName("should record a decline the portal timed before the request's creation at the creation time")
    void shouldRecordADeclineAtCreation_whenTheClocksDisagree() throws IOException {
        PortalUploadRequestDao.Row skewed = row(1, PortalUploadRequestDao.OPEN);
        page(5, closed(1, "declined", CREATED - 30, 5));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.DECLINED, 1));
        verify(requests).closeOpen(skewed, PortalUploadRequestDao.DECLINED, CREATED);
    }

    @Test
    @DisplayName("should accept a decline at the request's first and last second")
    void shouldAcceptADecline_atTheWindowsEdges() throws IOException {
        PortalUploadRequestDao.Row first = row(1, PortalUploadRequestDao.OPEN);
        PortalUploadRequestDao.Row last = row(2, PortalUploadRequestDao.OPEN);
        page(6, closed(1, "declined", CREATED, 5), closed(2, "declined", EXPIRES, 6));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.DECLINED, 2));
        verify(requests).closeOpen(first, PortalUploadRequestDao.DECLINED, CREATED);
        verify(requests).closeOpen(last, PortalUploadRequestDao.DECLINED, EXPIRES);
    }

    @Test
    @DisplayName("should change nothing when another run moved the cursor first")
    void shouldChangeNothing_whenTheCursorMoved() throws IOException {
        row(1, PortalUploadRequestDao.OPEN);
        doAnswer(inTransaction(false)).when(requests).advanceClosedThrough(CLINIC, 4, 5);
        page(5, closed(1, "declined", NOW, 5));

        assertThat(service().runOnce()).isEmpty();
        verify(requests, never()).findByRefForUpdate(anyString(), anyString());
        verify(requests, never()).closeOpen(any(), anyString(), anyLong());
        assertThat(calls).as("no further page after a lost race").hasSize(1);
    }

    @Test
    @DisplayName("should read the next page while pages are full, and stop at a short one")
    void shouldReadPages_untilOneIsShort() throws IOException {
        List<Object> full = new ArrayList<>();
        for (int i = 1; i <= 100; i++) {
            full.add(closed(i, "declined", NOW, 4 + i));
        }
        page(104, full.toArray());
        page(105, closed(101, "declined", NOW, 105));
        when(requests.closedThrough(CLINIC)).thenReturn(4L, 104L);

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.UNKNOWN, 101));
        assertThat(calls).containsExactly("{\"after\":4,\"limit\":100}", "{\"after\":104,\"limit\":100}");
        verify(requests).advanceClosedThrough(CLINIC, 4, 104);
        verify(requests).advanceClosedThrough(CLINIC, 104, 105);
    }

    @Test
    @DisplayName("should read at most ten pages in one run")
    void shouldStop_afterTenFullPages() throws IOException {
        long[] cursor = {4};
        when(requests.closedThrough(CLINIC)).thenAnswer(invocation -> cursor[0]);
        doAnswer(invocation -> {
            assertThat(depth).as("moved under the page's transaction").isPositive();
            cursor[0] = invocation.getArgument(2);
            return true;
        }).when(requests).advanceClosedThrough(eq(CLINIC), anyLong(), anyLong());
        for (int pageNo = 0; pageNo < PortalUploadRequestClosingService.PAGES_PER_RUN + 1; pageNo++) {
            List<Object> full = new ArrayList<>();
            for (int i = 1; i <= 100; i++) {
                full.add(closed(pageNo * 100 + i, "declined", NOW, 4 + pageNo * 100L + i));
            }
            page(4 + (pageNo + 1) * 100L, full.toArray());
        }

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.UNKNOWN, 1000));
        assertThat(calls).hasSize(PortalUploadRequestClosingService.PAGES_PER_RUN);
        assertThat(cursor[0]).isEqualTo(1004);
    }

    @Test
    @DisplayName("should stop at an empty page without touching the cursor")
    void shouldStop_atAnEmptyPage() throws IOException {
        page(4);

        assertThat(service().runOnce()).isEmpty();
        verify(requests, never()).advanceClosedThrough(anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("should count each request once when the transaction owner runs the page's work again")
    void shouldCountOnce_whenTheWorkRunsAgain() throws IOException {
        row(1, PortalUploadRequestDao.OPEN);
        runsOfEachWork = 2;
        page(5, closed(1, "declined", NOW, 5));

        assertThat(service().runOnce()).containsExactlyEntriesOf(Map.of(Outcome.DECLINED, 1));
    }

    @Test
    @DisplayName("should call nothing when the feature is off, and let a broken answer stop the run")
    void shouldCallNothing_whenOff() throws IOException {
        enabled = false;
        assertThat(service().runOnce()).isEmpty();
        assertThat(calls).isEmpty();
        verifyNoInteractions(requests);

        enabled = true;
        page(3, closed(1, "declined", NOW, 3));
        assertThatThrownBy(() -> service().runOnce()).as("a seq at or below the cursor")
                .isInstanceOf(PortalMyCarlosSendJobClient.ContractBroken.class);
        verify(requests, never()).advanceClosedThrough(anyString(), anyLong(), anyLong());
    }
}
