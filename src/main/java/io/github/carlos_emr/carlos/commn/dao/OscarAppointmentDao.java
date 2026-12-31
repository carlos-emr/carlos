/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.appointment.dto.AppointmentListItemDTO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;

public interface OscarAppointmentDao extends AbstractDao<Appointment>, CdsExportPatientTableReadDao {

    List<AppointmentDaySheetRow> findDaySheet(String start, String end, String startTime, String endTime,
            String providerNo, boolean newOnly, String sort);

    public boolean checkForConflict(Appointment appt);

    /** Read the provider's day, including the previous day's overnight visits. */
    default List<Appointment> findDayForAvailability(String providerNo, Date day) {
        throw new UnsupportedOperationException("This DAO cannot read provider availability");
    }

    /** Lock the provider's day while a reservation checks for existing bookings and blocks. */
    default List<Appointment> findDayForBooking(String providerNo, Date day) {
        throw new UnsupportedOperationException("This DAO cannot reserve appointments");
    }

    /** Whether an appointment or block occupies any part of the requested half-open window. */
    default boolean hasBooking(String providerNo, Date day, Date start, Date end) {
        throw new UnsupportedOperationException("This DAO cannot check overlapping appointments");
    }

    /**
     * Locks and refreshes an appointment from the current database row, including
     * when it was already loaded in the persistence context. Callers must invoke
     * this before modifying the appointment, inside the transaction that performs
     * the corresponding mutation, so the lock remains held through validation and commit.
     *
     * @param appointmentNo appointment primary key
     * @return the locked appointment, or {@code null} when it does not exist
     */
    Appointment findForUpdate(Integer appointmentNo);

    /** Existing legacy-series members from the anchor date through endDate; bounded at 367 rows. */
    List<Appointment> findRecurringSeries(Appointment anchor, Date endDate);

    public List<Appointment> getAppointmentHistory(Integer demographicNo, Integer offset, Integer limit);

    public List<Appointment> getAllAppointmentHistory(Integer demographicNo, Integer offset, Integer limit);

    public List<AppointmentArchive> getDeletedAppointmentHistory(Integer demographicNo, Integer offset, Integer limit);

    public List<Appointment> getAppointmentHistory(Integer demographicNo);

    public void archiveAppointment(int appointmentNo);

    public List<Appointment> getAllByDemographicNo(Integer demographicNo);

    public List<Appointment> findByUpdateDate(Date updatedAfterThisDateExclusive, int itemsToReturn);

    public List<Appointment> findByDemographicIdUpdateDate(Integer demographicId, Date updatedAfterThisDateExclusive);

    public List<Appointment> getAllByDemographicNoSince(Integer demographicNo, Date lastUpdateDate);

    public List<Integer> getAllDemographicNoSince(Date lastUpdateDate, List<Program> programs);

    public List<Appointment> findByDateRange(Date startTime, Date endTime);

    /**
     * Finds requested dates blocked by an overlapping Do Not Book slot for the template's
     * provider and program. Start/end times are inclusive; C and D slots are inactive,
     * matching the Add Appointment popup. Only dates, not appointment entities, are loaded.
     *
     * @param template requested provider, program and time interval
     * @param dates candidate dates (recurrence callers supply at most 366)
     * @return distinct blocked dates, or an empty list for no candidates or conflicts
     */
    List<Date> findDoNotBookDates(Appointment template, List<Date> dates);

    public List<Appointment> findByDateRangeAndProvider(Date startTime, Date endTime, String providerNo);

    /**
     * The visits that take a provider's time on a day, by start time: not cancelled, deleted or
     * no-show ones. A visit of the day before that runs past midnight is one of them.
     *
     * @param date the day
     * @param providerNo appointment provider number
     * @return the visits, never {@code null}
     */
    public List<Appointment> getByProviderAndDay(Date date, String providerNo);

    public List<Appointment> getByDemoNoAndDay(int demoNo, Date date);

    public List<Appointment> findByProviderAndDayandNotStatuses(String providerNo, Date date, String[] notThisStatus);

    /**
     * A provider's visits on a day, by start time, without those in one status.
     *
     * @param providerNo appointment provider number
     * @param date the day
     * @param notThisStatus the status to leave out, for example {@code C}. Only its first letter counts,
     *        so a signed or verified one ({@code CS}, {@code CV}) is left out too; letter case matters
     * @return the visits; one with no status is kept and a deleted one ({@code D}) never is
     */
    public List<Appointment> findByProviderAndDayandNotStatus(String providerNo, Date date, String notThisStatus);

    public List<Appointment> findByProviderDayAndStatus(String providerNo, Date date, String status);

    public List<Appointment> findByDayAndStatus(Date date, String status);

    public List<Appointment> find(Date date, String providerNo, Date startTime, Date endTime, String name,
                                  String notes, String reason, Date createDateTime, String creator, Integer demographicNo);

    public List<Appointment> findByDemographicId(Integer demographicId, int startIndex, int itemsToReturn);

    public List<Appointment> findAll();

    public List<Appointment> findNonCancelledFutureAppointments(Integer demographicId);

    public Appointment findNextAppointment(Integer demographicId);

    /**
     * Resolves the next appointment DATE for many patients in one query, for callers that would
     * otherwise call {@link #findNextAppointment(Integer)} once per row (the patient search returns
     * up to 100).
     *
     * <p>"Next" is the same selection {@link #findNextAppointment(Integer)} makes -- the earliest
     * uncancelled appointment that has not started yet -- so the two must be kept in step.</p>
     *
     * @param demographicIds patients to resolve; null or empty returns an empty map
     * @return a map from demographic number to that patient's next appointment date, holding no
     *         entry for a patient with no such appointment
     */
    public Map<Integer, Date> findNextAppointmentDates(Collection<Integer> demographicIds);

    public Appointment findDemoAppointmentToday(Integer demographicNo);

    public List<Appointment> findByProviderAndDate(String providerNo, Date appointmentDate);

    public List<Object[]> findAppointments(Date sDate, Date eDate);

    public List<Object[]> findPatientAppointments(String providerNo, Date from, Date to);

    /**
     * Streams patient appointment rows through a transaction-scoped cursor so
     * large report exports do not materialize the complete result set in memory.
     *
     * @param providerNo provider filter, or {@code null} for all providers
     * @param from inclusive start date, or {@code null}
     * @param to inclusive end date, or {@code null}
     * @param rowConsumer invoked once for each projected export row
     */
    void streamPatientAppointments(String providerNo, Date from, Date to,
                                   Consumer<PatientAppointmentExportRow> rowConsumer);

    /**
     * Lists appointments that still need billing for one provider and date range,
     * newest first. Billed ({@code B*}), No-Show ({@code N*}) and Cancelled
     * ({@code C*}) appointments are excluded, matching the Ontario "new report"
     * unbilled query ({@link #findBillingOnNewReportUnbilledRows}).
     *
     * <p>Equivalent to {@code findUnbilledAppointments(providerNo,
     * startDate, endDate, false, false)}.</p>
     *
     * @param providerNo appointment provider number
     * @param startDate inclusive start of the appointment-date range
     * @param endDate inclusive end of the appointment-date range
     * @return unbilled, non-cancelled, attended-or-pending appointments
     */
    public List<Appointment> search_unbill_history_daterange(String providerNo, Date startDate, Date endDate);

    /**
     * Lists appointments that still need billing, with opt-in inclusion of
     * No-Show and Cancelled appointments for clinics that bill for missed visits.
     *
     * <p>Billed ({@code B*}) and deleted ({@code D}) appointments and appointments without a
     * patient ({@code demographic_no = 0}) are always excluded. One with no status is kept: it
     * still needs billing. Status prefixes are
     * matched case-sensitively ({@code appointment.status} is
     * {@code utf8mb4_bin}), so lowercase custom statuses such as {@code c}
     * ("Customized 3") are never mistaken for Cancelled.</p>
     *
     * @param providerNo appointment provider number
     * @param startDate inclusive start of the appointment-date range
     * @param endDate inclusive end of the appointment-date range
     * @param includeNoShow {@code true} to keep {@code N*} (No-Show) appointments
     * @param includeCancelled {@code true} to keep {@code C*} (Cancelled) appointments
     * @return matching appointments ordered by date then start time, newest first
     * @since 2026-09-26
     */
    public List<Appointment> findUnbilledAppointments(String providerNo, Date startDate, Date endDate,
                                                             boolean includeNoShow, boolean includeCancelled);

    public List<Appointment> findByDateAndProvider(Date date, String provider_no);

    public List<Appointment> search_appt(Date startTime, Date endTime, String providerNo);

    public List<Appointment> search_appt(Date date, String providerNo, Date startTime1, Date startTime2, Date endTime1,
                                         Date endTime2, Date startTime3, Date endTime3, Integer programId);

    public List<Object[]> search_appt_future(Integer demographicNo, Date from, Date to);

    public List<Object[]> search_appt_past(Integer demographicNo, Date from, Date to);

    public Appointment search_appt_no(String providerNo, Date appointmentDate, Date startTime, Date endTime,
                                      Date createDateTime, String creator, Integer demographicNo);

    public List<Object[]> search_appt_data1(String providerNo, Date appointmentDate, Date startTime, Date endTime,
                                            Date createDateTime, String creator, Integer demographicNo);

    public List<Object[]> export_appt(Integer demographicNo);

    /**
     * Finds what is stored for any provider in a stretch of a day, whatever its status is.
     *
     * @param firstMinute the first minute of the stretch
     * @param lastMinute the last minute that belongs to it, as the end of an appointment is stored: 09:14 for a quarter of
     *     an hour at nine. An appointment that ends after midnight has an end before its start; it takes the rest of its day.
     * @return the appointments that take at least one of these minutes, by provider and start
     */
    List<Appointment> findOverlapping(Date day, Date firstMinute, Date lastMinute);

    public List<Appointment> search_group_day_appt(String myGroup, Integer demographicNo, Date appointmentDate);

    public Appointment findByDate(Date appointmentDate);

    public List<io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow> findAppointmentAndProviderByAppointmentNo(Integer apptNo);

    public List<Appointment> searchappointmentday(String providerNo, Date appointmentDate, Integer programId);

    public List<Appointment> searchAppointmentDaySite(String providerNo, Date appointmentDate, Integer programId,
                                                      String selectedSiteId);

    /**
     * Batch form of {@link #searchAppointmentDaySite} for both schedules: the appointments of
     * several providers over an inclusive range of dates, read in one query per chunk of providers
     * instead of one query per provider column and day (issue #7452).
     *
     * <p>A visit that runs past midnight (its stored end is before its start, as booking reads it) is
     * also on the next day. So the ones dated the day before {@code startDate} are returned too, first
     * and with their own date: a caller that counts a day's visits must look at the date.</p>
     *
     * <p>Keeps the day sheet's filters: deleted rows (status exactly {@code D}) are never returned,
     * while a row with no status is; the program filter applies only when programs are enabled, and
     * reads a missing program as program 0 (as in {@link #searchAppointmentDaySite}); and a site
     * filter applies only when {@code selectedSite} names a site (not {@code null}, blank or
     * {@code "none"}). Rows are ordered by date, provider, start time, then status
     * descending (the day sheet's order within a column), with the appointment number as the final
     * tie-breaker.</p>
     *
     * @param providerNos the provider numbers to read; {@code null} entries are ignored and an empty
     *                    collection returns an empty list without a query
     * @param startDate   first date, inclusive
     * @param endDate     last date, inclusive
     * @param programId   program the day sheet is showing (the legacy page passes {@code 0});
     *                    {@code null} means program 0; used only when programs are enabled
     * @param selectedSite site name to restrict to, or {@code null}/{@code "none"} for every site
     * @return the matching appointments, never {@code null}
     * @throws IllegalArgumentException if either date is {@code null} or {@code endDate} is before
     *                                  {@code startDate}
     */
    public List<Appointment> findByProvidersAndDateRange(Collection<String> providerNos, Date startDate,
                                                         Date endDate, Integer programId, String selectedSite);

    public List<Object[]> findAppointmentsByDemographicIds(Set<String> demoIds, Date from, Date to);

    public List<Appointment> findByProgramProviderDemographicDate(Integer programId, String providerNo,
                                                                  Integer demographicId, Date updatedAfterThisDateExclusive, int itemsToReturn);

    public List<Integer> findAllDemographicIdByProgramProvider(Integer programId, String providerNo);

    public List<Appointment> findDemoAppointmentsToday(Integer demographicNo);

    public List<Appointment> findDemoAppointmentsOnDate(Integer demographicNo, Date date);

    public int findProvideAppointmentTodayNum(String provide, String appdate);

    public int updateApptStatus(String ids, String status);

    public List<io.github.carlos_emr.carlos.commn.dao.projection.BillingOnNewReportUnbilledRow>
    findBillingOnNewReportUnbilledRows(String providerNo, String startDate, String endDate);

    public List<Object[]> listAppointmentsByPeriodProvider(Date sDate, Date eDate, List<String> providerNos);

    public List<Object[]> listProviderAppointmentCounts(Date sDate, Date eDate);

    /**
     * Returns lightweight appointment DTOs for a provider on a given date, with
     * pre-joined patient names from Demographic. Uses JPQL constructor expression
     * projection (17 fields vs 37 on entity).
     *
     * @param date Date the appointment date
     * @param providerNo String the provider number
     * @return List of AppointmentListItemDTO for the provider's daily schedule
     * @since 2026-04-11
     */
    public List<AppointmentListItemDTO> findDayAppointmentDTOs(Date date, String providerNo);
    /** Strict timestamp/ID continuation; old extension implementations refuse unsupported paging explicitly. */
    default List<Appointment> findByUpdateDateAndId(Date after, int afterId, int limit) {
        throw new UnsupportedOperationException("Schedule keyset paging is not supported by this DAO");
    }

    default List<Appointment> findByProgramProviderDemographicDateAndId(Integer programId, String providerNo,
            Integer demographicId, Date after, int afterId, int limit) {
        throw new UnsupportedOperationException("Filtered schedule keyset paging is not supported by this DAO");
    }

}
