/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.appointment.web.RecurrenceForm;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Atomic recurring-booking operations using the existing series identity (no schema change). */
@Service
public class RecurringAppointmentService {
    /** What is done with the appointments of a series. */
    public enum Operation { ADD, UPDATE, CANCEL, DELETE }

    private final OscarAppointmentDao appointments;
    private final AppointmentArchiveDao archives;
    private final SecurityInfoManager security;
    private final ScheduleDateDao scheduleDates;

    public RecurringAppointmentService(OscarAppointmentDao appointments, AppointmentArchiveDao archives,
                                       SecurityInfoManager security, ScheduleDateDao scheduleDates) {
        this.appointments = appointments;
        this.archives = archives;
        this.security = security;
        this.scheduleDates = scheduleDates;
    }

    /**
     * All validation and series discovery precede writes; a failure rolls back the entire operation.
     *
     * @return the number of appointments that were booked, changed, cancelled or removed
     * @throws IllegalArgumentException with a message for the user, when the form cannot be applied (nothing is written)
     * @throws AppointmentUpdateException when the form names the version it was rendered from and the
     *         appointment has changed since (nothing is written)
     */
    @Transactional
    public int apply(LoggedInInfo user, Operation operation, AppointmentForm form, RecurrenceForm recurrence, int programId) {
        Integer id = form.appointment_no();
        boolean adding = operation == Operation.ADD;
        boolean deleting = operation == Operation.DELETE;
        boolean editsExisting = !adding || id != null;
        if (user == null || !security.hasPrivilege(user, "_appointment", "w", null)
                || (editsExisting && !deleting && !security.hasPrivilege(user, "_appointment", "u", null))) {
            throw new SecurityException("missing required sec object (_appointment w/u)");
        }
        if (deleting && !security.hasPrivilege(user, "_appointment", "d", null)) {
            throw new SecurityException("missing required sec object (_appointment d)");
        }
        String right = deleting ? "d" : "w";
        Appointment template = template(form, programId, user.getLoggedInProviderNo());
        if (adding || operation == Operation.UPDATE) {
            AppointmentPatientAccess.require(user, security, template.getDemographicNo(), "w");
        }
        LocalDate start = new Date(template.getAppointmentDate().getTime()).toLocalDate();
        LocalDate end;
        try {
            end = LocalDate.parse(StringUtils.defaultString(recurrence.endDate()),
                    DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Choose a valid end date (dd/mm/yyyy).");
        }
        int interval = recurrence.everyNum() == null ? 0 : recurrence.everyNum();
        String unit = recurrence.everyUnit();
        RecurrenceDates.validateRange(start, end, interval, unit);
        List<LocalDate> dates = adding ? RecurrenceDates.between(start, end, interval, unit) : List.of();
        // SOAP locks the provider before the day's appointments. Follow the same order
        // before locking the anchor or its series, since persist also locks the provider.
        if (adding) scheduleDates.lockProviderForScheduleChange(template.getProviderNo());
        Appointment anchor = id == null ? null : appointments.findForUpdate(id);
        if (anchor == null && editsExisting) {
            throw new IllegalArgumentException("This appointment no longer exists. Reopen the schedule.");
        }
        // These fields have no controls in the standard edit form. Absence is
        // not a request to erase existing scheduling/billing metadata.
        if (anchor != null) {
            AppointmentPatientAccess.require(user, security, anchor.getDemographicNo(), right);
            if (form.style() == null) template.setStyle(anchor.getStyle());
            if (form.billing() == null) template.setBilling(anchor.getBilling());
        }
        // The repeat page is opened from the Edit Appointment form and carries its fields and the
        // version they were rendered from. A form another user's change has overtaken must not
        // write those stale fields over the series; the anchor row is locked, so the comparison
        // and the writes below see the same appointment.
        if (anchor != null && form.version() != null && !form.version().equals(anchor.getEditVersion())
                && !alreadyStored(operation, anchor, template)) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        }
        if (anchor != null && !Objects.equals(anchor.getAppointmentDate(), template.getAppointmentDate())) {
            throw new IllegalArgumentException("Save the appointment date before changing its repeats.");
        }
        if (adding && anchor != null && !sameDetails(anchor, template)) {
            throw new IllegalArgumentException("Save changes to the appointment before creating repeats.");
        }
        Appointment identity = anchor == null ? template : anchor;
        // Manage the saved series, including old month-end dates that drifted
        // under GregorianCalendar.add(). Recalculating a new pattern here would
        // silently miss those existing bookings.
        List<Appointment> existing = anchor == null ? List.of()
                : appointments.findRecurringSeries(anchor, Date.valueOf(end));
        if (existing.size() > 366) {
            throw new IllegalArgumentException("This range exceeds 366 appointments. Choose an earlier end date.");
        }
        // Check the complete selection before the first archive, write or deletion.
        for (Appointment occurrence : existing) {
            AppointmentPatientAccess.require(user, security, occurrence.getDemographicNo(), right);
        }
        Set<LocalDate> existingDates = existing.stream()
                .map(a -> new Date(a.getAppointmentDate().getTime()).toLocalDate())
                .collect(java.util.stream.Collectors.toSet());
        List<LocalDate> missing = new ArrayList<>();
        for (LocalDate date : dates) {
            if (!existingDates.contains(date)) missing.add(date);
        }
        AppointmentAuditRows audit = new AppointmentAuditRows();
        if (adding) {
            rejectBlockedDates(identity, missing);
            for (LocalDate date : missing) {
                Appointment occurrence = copy(identity);
                occurrence.setAppointmentDate(Date.valueOf(date));
                appointments.persist(occurrence);
                audit.add(LogConst.ADD, occurrence, null);
            }
            audit.writeAfterCommit(user);
            return missing.size();
        }
        if (existing.isEmpty()) {
            throw new IllegalArgumentException("No matching appointments were found. Reopen the schedule.");
        }
        java.util.Date updated = new java.util.Date();
        // Snapshot all matches first: updating the anchor must not change later series lookups.
        for (Appointment occurrence : existing) {
            archives.archiveAppointment(occurrence);
            if (deleting) {
                audit.add(LogConst.DELETE, occurrence, null);
                appointments.remove(occurrence.getId());
            } else {
                boolean cancel = operation == Operation.CANCEL;
                if (cancel) occurrence.setStatus("C");
                else applyDetails(occurrence, template, form.style() != null, form.billing() != null);
                occurrence.setUpdateDateTime(updated);
                occurrence.setLastUpdateUser(user.getLoggedInProviderNo());
                appointments.merge(occurrence);
                audit.add(LogConst.UPDATE, occurrence, cancel ? "status=C" : null);
            }
        }
        audit.writeAfterCommit(user);
        return existing.size();
    }

    /** Preflights every new occurrence before writing any member of the series. */
    private void rejectBlockedDates(Appointment template, List<LocalDate> dates) {
        if (dates.isEmpty()) return;
        List<java.util.Date> requestedDates = dates.stream().map(date -> (java.util.Date) Date.valueOf(date)).toList();
        if (!appointments.findDoNotBookDates(template, requestedDates).isEmpty()) {
            throw new IllegalArgumentException("A recurring appointment overlaps a Do Not Book slot. Choose another time.");
        }
    }

    private static Appointment template(AppointmentForm form, int programId, String creator) {
        Appointment a = new Appointment();
        try {
            a.setAppointmentDate(Date.valueOf(LocalDate.parse(StringUtils.defaultString(form.appointment_date()))));
            a.setStartTime(Time.valueOf(LocalTime.parse(StringUtils.defaultString(form.start_time()))));
            a.setEndTime(Time.valueOf(LocalTime.parse(StringUtils.defaultString(form.end_time()))));
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Choose a valid appointment date and start/end time.");
        }
        if (a.getEndTime().before(a.getStartTime())) {
            throw new IllegalArgumentException("The appointment must end on the same day, after it starts.");
        }
        if (StringUtils.isBlank(form.provider_no())) throw new IllegalArgumentException("Choose an appointment provider.");
        a.setProviderNo(form.provider_no());
        a.setDemographicNo(form.patient());
        a.setProgramId(programId);
        a.setName(StringUtils.defaultString(form.keyword()));
        a.setNotes(StringUtils.defaultString(form.notes()));
        a.setReason(StringUtils.defaultString(form.reason()));
        a.setLocation(StringUtils.defaultString(form.location()));
        a.setResources(StringUtils.defaultString(form.resources()));
        a.setType(StringUtils.defaultString(form.type()));
        a.setStyle(StringUtils.defaultString(form.style()));
        a.setBilling(StringUtils.defaultString(form.billing()));
        a.setStatus(StringUtils.defaultString(form.status()));
        a.setRemarks(StringUtils.defaultString(form.remarks()));
        a.setUrgency(StringUtils.defaultString(form.urgency()));
        a.setReasonCode(form.reasonCode());
        // Whole seconds match the legacy database precision, shared by every new occurrence.
        a.setCreateDateTime(new java.util.Date(System.currentTimeMillis() / 1000 * 1000));
        a.setCreator(creator);
        return a;
    }

    private static boolean equalText(String first, String second) {
        return Objects.equals(first == null ? "" : first, second == null ? "" : second);
    }

    /**
     * Whether the stored appointment already holds everything this action would write to it.
     *
     * <p>That is how the same user's second click on the button arrives: the first click saved
     * and moved the version on, the second still names the version the page was rendered from.
     * Writing the same values again cannot undo anyone's change, so it is not a conflict, and
     * answering it as one would tell the user their saved change was refused. Any other
     * difference between the form and the stored appointment remains a conflict.</p>
     */
    private static boolean alreadyStored(Operation operation, Appointment anchor, Appointment template) {
        return switch (operation) {
            case UPDATE -> Objects.equals(anchor.getAppointmentDate(), template.getAppointmentDate())
                    && sameDetails(anchor, template);
            case CANCEL -> "C".equals(anchor.getStatus());
            default -> false;
        };
    }

    private static boolean sameDetails(Appointment a, Appointment b) {
        return equalText(a.getProviderNo(), b.getProviderNo()) && a.getDemographicNo() == b.getDemographicNo()
                && Objects.equals(a.getStartTime(), b.getStartTime()) && Objects.equals(a.getEndTime(), b.getEndTime())
                && equalText(a.getName(), b.getName())
                && equalText(Appointment.normalizeLineEndings(a.getNotes()), Appointment.normalizeLineEndings(b.getNotes()))
                && equalText(Appointment.normalizeLineEndings(a.getReason()), Appointment.normalizeLineEndings(b.getReason()))
                && equalText(a.getLocation(), b.getLocation())
                && equalText(a.getResources(), b.getResources()) && equalText(a.getType(), b.getType())
                && equalText(a.getStyle(), b.getStyle()) && equalText(a.getBilling(), b.getBilling())
                && equalText(a.getStatus(), b.getStatus()) && equalText(a.getRemarks(), b.getRemarks())
                && equalText(a.getUrgency(), b.getUrgency()) && Objects.equals(a.getReasonCode(), b.getReasonCode());
    }

    private static void applyDetails(Appointment target, Appointment source, boolean updateStyle, boolean updateBilling) {
        target.setProviderNo(source.getProviderNo());
        target.setStartTime(source.getStartTime());
        target.setEndTime(source.getEndTime());
        target.setName(source.getName());
        target.setDemographicNo(source.getDemographicNo());
        target.setNotes(source.getNotes());
        target.setReason(source.getReason());
        target.setLocation(source.getLocation());
        target.setResources(source.getResources());
        target.setType(source.getType());
        if (updateStyle) target.setStyle(source.getStyle());
        if (updateBilling) target.setBilling(source.getBilling());
        target.setStatus(source.getStatus());
        target.setRemarks(source.getRemarks());
        target.setUrgency(source.getUrgency());
        target.setReasonCode(source.getReasonCode());
    }

    private static Appointment copy(Appointment source) {
        Appointment target = new Appointment();
        applyDetails(target, source, true, true);
        target.setProgramId(source.getProgramId());
        target.setCreateDateTime(source.getCreateDateTime());
        target.setCreator(source.getCreator());
        target.setCreatorSecurityId(source.getCreatorSecurityId());
        target.setBookingSource(source.getBookingSource());
        return target;
    }
}
