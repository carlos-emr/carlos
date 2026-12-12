/**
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/** Assembles the patient banner and record navigation after the action authorizes the patient. */
@Service
public class MasterRecordViewModelAssembler {
    private final DemographicMergeResolver merges;
    private final SecurityInfoManager access;
    private final AppointmentManager appointments;
    private final UserPropertyDAO preferences;

    public MasterRecordViewModelAssembler(DemographicMergeResolver merges, SecurityInfoManager access,
                                          AppointmentManager appointments, UserPropertyDAO preferences) {
        this.merges = merges;
        this.access = access;
        this.appointments = appointments;
        this.preferences = preferences;
    }

    /** No canonical record can be identified in the active merge graph. */
    static final class UnresolvedChartException extends IllegalStateException {
        UnresolvedChartException() {
            super("Cannot determine the primary chart for this Master Record");
        }
    }

    /** Never expose an inaccessible source ID or grant edit based on the filtered list. */
    public MasterRecordViewModel assemble(LoggedInInfo login, Demographic patient, Locale locale, String birthDate) {
        int current = patient.getDemographicNo();
        Integer head = merges.findHead(current);
        if (head == null) {
            throw new UnresolvedChartException();
        }
        var charts = new ArrayList<MasterRecordViewModel.Chart>();
        var numbers = merges.getTail(head);
        numbers.add(0, head.toString());
        for (String value : numbers) {
            int number = Integer.parseInt(value);
            if (number == current || (access.hasPrivilegeReadOnly(login, "_demographic", "r", value)
                    && access.isAllowedAccessToPatientRecord(login, number))) {
                charts.add(new MasterRecordViewModel.Chart(number, number != current || current == head));
            }
        }

        String appointment = null;
        boolean unavailable = false;
        try {
            appointment = appointments.getNextAppointmentDate(current);
        } catch (DataAccessException failure) {
            // An unavailable calendar is not an empty schedule. Do not log patient details.
            MiscUtils.getLogger().warn("Master Record appointment lookup failed ({})", failure.getClass().getSimpleName());
            unavailable = true;
        }
        return new MasterRecordViewModel(patient.getLastName(), patient.getFirstName(),
                DemographicEditHelper.getGenderDisplayText(locale, patient.getSex()),
                patient.getAgeAsOf(new Date(), locale), birthDate, patient.getHin(), patient.getVer(),
                appointment, unavailable, current == head, showDocumentBrowser(login), charts);
    }

    private boolean showDocumentBrowser(LoggedInInfo login) {
        try {
            UserProperty browser = preferences.getProp(login.getLoggedInProviderNo(), UserProperty.EDOC_BROWSER_IN_MASTER_FILE);
            return browser != null && "yes".equals(browser.getValue());
        } catch (DataAccessException failure) {
            MiscUtils.getLogger().warn("Master Record document preference unavailable ({})", failure.getClass().getSimpleName());
            return false;
        }
    }
}
