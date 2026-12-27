/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import java.util.Calendar;
import java.util.Date;
import java.util.Properties;

/** Shared legacy chart defaults and plot settings for the 2017 and 2020 record views. */
final class RourkeLegacyDisplay {
    static final String DISPLAY_DATE = "dd/MM/yyyy";
    static final String BIRTH_DATE = "c_birthDate";

    private RourkeLegacyDisplay() {}

    static Properties newRecord(Demographic chart, int patient) {
        var props = new Properties();
        Date dob = null;
        if (chart != null) {
            props.setProperty("demographic_no", Integer.toString(patient));
            props.setProperty("c_pName", chart.getFormattedName());
            props.setProperty("formCreated", UtilDateUtilities.DateToString(new Date(), DISPLAY_DATE));
            dob = chartBirthDate(chart);
            props.setProperty(BIRTH_DATE, UtilDateUtilities.DateToString(dob, DISPLAY_DATE));
            String postal = chart.getPostal();
            if (postal != null) postal = postal.replaceAll("\\s+", "");
            props.setProperty("c_fsa", postal != null && postal.length() >= 6 ? postal.substring(0, 3) : "");
        }
        return withDisplaySettings(props, dob, false);
    }

    static Date chartBirthDate(Demographic chart) {
        return UtilDateUtilities.calcDate(chart.getYearOfBirth(), chart.getMonthOfBirth(), chart.getDateOfBirth());
    }

    static Properties withDisplaySettings(Properties props, Date dob, boolean updated) {
        props.setProperty("updated", Boolean.toString(updated));
        if (dob != null) {
            // Keep Calendar arithmetic for the legacy growth plot, including leap-day births.
            Calendar cal = Calendar.getInstance();
            cal.setTime(dob);
            cal.add(Calendar.YEAR, 2);
            props.setProperty("__startDate", UtilDateUtilities.DateToString(cal.getTime(), DISPLAY_DATE));
        }

        props.setProperty("__xDateScale_1", String.valueOf(Calendar.MONTH));
        props.setProperty("__xDateScale_2", String.valueOf(Calendar.YEAR));

        return props;
    }
}
