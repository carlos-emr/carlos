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

import io.github.carlos_emr.carlos.clinical.summary.ScheduledSummaryService.Preparation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * What the document view and the day schedule may say about background summaries (S4). Labels only: states and
 * counts, never summary text.
 *
 * <ul>
 *   <li>Nothing at all unless background summaries are on ({@link ScheduledSummaryService#enabled()}).</li>
 *   <li>"Prepared" only when the reviewed route is on and the viewer holds its rights ({@code _edoc} read and
 *       {@code _eChart} write): a prepared summary opens only there, never on the plain Summarize route.</li>
 *   <li>The day schedule (seen by reception too) shows markers only to such a viewer, and never the opt-out state.</li>
 * </ul>
 * The states come from the worker's memory of today (no query per schedule row); the opt-out is read live for the one
 * document view. A failure reads as "no label": the pages around these labels must never break for them.
 *
 * @since 2026-12-03
 */
@Component
public class ScheduledSummaryStatusResolver {
    private static final Logger LOG = LogManager.getLogger(ScheduledSummaryStatusResolver.class);

    /** The label beside a document's Summarize button. */
    public enum DocumentLabel {
        PREPARED("documentSummary.scheduled.prepared", true),
        WAITING("documentSummary.scheduled.waiting", false),
        OPTED_OUT("documentSummary.optedOut", false);

        private final String messageKey;
        private final boolean reviewLink;

        DocumentLabel(String messageKey, boolean reviewLink) {
            this.messageKey = messageKey;
            this.reviewLink = reviewLink;
        }

        /** @return the message bundle key of the label's text */
        public String messageKey() { return messageKey; }

        /** @return whether the label carries the "Open for review" link (to the reviewed route's GET view) */
        public boolean reviewLink() { return reviewLink; }
    }

    /** The marker beside a patient on the day schedule: counts of today's prepared and waiting documents. */
    public record ScheduleMarker(int prepared, int waiting) {
        public static final String MESSAGE_KEY = "documentSummary.scheduled.scheduleMarker";
        public static final String TITLE_KEY = "documentSummary.scheduled.scheduleMarkerTitle";

        @Override public String toString() { return "ScheduleMarker[REDACTED]"; }
    }

    private final ScheduledSummaryService worker;
    private final SavedDocumentSummaryService saved;
    private final SecurityInfoManager security;
    private final BooleanSupplier reviewRouteEnabled;

    @Autowired
    public ScheduledSummaryStatusResolver(ScheduledSummaryService worker, SavedDocumentSummaryService saved,
            SecurityInfoManager security) {
        this(worker, saved, security, DocumentSummaryReviewContext::enabled);
    }

    ScheduledSummaryStatusResolver(ScheduledSummaryService worker, SavedDocumentSummaryService saved,
            SecurityInfoManager security, BooleanSupplier reviewRouteEnabled) {
        this.worker = worker;
        this.saved = saved;
        this.security = security;
        this.reviewRouteEnabled = reviewRouteEnabled;
    }

    /**
     * The label for one document the viewer is already looking at.
     *
     * @param documentNo the document shown
     * @param demographicNo the patient the document belongs to; zero or less (an unfiled document) gives no label
     * @return empty when background summaries are off, the document is not in today's list, or the label would promise
     *     something the viewer cannot open
     */
    public Optional<DocumentLabel> forDocument(LoggedInInfo viewer, int documentNo, int demographicNo) {
        try {
            if (viewer == null || demographicNo <= 0 || !worker.enabled()) return Optional.empty();
            // Live, not the worker's memory: a patient who opted out a minute ago is "off" at once.
            if (saved.summariesRefused(demographicNo)) return Optional.of(DocumentLabel.OPTED_OUT);
            var day = worker.plannedDay();
            if (day.isEmpty()) return Optional.empty();
            var state = worker.documentPreparation(day.get(), documentNo, demographicNo);
            // The live read above said "not opted out": a remembered opt-out is stale (opted back in), so no label.
            if (state.isEmpty() || state.get() == Preparation.OPTED_OUT) return Optional.empty();
            if (state.get() == Preparation.WAITING) return Optional.of(DocumentLabel.WAITING);
            return mayReview(viewer, demographicNo) ? Optional.of(DocumentLabel.PREPARED) : Optional.empty();
        } catch (RuntimeException failed) {
            LOG.warn("No background summary label for a document ({})", failed.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /**
     * The markers for one page of the day schedule, by patient. One call per page.
     *
     * @param scheduleDay the day the page shows; any other day than the worker's planned one gives no markers
     * @return patients with at least one prepared or waiting document today; never an opted-out patient
     */
    public Map<Integer, ScheduleMarker> forSchedule(LoggedInInfo viewer, LocalDate scheduleDay) {
        try {
            if (viewer == null || scheduleDay == null || !worker.enabled() || !mayReview(viewer, null)) return Map.of();
            Map<Integer, ScheduleMarker> markers = new HashMap<>();
            worker.patientPreparations(scheduleDay).forEach((patient, state) -> {
                if (!state.optedOut() && state.prepared() + state.waiting() > 0) {
                    markers.put(patient, new ScheduleMarker(state.prepared(), state.waiting()));
                }
            });
            return Map.copyOf(markers);
        } catch (RuntimeException failed) {
            LOG.warn("No background summary markers for the schedule ({})", failed.getClass().getSimpleName());
            return Map.of();
        }
    }

    /** @return the clinic day the worker has planned, the only day any label answers for (empty when off or unplanned) */
    public Optional<LocalDate> plannedDay() {
        try {
            return worker.enabled() ? worker.plannedDay() : Optional.empty();
        } catch (RuntimeException failed) {
            return Optional.empty();
        }
    }

    /** The reviewed route is on and the viewer holds its rights: for one patient, or in general when null. */
    private boolean mayReview(LoggedInInfo viewer, Integer demographicNo) {
        if (!reviewRouteEnabled.getAsBoolean()) return false;
        // Two overloads: the general check takes a null String, the patient check an int (never unbox a null).
        if (demographicNo == null) {
            return security.hasPrivilege(viewer, "_edoc", "r", (String) null)
                    && security.hasPrivilege(viewer, "_eChart", "w", (String) null);
        }
        int patient = demographicNo;
        return security.hasPrivilege(viewer, "_edoc", "r", patient)
                && security.hasPrivilege(viewer, "_eChart", "w", patient);
    }
}
