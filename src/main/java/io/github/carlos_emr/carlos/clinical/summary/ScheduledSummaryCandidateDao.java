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

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the background summary planner reads: the day's booked patients, each one's last visit and the documents received
 * since. A system read with no user, made only by {@link ScheduledSummaryListLoader}; the summaries it leads to are
 * authorized when they are shown, never here.
 *
 * <p>A booked appointment has a patient ({@code demographic_no > 0}) and a status that is not cancelled ({@code C}),
 * no-show ({@code N}) or deleted ({@code D}): the first letter, case-sensitive ({@code status} is a binary-collated
 * column; the second letter is a sub-status). A document's received date is the first of {@code receivedDate},
 * {@code contentdatetime} and {@code updatedatetime} that is set.
 *
 * @since 2026-12-03
 */
@Repository
public class ScheduledSummaryCandidateDao {
    /** One row per booked patient, by their earliest appointment of the day. */
    private static final String BOOKINGS_ON = """
            select a.demographic_no, min(a.start_time)
            from appointment a
            where a.appointment_date = ?1 and a.demographic_no > 0
                and (a.status is null or (a.status not like 'C%' and a.status not like 'N%' and a.status not like 'D%'))
            group by a.demographic_no
            order by min(a.start_time), a.demographic_no""";
    /**
     * The patient's last kept appointment before the day: booked by the same rule, and not left at {@code t} ("To Do"),
     * which on a past day means nobody marked the patient as seen (agent 1's nit on #6506). Missing such a visit only
     * widens the look-back, never narrows it.
     */
    private static final String LAST_VISIT_BEFORE = """
            select max(a.appointment_date)
            from appointment a
            where a.demographic_no = ?1 and a.appointment_date < ?2
                and (a.status is null or (a.status not like 'C%' and a.status not like 'N%' and a.status not like 'D%'
                    and a.status not like 't%'))""";
    /** The patient's live documents received on or after a time, newest first. */
    private static final String DOCUMENTS_SINCE = """
            select d.document_no
            from document d
            join ctl_document c on c.document_no = d.document_no and c.module = 'demographic'
            where c.module_id = ?1 and d.status = 'A'
                and coalesce(d.receivedDate, d.contentdatetime, d.updatedatetime) >= ?2
            order by coalesce(d.receivedDate, d.contentdatetime, d.updatedatetime) desc, d.document_no desc""";
    /** What the extractor needs for one live patient document. */
    private static final String SOURCE = """
            select c.module_id, d.docfilename, d.contenttype
            from document d
            join ctl_document c on c.document_no = d.document_no and c.module = 'demographic'
            where d.document_no = ?1 and d.status = 'A' and c.module_id > 0""";
    /** Whether the record is in a current merge, either side: merged into another record, or others merged into it. */
    private static final String IN_MERGE = """
            select count(*)
            from demographic_merged m
            where m.deleted = 0 and (m.demographic_no = ?1 or m.merged_to = ?1)""";

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /** A booked patient and their earliest appointment's start. */
    public record Booking(int demographicNo, LocalTime firstStart) { }

    /** A live patient document's owner and stored file, as the extractor reads it. */
    public record Source(int demographicNo, String filename, String contentType) {
        @Override public String toString() { return "ScheduledSummarySource[REDACTED]"; }
    }

    /** @return the day's booked patients, earliest appointment first (ties by patient number) */
    @Transactional(readOnly = true)
    public List<Booking> bookingsOn(LocalDate day) {
        List<?> rows = entityManager.createNativeQuery(BOOKINGS_ON).setParameter(1, Date.valueOf(day)).getResultList();
        List<Booking> bookings = new ArrayList<>(rows.size());
        for (Object row : rows) {
            Object[] values = (Object[]) row;
            bookings.add(new Booking(((Number) values[0]).intValue(), time(values[1])));
        }
        return bookings;
    }

    /** @return the date of the patient's last kept appointment before {@code day}, if any */
    @Transactional(readOnly = true)
    public Optional<LocalDate> lastVisitBefore(int demographicNo, LocalDate day) {
        Object value = entityManager.createNativeQuery(LAST_VISIT_BEFORE).setParameter(1, demographicNo)
                .setParameter(2, Date.valueOf(day)).getSingleResult();
        return Optional.ofNullable(value).map(ScheduledSummaryCandidateDao::date);
    }

    /**
     * @param max how many to return at most; pass one more than the cap to learn whether the cap cut the list
     * @return the patient's live documents received on or after the start of {@code since}, newest first
     */
    @Transactional(readOnly = true)
    public List<Integer> documentsSince(int demographicNo, LocalDate since, int max) {
        List<?> rows = entityManager.createNativeQuery(DOCUMENTS_SINCE).setParameter(1, demographicNo)
                .setParameter(2, Timestamp.valueOf(since.atStartOfDay())).setMaxResults(max).getResultList();
        return rows.stream().map(row -> ((Number) row).intValue()).toList();
    }

    /** @return the document's owner and file, empty when it is gone, deleted or not one patient's document */
    @Transactional(readOnly = true)
    public Optional<Source> source(int documentNo) {
        List<?> rows = entityManager.createNativeQuery(SOURCE).setParameter(1, documentNo).getResultList();
        if (rows.size() != 1) return Optional.empty();
        Object[] values = (Object[]) rows.get(0);
        return Optional.of(new Source(((Number) values[0]).intValue(), (String) values[1], (String) values[2]));
    }

    /**
     * Whether the patient's record is part of a current merge, as the record merged into another or as the one others
     * were merged into. Nothing here reads a merged group's opt-out as one yet (agent 3's SHOULD on #6506), so the
     * background summaries leave every such record out rather than miss an opt-out made on the other record.
     *
     * @return {@code true} when a current (not undone) merge names the record on either side
     */
    @Transactional(readOnly = true)
    public boolean inMerge(int demographicNo) {
        Object count = entityManager.createNativeQuery(IN_MERGE).setParameter(1, demographicNo).getSingleResult();
        return ((Number) count).longValue() > 0;
    }

    private static LocalTime time(Object value) {
        if (value instanceof Time time) return time.toLocalTime();
        if (value instanceof LocalTime time) return time;
        return LocalTime.parse(value.toString());
    }

    private static LocalDate date(Object value) {
        if (value instanceof Date date) return date.toLocalDate();
        if (value instanceof LocalDate date) return date;
        return LocalDate.parse(value.toString().substring(0, 10));
    }
}
