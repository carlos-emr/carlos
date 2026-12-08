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

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Builds one day's list of documents to summarise in the background (design v3 §1 and §3): the patients booked that
 * day, earliest appointment first, and for each the documents received since their last visit, or in the look-back
 * window when that is shorter, newest first. An opted-out patient gets no job at all, and nor does a record in a current
 * merge ({@link ScheduledSummaryCandidateDao#inMerge}): an opt-out made on the other record of the merge would not be
 * seen here, so such a record is left out until a merged group's opt-out is read as one.
 *
 * <p>The caps keep a backlog (a week of faxes for one patient, say) from taking the whole day: at most
 * {@link Limits#perPatient()} documents per patient (the newest) and {@link Limits#perDay()} in all. A patient booked
 * on two days is planned on both; a document already summarised for its present bytes costs no model time the second
 * time ({@link SavedDocumentSummaryService#currentOrigin}).
 *
 * @since 2026-12-03
 */
@Component
public class ScheduledSummaryListLoader {
    private final ScheduledSummaryCandidateDao candidates;
    private final SavedDocumentSummaryService saved;

    public ScheduledSummaryListLoader(ScheduledSummaryCandidateDao candidates, SavedDocumentSummaryService saved) {
        this.candidates = Objects.requireNonNull(candidates);
        this.saved = Objects.requireNonNull(saved);
    }

    /** One document to summarise, for one booked patient; ordered by that patient's earliest appointment. */
    public record Job(int demographicNo, int documentNo, LocalTime appointment) {
        public Job {
            Objects.requireNonNull(appointment, "appointment");
        }

        @Override public String toString() { return "ScheduledSummaryJob[REDACTED]"; }
    }

    /** The configurable caps and look-back (defaults 15, 800 and 90 days). */
    public record Limits(int perPatient, int perDay, int lookBackDays) {
        public static final Limits DEFAULT = new Limits(15, 800, 90);

        public Limits {
            if (perPatient <= 0 || perDay <= 0 || lookBackDays <= 0) {
                throw new IllegalArgumentException("background summary limits must be positive");
            }
        }
    }

    /**
     * A day's plan.
     *
     * @param optedOut booked patients left out for their opt-out (kept in memory for the day only, never logged)
     * @param cappedPatients booked patients with more documents than {@link Limits#perPatient()}
     * @param dayCapReached whether {@link Limits#perDay()} left booked documents out
     * @param mergedPatients booked patients left out because their record is in a current merge
     */
    public record DayList(LocalDate day, List<Job> jobs, Set<Integer> optedOut, int cappedPatients, boolean dayCapReached,
            int mergedPatients) {
        public DayList {
            jobs = List.copyOf(jobs);
            optedOut = Set.copyOf(optedOut);
        }

        /** @return how many booked patients were left out for their opt-out */
        public int optedOutPatients() { return optedOut.size(); }

        @Override public String toString() { return "ScheduledSummaryDayList[" + day + ", REDACTED]"; }
    }

    /** Plans {@code day}; reads the schedule, the opt-outs and the documents as they are now. */
    public DayList load(LocalDate day, Limits limits) {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(limits, "limits");
        List<Job> jobs = new ArrayList<>();
        Set<Integer> optedOut = new HashSet<>();
        int merged = 0;
        int capped = 0;
        boolean dayCap = false;
        for (var booking : candidates.bookingsOn(day)) {
            int patient = booking.demographicNo();
            if (saved.summariesRefused(patient)) {
                optedOut.add(patient);
                continue;
            }
            if (candidates.inMerge(patient)) {
                merged++;
                continue;
            }
            List<Integer> documents = candidates.documentsSince(patient, since(patient, day, limits), limits.perPatient() + 1);
            if (documents.isEmpty()) continue;
            // The day cap is reached only when it leaves a document out: a full list followed by bookings with
            // nothing to summarise is not capped (agent 1's nit on #6506).
            if (jobs.size() >= limits.perDay()) {
                dayCap = true;
                break;
            }
            if (documents.size() > limits.perPatient()) {
                capped++;
                documents = documents.subList(0, limits.perPatient());
            }
            for (int document : documents) {
                if (jobs.size() >= limits.perDay()) {
                    dayCap = true;
                    break;
                }
                jobs.add(new Job(patient, document, booking.firstStart()));
            }
            if (dayCap) break;
        }
        return new DayList(day, jobs, optedOut, capped, dayCap, merged);
    }

    /** The later of the patient's last visit before the day and the start of the look-back window. */
    private LocalDate since(int patient, LocalDate day, Limits limits) {
        LocalDate window = day.minusDays(limits.lookBackDays());
        return candidates.lastVisitBefore(patient, day).filter(visit -> visit.isAfter(window)).orElse(window);
    }
}
