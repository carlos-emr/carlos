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

import io.github.carlos_emr.CarlosProperties;
import java.io.IOException;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Service;

/**
 * Summarises the documents of each day's booked patients in the background, all day (S3, design v3 §1).
 *
 * <p>At midnight in the clinic's time zone it drops what is left of the day before (counted as {@code not-done}) and
 * plans the new day ({@link ScheduledSummaryListLoader}). It then works through the list one document at a time,
 * earliest appointment first; a job whose appointment has already passed moves to the end. Each summary is saved
 * through S2 as {@link Origin#SCHEDULED} with no requesting provider, and is never shown on the plain Document Manager
 * page (only a reviewed route may present it).
 *
 * <p>Each model call runs in the {@link SummaryLaneGate.Lane#BACKGROUND} lane: an interactive request cancels it
 * ({@link BackgroundCallCancelledException}) and a busy gate refuses it ({@link BackgroundServerBusyException}). Either
 * puts the job back at the end of the list, to be redone from its start. So does an agent that cannot be reached
 * ({@link BackgroundAgentUnavailableException}: refused, reset or a connect timeout for the summary; any I/O failure for
 * the key, which asks the agent only its model), with a rest that doubles from 30 seconds to 5 minutes until a summary is
 * made; a read timeout of the summary call is a failure, since the agent was reached and worked on this document. One
 * job is put back at most {@link #UNAVAILABLE_TRIES} times for that, then it fails. Any other outcome is final for the
 * day: a document with no text or too much text, an opted-out patient, a record in a merge, a save S2 refused
 * ({@code REFUSED_*}, no retry), a document with no key because the agent cannot name its model ({@code not-savable},
 * no model call), or a failed call. A failed call rests the worker as an unreachable agent does, so an agent that fails
 * every call cannot burn the day's list in seconds.
 *
 * <p>A patient record in a current merge is left out, on either side of it: a merged group's opt-out is not read as
 * one yet, so an opt-out made on the other record would be missed.
 *
 * <p>Off unless {@link #ENABLED_PROPERTY} is {@code true}, together with saved summaries and both summary features.
 * A patient whose summaries are withdrawn (document deleted or moved, opt-out) loses their queued jobs at once
 * ({@link SavedSummaryWithdrawalListener}). Logs carry counts and the date only, never a patient, document or text.
 *
 * <p>Not built yet (design v3): skipping a chart a provider opened in the last 15 minutes (no source for that yet),
 * and the admin page that shows each day's counts (S4).
 *
 * @since 2026-12-03
 */
@Service
public class ScheduledSummaryService implements SmartLifecycle, SavedSummaryWithdrawalListener {
    private static final Logger LOG = LogManager.getLogger(ScheduledSummaryService.class);
    /** Off unless {@code true}. Also needs {@link SavedDocumentSummaryService#ENABLED_PROPERTY} and both summary flags. */
    public static final String ENABLED_PROPERTY = "clinical_summary.scheduled.enabled";
    /** The clinic's time zone (an IANA id such as {@code America/Toronto}); the server's when unset. */
    public static final String ZONE_PROPERTY = "clinical_summary.scheduled.zone";
    public static final String PER_PATIENT_PROPERTY = "clinical_summary.scheduled.max_per_patient";
    public static final String PER_DAY_PROPERTY = "clinical_summary.scheduled.max_per_day";
    public static final String LOOK_BACK_PROPERTY = "clinical_summary.scheduled.look_back_days";
    /** How long the worker rests with nothing to do (it still wakes for midnight). */
    static final Duration IDLE = Duration.ofMinutes(1);
    /** How long the worker rests after a cancelled or refused-busy call, so a busy server is not asked at once again. */
    static final Duration RETRY_PAUSE = Duration.ofSeconds(30);
    /** The longest rest while the agent cannot be reached: the pause starts at {@link #RETRY_PAUSE} and doubles to this. */
    static final Duration MAX_UNAVAILABLE_PAUSE = Duration.ofMinutes(5);
    /**
     * How many times one job is put back because the agent could not be reached. The next time it counts as failed, so a
     * document whose own call always times out cannot hold the list all day.
     */
    static final int UNAVAILABLE_TRIES = 3;

    /** What happened to one job. */
    public enum Outcome {
        /** A new summary was saved. */
        DONE,
        /** A background summary of the present bytes was already saved; no model call. */
        EXISTING,
        /**
         * The saved summary of the present bytes was made by the plain Summarize button. The reviewed route opens only
         * background summaries, so this one is not counted as prepared.
         */
        EXISTING_PLAIN,
        NO_TEXT,
        OVER_LIMIT,
        OPTED_OUT,
        /** The patient's record went into a merge since the day was planned; never retried. */
        MERGED,
        /** The document is gone, changed owner or bytes, or S2 refused the save; never retried. */
        REFUSED,
        /**
         * No key could be made, so nothing could be saved: the agent cannot name the model it runs (or, rarely, the
         * document went in the moment since it was read). No model call; never retried. Not a refusal by S2.
         */
        NOT_SAVABLE,
        /** An interactive request cancelled the call; the job goes back to the end. */
        CANCELLED_FOR_INTERACTIVE,
        /** The background lane was busy; the job goes back to the end. */
        BUSY,
        /**
         * The agent could not be reached (refused, reset or a connect timeout), or could not name its model for the key
         * (any I/O failure: slow, erroring or without the model); the job goes back to the end and the worker rests longer
         * each time, until a summary is made. A job put back {@link #UNAVAILABLE_TRIES} times then fails.
         */
        UNAVAILABLE,
        /** The model call or the file read failed; not retried today, and the worker rests as for {@link #UNAVAILABLE}. */
        FAILED,
        /** Removed from the list by a withdrawal before it ran. */
        WITHDRAWN
    }

    /** Reads a stored document's text, as {@link ClinicalSummaryTextExtractor#document(String, String)}. */
    @FunctionalInterface
    interface TextSource {
        ClinicalSummaryTextExtractor.Extract read(String filename, String contentType) throws IOException;
    }

    /** One day's counts; no patient, document or text. */
    public static final class DayCounts {
        private final LocalDate day;
        private final int planned;
        private final int optedOutPatients;
        private final int mergedPatients;
        private final int cappedPatients;
        private final boolean dayCapReached;
        private final Map<Outcome, Integer> outcomes = new EnumMap<>(Outcome.class);
        private int notDone;

        DayCounts(ScheduledSummaryListLoader.DayList list) {
            day = list.day();
            planned = list.jobs().size();
            optedOutPatients = list.optedOutPatients();
            mergedPatients = list.mergedPatients();
            cappedPatients = list.cappedPatients();
            dayCapReached = list.dayCapReached();
        }

        synchronized void add(Outcome outcome) {
            outcomes.merge(outcome, 1, Integer::sum);
        }

        public LocalDate day() { return day; }
        public int planned() { return planned; }
        public synchronized int count(Outcome outcome) { return outcomes.getOrDefault(outcome, 0); }
        public synchronized int notDone() { return notDone; }
        public int optedOutPatients() { return optedOutPatients; }
        public int mergedPatients() { return mergedPatients; }
        public int cappedPatients() { return cappedPatients; }
        public boolean dayCapReached() { return dayCapReached; }

        /** The log line: the date and counts only. */
        public synchronized String line() {
            return "Background document summaries " + day + ": planned=" + planned + " done=" + count(Outcome.DONE)
                    + " existing=" + count(Outcome.EXISTING) + " existing-plain=" + count(Outcome.EXISTING_PLAIN) + " skipped(no-text=" + count(Outcome.NO_TEXT)
                    + " over-limit=" + count(Outcome.OVER_LIMIT) + " opt-out=" + count(Outcome.OPTED_OUT)
                    + " merged=" + count(Outcome.MERGED) + " refused=" + count(Outcome.REFUSED) + " not-savable=" + count(Outcome.NOT_SAVABLE)
                    + ") cancelled-for-interactive="
                    + count(Outcome.CANCELLED_FOR_INTERACTIVE) + " busy=" + count(Outcome.BUSY)
                    + " unavailable=" + count(Outcome.UNAVAILABLE) + " failed="
                    + count(Outcome.FAILED) + " withdrawn=" + count(Outcome.WITHDRAWN) + " not-done=" + notDone
                    + " opted-out-patients=" + optedOutPatients + " merged-patients=" + mergedPatients
                    + " capped-patients=" + cappedPatients
                    + " day-cap=" + dayCapReached;
        }
    }

    private final ScheduledSummaryListLoader loader;
    private final ScheduledSummaryCandidateDao candidates;
    private final SavedDocumentSummaryService saved;
    private final Supplier<DocumentSummaryService> summarizers;
    private final TextSource text;
    private final Supplier<Properties> settings;
    private final Clock clock;

    private final Deque<ScheduledSummaryListLoader.Job> queue = new ArrayDeque<>();
    /** Today's finished documents and their outcome, for the clinician labels (S4). Cleared at the roll; never logged. */
    private final Map<Integer, Finished> finished = new HashMap<>();
    /** Today's booked patients who opted out, at planning or since. Cleared at the roll; never logged. */
    private final Set<Integer> optedOut = new HashSet<>();
    /** The job being worked on outside the lock, if any: still "waiting" to a clinician. */
    private ScheduledSummaryListLoader.Job inFlight;
    private LocalDate day;
    private DayCounts counts;
    private DocumentSummaryService summarizer;
    /** How often each of today's jobs was put back because the agent could not be reached. */
    private final Map<ScheduledSummaryListLoader.Job, Integer> unavailableTries = new HashMap<>();
    /** The rest after the next unreachable or failed call; back to {@link #RETRY_PAUSE} once a summary is made. */
    private Duration unavailablePause = RETRY_PAUSE;
    /**
     * Withdrawals that arrived while a new day was being planned (outside the lock), applied when the list is put in
     * place; {@code null} when no day is being planned.
     */
    private List<Withdrawal> withdrawnWhilePlanning;
    private volatile boolean running;

    private record Withdrawal(Integer documentNoOrNull, int demographicNo, boolean optOut) {
        boolean covers(ScheduledSummaryListLoader.Job job) {
            return job.demographicNo() == demographicNo && (documentNoOrNull == null || job.documentNo() == documentNoOrNull);
        }
    }
    private volatile Thread worker;

    public ScheduledSummaryService(ScheduledSummaryListLoader loader, ScheduledSummaryCandidateDao candidates,
            SavedDocumentSummaryService saved) {
        this(loader, candidates, saved,
                // The no-argument constructor: the configured agent with the pre-screen requirement, as every
                // production caller builds it (the prescreen guard tests check that).
                () -> new DocumentSummaryService(),
                ClinicalSummaryTextExtractor::document, CarlosProperties::getInstance, Clock.systemUTC());
    }

    ScheduledSummaryService(ScheduledSummaryListLoader loader, ScheduledSummaryCandidateDao candidates,
            SavedDocumentSummaryService saved, Supplier<DocumentSummaryService> summarizers, TextSource text,
            Supplier<Properties> settings, Clock clock) {
        this.loader = Objects.requireNonNull(loader);
        this.candidates = Objects.requireNonNull(candidates);
        this.saved = Objects.requireNonNull(saved);
        this.summarizers = Objects.requireNonNull(summarizers);
        this.text = Objects.requireNonNull(text);
        this.settings = Objects.requireNonNull(settings);
        this.clock = Objects.requireNonNull(clock);
    }

    /** Whether background summaries are switched on, with everything they need. */
    boolean enabled() {
        Properties properties = settings.get();
        return "true".equals(properties.getProperty(ENABLED_PROPERTY, "false"))
                && "true".equals(properties.getProperty(SavedDocumentSummaryService.ENABLED_PROPERTY, "false"))
                && "true".equals(properties.getProperty(DocumentSummaryService.ENABLED_PROPERTY, "false"))
                && "true".equals(properties.getProperty(ClinicalSummaryGenerationService.ENABLED_PROPERTY, "false"));
    }

    /** @throws IllegalStateException when the zone is not a valid id: nothing is planned on a guessed calendar */
    ZoneId zone() {
        String value = settings.get().getProperty(ZONE_PROPERTY, "").trim();
        if (value.isEmpty()) return ZoneId.systemDefault();
        try {
            return ZoneId.of(value);
        } catch (DateTimeException invalid) {
            throw new IllegalStateException(ZONE_PROPERTY + " is not a time zone id", invalid);
        }
    }

    /** @throws IllegalStateException when a cap or the look-back is not a positive whole number */
    ScheduledSummaryListLoader.Limits limits() {
        var defaults = ScheduledSummaryListLoader.Limits.DEFAULT;
        try {
            return new ScheduledSummaryListLoader.Limits(positive(PER_PATIENT_PROPERTY, defaults.perPatient()),
                    positive(PER_DAY_PROPERTY, defaults.perDay()), positive(LOOK_BACK_PROPERTY, defaults.lookBackDays()));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("background summary limits must be positive whole numbers", invalid);
        }
    }

    private int positive(String property, int fallback) {
        String value = settings.get().getProperty(property, "").trim();
        return value.isEmpty() ? fallback : Integer.parseInt(value);
    }

    /**
     * Does one unit of work: rolls over to a new day when the clinic's date changed, then runs the next job.
     *
     * @return how long to rest before the next step
     */
    Duration step() {
        if (!enabled()) return IDLE;
        ScheduledSummaryListLoader.Job job;
        DayCounts current;
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(zone()));
        rollOver(now.toLocalDate());
        synchronized (this) {
            job = next(now.toLocalTime());
            current = counts;
            inFlight = job;
        }
        if (job == null) return untilMidnightOrIdle(now);
        Outcome outcome = run(job);
        if (outcome == Outcome.UNAVAILABLE) {
            synchronized (this) {
                if (inFlight == job) inFlight = null;
                if (counts != current) {
                    current.add(outcome);
                    return Duration.ZERO; // the day rolled over during the call; its list is gone
                }
                if (unavailableTries.merge(job, 1, Integer::sum) > UNAVAILABLE_TRIES) {
                    current.add(Outcome.FAILED);
                    finished.put(job.documentNo(), new Finished(job.demographicNo(), Outcome.FAILED));
                } else {
                    current.add(outcome);
                    queue.addLast(job);
                }
                // Either way the agent did not answer: rest before the next call, longer each time.
                return growingPause();
            }
        }
        if (outcome == Outcome.DONE) {
            // Only a summary made proves the agent is back (agent 1's N1 on #6506): outcomes that make no model call
            // (already saved, no text, opted out ...) say nothing about it, so they leave the rest as it is.
            synchronized (this) { unavailablePause = RETRY_PAUSE; }
        }
        current.add(outcome);
        boolean retry = outcome == Outcome.CANCELLED_FOR_INTERACTIVE || outcome == Outcome.BUSY;
        synchronized (this) {
            if (inFlight == job) inFlight = null;
            // Only into the day it came from: after midnight the new day plans afresh.
            if (counts == current) {
                if (retry) queue.addLast(job);
                else finished.put(job.documentNo(), new Finished(job.demographicNo(), outcome));
                if (outcome == Outcome.OPTED_OUT) optedOut.add(job.demographicNo());
            }
        }
        if (outcome == Outcome.FAILED) {
            // A failed call is final for its document, but the next one may fail the same way (an agent refusing
            // every call, a misconfigured pre-screen): rest as for an unreachable agent, longer each time until a
            // summary is made, so a bad agent cannot burn the day's list in seconds (agent 3's MUST on #6506).
            // A failure that is the document's own (an unreadable file) rests too: telling the two apart would mean
            // trusting the failure's type, and a run of bad files costing a few minutes each is the cheaper mistake.
            return growingPause();
        }
        return retry ? RETRY_PAUSE : Duration.ZERO;
    }

    /** The rest after an unreachable agent or a failed call; doubles each time, up to the ceiling, until a summary. */
    private synchronized Duration growingPause() {
        Duration pause = unavailablePause;
        Duration doubled = unavailablePause.multipliedBy(2);
        unavailablePause = doubled.compareTo(MAX_UNAVAILABLE_PAUSE) > 0 ? MAX_UNAVAILABLE_PAUSE : doubled;
        return pause;
    }

    /**
     * Drops what is left of an earlier day (counted as not-done) and plans {@code today}. The plan's database reads run
     * OUTSIDE the lock (agent 1's nit on #6506): {@link #onWithdrawn} runs on a clinician's thread inside a document
     * delete or move, and must not wait for them. A withdrawal that arrives meanwhile is kept and applied to the new
     * list before it is put in place. Only the worker thread calls this.
     */
    private void rollOver(LocalDate today) {
        synchronized (this) {
            if (today.equals(day) || withdrawnWhilePlanning != null) return;
            if (counts != null) {
                synchronized (counts) { counts.notDone = queue.size(); }
                LOG.info(counts.line());
            }
            queue.clear();
            finished.clear();
            optedOut.clear();
            unavailableTries.clear();
            unavailablePause = RETRY_PAUSE;
            counts = null;
            day = null;
            summarizer = null;
            withdrawnWhilePlanning = new ArrayList<>();
        }
        ScheduledSummaryListLoader.DayList list;
        try {
            list = loader.load(today, limits());
        } catch (RuntimeException failure) {
            synchronized (this) { withdrawnWhilePlanning = null; } // the next step plans again
            throw failure;
        }
        synchronized (this) {
            counts = new DayCounts(list);
            optedOut.addAll(list.optedOut());
            withdrawnWhilePlanning.stream().filter(Withdrawal::optOut)
                    .forEach(withdrawal -> optedOut.add(withdrawal.demographicNo()));
            for (var job : list.jobs()) {
                if (withdrawnWhilePlanning.stream().anyMatch(withdrawal -> withdrawal.covers(job))) {
                    counts.add(Outcome.WITHDRAWN);
                } else {
                    queue.addLast(job);
                }
            }
            withdrawnWhilePlanning = null;
            day = today;
            LOG.info("Background document summaries {}: planned={} opted-out-patients={} merged-patients={}"
                    + " capped-patients={} day-cap={}", today, counts.planned(), counts.optedOutPatients(),
                    counts.mergedPatients(), counts.cappedPatients(), counts.dayCapReached());
        }
    }

    /**
     * The next job: the first whose appointment has not passed. Jobs passed over go to the end, in order; when every
     * appointment has passed the list is worked in its order. Holds the lock.
     */
    private ScheduledSummaryListLoader.Job next(LocalTime now) {
        for (int i = queue.size(); i > 0 && queue.peekFirst().appointment().isBefore(now); i--) {
            queue.addLast(queue.pollFirst());
        }
        return queue.pollFirst();
    }

    private Duration untilMidnightOrIdle(ZonedDateTime now) {
        Duration untilMidnight = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay(now.getZone()));
        return untilMidnight.compareTo(IDLE) < 0 ? untilMidnight.plusSeconds(1) : IDLE;
    }

    /** Runs one job to its outcome. Never throws for a single document. */
    Outcome run(ScheduledSummaryListLoader.Job job) {
        int patient = job.demographicNo();
        try {
            // Read again now: the opt-out may have been set since the day was planned.
            if (saved.summariesRefused(patient)) return Outcome.OPTED_OUT;
            // Read again too: a merge made since the plan may carry an opt-out on the other record.
            if (candidates.inMerge(patient)) return Outcome.MERGED;
            Optional<ScheduledSummaryCandidateDao.Source> source = candidates.source(job.documentNo());
            if (source.isEmpty() || source.get().demographicNo() != patient) return Outcome.REFUSED;
            DocumentSummaryService service = summarizer();
            Optional<DocumentSummaryKey> key;
            try {
                // The key asks the agent which model it runs (Ollama: POST /api/show), so an agent that is down fails
                // HERE first, before any summary call (agent 1's R1 on #6506).
                key = saved.currentKey(job.documentNo(), patient, service);
            } catch (IOException keyFailure) {
                // Any failure here is the agent not ready, never this document: the key asks only for the model. A slow
                // Ollama (still loading: a read timeout) or one with no such model (404) or erroring (500) would
                // otherwise fail every job of the day in seconds (agent 3's MUST on #6506). The tries and the growing
                // rest bound it as for an agent that is down.
                LOG.warn("The agent could not name its model for a background document summary ({})",
                        keyFailure.getClass().getSimpleName());
                return Outcome.UNAVAILABLE;
            }
            if (key.isEmpty()) return Outcome.NOT_SAVABLE;
            Optional<Origin> there = saved.currentOrigin(key.get());
            if (there.isPresent()) return existing(there.get());
            ClinicalSummaryTextExtractor.Extract extract = text.read(source.get().filename(), source.get().contentType());
            if (extract.text() == null || extract.text().isBlank()) return Outcome.NO_TEXT;
            if (!extract.complete()) return Outcome.OVER_LIMIT;
            DocumentSummary summary;
            try (var lane = SummaryLaneGate.enter(SummaryLaneGate.Lane.BACKGROUND)) {
                summary = service.summarize(extract.text());
            }
            var result = saved.saveDraft(key.get(), patient, Origin.SCHEDULED, null, DraftPayload.of(summary), TraceCounts.NONE);
            return switch (result.outcome()) {
                case SAVED -> Outcome.DONE;
                // The plain Summarize may have saved this key while the background call was running.
                case EXISTING -> existing(result.summary().orElseThrow().origin());
                default -> Outcome.REFUSED;
            };
        } catch (BackgroundCallCancelledException cancelled) {
            return Outcome.CANCELLED_FOR_INTERACTIVE;
        } catch (BackgroundServerBusyException busy) {
            return Outcome.BUSY;
        } catch (BackgroundAgentUnavailableException unreachable) {
            return Outcome.UNAVAILABLE;
        } catch (ClinicalSummaryGenerationException | IOException | RuntimeException failed) {
            LOG.warn("A background document summary failed ({})", failed.getClass().getSimpleName());
            return Outcome.FAILED;
        }
    }

    private synchronized DocumentSummaryService summarizer() {
        if (summarizer == null) summarizer = summarizers.get();
        return summarizer;
    }

    /** Drops the queued jobs a withdrawal covers: one document, or every document of the patient. */
    @Override
    public void onWithdrawn(Integer documentNoOrNull, int demographicNo, Reason reason) {
        var withdrawal = new Withdrawal(documentNoOrNull, demographicNo, reason == Reason.PATIENT_OPTED_OUT);
        synchronized (this) {
            if (withdrawnWhilePlanning != null) {
                withdrawnWhilePlanning.add(withdrawal); // applied when the new day's list is put in place
                return;
            }
            if (counts == null) return;
            var removed = queue.stream().filter(withdrawal::covers).toList();
            queue.removeAll(removed);
            removed.forEach(job -> counts.add(Outcome.WITHDRAWN));
            // A withdrawn document's saved summary is gone, so it is no longer "prepared".
            finished.entrySet().removeIf(entry -> entry.getValue().demographicNo() == demographicNo
                    && (documentNoOrNull == null || entry.getKey().equals(documentNoOrNull)));
            if (reason == Reason.PATIENT_OPTED_OUT) optedOut.add(demographicNo);
        }
    }

    /** What a clinician may be told about one of today's documents or patients (S4). */
    public enum Preparation {
        /** A background summary of the document's bytes was made or found today. */
        PREPARED,
        /** The document is still in today's list. */
        WAITING,
        /** The patient opted out: nothing is prepared. */
        OPTED_OUT
    }

    /** One of today's patients: how many of their documents are prepared and waiting, and whether they opted out. */
    public record PatientPreparation(int prepared, int waiting, boolean optedOut) {
        @Override public String toString() { return "PatientPreparation[REDACTED]"; }
    }

    /** What a row that was already there means for the job: only a background row is one the reviewed route opens. */
    private static Outcome existing(Origin origin) {
        return origin == Origin.SCHEDULED ? Outcome.EXISTING : Outcome.EXISTING_PLAIN;
    }

    private record Finished(int demographicNo, Outcome outcome) {
        boolean prepared() { return outcome == Outcome.DONE || outcome == Outcome.EXISTING; }
    }

    /**
     * The state of one document of today's list, from this worker's memory: nothing is read from the database.
     *
     * @return empty when {@code scheduleDay} is not the planned day, or the document is not in today's list (or was,
     *     and was skipped: no text, too long, merged, refused, not savable, failed or withdrawn, or already summarised
     *     by the plain Summarize button)
     */
    public synchronized Optional<Preparation> documentPreparation(LocalDate scheduleDay, int documentNo, int demographicNo) {
        if (day == null || !day.equals(scheduleDay)) return Optional.empty();
        if (optedOut.contains(demographicNo)) return Optional.of(Preparation.OPTED_OUT);
        var done = finished.get(documentNo);
        if (done != null) {
            return done.demographicNo() == demographicNo && done.prepared() ? Optional.of(Preparation.PREPARED) : Optional.empty();
        }
        boolean waiting = (inFlight != null && inFlight.documentNo() == documentNo && inFlight.demographicNo() == demographicNo)
                || queue.stream().anyMatch(job -> job.documentNo() == documentNo && job.demographicNo() == demographicNo);
        return waiting ? Optional.of(Preparation.WAITING) : Optional.empty();
    }

    /**
     * Today's patients and their preparation, for one page of the day schedule (one call per page, not per row).
     *
     * @return empty when {@code scheduleDay} is not the planned day
     */
    public synchronized Map<Integer, PatientPreparation> patientPreparations(LocalDate scheduleDay) {
        if (day == null || !day.equals(scheduleDay)) return Map.of();
        Map<Integer, int[]> tally = new HashMap<>();
        finished.values().stream().filter(Finished::prepared)
                .forEach(done -> tally.computeIfAbsent(done.demographicNo(), patient -> new int[2])[0]++);
        queue.forEach(job -> tally.computeIfAbsent(job.demographicNo(), patient -> new int[2])[1]++);
        if (inFlight != null) tally.computeIfAbsent(inFlight.demographicNo(), patient -> new int[2])[1]++;
        Map<Integer, PatientPreparation> result = new HashMap<>();
        tally.forEach((patient, counts) -> result.put(patient,
                new PatientPreparation(counts[0], counts[1], optedOut.contains(patient))));
        optedOut.forEach(patient -> result.putIfAbsent(patient, new PatientPreparation(0, 0, true)));
        return Map.copyOf(result);
    }

    /** @return the planned day, if any (the clinic's date the labels answer for) */
    public synchronized Optional<LocalDate> plannedDay() {
        return Optional.ofNullable(day);
    }

    /** @return the current day's counts, if a day is planned (for the admin page, S4) */
    public synchronized Optional<DayCounts> counts() {
        return Optional.ofNullable(counts);
    }

    /** @return how many jobs are still queued today */
    synchronized int queued() {
        return queue.size();
    }

    @Override
    public void start() {
        running = true;
        if (!enabled()) {
            LOG.info("Background document summaries are off ({})", ENABLED_PROPERTY);
            return;
        }
        worker = Thread.ofPlatform().daemon().name("clinical-summary-scheduler").start(this::loop);
    }

    private void loop() {
        while (running && !Thread.currentThread().isInterrupted()) {
            Duration pause;
            try {
                pause = step();
            } catch (RuntimeException failed) {
                // A day that could not be planned (database down, a bad setting) is tried again after a rest.
                LOG.warn("Background document summaries could not run ({})", failed.getClass().getSimpleName());
                pause = IDLE;
            }
            if (pause.isZero()) continue;
            try {
                Thread.sleep(pause);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public void stop() {
        running = false;
        Thread current = worker;
        worker = null;
        if (current == null) return;
        current.interrupt();
        try {
            current.join(Duration.ofSeconds(10));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Starts after, and stops before, everything it uses. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 1;
    }
}
