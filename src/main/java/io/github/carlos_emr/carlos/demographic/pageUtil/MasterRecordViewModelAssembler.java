/**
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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles the patient banner and record navigation after the controller authorizes the patient.
 *
 * @since 2026-12-12
 */
@Service
public class MasterRecordViewModelAssembler {
    private final DemographicMergeResolver merges;
    private final SecurityInfoManager access;
    private final AppointmentManager appointments;
    private final UserPropertyDAO preferences;
    private final ProgramManager2 programs;
    private final CdsExportViewModelAssembler exports;

    /**
     * Creates a stateless reader for the Master Record.
     *
     * @param merges DemographicMergeResolver for active chart links
     * @param access SecurityInfoManager for linked chart and export permission checks
     * @param appointments AppointmentManager for the patient's next appointment
     * @param programs ProgramManager2 for the provider's current program
     * @param preferences UserPropertyDAO for the logged-in provider's browser preference
     * @param exports CdsExportViewModelAssembler for clinic export availability
     */
    public MasterRecordViewModelAssembler(DemographicMergeResolver merges, SecurityInfoManager access,
                                          AppointmentManager appointments, ProgramManager2 programs,
                                          UserPropertyDAO preferences, CdsExportViewModelAssembler exports) {
        this.merges = merges;
        this.access = access;
        this.appointments = appointments;
        this.preferences = preferences;
        this.programs = programs;
        this.exports = exports;
    }

    /** No canonical record can be identified in the active merge graph. */
    static final class UnresolvedChartException extends IllegalStateException {
        UnresolvedChartException() {
            super("Cannot determine the primary chart for this Master Record");
        }
    }

    /**
     * Projects one authorized patient. A failed linked-chart check hides that chart.
     * Calendar failure marks the appointment unavailable and preference failure omits
     * the optional document link. None of those failures changes the primary chart.
     *
     * @param login LoggedInInfo authenticated session identity
     * @param patient Demographic already authorized by the controller for this identity
     * @param locale Locale for the age and sex labels
     * @param birthDate String formatted date derived from the patient's stored date parts
     * @param consentEnabled boolean indicating whether the clinic uses the privacy section
     * @param consentPrograms String comma-separated program IDs configured by the clinic
     * @return MasterRecordViewModel immutable banner and authorized navigation
     * @throws UnresolvedChartException if no unique primary chart can be identified
     */
    public MasterRecordViewModel assemble(LoggedInInfo login, Demographic patient, Locale locale, String birthDate,
                                          boolean consentEnabled, String consentPrograms) {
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
            if (number == current || canReadLinkedChart(login, number)) {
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
                appointment, unavailable, current == head, showDocumentBrowser(login),
                consentEnabled && inConsentProgram(login, consentPrograms),
                CdsExportWebService.maySubmitFromChart(login, access, exports::submissionEnabled), charts);
    }

    private boolean inConsentProgram(LoggedInInfo login, String configuredPrograms) {
        if (configuredPrograms.isBlank()) {
            return false;
        }
        var current = programs.getCurrentProgramInDomain(login, login.getLoggedInProviderNo());
        return current != null && current.getProgramId() != null
                && Arrays.asList(configuredPrograms.split(",")).contains(current.getProgramId().toString());
    }

    private boolean canReadLinkedChart(LoggedInInfo login, int number) {
        try {
            return access.hasPrivilegeReadOnly(login, "_demographic", "r", Integer.toString(number))
                    && access.isAllowedAccessToPatientRecord(login, number);
        } catch (PatientDirectiveException directive) {
            // Preserve the privilege manager's explicit patient directive handling.
            throw directive;
        } catch (RuntimeException failure) {
            // The already-authorized patient remains available. Never include an unverified link.
            MiscUtils.getLogger().warn("Master Record linked chart access check failed ({})", failure.getClass().getSimpleName());
            return false;
        }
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
