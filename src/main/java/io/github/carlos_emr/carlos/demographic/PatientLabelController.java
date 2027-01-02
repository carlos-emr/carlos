/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.demographic;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/** Labels, envelopes and the printed sheet of a patient: the windows with the preview, and the PDFs in them. */
@Controller
public class PatientLabelController {

    private static final String DEMOGRAPHIC = "_demographic";

    private final PatientLabelLoader labels;
    private final ProgramManager2 programs;
    private final SecurityInfoManager security;
    private final DemographicLabelPrintSettingViewModelAssembler labelSettingAssembler;
    private final DemographicPrintLabelSheetViewModelAssembler printLabelSheetAssembler;
    private final DemographicPdfLabelViewModelAssembler pdfLabelAssembler;

    /**
     * Creates the patient label and printable sheet controller.
     *
     * @param labels PatientLabelLoader for printer and template settings
     * @param programs ProgramManager2 for current program lookup on chart labels
     * @param security SecurityInfoManager for demographic read checks
     * @param labelSettingAssembler DemographicLabelPrintSettingViewModelAssembler for label settings
     * @param printLabelSheetAssembler DemographicPrintLabelSheetViewModelAssembler for HTML label sheet
     * @param pdfLabelAssembler DemographicPdfLabelViewModelAssembler for PDF summary sheet
     */
    public PatientLabelController(
            PatientLabelLoader labels,
            ProgramManager2 programs,
            SecurityInfoManager security,
            DemographicLabelPrintSettingViewModelAssembler labelSettingAssembler,
            DemographicPrintLabelSheetViewModelAssembler printLabelSheetAssembler,
            DemographicPdfLabelViewModelAssembler pdfLabelAssembler) {
        this.labels = labels;
        this.programs = programs;
        this.security = security;
        this.labelSettingAssembler = labelSettingAssembler;
        this.printLabelSheetAssembler = printLabelSheetAssembler;
        this.pdfLabelAssembler = pdfLabelAssembler;
    }

    @GetMapping("/demographic/ViewPrintDemoLabel")
    @RequiresPrivilege("_demographic")
    public String showPatientLabel(HttpServletRequest request, LoggedInInfo user, Model model) {
        String patient = requireAndRecordOpening(request, user);
        String pdfUrl = LocalAddress.of("printDemoLabelAction")
                .with("demographic_no", patient)
                .with("appointment_no", StringUtils.defaultString(request.getParameter("appointment_no")))
                .toString();
        model.addAttribute("page", viewModel(PatientLabel.PATIENT, user, pdfUrl));
        return "demographic/printDemoLabel";
    }

    @GetMapping("/demographic/ViewPrintAddressLabel")
    @RequiresPrivilege("_demographic")
    public String showAddressLabel(HttpServletRequest request, LoggedInInfo user, Model model) {
        String patient = requireAndRecordOpening(request, user);
        String pdfUrl = LocalAddress.of("printDemoAddressLabelAction")
                .with("demographic_no", patient)
                .toString();
        model.addAttribute("page", viewModel(PatientLabel.ADDRESS, user, pdfUrl));
        return "demographic/printAddressLabel";
    }

    @GetMapping("/demographic/ViewPrintDemoChartLabel")
    @RequiresPrivilege("_demographic")
    public String showChartLabel(HttpServletRequest request, LoggedInInfo user, Model model) {
        String patient = requireAndRecordOpening(request, user);
        LocalAddress pdfUrl = LocalAddress.of("printDemoChartLabelAction")
                .with("demographic_no", patient);
        String labelName = request.getParameter("labelName");
        if (labelName != null) {
            pdfUrl.with("labelName", labelName);
        }
        model.addAttribute("page", viewModel(PatientLabel.CHART, user, pdfUrl.toString()));
        return "demographic/printDemoChartLabel";
    }

    @GetMapping("/demographic/ViewPrintClientLabLabel")
    @RequiresPrivilege("_demographic")
    public String showClientLabLabel(HttpServletRequest request, LoggedInInfo user, Model model) {
        String patient = requireAndRecordOpening(request, user);
        String pdfUrl = LocalAddress.of("printClientLabLabelAction")
                .with("demographic_no", patient)
                .toString();
        model.addAttribute("page", viewModel(PatientLabel.CLIENT_LAB, user, pdfUrl));
        return "demographic/printClientLabLabel";
    }

    private String requireAndRecordOpening(HttpServletRequest request, LoggedInInfo user) {
        String patient = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographic_no"));
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // Verify patient-level read access before emitting the audit log entry (DEF-044).
        PatientRecordAccess.require(security, user, patient, DEMOGRAPHIC, SecurityInfoManager.READ);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DEMOGRAPHIC, patient,
                request.getRemoteAddr(), patient);
        return patient;
    }

    private PatientLabelViewModel viewModel(PatientLabel label, LoggedInInfo user, String pdfUrl) {
        PatientLabelLoader.PrinterSettings printer = labels.printerSettings(label, user.getLoggedInProviderNo());
        return new PatientLabelViewModel(printer.defaultPrinterName(), printer.silentPrint(), pdfUrl);
    }

    @GetMapping("/demographic/ViewPrintEnvelope")
    @RequiresPrivilege("_demographic")
    public String showEnvelope(HttpServletRequest request, LoggedInInfo user, Model model) {
        PatientLabelLoader.PrinterSettings printer = labels.envelopePrinterSettings(user.getLoggedInProviderNo());
        String pdfUrl = LocalAddress.of("/report/GenerateEnvelopes")
                .with("demos", StringUtils.defaultString(request.getParameter("demos")))
                .toString();
        model.addAttribute("page", new PatientLabelViewModel(printer.defaultPrinterName(), printer.silentPrint(), pdfUrl));
        return "demographic/printEnvelope";
    }

    /** With an appointment the label can have the template that the clinic keeps for the provider of the appointment. */
    @GetMapping("/demographic/printDemoLabelAction")
    @RequiresPrivilege("_demographic")
    public void printPatientLabel(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        String patient = readablePatient(request, response, user);
        if (patient == null) return;
        Map<String, Object> values = values(patient);
        Integer appointment = appointment(request.getParameter("appointment_no"));
        boolean forAppointment = appointment != null && labels.hasAppointmentTemplate();
        if (forAppointment) {
            values.put("appt", String.valueOf(appointment));
        }
        DemographicLabelPdf.write(request, response, values, labels.configuredTemplate(forAppointment),
                labels.printScript(PatientLabel.PATIENT, user.getLoggedInProviderNo()));
    }

    /** The window sends an empty number when the label is not for an appointment. */
    private static Integer appointment(String number) {
        try {
            return Integer.valueOf(number);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    @GetMapping("/demographic/printDemoAddressLabelAction")
    @RequiresPrivilege("_demographic")
    public void printAddressLabel(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        print(PatientLabel.ADDRESS, request, response, user);
    }

    @GetMapping("/demographic/printClientLabLabelAction")
    @RequiresPrivilege("_demographic")
    public void printClientLabLabel(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        print(PatientLabel.CLIENT_LAB, request, response, user);
    }

    private void print(PatientLabel label, HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        String patient = readablePatient(request, response, user);
        if (patient == null) return;
        DemographicLabelPdf.write(request, response, values(patient), labels.template(label),
                labels.printScript(label, user.getLoggedInProviderNo()));
    }

    /** Carries the name of the program in which the user works at the moment. */
    @GetMapping("/demographic/printDemoChartLabelAction")
    @RequiresPrivilege("_demographic")
    public void printChartLabel(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        String patient = readablePatient(request, response, user);
        if (patient == null) return;
        PatientLabel label = switch (request.getParameter("labelName")) {
            case null -> PatientLabel.CHART;
            case "ChartLabel" -> PatientLabel.CHART;
            case "SexualHealthClinicLabel" -> PatientLabel.SEXUAL_HEALTH_CLINIC;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
        Map<String, Object> values = values(patient);
        values.put("program", currentProgram(user));
        DemographicLabelPdf.write(request, response, values, labels.template(label),
                labels.printScript(label, user.getLoggedInProviderNo()));
    }

    private String currentProgram(LoggedInInfo user) {
        ProgramProvider membership = programs.getCurrentProgramInDomain(user, user.getLoggedInProvider().getProviderNo());
        Program program = membership == null ? null : programs.getProgram(user, membership.getProgramId().intValue());
        return program == null ? "N/A" : program.getName();
    }

    /** @return the patient whom the user may read, or null after the refusal of a number that is none */
    private String readablePatient(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user)
            throws IOException {
        return DemographicLabelAccess.authorizeRead(user, request.getParameter("demographic_no"), response, security);
    }

    private static Map<String, Object> values(String patient) {
        Map<String, Object> values = new HashMap<>();
        values.put("demo", patient);
        return values;
    }

    /** Asks how many labels of each kind the browser prints, and where on the sheet. */
    @GetMapping("/demographic/ViewDemographicLabelPrintSetting")
    @RequiresPrivilege("_demographic")
    public String askForLabelSheet(HttpServletRequest request, LoggedInInfo user, Model model) {
        String patient = PatientReadAccess.requireNamedPatient(request, security, user);
        model.addAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE, patient);
        model.addAttribute("page", labelSettingAssembler.assemble(patient));
        return "demographic/demographiclabelprintsetting";
    }

    @PostMapping("/demographic/ViewDemographicPrintDemographic")
    @RequiresPrivilege("_demographic")
    public String showLabelSheet(HttpServletRequest request, Model model) {
        model.addAttribute("page", printLabelSheetAssembler.assemble(request));
        return "demographic/demographicprintdemographic";
    }

    /** What the record says about the patient, for a message that takes it along as a PDF. */
    @GetOrPostMapping("/demographic/DemographicPdfLabel")
    @RequiresSignIn("checks _demographic, for the patient when the request names one")
    public String showPatientSheet(HttpServletRequest request, LoggedInInfo user, Model model) {
        PatientRecordAccess.requireCanonicalOrGeneral(security, user, request.getParameter("demographic_no"), DEMOGRAPHIC,
                SecurityInfoManager.READ);
        model.addAttribute("page", pdfLabelAssembler.assemble(
                request.getParameter("demographic_no"), request.getSession(false)));
        return "demographic/demographicpdflabel";
    }
}
