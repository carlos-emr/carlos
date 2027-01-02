/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.util.NativeQueryValues;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import java.util.Date;

/** Display scalars for a day-sheet appointment, including nullable left-joined patient data. */
public record AppointmentDaySheetRow(String dob, String familyDoctor, String date, String providerNo,
        String startTime, String endTime, String reason, String name, String bookingSource,
        String lastName, String firstName, String sex, String hin, String ver, String doctorNo,
        String phone, String rosterStatus, String doctorLastName, String doctorFirstName, String chartNo,
        Integer appointmentNo, String editVersion, Integer demographicNo, String location) {

    public AppointmentDaySheetRow(String dob, String familyDoctor, String date, String providerNo,
        String startTime, String endTime, String reason, String name, String bookingSource,
        String lastName, String firstName, String sex, String hin, String ver, String doctorNo,
        String phone, String rosterStatus, String doctorLastName, String doctorFirstName, String chartNo,
        Integer appointmentNo, String editVersion) {
        this(dob, familyDoctor, date, providerNo, startTime, endTime, reason, name, bookingSource, lastName, firstName, sex, hin, ver, doctorNo, phone, rosterStatus, doctorLastName, doctorFirstName, chartNo, appointmentNo, editVersion, null, null);
    }

    static AppointmentDaySheetRow from(Object[] row) {
        String[] values = new String[row.length];
        for (int i = 0; i < row.length; i++) values[i] = row[i] == null ? null : row[i].toString();
        Date updated = NativeQueryValues.asDate(row[21]);
        String version = updated == null ? "unversioned" : Long.toString(updated.getTime());
        String phone = PhoneColumn.shown(values[15]);
        return new AppointmentDaySheetRow(values[0], values[1], values[2], values[3], values[4], values[5],
                values[6], values[7], values[8], values[9], values[10], values[11], values[12], values[13],
                values[14], phone, values[16], values[17], values[18], values[19], ((Number) row[20]).intValue(), version,
                row.length <= 22 || row[22] == null ? null : ((Number) row[22]).intValue(),
                row.length <= 23 ? null : values[23]);
    }
}
