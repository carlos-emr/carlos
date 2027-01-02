/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.appointment.web.AppointmentGroupRow;
import io.github.carlos_emr.carlos.commn.OtherIdManager;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OtherIdDAO;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.OtherId;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Books, changes, cancels and deletes the appointments that several providers have at the same time.
 *
 * <p>Update, Cancel and Delete are one transaction each. It locks the providers who get a booking, then the appointments
 * in the order of their numbers, as every booking does, and reads what it changes after that. If one of the appointments
 * is no longer the one that the page showed, an {@link AppointmentUpdateException} refuses the whole action.</p>
 *
 * <p>The page's one-time token has to learn when something is stored: each method calls {@code storageStarted} before the
 * first row is stored, or before the transaction of what it stored commits. The answer is whether anything was stored.</p>
 *
 * @since 2026-12-31
 */
@Service
public class AppointmentGroupService {
    private static final String MC_NUMBER = "appt_mc_number";

    private final OscarAppointmentDao appointments;
    private final AppointmentArchiveDao archives;
    private final ScheduleDateDao schedules;
    private final OtherIdDAO otherIds;
    private final SecurityInfoManager rights;
    private final PlatformTransactionManager transactionManager;

    public AppointmentGroupService(OscarAppointmentDao appointments, AppointmentArchiveDao archives, ScheduleDateDao schedules,
                                   OtherIdDAO otherIds, SecurityInfoManager rights,
                                   PlatformTransactionManager transactionManager) {
        this.appointments = appointments;
        this.archives = archives;
        this.schedules = schedules;
        this.otherIds = otherIds;
        this.rights = rights;
        this.transactionManager = transactionManager;
    }

    /** Books an appointment for each row. Each is stored in its own transaction: if one fails, the earlier ones stay. */
    public boolean add(LoggedInInfo user, AppointmentForm form, List<AppointmentGroupRow> rows, int program,
                       Runnable storageStarted) {
        requireRight(user, "w");
        AppointmentPatientAccess.require(user, rights, form.patient(), "w");
        TransactionTemplate each = new TransactionTemplate(transactionManager);
        each.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (AppointmentGroupRow row : rows) {
            each.executeWithoutResult(status -> {
                storageStarted.run();
                AppointmentAuditRows audit = new AppointmentAuditRows();
                book(user, form, row, program, audit);
                audit.writeAfterCommit(user);
            });
        }
        return !rows.isEmpty();
    }

    /** Replaces the appointment of each row by a new one with the fields of the form; a row without one gets one. */
    @Transactional
    public boolean update(LoggedInInfo user, AppointmentForm form, List<AppointmentGroupRow> rows, int program,
                          Runnable storageStarted) {
        requireRight(user, "w");
        requireRight(user, "u");
        AppointmentPatientAccess.require(user, rights, form.patient(), "w");
        lockProviders(rows);
        Map<Integer, Appointment> stored = lockAppointments(user, form, rows, "w");
        if (rows.isEmpty()) {
            return false;
        }
        AppointmentAuditRows audit = new AppointmentAuditRows();
        stored.values().forEach(appointment -> remove(appointment, audit));
        rows.forEach(row -> book(user, form, row, program, audit));
        return finish(user, audit, storageStarted);
    }

    /** Gives the stored appointments of the rows the status "cancelled". A row without one is left out. */
    @Transactional
    public boolean cancel(LoggedInInfo user, AppointmentForm form, List<AppointmentGroupRow> rows, Runnable storageStarted) {
        requireRight(user, "w");
        requireRight(user, "u");
        Map<Integer, Appointment> stored = lockAppointments(user, form, rows, "w");
        if (stored.isEmpty()) {
            return false;
        }
        AppointmentAuditRows audit = new AppointmentAuditRows();
        for (Appointment appointment : stored.values()) {
            archives.archiveAppointment(appointment);
            appointment.setStatus("C");
            appointment.setLastUpdateUser(user.getLoggedInProviderNo());
            appointments.merge(appointment);
            audit.add(LogConst.UPDATE, appointment, "status=C");
        }
        return finish(user, audit, storageStarted);
    }

    /** Removes the stored appointments of the rows. A row without one is left out. */
    @Transactional
    public boolean delete(LoggedInInfo user, AppointmentForm form, List<AppointmentGroupRow> rows, Runnable storageStarted) {
        requireRight(user, "w");
        requireRight(user, "d");
        Map<Integer, Appointment> stored = lockAppointments(user, form, rows, "d");
        if (stored.isEmpty()) {
            return false;
        }
        AppointmentAuditRows audit = new AppointmentAuditRows();
        stored.values().forEach(appointment -> remove(appointment, audit));
        return finish(user, audit, storageStarted);
    }

    /** @return true, because the rows are stored */
    private static boolean finish(LoggedInInfo user, AppointmentAuditRows audit, Runnable storageStarted) {
        storageStarted.run();
        audit.writeAfterCommit(user);
        return true;
    }

    private void requireRight(LoggedInInfo user, String right) {
        if (!rights.hasPrivilege(user, "_appointment", right, null)) {
            throw new SecurityException("missing required sec object (_appointment)");
        }
    }

    private void lockProviders(List<AppointmentGroupRow> rows) {
        for (String provider : rows.stream().map(row -> StringUtils.defaultString(row.providerNo()))
                .collect(Collectors.toCollection(TreeSet::new))) {
            if (provider.isBlank() || !schedules.lockProviderForScheduleChange(provider)) {
                throw new SecurityException("Unknown target provider");
            }
        }
    }

    /**
     * Locks the stored appointments of the rows and checks each: whether the user may change the appointments of its
     * patient, and whether it is still what the page showed.
     *
     * @return the appointments by their numbers, in this order
     */
    private Map<Integer, Appointment> lockAppointments(LoggedInInfo user, AppointmentForm form, List<AppointmentGroupRow> rows,
                                                       String right) {
        Map<Integer, String> shown = shownVersions(form, rows);
        Map<Integer, Appointment> stored = new TreeMap<>();
        for (Integer number : rows.stream().map(AppointmentGroupRow::appointmentNo).filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new))) {
            Appointment appointment = appointments.findForUpdate(number);
            if (appointment == null) {
                if (shown.containsKey(number)) {
                    throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
                }
                throw new SecurityException("Missing group appointment");
            }
            AppointmentPatientAccess.require(user, rights, appointment.getDemographicNo(), right);
            stored.put(number, appointment);
        }
        shown.forEach((number, version) -> {
            Appointment appointment = stored.containsKey(number) ? stored.get(number) : appointments.findForUpdate(number);
            if (appointment == null || !version.equals(appointment.getEditVersion())) {
                throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
            }
        });
        return stored;
    }

    /** @return the versions of the ticked appointments, and of the one whose form led to the page, as they were shown */
    private static Map<Integer, String> shownVersions(AppointmentForm form, List<AppointmentGroupRow> rows) {
        Map<Integer, String> versions = new HashMap<>();
        for (AppointmentGroupRow row : rows) {
            if (row.appointmentNo() != null && row.version() != null) {
                versions.put(row.appointmentNo(), row.version());
            }
        }
        if (form.appointment_no() != null && form.version() != null) {
            versions.put(form.appointment_no(), form.version());
        }
        return versions;
    }

    private void remove(Appointment appointment, AppointmentAuditRows audit) {
        archives.archiveAppointment(appointment);
        audit.add(LogConst.DELETE, appointment, null);
        appointments.remove(appointment.getId());
    }

    private void book(LoggedInInfo user, AppointmentForm form, AppointmentGroupRow row, int program, AppointmentAuditRows audit) {
        Appointment booking = new Appointment();
        booking.setProviderNo(row.providerNo());
        booking.setAppointmentDate(ConversionUtils.fromDateString(form.appointment_date()));
        booking.setStartTime(ConversionUtils.fromTimeStringNoSeconds(form.start_time()));
        booking.setEndTime(ConversionUtils.fromTimeStringNoSeconds(form.end_time()));
        booking.setName(form.keyword());
        booking.setNotes(form.notes());
        booking.setReason(form.reason());
        booking.setLocation(form.location());
        booking.setResources(form.resources());
        booking.setType(form.type());
        booking.setStyle(form.style());
        booking.setBilling(form.billing());
        booking.setStatus(form.status());
        booking.setCreateDateTime(new Date());
        booking.setCreator(user.getLoggedInProvider().getFormattedName());
        booking.setRemarks(form.remarks());
        booking.setDemographicNo(row.withPatient() ? form.patient() : 0);
        booking.setProgramId(program);
        booking.setUrgency(form.urgency());
        booking.setReasonCode(form.reasonCode());
        appointments.persist(booking);
        audit.add(LogConst.ADD, booking, null);
        if (StringUtils.isNotBlank(form.appt_mc_number())) {
            otherIds.save(new OtherId(OtherIdManager.APPOINTMENT, booking.getId(), MC_NUMBER, form.appt_mc_number()));
        }
    }
}
