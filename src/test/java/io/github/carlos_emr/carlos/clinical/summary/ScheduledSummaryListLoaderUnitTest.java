/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryCandidateDao.Booking;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryListLoader.Job;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryListLoader.Limits;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The day's plan: booked patients in appointment order, an opted-out patient left out, the look-back the later of the
 * last visit and the window, and both caps. Every patient and document is FAKE.
 *
 * @since 2026-12-03
 */
@Tag("unit")
class ScheduledSummaryListLoaderUnitTest {
    private static final LocalDate DAY = LocalDate.parse("2026-12-03");
    private final ScheduledSummaryCandidateDao candidates = mock(ScheduledSummaryCandidateDao.class);
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);
    private final ScheduledSummaryListLoader loader = new ScheduledSummaryListLoader(candidates, saved);

    private static Booking booking(int patient, String start) {
        return new Booking(patient, LocalTime.parse(start));
    }

    @Test
    void shouldPlanEachBookedPatientsDocuments_inAppointmentOrder() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30"), booking(990002, "09:15")));
        when(candidates.documentsSince(eq(990001), any(), anyInt())).thenReturn(List.of(11, 12));
        when(candidates.documentsSince(eq(990002), any(), anyInt())).thenReturn(List.of(21));
        var list = loader.load(DAY, Limits.DEFAULT);
        assertThat(list.jobs()).containsExactly(new Job(990001, 11, LocalTime.parse("08:30")),
                new Job(990001, 12, LocalTime.parse("08:30")), new Job(990002, 21, LocalTime.parse("09:15")));
        assertThat(list.day()).isEqualTo(DAY);
        assertThat(list.dayCapReached()).isFalse();
    }

    @Test
    void shouldLeaveOutAnOptedOutPatient_withoutReadingTheirDocuments() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30"), booking(990002, "09:15")));
        when(saved.summariesRefused(990001)).thenReturn(true);
        when(candidates.documentsSince(eq(990002), any(), anyInt())).thenReturn(List.of(21));
        var list = loader.load(DAY, Limits.DEFAULT);
        assertThat(list.jobs()).extracting(Job::demographicNo).containsOnly(990002);
        assertThat(list.optedOutPatients()).isEqualTo(1);
        verify(candidates, never()).documentsSince(eq(990001), any(), anyInt());
        verify(candidates, never()).lastVisitBefore(eq(990001), any());
    }

    @Test
    void shouldLeaveOutARecordInAMerge_withoutReadingItsDocuments() {
        // Agent 3's SHOULD on #6506: the FAKE patient opted out on the head record 990002, but an appointment booked
        // earlier under the merged record 990001 is still on the day. Neither side of the merge is planned.
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30"), booking(990003, "09:15")));
        when(candidates.inMerge(990001)).thenReturn(true);
        when(candidates.documentsSince(eq(990003), any(), anyInt())).thenReturn(List.of(31));
        var list = loader.load(DAY, Limits.DEFAULT);
        assertThat(list.jobs()).extracting(Job::demographicNo).containsOnly(990003);
        assertThat(list.mergedPatients()).isEqualTo(1);
        assertThat(list.optedOutPatients()).isZero();
        verify(candidates, never()).documentsSince(eq(990001), any(), anyInt());
    }

    @Test
    void shouldLookBackToTheLastVisit_whenItIsWithinTheWindow() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30")));
        when(candidates.lastVisitBefore(990001, DAY)).thenReturn(Optional.of(LocalDate.parse("2026-11-20")));
        loader.load(DAY, Limits.DEFAULT);
        verify(candidates).documentsSince(990001, LocalDate.parse("2026-11-20"), 16);
    }

    @Test
    void shouldLookBackTheWholeWindow_whenTheLastVisitIsOlderOrThereIsNone() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30"), booking(990002, "09:00")));
        when(candidates.lastVisitBefore(990001, DAY)).thenReturn(Optional.of(LocalDate.parse("2026-01-05")));
        when(candidates.lastVisitBefore(990002, DAY)).thenReturn(Optional.empty());
        loader.load(DAY, Limits.DEFAULT);
        verify(candidates).documentsSince(990001, DAY.minusDays(90), 16);
        verify(candidates).documentsSince(990002, DAY.minusDays(90), 16);
    }

    @Test
    void shouldKeepTheNewestDocuments_whenAPatientHasMoreThanTheCap() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30")));
        // Newest first, one more than the cap of 3 asked for.
        when(candidates.documentsSince(eq(990001), any(), eq(4))).thenReturn(List.of(40, 39, 38, 37));
        var list = loader.load(DAY, new Limits(3, 800, 90));
        assertThat(list.jobs()).extracting(Job::documentNo).containsExactly(40, 39, 38);
        assertThat(list.cappedPatients()).isEqualTo(1);
    }

    @Test
    void shouldStopAtTheDayCap_andSaySo() {
        when(candidates.bookingsOn(DAY)).thenReturn(
                IntStream.rangeClosed(1, 4).mapToObj(n -> booking(990000 + n, "0" + n + ":00")).toList());
        when(candidates.documentsSince(anyInt(), any(), anyInt())).thenAnswer(call -> {
            int patient = call.getArgument(0);
            return List.of(patient * 10, patient * 10 + 1);
        });
        var list = loader.load(DAY, new Limits(15, 5, 90));
        assertThat(list.jobs()).hasSize(5);
        assertThat(list.jobs()).extracting(Job::demographicNo).containsExactly(990001, 990001, 990002, 990002, 990003);
        assertThat(list.dayCapReached()).isTrue();
        verify(candidates, never()).documentsSince(eq(990004), any(), anyInt());
    }

    @Test
    void shouldNotSayTheDayCapWasReached_whenTheListFillsExactlyAndTheRestHaveNoDocuments() {
        // Agent 1's nit on #6506: a full list followed by bookings with nothing to summarise left nothing out.
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:00"), booking(990002, "09:00"),
                booking(990003, "10:00")));
        when(candidates.documentsSince(eq(990001), any(), anyInt())).thenReturn(List.of(11, 12));
        when(candidates.documentsSince(eq(990002), any(), anyInt())).thenReturn(List.of(21, 22));
        when(candidates.documentsSince(eq(990003), any(), anyInt())).thenReturn(List.of());
        var list = loader.load(DAY, new Limits(15, 4, 90));
        assertThat(list.jobs()).hasSize(4);
        assertThat(list.dayCapReached()).isFalse();
    }

    @Test
    void shouldSayTheDayCapWasReached_whenALaterBookingAfterAnEmptyOneHasDocuments() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:00"), booking(990002, "09:00"),
                booking(990003, "10:00")));
        when(candidates.documentsSince(eq(990001), any(), anyInt())).thenReturn(List.of(11, 12));
        when(candidates.documentsSince(eq(990002), any(), anyInt())).thenReturn(List.of());
        when(candidates.documentsSince(eq(990003), any(), anyInt())).thenReturn(List.of(31));
        var list = loader.load(DAY, new Limits(15, 2, 90));
        assertThat(list.jobs()).extracting(Job::documentNo).containsExactly(11, 12);
        assertThat(list.dayCapReached()).isTrue();
    }

    @Test
    void shouldPlanAPatientBookedOnTwoDays_onBothDays() {
        LocalDate next = DAY.plusDays(1);
        when(candidates.bookingsOn(DAY)).thenReturn(List.of(booking(990001, "08:30")));
        when(candidates.bookingsOn(next)).thenReturn(List.of(booking(990001, "14:00")));
        when(candidates.documentsSince(eq(990001), any(), anyInt())).thenReturn(List.of(11));
        assertThat(loader.load(DAY, Limits.DEFAULT).jobs()).containsExactly(new Job(990001, 11, LocalTime.parse("08:30")));
        // The second day plans it again; the worker spends no model time on a summary already saved for these bytes.
        assertThat(loader.load(next, Limits.DEFAULT).jobs()).containsExactly(new Job(990001, 11, LocalTime.parse("14:00")));
    }

    @Test
    void shouldPlanNothing_onADayWithNoBookings() {
        when(candidates.bookingsOn(DAY)).thenReturn(List.of());
        var list = loader.load(DAY, Limits.DEFAULT);
        assertThat(list.jobs()).isEmpty();
        assertThat(list.optedOutPatients()).isZero();
    }

    @Test
    void shouldRefuseLimitsThatAreNotPositive() {
        assertThatThrownBy(() -> new Limits(0, 800, 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limits(15, -1, 90)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Limits(15, 800, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Limits.DEFAULT).isEqualTo(new Limits(15, 800, 90));
    }

    @Test
    void shouldKeepIdentifiersOutOfTheJobsText() {
        assertThat(new Job(990001, 11, LocalTime.NOON).toString()).doesNotContain("990001").doesNotContain("11");
    }
}
