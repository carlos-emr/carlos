/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Writes the audit row that says which patients a login was shown on a schedule (#7452), for the
 * legacy day and week and for the Schedule Workspace's day, timeline and week.
 *
 * <p>An open schedule reads itself again every few minutes, so one row a read would bury the audit
 * trail. A row is written when a person opens a view, and after that only for patients the view did
 * not show before. The session remembers what has been recorded; without a session every read is.
 * A caller cannot avoid the row by asking for the background refresh: patients who are not on
 * record yet are recorded whichever way they were read.</p>
 *
 * <p>The row is a {@code read} of {@code schedule}: {@code contentId} is the view and its dates,
 * {@code data} its schedule, providers and patients. The month views show no patient, so nothing is
 * recorded for them.</p>
 *
 * <p>A row that cannot be written keeps nobody from the schedule: the failure is logged, and the
 * session forgets the view, so that its next read writes a row with everyone it then shows. The row is
 * written in the calling thread for that reason: a row handed to the background would count as
 * written when it was not.</p>
 *
 * @since 2026-12-24
 */
@Service
public class ScheduleViewAuditService {

    /** The views a session remembers. The one looked at longest ago gives way: opened again, it is recorded again. */
    static final int REMEMBERED_VIEWS = 20;

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final String SESSION_ATTRIBUTE = ScheduleViewAuditService.class.getName() + ".trail";

    /**
     * What a person looks at.
     *
     * @param schedule    {@code legacy} or {@code workspace}
     * @param mode        {@code day}, {@code timeline} or {@code week}
     * @param first       the first date shown
     * @param last        the last date shown
     * @param providerNos the providers shown, in their order
     */
    public record View(String schedule, String mode, LocalDate first, LocalDate last, List<String> providerNos)
            implements Serializable {

        public View {
            providerNos = List.copyOf(providerNos);
        }
    }

    /**
     * Records a view that a person opened, or that their page read again. The same view as this
     * schedule showed last is not a new one: the legacy page refreshes by opening its own address.
     *
     * @param request      the request that is answered; a {@code HEAD}, which shows nothing, is not recorded
     * @param loggedInInfo who looks
     * @param view         what is shown; without a provider it shows nobody and is not recorded
     * @param patients     the numbers of the patients shown by name; {@code null} and 0 are left out
     */
    public void recordOpened(HttpServletRequest request, LoggedInInfo loggedInInfo, View view,
                             Collection<Integer> patients) {
        record(request, loggedInInfo, view, patients, true);
    }

    /**
     * Records the patients a background refresh brought who are not on record for the view yet, or the
     * whole view when the session has no record of it: its page may have been opened before this session,
     * or its row was not written.
     *
     * @param request      the request that is answered
     * @param loggedInInfo who looks
     * @param view         what is shown
     * @param patients     the numbers of the patients shown by name
     */
    public void recordRefreshed(HttpServletRequest request, LoggedInInfo loggedInInfo, View view,
                                Collection<Integer> patients) {
        record(request, loggedInInfo, view, patients, false);
    }

    private static void record(HttpServletRequest request, LoggedInInfo loggedInInfo, View view,
                               Collection<Integer> patients, boolean opened) {
        if ("HEAD".equals(request.getMethod()) || view.providerNos().isEmpty()) {
            return;
        }
        SortedSet<Integer> shown = new TreeSet<>();
        for (Integer patient : patients) {
            if (patient != null && patient > 0) {
                shown.add(patient);
            }
        }
        HttpSession session = request.getSession(false);
        SortedSet<Integer> toRecord = notOnRecord(session, view, shown, opened);
        if (toRecord == null) {
            return;
        }
        try {
            // In a transaction of its own: whatever becomes of the page, these patients may have been seen.
            LogAction.addLogStrictInNewTransaction(loggedInInfo, LogConst.READ, LogConst.CON_SCHEDULE, contentId(view),
                    null, data(view, toRecord));
        } catch (RuntimeException notWritten) {
            // Neither the view nor its patients: the application log names nobody.
            LOGGER.error("The audit row of a schedule view was not written; the view's next read writes it", notWritten);
            forget(session, view);
        }
    }

    /** Takes a view whose row was not written off the session's record. */
    private static void forget(HttpSession session, View view) {
        if (session == null) {
            return;
        }
        try {
            synchronized (WebUtils.getSessionMutex(session)) {
                if (session.getAttribute(SESSION_ATTRIBUTE) instanceof Trail trail) {
                    trail.recorded.remove(view);
                    session.setAttribute(SESSION_ATTRIBUTE, trail);
                }
            }
        } catch (IllegalStateException ended) {
            // The record ended with the session.
            LOGGER.debug("The session ended before its schedule view could be forgotten");
        }
    }

    /** @return the patients the row must name, or {@code null} when no row is due */
    private static SortedSet<Integer> notOnRecord(HttpSession session, View view, SortedSet<Integer> shown,
                                                  boolean opened) {
        if (session == null) {
            return shown;
        }
        try {
            // The mutex because a page's refresh and its user's next click can overlap. The row itself is
            // written after it.
            synchronized (WebUtils.getSessionMutex(session)) {
                Trail trail = session.getAttribute(SESSION_ATTRIBUTE) instanceof Trail kept ? kept : new Trail();
                SortedSet<Integer> due = trail.add(view, shown, opened);
                // Set again: a container that keeps sessions elsewhere saves an attribute when it is set.
                session.setAttribute(SESSION_ATTRIBUTE, trail);
                return due;
            }
        } catch (IllegalStateException ended) {
            // The session ended while the schedule was read: nothing remembers this view, so record it.
            return shown;
        }
    }

    private static String contentId(View view) {
        return view.mode() + " " + view.first() + (view.last().equals(view.first()) ? "" : " to " + view.last());
    }

    private static String data(View view, SortedSet<Integer> patients) {
        String data = "schedule=" + view.schedule() + "; providers=" + String.join(",", view.providerNos());
        return patients.isEmpty() ? data : data + "; demographicIds="
                + patients.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    /** What a session has on record: the patients of each view, and the view each schedule showed last. */
    private static final class Trail implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        private final LinkedHashMap<View, HashSet<Integer>> recorded = new LinkedHashMap<>();
        private final HashMap<String, View> showing = new HashMap<>();

        /** @return the patients to record now, or {@code null} for no row */
        private SortedSet<Integer> add(View view, Set<Integer> shown, boolean opened) {
            // Taken out and put back, so that the first of the map is the view looked at longest ago.
            HashSet<Integer> known = recorded.remove(view);
            boolean another = known == null || opened && !view.equals(showing.get(view.schedule()));
            if (opened) {
                showing.put(view.schedule(), view);
            }
            if (another) {
                known = new HashSet<>();
            }
            SortedSet<Integer> due = new TreeSet<>(shown);
            due.removeAll(known);
            known.addAll(shown);
            recorded.put(view, known);
            if (recorded.size() > REMEMBERED_VIEWS) {
                Iterator<Map.Entry<View, HashSet<Integer>>> oldest = recorded.entrySet().iterator();
                oldest.next();
                oldest.remove();
            }
            return another || !due.isEmpty() ? due : null;
        }
    }
}
