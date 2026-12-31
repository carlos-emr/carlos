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

package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.export.PdfDownload;
import io.github.carlos_emr.carlos.report.service.AppointmentReceiptLoader;
import io.github.carlos_emr.carlos.report.service.AppointmentReceiptLoader.Receipt;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Prints the receipt that a patient gets for an appointment. */
@Controller
public class PrintAppointmentReceiptController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final SecurityInfoManager security;
    private final OscarAppointmentDao appointments;
    private final AppointmentReceiptLoader receipts;

    public PrintAppointmentReceiptController(SecurityInfoManager security, OscarAppointmentDao appointments,
            AppointmentReceiptLoader receipts) {
        this.security = security;
        this.appointments = appointments;
        this.receipts = receipts;
    }

    @GetMapping("/appointment/printAppointmentReceiptAction")
    @RequiresPrivilege("_report")
    public void print(@RequestParam("appointment_no") String appointmentNo, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        String number = PatientRecordAccess.canonicalizePositiveDemographicNo(appointmentNo);
        if (number == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Appointment appointment = appointments.find(Integer.parseInt(number));
        if (appointment == null || appointment.getDemographicNo() <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        PatientRecordAccess.require(security, user, String.valueOf(appointment.getDemographicNo()),
                "_appointment", SecurityInfoManager.READ);
        Receipt receipt = receipts.load(appointment, user.getLoggedInProviderNo(), request.getLocale());
        PdfDownload.inline(response, "receipt_.pdf", output -> {
            try (InputStream template = openTemplate()) {
                new OscarDocumentCreator().fillDocumentStream(new HashMap<>(receipt.texts()), output, "pdf", template, null,
                        receipt.printScript());
            }
        });
    }

    /** The clinic's own template, which lies in the home directory of the server's user, or the one of CARLOS. */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    private InputStream openTemplate() throws IOException {
        try {
            return new FileInputStream(PathValidationUtils.resolveTrustedPath(
                    new File(System.getProperty("user.home"), "AppointmentReceipt.xml")));
        } catch (FileNotFoundException | SecurityException _) {
            LOGGER.debug("AppointmentReceipt.xml unavailable; using bundled receipt template");
            InputStream input = getClass().getResourceAsStream("/oscar/oscarDemographic/AppointmentReceipt.xml");
            if (input == null) {
                throw new IOException("Receipt template is unavailable");
            }
            return input;
        }
    }
}
