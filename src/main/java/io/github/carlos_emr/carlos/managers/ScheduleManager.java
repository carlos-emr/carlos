/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.managers;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

public interface ScheduleManager {

    /*Right now the date object passed is converted to a local time.
     *
     * As in, if the server's timezone is set to EST and the method is called with two data objects set to
     *
     * 2011-11-11 2:01 TZ america/new york
     * 2011-11-10 23:01 TZ america/los angeles
     *
     * They will both return the DayWorkSchedule for November 11 2011;
     *
     * The DayWorkSchedule returned will be in the server's local timezone.
     *
     */
    public DayWorkSchedule getDayWorkSchedule(String providerNo, Calendar date);

    /** Reserve a visit for which only the offered schedule code is eligible. */
    default boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment, char offeredCode) {
        return bookIfUnoccupied(caller, security, appointment, offeredCode, Set.of(offeredCode));
    }

    /** Recheck the offered start and every required slot under the selected provider lock. */
    default boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment,
                                     char offeredCode, Set<Character> allowedCodes) {
        return bookIfUnoccupied(caller, security, appointment, offeredCode, allowedCodes, () -> true);
    }

    /** Check time-sensitive booking rules after waiting for any concurrent schedule change. */
    default boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment,
                                     char offeredCode, Set<Character> allowedCodes,
                                     java.util.function.BooleanSupplier withinBookingWindow) {
        throw new UnsupportedOperationException("This manager cannot reserve appointments");
    }

    /** Clinic-local minutes blocked for appointment search, without disclosing patient records. */
    default BitSet getOccupiedMinutes(String providerNo, Date day) {
        throw new UnsupportedOperationException("This manager cannot check occupied minutes");
    }

    /** Whether the entire clinic-local window [start, end) is scheduled and unoccupied. */
    default boolean isProviderAvailable(String providerNo, LocalDate day, LocalTime start, LocalTime end) {
        throw new UnsupportedOperationException("This manager cannot check provider availability");
    }

    /**
     * The days from {@code from} to {@code to} (inclusive) on which each provider has an active
     * schedule row, for all the providers in ONE query. A provider or day not in the result has no
     * schedule to read, so {@link #getDayWorkSchedule} need not be asked for it. It is a superset: a
     * listed day can still have no usable schedule (its template is gone), which
     * {@code getDayWorkSchedule} says.
     *
     * @return empty when the days cannot be listed (the caller then reads every day); otherwise a map
     *     that has no entry for a provider with no scheduled day
     */
    public Optional<Map<String, Set<LocalDate>>> getScheduledDays(Collection<String> providerNos, LocalDate from,
            LocalDate to);

    public List<Appointment> getDayAppointments(LoggedInInfo loggedInInfo, String providerNo, Date date);

    public List<Appointment> getDayAppointments(LoggedInInfo loggedInInfo, String providerNo, Calendar date);

    public List<ScheduleTemplateCode> getScheduleTemplateCodes();

    public List<AppointmentType> getAppointmentTypes();

    public void addAppointment(LoggedInInfo loggedInInfo, Security security, Appointment appointment);

    public List<Appointment> getAppointmentsForPatient(LoggedInInfo loggedInInfo, Integer demographicId, int startIndex, int itemsToReturn);

    /**
     * Timestamp-only page of one patient's appointments with a provider in a program, in update order.
     * Follows the paging contract of {@link #getAppointmentUpdatedAfterDate}: never refused for a shared
     * update timestamp, and extended past {@code itemsToReturn} to the end of the last row's timestamp.
     */
    public List<Appointment> getAppointmentsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo, Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn);

    public Appointment getAppointment(LoggedInInfo loggedInInfo, Integer appointmentId);

    /**
     * Archives and edits the locked current row, validating the client's read version when supplied.
     * Missing or blank versions preserve legacy last-writer-wins behavior.
     *
     * @param loggedInInfo LoggedInInfo the authenticated caller
     * @param appointmentId Integer the appointment_no of the row to edit
     * @param expectedVersion String the editVersion token the client read; null or blank for a legacy unconditional edit
     * @param edit Consumer&lt;Appointment&gt; callback that applies editable fields to the locked row
     * @return Appointment the updated appointment, carrying its next editVersion
     * @throws AppointmentUpdateException when a supplied version is stale, or the row does not exist
     * @throws SecurityException when the caller lacks the _appointment write privilege
     */
    Appointment updateAppointment(LoggedInInfo loggedInInfo, Integer appointmentId,
            String expectedVersion, Consumer<Appointment> edit);

    /**
     * Server-owned audit identity for an appointment edit.
     *
     * @since 2026-11-18
     */
    enum AppointmentUpdateAction {
        UPDATE("AppointmentManager.updateAppointment"),
        STATUS("AppointmentManager.updateAppointmentStatus"),
        TYPE("AppointmentManager.updateAppointmentType"),
        URGENCY("AppointmentManager.updateAppointmentUrgency");

        private final String auditName;

        AppointmentUpdateAction(String auditName) {
            this.auditName = auditName;
        }

        /** @return the historical audit action for this server-selected edit */
        public String auditName() {
            return auditName;
        }
    }

    /**
     * Edits through the same lock/version/archive path with a route-specific audit identity.
     * The default preserves compatibility with existing implementations; the built-in
     * implementation emits the selected historical action and data contract.
     *
     * @param loggedInInfo authenticated caller
     * @param appointmentId row to edit
     * @param expectedVersion client token, or null/blank for a legacy unconditional edit
     * @param auditAction server-selected edit identity, never a request-provided action string
     * @param edit mutation applied to the locked current row
     * @return updated appointment with its next edit version
     * @throws AppointmentUpdateException if the row is absent or its supplied version is stale
     * @throws SecurityException if the caller lacks appointment/patient access
     */
    default Appointment updateAppointment(LoggedInInfo loggedInInfo, Integer appointmentId,
            String expectedVersion, AppointmentUpdateAction auditAction, Consumer<Appointment> edit) {
        java.util.Objects.requireNonNull(auditAction, "Appointment audit action required");
        return updateAppointment(loggedInInfo, appointmentId, expectedVersion, edit);
    }

    /**
     * Archives and removes the locked current row, validating the client's read version when supplied.
     * The classic Edit Appointment form's Delete and Cut use it so a popup opened before another
     * user's change cannot remove (or cut and re-paste) the newer appointment unseen. Missing or
     * blank versions preserve the unconditional removal those buttons had.
     *
     * @param loggedInInfo LoggedInInfo the authenticated caller
     * @param appointmentId Integer the appointment_no of the row to remove
     * @param expectedVersion String the editVersion token the client read; null or blank for an unconditional removal
     * @return Appointment the removed appointment as it was archived
     * @throws AppointmentUpdateException when a supplied version is stale, or the row does not exist
     * @throws SecurityException when the caller lacks the _appointment delete privilege
     */
    Appointment removeAppointment(LoggedInInfo loggedInInfo, Integer appointmentId, String expectedVersion);

    /**
     * Prepares a cut's clipboard from the authorized, locked and version-checked source before
     * archiving or removing it. A preparation failure rolls back without deleting the booking.
     * The caller publishes the clipboard only after this transactional operation returns.
     *
     * @param loggedInInfo the authenticated caller
     * @param appointmentId the source appointment number
     * @param expectedVersion the submitted edit version, or null for an unconditional removal
     * @param prepare callback that validates and stages the clipboard without changing the session
     * @return the removed appointment as it was archived
     */
    Appointment removeAppointment(LoggedInInfo loggedInInfo, Integer appointmentId, String expectedVersion,
            Consumer<Appointment> prepare);

    public List<Appointment> getAppointmentsForDateRangeAndProvider(LoggedInInfo loggedInInfo, Date startTime, Date endTime, String providerNo);

    /**
     * Timestamp-only page of appointments updated strictly after a timestamp, in (update timestamp, id)
     * order. This is the published SOAP contract used by clients that send no schedule sync header: the
     * caller's next request is bounded by the newest update timestamp it received.
     *
     * <p>Update timestamps hold whole seconds, so rows share them. A page that would end inside such a
     * group is extended to the end of the group, so the caller's next request cannot skip rows: the result
     * can hold more than {@code itemsToReturn} rows, by at most the rest of that one group, and never more
     * than the DAO hard limit. A request is never refused because of a shared timestamp. Only when the hard
     * limit cannot hold the whole group is the page cut at {@code itemsToReturn}, as it was at 2026.08.0-beta6;
     * the explicit timestamp/ID methods below page through groups of any size.</p>
     *
     * @param loggedInInfo LoggedInInfo the authenticated caller
     * @param updatedAfterThisDateExclusive Date exclusive lower bound on the update timestamp
     * @param itemsToReturn int requested page size; zero returns an empty list
     * @return List&lt;Appointment&gt; the page, after patient access checks
     */
    public List<Appointment> getAppointmentUpdatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive, int itemsToReturn);

    public List<Appointment> getAppointmentByDemographicIdUpdatedAfterDate(LoggedInInfo loggedInInfo, Integer demographicId, Date updatedAfterThisDateExclusive);

    /**
     * Timestamp-only page of archived appointment versions, in update order. Follows the paging contract
     * of {@link #getAppointmentUpdatedAfterDate}: never refused for a shared update timestamp, and extended
     * past {@code itemsToReturn} to the end of the last row's timestamp.
     */
    public List<AppointmentArchive> getAppointmentArchiveUpdatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive, int itemsToReturn);

    public List<AppointmentStatus> getAppointmentStatuses(LoggedInInfo loggedInInfo);

    public List<Integer> getAllDemographicIdByProgramProvider(LoggedInInfo loggedInInfo, Integer programId, String providerNo);

    public List<Object[]> listAppointmentsByPeriodProvider(LoggedInInfo loggedInInfo, Date sDate, Date eDate, String providers);

    public List<Object[]> listProviderAppointmentCounts(LoggedInInfo loggedInInfo, String sDateStr, String eDateStr);

    public boolean removeIfDoubleBooked(LoggedInInfo loggedInInfo, Calendar startTime, Calendar endTime, String providerNo, Appointment appointment);

    /** Explicit timestamp/ID sync; defaults preserve extension linkage and refuse unsupported semantics. */
    default AppointmentUpdatePage<Appointment> getAppointmentUpdatedPage(LoggedInInfo actor, Date after, int afterId, int limit) {
        throw new UnsupportedOperationException("Schedule keyset sync is not supported by this manager");
    }
    default AppointmentUpdatePage<AppointmentArchive> getAppointmentArchiveUpdatedPage(LoggedInInfo actor, Date after, int afterId, int limit) {
        throw new UnsupportedOperationException("Archive keyset sync is not supported by this manager");
    }
    default AppointmentUpdatePage<Appointment> getAppointmentsByProgramProviderDemographicPage(LoggedInInfo actor,
            Integer programId, String providerNo, Integer demographicId, Date after, int afterId, int limit) {
        throw new UnsupportedOperationException("Filtered keyset sync is not supported by this manager");
    }

}
