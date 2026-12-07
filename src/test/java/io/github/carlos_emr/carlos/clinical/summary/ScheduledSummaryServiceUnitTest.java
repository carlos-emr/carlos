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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryListLoader.DayList;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryListLoader.Job;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryService.Outcome;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The background summary worker: one day's list at a time in the clinic's zone (daylight saving days included), passed
 * appointments to the end, retries only for a cancelled or busy call, everything saved as {@link Origin#SCHEDULED}.
 * Every patient and document is FAKE.
 *
 * @since 2026-12-03
 */
@Tag("unit")
class ScheduledSummaryServiceUnitTest {
    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");
    private static final int PATIENT = 990101;
    private static final String TEXT = "FAKE referral letter. Blood work planned.";

    private final ScheduledSummaryListLoader loader = mock(ScheduledSummaryListLoader.class);
    private final ScheduledSummaryCandidateDao candidates = mock(ScheduledSummaryCandidateDao.class);
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);
    private final DocumentSummaryService summarizer = mock(DocumentSummaryService.class);
    private final Properties properties = new Properties();
    private final MutableClock clock = new MutableClock();
    private final List<String> reads = new ArrayList<>();
    private ScheduledSummaryService.TextSource text = (filename, type) -> {
        reads.add(filename);
        return new ClinicalSummaryTextExtractor.Extract(TEXT, true, "");
    };
    private ScheduledSummaryService service;

    @BeforeEach
    void setUp() throws Exception {
        properties.setProperty(ScheduledSummaryService.ENABLED_PROPERTY, "true");
        properties.setProperty(SavedDocumentSummaryService.ENABLED_PROPERTY, "true");
        properties.setProperty(DocumentSummaryService.ENABLED_PROPERTY, "true");
        properties.setProperty(ClinicalSummaryGenerationService.ENABLED_PROPERTY, "true");
        properties.setProperty(ScheduledSummaryService.ZONE_PROPERTY, "America/Toronto");
        when(candidates.source(anyInt())).thenAnswer(call -> Optional.of(
                new ScheduledSummaryCandidateDao.Source(PATIENT, "fake-" + call.getArgument(0) + ".pdf", "application/pdf")));
        when(saved.currentKey(anyInt(), eq(PATIENT), eq(summarizer))).thenAnswer(call -> Optional.of(key(call.getArgument(0))));
        when(summarizer.summarize(TEXT)).thenReturn(DocumentSummaryTestFactory.of("FAKE overview"));
        when(saved.saveDraft(any(), anyInt(), any(), any(), any(), any())).thenAnswer(call -> DocumentSummarySaveResult.saved(row(call.getArgument(0))));
        service = new ScheduledSummaryService(loader, candidates, saved, () -> summarizer, (f, t) -> text.read(f, t),
                () -> properties, clock);
    }

    private static DocumentSummaryKey key(int document) {
        return new DocumentSummaryKey(document, "a".repeat(64), "single-document-summary/1", "b".repeat(64), "ollama/fake@sha256:01", "en");
    }

    private static SavedDocumentSummary row(DocumentSummaryKey key) {
        return new SavedDocumentSummary("0f8fad5b-d9cb-469f-a165-70867728950e", key, PATIENT, Origin.SCHEDULED, null,
                new DraftPayload("{\"overview\":\"FAKE\",\"points\":[]}"), Optional.empty(), null, null, TraceCounts.NONE,
                Instant.parse("2026-12-03T12:00:00Z"), 0);
    }

    private void plan(LocalDate day, Job... jobs) {
        planWithOptOuts(day, java.util.Set.of(), jobs);
    }

    private void planWithOptOuts(LocalDate day, java.util.Set<Integer> optedOut, Job... jobs) {
        when(loader.load(eq(day), any())).thenReturn(new DayList(day, List.of(jobs), optedOut, 0, false, 0));
    }

    private static Job job(int document, String appointment) {
        return new Job(PATIENT, document, LocalTime.parse(appointment));
    }

    private void at(String localDateTime) {
        clock.now.set(java.time.LocalDateTime.parse(localDateTime).atZone(TORONTO).toInstant());
    }

    @Test
    void shouldSaveAsScheduledWithNoProvider_inTheBackgroundLane() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenAnswer(call -> {
            assertThat(SummaryLaneGate.currentLane()).isEqualTo(SummaryLaneGate.Lane.BACKGROUND);
            return DocumentSummaryTestFactory.of("FAKE overview");
        });
        assertThat(service.step()).isEqualTo(Duration.ZERO);
        verify(saved).saveDraft(eq(key(501)), eq(PATIENT), eq(Origin.SCHEDULED), isNull(), any(DraftPayload.class), eq(TraceCounts.NONE));
        assertThat(service.counts().orElseThrow().count(Outcome.DONE)).isEqualTo(1);
        assertThat(SummaryLaneGate.currentLane()).isNotEqualTo(SummaryLaneGate.Lane.BACKGROUND);
    }

    @Test
    void shouldPlanOnce_andRollOverAtTheClinicMidnight_acrossASpringForwardDay() throws Exception {
        plan(LocalDate.parse("2026-03-08"), job(501, "09:00"), job(502, "09:00"), job(503, "10:00"));
        plan(LocalDate.parse("2026-03-09"), job(601, "09:00"));
        at("2026-03-08T00:00");
        service.step();
        at("2026-03-08T03:30"); // after the clocks jumped from 02:00 to 03:00
        service.step();
        at("2026-03-08T23:59:59");
        var march8 = service.counts().orElseThrow();
        assertThat(march8.day()).isEqualTo(LocalDate.parse("2026-03-08"));
        at("2026-03-09T00:00");
        service.step();
        verify(loader, times(1)).load(eq(LocalDate.parse("2026-03-08")), any());
        verify(loader, times(1)).load(eq(LocalDate.parse("2026-03-09")), any());
        // What was left of the 8th is dropped and counted, never carried over.
        assertThat(march8.notDone()).isEqualTo(1);
        assertThat(march8.count(Outcome.DONE)).isEqualTo(2);
        assertThat(march8.line()).contains("planned=3", "done=2", "not-done=1").doesNotContain(Integer.toString(PATIENT));
        assertThat(service.counts().orElseThrow().day()).isEqualTo(LocalDate.parse("2026-03-09"));
        assertThat(reads).containsExactly("fake-501.pdf", "fake-502.pdf", "fake-601.pdf");
    }

    @Test
    void shouldKeepOneDay_whenTheSameHourHappensTwiceOnAFallBackDay() throws Exception {
        plan(LocalDate.parse("2026-11-01"), job(501, "09:00"), job(502, "09:00"));
        clock.now.set(Instant.parse("2026-11-01T05:30:00Z")); // 01:30 EDT
        service.step();
        clock.now.set(Instant.parse("2026-11-01T06:30:00Z")); // 01:30 EST, the same wall-clock hour again
        service.step();
        verify(loader, times(1)).load(any(), any());
        assertThat(reads).containsExactly("fake-501.pdf", "fake-502.pdf");
    }

    @Test
    void shouldPlanTheClinicDay_notTheServerDay() throws Exception {
        LocalDate clinicDay = LocalDate.parse("2026-12-03");
        plan(clinicDay);
        clock.now.set(Instant.parse("2026-12-04T03:00:00Z")); // still 22:00 on the 3rd in Toronto
        service.step();
        verify(loader).load(eq(clinicDay), any());
    }

    @Test
    void shouldMovePassedAppointmentsToTheEnd() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "08:00"), job(502, "09:00"), job(503, "10:00"));
        at("2026-12-03T09:30");
        service.step();
        service.step();
        service.step();
        assertThat(reads).containsExactly("fake-503.pdf", "fake-501.pdf", "fake-502.pdf");
    }

    @Test
    void shouldPutTheJobBackAtTheEnd_whenAnInteractiveRequestCancelsIt() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundCallCancelledException())
                .thenReturn(DocumentSummaryTestFactory.of("FAKE overview"));
        assertThat(service.step()).isEqualTo(ScheduledSummaryService.RETRY_PAUSE);
        service.step();
        service.step();
        assertThat(reads).containsExactly("fake-501.pdf", "fake-502.pdf", "fake-501.pdf");
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.CANCELLED_FOR_INTERACTIVE)).isEqualTo(1);
        assertThat(counts.count(Outcome.DONE)).isEqualTo(2);
        assertThat(service.queued()).isZero();
    }

    @Test
    void shouldPutTheJobBackAtTheEnd_whenTheBackgroundLaneIsBusy() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundServerBusyException());
        assertThat(service.step()).isEqualTo(ScheduledSummaryService.RETRY_PAUSE);
        assertThat(service.queued()).isEqualTo(1);
        assertThat(service.counts().orElseThrow().count(Outcome.BUSY)).isEqualTo(1);
    }

    @Test
    void shouldPutTheJobBackAndRestLongerEachTime_whenTheAgentCannotBeReached() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundAgentUnavailableException(),
                new BackgroundAgentUnavailableException(), new BackgroundAgentUnavailableException())
                .thenReturn(DocumentSummaryTestFactory.of("FAKE overview"));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(60));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(120));
        // The agent answers again: no rest, and the next refusal starts from 30 seconds.
        assertThat(service.step()).isEqualTo(Duration.ZERO);
        assertThat(reads).containsExactly("fake-501.pdf", "fake-502.pdf", "fake-501.pdf", "fake-502.pdf");
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.UNAVAILABLE)).isEqualTo(3);
        assertThat(counts.count(Outcome.FAILED)).isZero();
        assertThat(counts.count(Outcome.DONE)).isEqualTo(1);
        assertThat(service.queued()).isEqualTo(1);
        assertThat(counts.line()).contains(" unavailable=3 ");
    }

    @Test
    void shouldPutTheJobBack_whenTheAgentCannotBeReachedForTheKey() throws Exception {
        // Agent 1's R1 on #6506: the key asks the agent which model it runs (Ollama: /api/show) before any summary call,
        // so an agent that is down fails there first. That is "later", not a failed document.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        org.mockito.Mockito.doThrow(new java.net.ConnectException("FAKE refused"))
                .doThrow(new java.net.SocketTimeoutException("Connect timed out"))
                .when(saved).currentKey(anyInt(), anyInt(), any());
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(60));
        verifyNoInteractions(summarizer);
        assertThat(reads).isEmpty();
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.UNAVAILABLE)).isEqualTo(2);
        assertThat(counts.count(Outcome.FAILED)).isZero();
        assertThat(service.queued()).isEqualTo(2); // both back at the end
    }

    @Test
    void shouldPutTheJobBackAndRest_whenTheAgentIsSlowOrErroringForTheKey() throws Exception {
        // Agent 3's MUST on #6506: a slow Ollama (still loading: a read timeout at /api/show) or one without the model
        // (404) or erroring (500) failed every job at once, final for the day, with no rest. The key asks only for the
        // model, so any failure there is the agent not ready, never this document.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"), job(503, "11:00"));
        at("2026-12-03T06:00");
        org.mockito.Mockito.doThrow(new java.net.SocketTimeoutException("Read timed out"))
                .doThrow(new IOException("FAKE Agent request rejected: 404"))
                .doThrow(new IOException("FAKE Agent request rejected: 500"))
                .when(saved).currentKey(anyInt(), anyInt(), any());
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(60));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(120));
        verifyNoInteractions(summarizer);
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.UNAVAILABLE)).isEqualTo(3);
        assertThat(counts.count(Outcome.FAILED)).isZero();
        assertThat(service.queued()).isEqualTo(3); // the day's list is kept
    }

    @Test
    void shouldRestLongerAfterEachFailedCall_untilASummaryIsMade() throws Exception {
        // Agent 3's MUST on #6506: a failed call is final for its document, but an agent that fails every call (say a
        // misconfigured pre-screen) must not burn the day's list in seconds.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"), job(503, "11:00"), job(504, "12:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new ClinicalSummaryGenerationException("FAKE refused"),
                new ClinicalSummaryGenerationException("FAKE refused"))
                .thenReturn(DocumentSummaryTestFactory.of("FAKE overview"))
                .thenThrow(new ClinicalSummaryGenerationException("FAKE refused"));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30));
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(60));
        assertThat(service.step()).isEqualTo(Duration.ZERO);           // a summary made
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30)); // the rest starts over
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.FAILED)).isEqualTo(3);
        assertThat(counts.count(Outcome.DONE)).isEqualTo(1);
        assertThat(service.queued()).isZero(); // failed jobs are not put back
    }

    @Test
    void shouldLeaveARecordOut_whenItWentIntoAMergeSincePlanning() throws Exception {
        // Agent 3's SHOULD on #6506: an opt-out made on the other record of a merge is not read here, so a merged
        // record gets no summary at all.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        when(candidates.inMerge(PATIENT)).thenReturn(true);
        assertThat(service.step()).isEqualTo(Duration.ZERO);
        verifyNoInteractions(summarizer);
        verify(saved, never()).currentKey(anyInt(), anyInt(), any());
        assertThat(reads).isEmpty();
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.MERGED)).isEqualTo(1);
        assertThat(counts.line()).contains(" merged=1 ");
    }

    @Test
    void shouldKeepTheLongerRest_afterAJobThatMadeNoModelCall() throws Exception {
        // Agent 1's N1 on #6506: only a summary made proves the agent is back; an already saved document does not.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(saved.currentOrigin(key(502))).thenReturn(Optional.of(Origin.SCHEDULED));
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundAgentUnavailableException(),
                new BackgroundAgentUnavailableException());
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(30)); // 501, put back
        assertThat(service.step()).isEqualTo(Duration.ZERO);          // 502, already saved: no model call
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(60)); // 501 again: the rest kept growing
    }

    @Test
    void shouldFailOneJob_afterItWasPutBackThreeTimesForAnUnreachableAgent() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundAgentUnavailableException());
        List<Duration> pauses = new ArrayList<>();
        for (int i = 0; i < 6; i++) pauses.add(service.step());
        // Three times back on the list, the fourth fails it (still a rest: the agent did not answer); then the day is
        // done and the worker idles.
        assertThat(pauses).containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(60), Duration.ofSeconds(120),
                Duration.ofSeconds(240), Duration.ofMinutes(1), Duration.ofMinutes(1));
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.UNAVAILABLE)).isEqualTo(ScheduledSummaryService.UNAVAILABLE_TRIES);
        assertThat(counts.count(Outcome.FAILED)).isEqualTo(1);
        assertThat(service.queued()).isZero();
    }

    @Test
    void shouldKeepTheDaysList_whenTheAgentIsDownAtTheStartOfTheDay() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"), job(503, "11:00"));
        at("2026-12-03T00:05");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundAgentUnavailableException());
        List<Duration> pauses = new ArrayList<>();
        for (int i = 0; i < 6; i++) pauses.add(service.step());
        // Before this, every planned document was failed within the first three steps, with no rest.
        assertThat(pauses).containsExactly(Duration.ofSeconds(30), Duration.ofSeconds(60), Duration.ofSeconds(120),
                Duration.ofSeconds(240), Duration.ofMinutes(5), Duration.ofMinutes(5));
        assertThat(service.queued()).isEqualTo(3);
        assertThat(service.counts().orElseThrow().count(Outcome.FAILED)).isZero();
    }

    @Test
    void shouldNotRetry_whenSavingIsRefused() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        // doReturn: re-stubbing with when() would call the earlier answer with null arguments.
        org.mockito.Mockito.doReturn(DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED))
                .when(saved).saveDraft(any(), anyInt(), any(), any(), any(), any());
        assertThat(service.step()).isEqualTo(Duration.ZERO);
        assertThat(service.queued()).isZero();
        assertThat(service.counts().orElseThrow().count(Outcome.REFUSED)).isEqualTo(1);
    }

    @Test
    void shouldNotRetryAFailedCall_andKeepGoing() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new ClinicalSummaryGenerationException("FAKE outage"))
                .thenReturn(DocumentSummaryTestFactory.of("FAKE overview"));
        service.step();
        service.step();
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.FAILED)).isEqualTo(1);
        assertThat(counts.count(Outcome.DONE)).isEqualTo(1);
        assertThat(service.queued()).isZero();
    }

    @Test
    void shouldSpendNoModelTime_whenOptedOutSincePlanningOrAlreadySaved() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(saved.summariesRefused(PATIENT)).thenReturn(true);
        service.step();
        when(saved.summariesRefused(PATIENT)).thenReturn(false);
        when(saved.currentOrigin(key(502))).thenReturn(Optional.of(Origin.SCHEDULED));
        service.step();
        verifyNoInteractions(summarizer);
        assertThat(reads).isEmpty();
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.OPTED_OUT)).isEqualTo(1);
        assertThat(counts.count(Outcome.EXISTING)).isEqualTo(1);
        verify(saved, never()).saveDraft(any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldSkipWithoutAModelCall_whenTheDocumentHasNoTextOrTooMuch() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        text = (f, t) -> "fake-501.pdf".equals(f)
                ? new ClinicalSummaryTextExtractor.Extract("", false, "FAKE no text layer")
                : new ClinicalSummaryTextExtractor.Extract(TEXT, false, "FAKE truncated");
        service.step();
        service.step();
        verifyNoInteractions(summarizer);
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.NO_TEXT)).isEqualTo(1);
        assertThat(counts.count(Outcome.OVER_LIMIT)).isEqualTo(1);
    }

    @Test
    void shouldRefuse_whenTheDocumentMovedToAnotherPatient() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        when(candidates.source(501)).thenReturn(Optional.of(new ScheduledSummaryCandidateDao.Source(PATIENT + 1, "x.pdf", "application/pdf")));
        service.step();
        assertThat(service.counts().orElseThrow().count(Outcome.REFUSED)).isEqualTo(1);
        verifyNoInteractions(summarizer);
    }

    @Test
    void shouldCountAJobWithNoKeyAsNotSavable_notAsARefusal() throws Exception {
        // Agent 1's nit on #6506: an agent that cannot name its model gives no key; S2 refused nothing.
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"));
        at("2026-12-03T06:00");
        org.mockito.Mockito.doReturn(Optional.empty()).when(saved).currentKey(anyInt(), anyInt(), any());
        assertThat(service.step()).isEqualTo(Duration.ZERO);
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.NOT_SAVABLE)).isEqualTo(1);
        assertThat(counts.count(Outcome.REFUSED)).isZero();
        assertThat(counts.line()).contains(" not-savable=1)");
        verifyNoInteractions(summarizer);
        assertThat(service.queued()).isZero();
    }

    @Test
    void shouldDropQueuedJobs_whenADocumentOrThePatientIsWithdrawn() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "09:00"), job(503, "09:00"),
                new Job(PATIENT + 1, 701, LocalTime.parse("09:30")));
        at("2026-12-03T06:00");
        when(saved.summariesRefused(anyInt())).thenReturn(false);
        service.step(); // plans the day and runs 501
        service.onWithdrawn(502, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED);
        assertThat(service.queued()).isEqualTo(2);
        service.onWithdrawn(null, PATIENT, SavedSummaryWithdrawalListener.Reason.PATIENT_OPTED_OUT);
        assertThat(service.queued()).isEqualTo(1);
        assertThat(service.counts().orElseThrow().count(Outcome.WITHDRAWN)).isEqualTo(2);
    }

    @Test
    void shouldNotMakeAWithdrawalWait_whileTheDayIsPlanned_andStillApplyIt() throws Exception {
        // Agent 1's nit on #6506: planning reads the database; a clinician's delete must not wait for it, and a
        // withdrawal that lands meanwhile must not be lost.
        LocalDate day = LocalDate.parse("2026-12-03");
        at("2026-12-03T06:00");
        boolean[] withdrawalFinished = new boolean[1];
        when(loader.load(eq(day), any())).thenAnswer(call -> {
            Thread clinician = new Thread(() -> service.onWithdrawn(502, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED));
            clinician.start();
            clinician.join(5000);
            withdrawalFinished[0] = !clinician.isAlive();
            return new DayList(day, List.of(job(501, "09:00"), job(502, "09:00"), job(503, "09:00")), java.util.Set.of(), 0, false, 0);
        });
        when(saved.summariesRefused(anyInt())).thenReturn(false);
        service.step(); // plans the day (the withdrawal lands during the plan) and runs 501
        assertThat(withdrawalFinished[0]).isTrue();
        var counts = service.counts().orElseThrow();
        assertThat(counts.planned()).isEqualTo(3);
        assertThat(counts.count(Outcome.WITHDRAWN)).isEqualTo(1);
        assertThat(service.queued()).isEqualTo(1); // 503 only: 501 ran, 502 was withdrawn
    }

    @Test
    void shouldDoNothing_whenAnyFlagIsOff() throws Exception {
        for (String flag : List.of(ScheduledSummaryService.ENABLED_PROPERTY, SavedDocumentSummaryService.ENABLED_PROPERTY,
                DocumentSummaryService.ENABLED_PROPERTY, ClinicalSummaryGenerationService.ENABLED_PROPERTY)) {
            properties.setProperty(flag, "false");
            assertThat(service.step()).isEqualTo(ScheduledSummaryService.IDLE);
            properties.setProperty(flag, "true");
        }
        verifyNoInteractions(loader, candidates, summarizer);
    }

    @Test
    void shouldPlanNothing_onAnInvalidZoneOrLimit() {
        properties.setProperty(ScheduledSummaryService.ZONE_PROPERTY, "Mars/Olympus");
        assertThatThrownBy(service::step).isInstanceOf(IllegalStateException.class);
        properties.setProperty(ScheduledSummaryService.ZONE_PROPERTY, "America/Toronto");
        properties.setProperty(ScheduledSummaryService.PER_DAY_PROPERTY, "0");
        assertThatThrownBy(service::step).isInstanceOf(IllegalStateException.class);
        properties.setProperty(ScheduledSummaryService.PER_DAY_PROPERTY, "many");
        assertThatThrownBy(service::step).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(loader);
    }

    @Test
    void shouldPassTheConfiguredLimits_toTheLoader() throws Exception {
        properties.setProperty(ScheduledSummaryService.PER_PATIENT_PROPERTY, "5");
        properties.setProperty(ScheduledSummaryService.PER_DAY_PROPERTY, "40");
        properties.setProperty(ScheduledSummaryService.LOOK_BACK_PROPERTY, "30");
        plan(LocalDate.parse("2026-12-03"));
        at("2026-12-03T06:00");
        service.step();
        verify(loader).load(LocalDate.parse("2026-12-03"), new ScheduledSummaryListLoader.Limits(5, 40, 30));
    }

    @Test
    void shouldRestUntilJustAfterMidnight_whenTheDayIsDone() throws Exception {
        plan(LocalDate.parse("2026-12-03"));
        at("2026-12-03T23:59:30");
        assertThat(service.step()).isEqualTo(Duration.ofSeconds(31));
        at("2026-12-03T12:00");
        assertThat(service.step()).isEqualTo(ScheduledSummaryService.IDLE);
    }

    @Test
    void shouldKeepTheJobsInOrder_forTheSameAppointment() throws Exception {
        plan(LocalDate.parse("2026-12-03"), job(501, "09:00"), job(502, "09:00"));
        at("2026-12-03T06:00");
        service.step();
        service.step();
        var order = inOrder(candidates);
        order.verify(candidates).source(501);
        order.verify(candidates).source(502);
        verify(saved, times(2)).saveDraft(any(), eq(PATIENT), eq(Origin.SCHEDULED), isNull(), any(), any());
        verify(saved, never()).findCurrent(any(), any());
        verify(saved, never()).saveDraft(any(), anyInt(), eq(Origin.INTERACTIVE), anyString(), any(), any());
    }

    // S4: what the labels may say, from the worker's memory of today only.

    @Test
    void shouldReportWaitingThenPrepared_forTodaysDocumentsOnly() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        service.step();
        assertThat(service.plannedDay()).contains(day);
        assertThat(service.documentPreparation(day, 501, PATIENT)).contains(ScheduledSummaryService.Preparation.PREPARED);
        assertThat(service.documentPreparation(day, 502, PATIENT)).contains(ScheduledSummaryService.Preparation.WAITING);
        assertThat(service.documentPreparation(day, 503, PATIENT)).isEmpty();
        assertThat(service.documentPreparation(day, 501, PATIENT + 1)).isEmpty();
        assertThat(service.documentPreparation(day.minusDays(1), 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day))
                .containsExactly(java.util.Map.entry(PATIENT, new ScheduledSummaryService.PatientPreparation(1, 1, false)));
        assertThat(service.patientPreparations(day.plusDays(1))).isEmpty();
    }

    @Test
    void shouldCountAnExistingSummaryAsPrepared_andASkippedOneAsNothing() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        when(saved.currentOrigin(key(501))).thenReturn(Optional.of(Origin.SCHEDULED));
        text = (f, t) -> new ClinicalSummaryTextExtractor.Extract("", false, "FAKE no text layer");
        service.step();
        service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).contains(ScheduledSummaryService.Preparation.PREPARED);
        assertThat(service.documentPreparation(day, 502, PATIENT)).isEmpty();
    }

    @Test
    void shouldShowNothing_whenThePlainRouteSavedDuringTheCall() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        at("2026-12-03T06:00");
        var plain = new SavedDocumentSummary("0f8fad5b-d9cb-469f-a165-70867728950e", key(501), PATIENT, Origin.INTERACTIVE,
                "999998", new DraftPayload("{\"overview\":\"FAKE\",\"points\":[]}"), Optional.empty(), null, null,
                TraceCounts.NONE, Instant.parse("2026-12-03T12:00:00Z"), 0);
        org.mockito.Mockito.doReturn(DocumentSummarySaveResult.existing(plain))
                .when(saved).saveDraft(any(), anyInt(), any(), any(), any(), any());
        service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day)).isEmpty();
    }

    @Test
    void shouldShowNothingAndSpendNoModelTime_whenTheSavedRowCameFromThePlainRoute() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        at("2026-12-03T06:00");
        when(saved.currentOrigin(key(501))).thenReturn(Optional.of(Origin.INTERACTIVE));
        service.step();
        verifyNoInteractions(summarizer);
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day)).isEmpty();
        var counts = service.counts().orElseThrow();
        assertThat(counts.count(Outcome.EXISTING_PLAIN)).isEqualTo(1);
        assertThat(counts.line()).contains(" existing=0 existing-plain=1 ");
    }

    @Test
    void shouldStayWaiting_whileACancelledJobIsBackInTheList() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundServerBusyException());
        service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).contains(ScheduledSummaryService.Preparation.WAITING);
    }

    @Test
    void shouldReportOptedOut_fromThePlanAndFromAWithdrawal() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        planWithOptOuts(day, java.util.Set.of(PATIENT + 1), job(501, "09:00"), job(502, "10:00"));
        at("2026-12-03T06:00");
        service.step();
        assertThat(service.patientPreparations(day)).containsEntry(PATIENT + 1,
                new ScheduledSummaryService.PatientPreparation(0, 0, true));
        assertThat(service.documentPreparation(day, 777, PATIENT + 1)).contains(ScheduledSummaryService.Preparation.OPTED_OUT);
        service.onWithdrawn(501, PATIENT, SavedSummaryWithdrawalListener.Reason.DOCUMENT_DELETED);
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        service.onWithdrawn(null, PATIENT, SavedSummaryWithdrawalListener.Reason.PATIENT_OPTED_OUT);
        assertThat(service.documentPreparation(day, 502, PATIENT)).contains(ScheduledSummaryService.Preparation.OPTED_OUT);
        assertThat(service.patientPreparations(day).get(PATIENT).optedOut()).isTrue();
    }

    @Test
    void shouldForgetTheDay_atTheClinicMidnight() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        plan(day.plusDays(1));
        at("2026-12-03T06:00");
        service.step();
        at("2026-12-04T00:05");
        service.step();
        assertThat(service.plannedDay()).contains(day.plusDays(1));
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day)).isEmpty();
        assertThat(service.patientPreparations(day.plusDays(1))).isEmpty();
    }

    @Test
    void shouldNeverPrintPatientsOrDocuments_inTheirTextForms() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        var list = new DayList(day, List.of(job(501, "09:00")), java.util.Set.of(PATIENT), 0, false, 0);
        assertThat(list.toString()).doesNotContain(Integer.toString(PATIENT)).doesNotContain("501");
        assertThat(list.optedOutPatients()).isEqualTo(1);
        assertThat(new ScheduledSummaryService.PatientPreparation(1, 2, true).toString()).doesNotContain("1").doesNotContain("2,");
    }

    // The labels stay right across the rests the worker takes.

    @Test
    void shouldNotCallAFailedDocumentWaiting_whileTheWorkerRests() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new ClinicalSummaryGenerationException("FAKE refused"));
        service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day)).isEmpty();
    }

    @Test
    void shouldCountAPutBackJobOnce_andDropItAfterItsLastTry() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        plan(day, job(501, "09:00"));
        at("2026-12-03T06:00");
        when(summarizer.summarize(TEXT)).thenThrow(new BackgroundAgentUnavailableException());
        service.step();
        assertThat(service.patientPreparations(day))
                .containsExactly(java.util.Map.entry(PATIENT, new ScheduledSummaryService.PatientPreparation(0, 1, false)));
        for (int tries = 0; tries < ScheduledSummaryService.UNAVAILABLE_TRIES; tries++) service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).isEmpty();
        assertThat(service.patientPreparations(day)).isEmpty();
    }

    @Test
    void shouldReportOptedOut_whenTheOptOutArrivedWhileTheDayWasPlanned() throws Exception {
        LocalDate day = LocalDate.parse("2026-12-03");
        at("2026-12-03T06:00");
        when(loader.load(eq(day), any())).thenAnswer(call -> {
            service.onWithdrawn(null, PATIENT, SavedSummaryWithdrawalListener.Reason.PATIENT_OPTED_OUT);
            return new DayList(day, List.of(job(501, "09:00")), java.util.Set.of(), 0, false, 0);
        });
        service.step();
        assertThat(service.documentPreparation(day, 501, PATIENT)).contains(ScheduledSummaryService.Preparation.OPTED_OUT);
    }

    /** A clock the test moves. */
    private static final class MutableClock extends Clock {
        final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-03T11:00:00Z"));

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) {
            MutableClock outer = this;
            return new Clock() {
                @Override public ZoneId getZone() { return zone; }
                @Override public Clock withZone(ZoneId other) { return outer.withZone(other); }
                @Override public Instant instant() { return outer.instant(); }
            };
        }
        @Override public Instant instant() { return now.get(); }
    }
}
