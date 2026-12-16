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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.managers;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Collection;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.utility.IsoDates;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.commn.model.AppointmentType;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

@Service
public class ScheduleManagerImpl implements ScheduleManager {
    private static final int MINUTES_PER_DAY = 24 * 60;
    private static final String APPOINTMENT_ID_AUDIT_PREFIX = "appointmentId=";


    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

    @Autowired
    private AppointmentArchiveDao appointmentArchiveDao;

    @Autowired
    private ScheduleHolidayDao scheduleHolidayDao;

    @Autowired
    private ScheduleDateDao scheduleDateDao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private ScheduleTemplateDao scheduleTemplateDao;

    @Autowired
    private ScheduleTemplateCodeDao scheduleTemplateCodeDao;

    @Autowired
    private AppointmentTypeDao appointmentTypeDao;

    @Autowired
    private AppointmentStatusDao appointmentStatusDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private AppointmentManager appointmentManager;

    @Override
    public Optional<Map<String, Set<LocalDate>>> getScheduledDays(Collection<String> providerNos, LocalDate from,
            LocalDate to) {
        if (providerNos == null || providerNos.isEmpty() || from == null || to == null || to.isBefore(from)) {
            return Optional.of(Map.of());
        }
        // The schedule dates are calendar days in the server's own zone, as getDayWorkSchedule reads them;
        // status 'A' is the one it reads. One query for every provider asked about.
        ZoneId zone = ZoneId.systemDefault();
        List<ScheduleDate> rows = scheduleDateDao.search_scheduledate_teamp(
                Date.from(from.atStartOfDay(zone).toInstant()), Date.from(to.atStartOfDay(zone).toInstant()), 'A',
                new ArrayList<>(providerNos));
        Map<String, Set<LocalDate>> days = new HashMap<>();
        for (ScheduleDate row : rows) {
            Date date = row.getDate();
            if (date != null && row.getProviderNo() != null) {
                // A DATE column arrives as java.sql.Date, whose toInstant() always throws.
                days.computeIfAbsent(row.getProviderNo(), provider -> new HashSet<>()).add(
                        date instanceof java.sql.Date sqlDate ? sqlDate.toLocalDate()
                                : date.toInstant().atZone(zone).toLocalDate());
            }
        }
        return Optional.of(days);
    }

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
    public DayWorkSchedule getDayWorkSchedule(String providerNo, Calendar date) {
        // algorithm
        //----------
        // select entries from scheduledate for the given day/provider where status = 'A' (for active?)
        // "hour" setting is the template to apply, i.e. template name
        // select entry from scheduletemplate to get the template to apply for the given day
        // timecode is a breakdown of the day into equal slots, where _ means nothing and some letter means a code in scheduletemplatecode
        // The only way to know the duration of the time code is to divide it up, i.e. minutes_per_day/timecode.length, i.e. 1440 minutes per second / 96 length = 15 minutes per slot.
        // For each time slot, then look up the scheduletemplatecode

        DayWorkSchedule dayWorkSchedule = new DayWorkSchedule();

        ScheduleHoliday scheduleHoliday = scheduleHolidayDao.find(date.getTime());
        dayWorkSchedule.setHoliday(scheduleHoliday != null);

        ScheduleDate scheduleDate = scheduleDateDao.findByProviderNoAndDate(providerNo, date.getTime());
        if (scheduleDate == null) {
            logger.debug("No scheduledate for date requested. providerNo=" + providerNo + ", date=" + date.getTime());
            return (null);
        }
        if (!hasWorkingHours(scheduleDate)) return dayWorkSchedule;
        ScheduleTemplate scheduleTemplate = resolveTemplate(providerNo, scheduleDate.getHour());
        // An empty or malformed day cannot describe a set of equal minute slots.
        if (scheduleTemplate != null && isValidGrid(scheduleTemplate.getTimecode())) {
            String timecode = scheduleTemplate.getTimecode();
            int timeSlotDuration = MINUTES_PER_DAY / timecode.length();
            dayWorkSchedule.setTimeSlotDurationMin(timeSlotDuration);

            // Template indices are local clock times. Adding elapsed minutes to midnight
            // shifts every slot after a spring or autumn clock change by an hour.
            ZoneId zone = ZoneId.systemDefault();
            LocalDate day = date.toInstant().atZone(zone).toLocalDate();
            for (int i = 0; i < timecode.length(); i++) {
                char code = timecode.charAt(i);
                if (!isWorkingSlot(code)) continue;
                LocalDateTime slot = day.atStartOfDay().plusMinutes((long) i * timeSlotDuration);
                if (!zone.getRules().getValidOffsets(slot).isEmpty()) {
                    // The appointment table has local DATE and TIME columns with no offset.
                    // Offer a repeated wall time only once, choosing its later occurrence
                    // so a booking can continue into the next hour without moving backwards.
                    var instant = slot.atZone(zone).withLaterOffsetAtOverlap();
                    dayWorkSchedule.getTimeSlots().put(GregorianCalendar.from(instant), code);
                }
            }
        }

        // This method will not log access as the schedule is not private medical data.
        return (dayWorkSchedule);
    }

    private static boolean hasWorkingHours(ScheduleDate schedule) {
        return schedule != null && (schedule.getAvailable() == '1' || schedule.getAvailable() == 'Y')
                && schedule.getHour() != null && !schedule.getHour().isBlank();
    }

    private static boolean isValidGrid(String codes) {
        return codes != null && !codes.isBlank() && MINUTES_PER_DAY % codes.length() == 0;
    }

    private ScheduleTemplate resolveTemplate(String providerNo, String name) {
        ScheduleTemplate personal = scheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(providerNo, name));
        if (personal != null) return personal;
        return scheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(
                ScheduleTemplatePrimaryKey.DODGY_FAKE_PROVIDER_NO_USED_TO_HOLD_PUBLIC_TEMPLATES, name));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isProviderAvailable(String providerNo, LocalDate day, LocalTime start, LocalTime end) {
        return start.isBefore(end) && hasWorkingWindow(providerNo, day, start, end, null, Set.of())
                && !oscarAppointmentDao.hasBooking(providerNo, java.sql.Date.valueOf(day),
                        java.sql.Time.valueOf(start), java.sql.Time.valueOf(end));
    }

    private boolean isActiveProvider(String providerNo) {
        var provider = providerDao.getProvider(providerNo);
        return provider != null && "1".equals(provider.getStatus());
    }

    private boolean hasWorkingWindow(String providerNo, LocalDate day, LocalTime start, LocalTime end,
                                     Character offeredCode, Set<Character> allowedCodes) {
        if (!isActiveProvider(providerNo)) return false;
        Date date = java.sql.Date.valueOf(day);
        if (scheduleHolidayDao.find(date) != null) return false;
        ScheduleDate schedule = scheduleDateDao.findByProviderNoAndDate(providerNo, date);
        if (!hasWorkingHours(schedule)) return false;
        ScheduleTemplate template = resolveTemplate(providerNo, schedule.getHour());
        return template != null && coversInterval(template.getTimecode(), start, end, offeredCode, allowedCodes)
                && !crossesClockGap(day.atTime(start), day.atTime(end));
    }

    static boolean crossesClockGap(LocalDateTime start, LocalDateTime end) {
        ZoneId zone = ZoneId.systemDefault();
        if (zone.getRules().getValidOffsets(start).isEmpty()) return true;
        var next = zone.getRules().nextTransition(start.atZone(zone).toInstant());
        return next != null && next.isGap() && next.getDateTimeBefore().isBefore(end);
    }

    private static boolean isWorkingSlot(char code) {
        return code != '_' && !Character.isWhitespace(code);
    }

    private static boolean cancelledOrAbsent(String status) {
        // S and V are suffixes on the primary status, e.g. CS or NV.
        return status != null && (status.startsWith(AppointmentStatus.APPOINTMENT_STATUS_CANCELLED)
                || status.startsWith(AppointmentStatus.APPOINTMENT_STATUS_NO_SHOW));
    }

    private static LocalTime clinicTime(Date time) {
        return new java.sql.Time(time.getTime()).toLocalTime().withSecond(0);
    }

    @Override
    @Transactional(readOnly = true)
    public BitSet getOccupiedMinutes(String providerNo, Date day) {
        if (!isActiveProvider(providerNo)) {
            BitSet blocked = new BitSet(MINUTES_PER_DAY);
            blocked.set(0, MINUTES_PER_DAY);
            return blocked;
        }
        // Read all statuses. SQL comparisons can discard NULL and case-sensitive custom statuses.
        return occupiedMinutes(oscarAppointmentDao.findDayForAvailability(providerNo, day), day);
    }

    private static BitSet occupiedMinutes(List<Appointment> appointments, Date day) {
        BitSet occupied = new BitSet(MINUTES_PER_DAY);
        // UI, REST, HL7 and BookingWs store the last occupied minute. A 09:00 half hour
        // occupies 09:00 through 09:29, leaving 09:30 free.
        for (Appointment appointment : appointments) {
            // Match hasBooking: only the exact deletion code frees a slot.
            if ("D".equals(appointment.getStatus()) || cancelledOrAbsent(appointment.getStatus())) continue;
            if (appointment.getStartTime() == null || appointment.getEndTime() == null) {
                occupied.set(0, MINUTES_PER_DAY);
                break;
            }
            int from = clinicTime(appointment.getStartTime()).toSecondOfDay() / 60;
            int through = clinicTime(appointment.getEndTime()).toSecondOfDay() / 60;
            if (through >= from) {
                occupied.set(from, through + 1);
            } else if (appointment.getAppointmentDate() == null) {
                occupied.set(0, MINUTES_PER_DAY);
                break;
            } else if (new java.sql.Date(appointment.getAppointmentDate().getTime()).toLocalDate()
                    .equals(new java.sql.Date(day.getTime()).toLocalDate())) {
                // A visit ending before its start clock continues into the next day.
                occupied.set(from, MINUTES_PER_DAY);
            } else {
                occupied.set(0, through + 1);
            }
        }
        return occupied;
    }

    private boolean isUnoccupied(String providerNo, Date date, LocalTime start, LocalTime last) {
        BitSet occupied = occupiedMinutes(oscarAppointmentDao.findDayForBooking(providerNo, date), date);
        int next = occupied.nextSetBit(start.toSecondOfDay() / 60);
        return next < 0 || next > last.toSecondOfDay() / 60;
    }

    private static boolean coversInterval(String codes, LocalTime start, LocalTime end,
                                          Character offeredCode, Set<Character> allowedCodes) {
        // Index the local wall-clock grid directly, including on daylight-saving days.
        if (!isValidGrid(codes)) return false;
        int minutesPerSlot = MINUTES_PER_DAY / codes.length();
        int first = start.toSecondOfDay() / 60 / minutesPerSlot;
        if (offeredCode != null && (start.toSecondOfDay() % (60 * minutesPerSlot) != 0
                || codes.charAt(first) != offeredCode)) return false;
        int last = (end.toSecondOfDay() - 1) / 60 / minutesPerSlot;
        for (int i = first; i <= last; i++) {
            char code = codes.charAt(i);
            if (!isWorkingSlot(code) || (offeredCode != null && !allowedCodes.contains(code))) return false;
        }
        return true;
    }

    public List<Appointment> getDayAppointments(LoggedInInfo loggedInInfo, String providerNo, Date date) {
        List<Appointment> appointments = oscarAppointmentDao.findByProviderAndDayandNotStatus(providerNo, date, AppointmentStatus.APPOINTMENT_STATUS_CANCELLED);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getDayAppointments", "appointments for providerNo=" + providerNo + ", appointments for date=" + date);

        return (appointments);
    }

    public List<Appointment> getDayAppointments(LoggedInInfo loggedInInfo, String providerNo, Calendar date) {
        return getDayAppointments(loggedInInfo, providerNo, date.getTime());
    }

    public List<ScheduleTemplateCode> getScheduleTemplateCodes() {
        // This method will not log access as the codes are not private medical data.
        return scheduleTemplateCodeDao.findAll();
    }

    public List<AppointmentType> getAppointmentTypes() {
        // This method will not log access as the appointment types are not private medical data.
        return appointmentTypeDao.listAll();
    }

    @Override
    @Transactional
    public boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment, char offeredCode) {
        return ScheduleManager.super.bookIfUnoccupied(caller, security, appointment, offeredCode);
    }

    @Override
    @Transactional
    public boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment,
                                    char offeredCode, Set<Character> allowedCodes) {
        return ScheduleManager.super.bookIfUnoccupied(caller, security, appointment, offeredCode, allowedCodes);
    }

    @Override
    @Transactional
    public boolean bookIfUnoccupied(LoggedInInfo caller, Security security, Appointment appointment,
                                    char offeredCode, Set<Character> allowedCodes,
                                    java.util.function.BooleanSupplier withinBookingWindow) {
        String provider = appointment.getProviderNo();
        // Serialize SOAP bookings for the selected provider. Check before inserting anything,
        // so a failed conflict read cannot leave a successful or orphaned booking.
        if (!scheduleDateDao.lockProviderForScheduleChange(provider)) {
            throw new IllegalArgumentException("Unknown booking provider");
        }
        LocalTime start = clinicTime(appointment.getStartTime());
        LocalTime through = clinicTime(appointment.getEndTime());
        // The offered slot may predate a closure or schedule edit. Recheck it after
        // acquiring the same provider lock used by schedule overrides.
        LocalDate day = new java.sql.Date(appointment.getAppointmentDate().getTime()).toLocalDate();
        LocalTime end = through.equals(LocalTime.of(23, 59)) ? LocalTime.MAX : through.plusMinutes(1);
        if (through.isBefore(start) || !hasWorkingWindow(provider, day, start, end, offeredCode, allowedCodes)
                || !isUnoccupied(provider, java.sql.Date.valueOf(day), start, through)
                || !withinBookingWindow.getAsBoolean()) {
            return false;
        }
        addAppointment(caller, security, appointment);
        return true;
    }

    @Override
    @Transactional
    public void addAppointment(LoggedInInfo loggedInInfo, Security security, Appointment appointment) {
        appointment.setCreatorSecurityId(security.getSecurityNo());
        appointment.setCreator(security.getUserName());

        oscarAppointmentDao.persist(appointment);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.addAppointment",
                APPOINTMENT_ID_AUDIT_PREFIX + appointment.getId() + ";demographicNo=" + appointment.getDemographicNo()
                        + ";providerNo=" + io.github.carlos_emr.carlos.utility.LogSafe.sanitize(appointment.getProviderNo()));
    }

    public List<Appointment> getAppointmentsForPatient(LoggedInInfo loggedInInfo, Integer demographicId, int startIndex, int itemsToReturn) {
        List<Appointment> results = oscarAppointmentDao.findByDemographicId(demographicId, startIndex, itemsToReturn);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointmentsForPatient", "appointments for demographicId=" + demographicId + ", startIndex=" + startIndex + ", itemsToReturn=" + itemsToReturn);

        return (results);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<Appointment> getAppointmentsByProgramProviderDemographicDate(LoggedInInfo actor, Integer programId,
            String providerNo, Integer demographicId, Calendar after, int limit) {
        requireAppointmentRead(actor);
        if (limit == 0) return new ArrayList<>();
        if (after == null) throw new IllegalArgumentException("Schedule update timestamp is required");
        List<Appointment> rows = filteredUpdates(actor, programId, providerNo, demographicId).timestampOnly(after.getTime(), limit);
        logFilteredUpdates(actor, programId, providerNo, demographicId, after.getTime());
        return rows;
    }

    public Appointment getAppointment(LoggedInInfo loggedInInfo, Integer appointmentId) {
        Appointment result = oscarAppointmentDao.find(appointmentId);

        //--- log action ---
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointment", APPOINTMENT_ID_AUDIT_PREFIX + appointmentId);
        }

        return (result);
    }

    /**
     * Audits an appointment edit under the appointment and its patient, with the client address.
     * REST clients save through this manager; the classic Edit Appointment form writes the same
     * audit contract inside its transaction after confirming its full-state edit version. A row
     * without the patient cannot be found from the patient's audit trail. The action name and the
     * {@code appointmentId=N} data are unchanged for readers of earlier rows; an edit that changed
     * the status also names the new one ({@code ; status=C}), never the reason, notes or name. A
     * slot that names no patient ({@code demographic_no} 0) is filed under none. This is the one
     * audit row of an edit: callers do not write another.
     *
     * @param newStatus the status the edit set, or {@code null} when it left the status as it was
     */
    private static void auditUpdate(LoggedInInfo loggedInInfo, Appointment appointment, String newStatus,
            AppointmentUpdateAction auditAction) {
        String appointmentId = String.valueOf(appointment.getId());
        String patientId = appointment.getDemographicNo() > 0 ? String.valueOf(appointment.getDemographicNo()) : null;
        if (auditAction == AppointmentUpdateAction.UPDATE) {
            String data = APPOINTMENT_ID_AUDIT_PREFIX + appointmentId + (newStatus == null ? "" : "; status=" + newStatus);
            LogAction.addLogSynchronous(loggedInInfo, auditAction.auditName(), LogConst.CON_APPT,
                    appointmentId, patientId, data);
        } else {
            LogAction.addLogStrict(loggedInInfo, auditAction.auditName(), LogConst.CON_APPT,
                    appointmentId, patientId, "id=" + appointmentId);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Legacy edits retain the privilege check, row lock and transactional archive;
     * a supplied token additionally requires the client's read version to match.</p>
     */
    @Override
    @Transactional
    public Appointment updateAppointment(LoggedInInfo loggedInInfo, Integer appointmentId,
            String expectedVersion, Consumer<Appointment> edit) {
        return updateAppointment(loggedInInfo, appointmentId, expectedVersion, AppointmentUpdateAction.UPDATE, edit);
    }

    @Override
    @Transactional
    public Appointment updateAppointment(LoggedInInfo loggedInInfo, Integer appointmentId,
            String expectedVersion, AppointmentUpdateAction auditAction, Consumer<Appointment> edit) {
        java.util.Objects.requireNonNull(auditAction, "Appointment audit action required");
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "w", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        // Legacy REST clients do not send a version. Keep their last-writer-wins
        // contract while using the same locked, audited update path as versioned clients.
        boolean hasVersion = expectedVersion != null && !expectedVersion.isBlank();
        Appointment current = oscarAppointmentDao.findForUpdate(appointmentId);
        if (current == null) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.NOT_FOUND);
        }
        AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, current.getDemographicNo(), "w");
        if (hasVersion && !current.getEditVersion().equals(expectedVersion)) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        }
        if (!hasVersion) {
            logger.debug("Appointment update without editVersion uses legacy last-writer-wins behavior; "
                    + "clients should echo editVersion to enable conflict detection");
        }
        // Archive the unmodified locked row. Validation, archive and mutation share this
        // transaction: a rejected edit or failed flush cannot leave a stray archive behind.
        appointmentArchiveDao.archiveAppointment(current);
        String statusBefore = current.getStatus();
        edit.accept(current);
        AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, current.getDemographicNo(), "w");
        current.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        oscarAppointmentDao.merge(current);
        // Run the version callback before serializing the response token.
        oscarAppointmentDao.flush();
        auditUpdate(loggedInInfo, current,
                java.util.Objects.equals(statusBefore, current.getStatus()) ? null : current.getStatus(), auditAction);
        return current;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The lock, the version comparison, the archive row and the removal share one transaction,
     * so a refused removal leaves no stray archive row behind. The caller writes the audit entry
     * ({@code Appointment.delete} / {@code Appointment.cut}), as the form's actions always have.</p>
     */
    @Override
    @Transactional
    public Appointment removeAppointment(LoggedInInfo loggedInInfo, Integer appointmentId, String expectedVersion) {
        return removeAppointment(loggedInInfo, appointmentId, expectedVersion, appointment -> { });
    }

    @Override
    @Transactional
    public Appointment removeAppointment(LoggedInInfo loggedInInfo, Integer appointmentId, String expectedVersion,
            java.util.function.Consumer<Appointment> prepare) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "d", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
        boolean hasVersion = expectedVersion != null && !expectedVersion.isBlank();
        Appointment current = oscarAppointmentDao.findForUpdate(appointmentId);
        if (current == null) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.NOT_FOUND);
        }
        AppointmentPatientAccess.require(loggedInInfo, securityInfoManager, current.getDemographicNo(), "d");
        if (hasVersion && !current.getEditVersion().equals(expectedVersion)) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        }
        prepare.accept(current);
        // The archive row names who removed an appointment nobody had edited since it was booked.
        if (current.getLastUpdateUser() == null || current.getLastUpdateUser().isEmpty()) {
            current.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        }
        appointmentArchiveDao.archiveAppointment(current);
        oscarAppointmentDao.remove(current);
        return current;
    }

    public List<Appointment> getAppointmentsForDateRangeAndProvider(LoggedInInfo loggedInInfo, Date startTime, Date endTime, String providerNo) {
        List<Appointment> appointments = oscarAppointmentDao.findByDateRangeAndProvider(startTime, endTime, providerNo);

        //--- log action ---
        LogAction.addLogSynchronous(loggedInInfo, "AppointmentManager.getAppointmentsForDateRangeAndProvider", "appointments for providerNo=" + providerNo + ", appointments for " + startTime + " to: " + endTime);

        return (appointments);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<Appointment> getAppointmentUpdatedAfterDate(LoggedInInfo actor, Date after, int limit) {
        requireAppointmentRead(actor);
        if (limit == 0) return new ArrayList<>();
        List<Appointment> rows = currentUpdates(actor).timestampOnly(after, limit);
        LogAction.addLogSynchronous(actor, "ScheduleManager.getAppointmentUpdatedAfterDate", "updatedAfterThisDateExclusive=" + after);
        return rows;
    }

    public List<Appointment> getAppointmentByDemographicIdUpdatedAfterDate(LoggedInInfo loggedInInfo, Integer demographicId, Date updatedAfterThisDateExclusive) {
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, String.valueOf(demographicId), "_appointment", "r");
        List<Appointment> results = oscarAppointmentDao.findByDemographicIdUpdateDate(demographicId, updatedAfterThisDateExclusive);
        LogAction.addLogSynchronous(loggedInInfo, "ScheduleManager.getAppointmentByDemographicIdUpdatedAfterDate", "demographicId=" + demographicId + " updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive);
        return (results);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<AppointmentArchive> getAppointmentArchiveUpdatedAfterDate(LoggedInInfo actor, Date after, int limit) {
        requireAppointmentRead(actor);
        if (limit == 0) return new ArrayList<>();
        List<AppointmentArchive> rows = archiveUpdates(actor).timestampOnly(after, limit);
        LogAction.addLogSynchronous(actor, "ScheduleManager.getAppointmentArchiveUpdatedAfterDate", "updatedAfterThisDateExclusive=" + after);
        return rows;
    }

    public List<AppointmentStatus> getAppointmentStatuses(LoggedInInfo loggedInInfo) {
        List<AppointmentStatus> results = appointmentStatusDao.findAll(0, 100);

        if (results.size() >= 100) {
            logger.error("We reached a hard coded limit, why >100 statuses?");
        }

        LogAction.addLogSynchronous(loggedInInfo, "ScheduleManager.getAppointmentStatuses", null);

        return (results);
    }

    public List<Integer> getAllDemographicIdByProgramProvider(LoggedInInfo loggedInInfo, Integer programId, String providerNo) {
        List<Integer> results = oscarAppointmentDao.findAllDemographicIdByProgramProvider(programId, providerNo);

        LogAction.addLogSynchronous(loggedInInfo, "ScheduleManager.getAllDemographicIdByProgramProvider", "programId=" + programId + ", providerNo=" + providerNo);

        return (results);
    }

    public List<Object[]> listAppointmentsByPeriodProvider(LoggedInInfo loggedInInfo, Date sDate, Date eDate, String providers) {
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd");
        String sDateFormatted = sDate != null ? df.format(sDate) : "";
        String eDateFormatted = eDate != null ? df.format(eDate) : "";
        LogAction.addLogSynchronous(loggedInInfo, "listAppointmentsByPeriodProvider", "/" + sDateFormatted
                + "/" + eDateFormatted + "/" + providers);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }

        List<String> providerNos = new ArrayList<>();
        if (providers != null) {
            for (String prv : providers.split(",")) {
                String trimmed = prv.trim();
                if (!trimmed.isEmpty()) {
                    providerNos.add(trimmed);
                }
            }
        }
        if (providerNos.isEmpty()) {
            return Collections.emptyList();
        }

        List<Object[]> apptsExt = oscarAppointmentDao.listAppointmentsByPeriodProvider(sDate, eDate, providerNos);

        return apptsExt;
    }

    public List<Object[]> listProviderAppointmentCounts(LoggedInInfo loggedInInfo, String sDateStr, String eDateStr) {
        LogAction.addLogSynchronous(loggedInInfo, "listProviderAppointmentCounts", "sDateStr=" + sDateStr + ", eDateStr=" + eDateStr);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_appointment", "r", null)) {
            throw new RuntimeException("Access Denied");
        }

        Date sDate = null;
        Date eDate = null;
        try {
            sDate = IsoDates.parseStrictDate(sDateStr);
            eDate = IsoDates.parseStrictDate(eDateStr);
        } catch (Exception e) {
            throw new WebApplicationException(Response.status(Status.BAD_REQUEST).entity("Path parameter has the wrong format").build());
        }

        List<Object[]> providerCounts = oscarAppointmentDao.listProviderAppointmentCounts(sDate, eDate);

        return providerCounts;
    }

    public boolean removeIfDoubleBooked(LoggedInInfo loggedInInfo, Calendar startTime, Calendar endTime, String providerNo, Appointment appointment) {
        logger.debug("appt saved : " + appointment + ", " + appointment.getStartTimeAsFullDate().getTime() + ", " + appointment.getEndTimeAsFullDate().getTime());

        try {
            // so what we're going to do is check the providers
            // schedule for conflict after we book the appointment.
            // to check, we'll have to scan for anything starting a few hours ahead
            // if there's a conflict, we'll have to cancel the appointment.

            // the get appointments call scans at the granularity of the day, not exact time
            // so we have to do some rounding here.
            Calendar startDoubleBlookingVerifyDate = (Calendar) startTime.clone();
            startDoubleBlookingVerifyDate.add(Calendar.HOUR_OF_DAY, -6);
            startDoubleBlookingVerifyDate.getTimeInMillis();

            Calendar endDoubleBlookingVerifyDate = (Calendar) endTime.clone();
            endDoubleBlookingVerifyDate.add(Calendar.DAY_OF_YEAR, 1);
            endDoubleBlookingVerifyDate.getTimeInMillis();

            logger.debug("appt conflict scan parameters : " + providerNo + ", " + startDoubleBlookingVerifyDate.getTime() + ", " + endDoubleBlookingVerifyDate.getTime());
            List<Appointment> existingAppointments = getAppointmentsForDateRangeAndProvider(loggedInInfo, startDoubleBlookingVerifyDate.getTime(), endDoubleBlookingVerifyDate.getTime(), providerNo);
            long myAppointmentStartTimeMs = appointment.getStartTimeAsFullDate().getTime();
            long myAppointmentEndTimeMs = appointment.getEndTimeAsFullDate().getTime();
            boolean conflict = false;
            for (Appointment tempAppointment : existingAppointments) {
                logger.debug("collision checking existing appt: " + tempAppointment.getId() + ", " + tempAppointment.getStartTimeAsFullDate().getTime() + ", " + tempAppointment.getEndTimeAsFullDate().getTime() + ", " + appointment.getStatus());

                if (tempAppointment.getId().equals(appointment.getId()) || cancelledOrAbsent(appointment.getStatus())
                        || cancelledOrAbsent(tempAppointment.getStatus()))
                    continue;

                // there's 4 cases
                // |--- My appt ---|
                // |--- conflict ---|
                // |--- conflict ---|
                // |----- conflict -----|
                // |- conflict -|
                long tempStartTimeMs = tempAppointment.getStartTimeAsFullDate().getTime();
                if (tempStartTimeMs >= myAppointmentStartTimeMs && tempStartTimeMs < myAppointmentEndTimeMs) {
                    logger.debug("conflict case 1");
                    conflict = true;
                    break;
                }

                long tempEndTimeMs = tempAppointment.getEndTimeAsFullDate().getTime();
                if (tempEndTimeMs > myAppointmentStartTimeMs && tempEndTimeMs <= myAppointmentEndTimeMs) {
                    logger.debug("conflict case 2");
                    conflict = true;
                    break;
                }

                if (tempStartTimeMs <= myAppointmentStartTimeMs && tempEndTimeMs >= myAppointmentEndTimeMs) {
                    logger.debug("conflict case 3");
                    conflict = true;
                    break;
                }

                logger.debug("no conflict");
            }

            logger.debug("conflict flag : " + conflict);
            if (conflict) {
                appointmentManager.deleteAppointment(loggedInInfo, appointment.getId());
                return true;
            }
        } catch (Exception e) {
            throw new IllegalStateException("Could not verify appointment conflicts", e);
        }
        return false;
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    @Override
    public AppointmentUpdatePage<Appointment> getAppointmentUpdatedPage(LoggedInInfo actor, Date after, int afterId, int limit) {
        requireAppointmentRead(actor);
        return currentUpdatePage(actor, after, afterId, limit);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    @Override
    public AppointmentUpdatePage<AppointmentArchive> getAppointmentArchiveUpdatedPage(LoggedInInfo actor, Date after, int afterId, int limit) {
        requireAppointmentRead(actor);
        return archiveUpdatePage(actor, after, afterId, limit);
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    @Override
    public AppointmentUpdatePage<Appointment> getAppointmentsByProgramProviderDemographicPage(LoggedInInfo actor,
            Integer programId, String providerNo, Integer demographicId, Date after, int afterId, int limit) {
        requireAppointmentRead(actor);
        return filteredUpdatePage(actor, programId, providerNo, demographicId, after, afterId, limit);
    }

    private AppointmentUpdatePage<Appointment> currentUpdatePage(LoggedInInfo actor, Date after, int afterId, int limit) {
        var page = currentUpdates(actor).page(after, afterId, limit);
        LogAction.addLogSynchronous(actor, "ScheduleManager.getAppointmentUpdatedAfterDate", "updatedAfterThisDateExclusive=" + after);
        return page;
    }

    /** Current appointments in update order, filtered by patient access. */
    private AppointmentUpdatePages.Source<Appointment> currentUpdates(LoggedInInfo actor) {
        return new AppointmentUpdatePages.Source<>(
                (position, batch) -> oscarAppointmentDao.findByUpdateDateAndId(new Date(position.millis()), position.id(), batch),
                rows -> AppointmentPatientAccess.readable(actor, securityInfoManager,
                        rows, Appointment::getDemographicNo),
                Appointment::getUpdateDateTime, Appointment::getId);
    }

    private AppointmentUpdatePage<AppointmentArchive> archiveUpdatePage(LoggedInInfo actor, Date after, int afterId, int limit) {
        var page = archiveUpdates(actor).page(after, afterId, limit);
        LogAction.addLogSynchronous(actor, "ScheduleManager.getAppointmentArchiveUpdatedAfterDate", "updatedAfterThisDateExclusive=" + after);
        return page;
    }

    private AppointmentUpdatePages.Source<AppointmentArchive> archiveUpdates(LoggedInInfo actor) {
        return new AppointmentUpdatePages.Source<>(
                (position, batch) -> appointmentArchiveDao.findByUpdateDateAndId(new Date(position.millis()), position.id(), batch),
                rows -> AppointmentPatientAccess.readable(actor, securityInfoManager, rows, AppointmentArchive::getDemographicNo),
                AppointmentArchive::getUpdateDateTime, AppointmentArchive::getId);
    }

    private AppointmentUpdatePage<Appointment> filteredUpdatePage(LoggedInInfo actor, Integer programId, String providerNo,
            Integer demographicId, Date after, int afterId, int limit) {
        var page = filteredUpdates(actor, programId, providerNo, demographicId).page(after, afterId, limit);
        logFilteredUpdates(actor, programId, providerNo, demographicId, after);
        return page;
    }

    private AppointmentUpdatePages.Source<Appointment> filteredUpdates(LoggedInInfo actor, Integer programId, String providerNo, Integer demographicId) {
        return new AppointmentUpdatePages.Source<>(
                (position, batch) -> oscarAppointmentDao.findByProgramProviderDemographicDateAndId(
                        programId, providerNo, demographicId, new Date(position.millis()), position.id(), batch),
                rows -> AppointmentPatientAccess.readable(actor, securityInfoManager, rows, Appointment::getDemographicNo),
                Appointment::getUpdateDateTime, Appointment::getId);
    }

    private void requireAppointmentRead(LoggedInInfo actor) {
        if (actor == null || !securityInfoManager.hasPrivilege(actor, "_appointment", "r", null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
    }

    private void logFilteredUpdates(LoggedInInfo actor, Integer programId, String providerNo, Integer demographicId, Date after) {
        LogAction.addLogSynchronous(actor, "AppointmentManager.getAppointmentsByProgramProviderPatientDate",
                "programId=" + programId + ", providerNo=" + providerNo + ", demographicId=" + demographicId + ", updatedAfter=" + after);
    }

}
