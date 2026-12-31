/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Archives and acknowledges new appointments, all of them or none. */
@Service
public class AppointmentDaySheetService {
    private final OscarAppointmentDao appointments;
    private final AppointmentArchiveDao archives;

    public AppointmentDaySheetService(OscarAppointmentDao appointments, AppointmentArchiveDao archives) {
        this.appointments = appointments;
        this.archives = archives;
    }

    /**
     * Acknowledges the appointments of a day sheet that the user may see and has seen. Each prior version is archived in
     * the same transaction; rows edited or acknowledged since selection are omitted.
     */
    @Transactional
    public List<AppointmentDaySheetRow> acknowledge(List<AppointmentDaySheetRow> rows, String updatedBy) {
        Set<Integer> acknowledged = new HashSet<>();
        // A stable lock order avoids inverted locks when two users select different report sorts.
        for (AppointmentDaySheetRow row : rows.stream()
                .sorted(Comparator.comparing(AppointmentDaySheetRow::appointmentNo)).toList()) {
            Appointment appointment = appointments.findForUpdate(row.appointmentNo());
            if (appointment == null || !"t".equals(appointment.getStatus())
                    || !Objects.equals(row.providerNo(), appointment.getProviderNo())
                    || !Objects.equals(row.editVersion(), appointment.getEditVersion())
                    || !Objects.equals(row.date(), ConversionUtils.toDateString(appointment.getAppointmentDate()))) {
                continue;
            }
            archives.archiveAppointment(appointment);
            appointment.setStatus("T");
            appointment.setLastUpdateUser(updatedBy);
            appointment.setUpdateDateTime(new Date());
            appointments.merge(appointment);
            acknowledged.add(row.appointmentNo());
        }
        return rows.stream().filter(row -> acknowledged.contains(row.appointmentNo())).toList();
    }
}
