/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.service;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/** Collects what stands on the receipt that a patient gets for an appointment. */
@Service
public class AppointmentReceiptLoader {

    private static final String LABELS = "report.appointmentReceipt.";

    private final DemographicDao patients;
    private final ProviderDataDao providers;
    private final ClinicDAO clinics;
    private final UserPropertyDAO preferences;

    public AppointmentReceiptLoader(DemographicDao patients, ProviderDataDao providers, ClinicDAO clinics,
            UserPropertyDAO preferences) {
        this.patients = patients;
        this.providers = providers;
        this.clinics = clinics;
        this.preferences = preferences;
    }

    /**
     * @param texts       the parameters of the template
     * @param printScript what the PDF does when it is opened: it prints itself on the printer that the user has chosen
     *                    for receipts; {@code null} if none is chosen
     */
    public record Receipt(Map<String, String> texts, String printScript) { }

    /**
     * @param printedBy the provider number of the user
     * @param locale    the language of the receipt, unless the patient's language is French
     */
    public Receipt load(Appointment appointment, String printedBy, Locale locale) {
        Demographic patient = patients.getDemographic(Integer.toString(appointment.getDemographicNo()));
        ProviderData provider = providers.findByProviderNo(appointment.getProviderNo());
        Map<String, String> texts = new HashMap<>();
        describe(clinics.getClinic(), texts);
        texts.put("apptDate", appointment.getAppointmentDate().toString());
        texts.put("apptName", appointment.getName());
        texts.put("apptTime", new SimpleDateFormat("HH:mm").format(appointment.getStartTime()));
        texts.put("DOB", patient == null ? "" : patient.getFormattedDob());
        texts.put("apptId", appointment.getId().toString());
        texts.put("printedDateTime", new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date()));
        texts.put("providerName", provider.getLastName() + " " + provider.getFirstName());
        boolean french = patient != null && "French".equals(patient.getOfficialLanguage());
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", french ? Locale.FRENCH : locale);
        for (String label : List.of("Name", "Date", "DOB", "Time", "With", "Printed")) {
            texts.put(LABELS + label, labels.getString(LABELS + label));
        }
        return new Receipt(texts, printScript(printedBy));
    }

    private static void describe(Clinic clinic, Map<String, String> texts) {
        texts.put("clinicName", clinic.getClinicName());
        texts.put("clinicAddress", clinic.getClinicAddress());
        texts.put("clinicCity", clinic.getClinicCity());
        texts.put("clinicProvince", clinic.getClinicProvince());
        texts.put("clinicPostal", clinic.getClinicPostal());
        texts.put("clinicPhone", clinic.getClinicPhone());
        texts.put("clinicFax", clinic.getClinicFax());
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String printScript(String printedBy) {
        String printer = preference(printedBy, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT);
        if (StringUtils.isEmpty(printer)) {
            return null;
        }
        boolean silent = "yes".equalsIgnoreCase(
                preference(printedBy, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT));
        return "var params = this.getPrintParams();"
                + "params.pageHandling=params.constants.handling.none;"
                + "params.printerName='" + SafeEncode.forJavaScript(printer) + "';"
                + (silent ? "params.interactive=params.constants.interactionLevel.silent;" : "")
                + "this.print(params);";
    }

    private String preference(String providerNo, String name) {
        UserProperty saved = preferences.getProp(providerNo, name);
        return saved == null ? null : saved.getValue();
    }
}
