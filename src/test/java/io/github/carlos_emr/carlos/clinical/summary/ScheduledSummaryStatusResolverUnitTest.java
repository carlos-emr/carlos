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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryService.PatientPreparation;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryService.Preparation;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryStatusResolver.DocumentLabel;
import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryStatusResolver.ScheduleMarker;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The background summary labels (S4): nothing when off, "prepared" only for a viewer who can open it on the reviewed
 * route, the opt-out read live for the document view and never shown on the day schedule. Every patient is FAKE.
 *
 * @since 2026-12-03
 */
@Tag("unit")
class ScheduledSummaryStatusResolverUnitTest {
    private static final LocalDate DAY = LocalDate.parse("2026-12-03");
    private static final int PATIENT = 990101;
    private static final int DOCUMENT = 501;

    private final ScheduledSummaryService worker = mock(ScheduledSummaryService.class);
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo viewer = mock(LoggedInInfo.class);
    private final AtomicBoolean reviewRoute = new AtomicBoolean(true);
    private ScheduledSummaryStatusResolver resolver;

    @BeforeEach
    void setUp() {
        when(worker.enabled()).thenReturn(true);
        when(worker.plannedDay()).thenReturn(Optional.of(DAY));
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), anyInt())).thenReturn(true);
        when(security.hasPrivilege(eq(viewer), anyString(), anyString(), (String) eq(null))).thenReturn(true);
        resolver = new ScheduledSummaryStatusResolver(worker, saved, security, reviewRoute::get);
    }

    private void state(Preparation preparation) {
        when(worker.documentPreparation(DAY, DOCUMENT, PATIENT)).thenReturn(Optional.ofNullable(preparation));
    }

    @Test
    void shouldShowNothingAndReadNothing_whenBackgroundSummariesAreOff() {
        when(worker.enabled()).thenReturn(false);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
        assertThat(resolver.forSchedule(viewer, DAY)).isEmpty();
        assertThat(resolver.plannedDay()).isEmpty();
        verifyNoInteractions(saved, security);
    }

    @Test
    void shouldShowPrepared_toAViewerWhoCanOpenItOnTheReviewedRoute() {
        state(Preparation.PREPARED);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).contains(DocumentLabel.PREPARED);
        assertThat(DocumentLabel.PREPARED.reviewLink()).isTrue();
        verify(security).hasPrivilege(viewer, "_edoc", "r", PATIENT);
        verify(security).hasPrivilege(viewer, "_eChart", "w", PATIENT);
    }

    @Test
    void shouldHidePrepared_whenTheReviewedRouteIsOffOrTheViewerCannotWriteTheChart() {
        state(Preparation.PREPARED);
        reviewRoute.set(false);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
        reviewRoute.set(true);
        when(security.hasPrivilege(viewer, "_eChart", "w", PATIENT)).thenReturn(false);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
    }

    @Test
    void shouldShowWaiting_withoutAReviewLink() {
        state(Preparation.WAITING);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).contains(DocumentLabel.WAITING);
        assertThat(DocumentLabel.WAITING.reviewLink()).isFalse();
    }

    @Test
    void shouldReadTheOptOutLive_forTheDocumentView() {
        state(Preparation.PREPARED);
        when(saved.summariesRefused(PATIENT)).thenReturn(true);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).contains(DocumentLabel.OPTED_OUT);
        assertThat(DocumentLabel.OPTED_OUT.messageKey()).isEqualTo("documentSummary.optedOut");
        // Opted back in since the worker remembered it: no label rather than a stale "off".
        when(saved.summariesRefused(PATIENT)).thenReturn(false);
        state(Preparation.OPTED_OUT);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
    }

    @Test
    void shouldShowNothing_forAnUnfiledDocumentOrNoViewerOrADocumentNotInToday() {
        state(null);
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
        assertThat(resolver.forDocument(viewer, DOCUMENT, 0)).isEmpty();
        assertThat(resolver.forDocument(null, DOCUMENT, PATIENT)).isEmpty();
        verify(saved, never()).summariesRefused(0);
    }

    @Test
    void shouldShowNothing_whenTheWorkerFails() {
        when(worker.documentPreparation(any(), anyInt(), anyInt())).thenThrow(new IllegalStateException("FAKE"));
        when(worker.patientPreparations(any())).thenThrow(new IllegalStateException("FAKE"));
        assertThat(resolver.forDocument(viewer, DOCUMENT, PATIENT)).isEmpty();
        assertThat(resolver.forSchedule(viewer, DAY)).isEmpty();
    }

    @Test
    void shouldMarkTheSchedule_withCountsOnlyAndNeverTheOptOut() {
        when(worker.patientPreparations(DAY)).thenReturn(Map.of(
                PATIENT, new PatientPreparation(2, 1, false),
                PATIENT + 1, new PatientPreparation(0, 0, true),
                PATIENT + 2, new PatientPreparation(1, 0, true),
                PATIENT + 3, new PatientPreparation(0, 0, false)));
        assertThat(resolver.forSchedule(viewer, DAY)).containsExactly(Map.entry(PATIENT, new ScheduleMarker(2, 1)));
    }

    @Test
    void shouldShowNoScheduleMarkers_toReceptionOrWithTheReviewedRouteOff() {
        when(security.hasPrivilege(viewer, "_eChart", "w", (String) null)).thenReturn(false);
        assertThat(resolver.forSchedule(viewer, DAY)).isEmpty();
        verify(worker, never()).patientPreparations(any());
        when(security.hasPrivilege(viewer, "_eChart", "w", (String) null)).thenReturn(true);
        reviewRoute.set(false);
        assertThat(resolver.forSchedule(viewer, DAY)).isEmpty();
        verify(worker, never()).patientPreparations(any());
    }

    @Test
    void shouldNeverPrintCounts_inAMarkersTextForm() {
        assertThat(new ScheduleMarker(7, 9).toString()).doesNotContain("7").doesNotContain("9");
    }
}
