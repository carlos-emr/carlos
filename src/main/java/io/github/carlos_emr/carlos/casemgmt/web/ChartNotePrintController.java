/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint;
import io.github.carlos_emr.carlos.casemgmt.service.ChartPrintDateRange;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrintLoader;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.CdsLegacyProjectionException;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;
import io.github.carlos_emr.carlos.utility.CachedDateFormats;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Prints the notes that the user has selected in the chart as a PDF, with the other parts of the chart that the print
 * window offers, and shows selected notes in the note browser.
 *
 * <p>Each selected note is checked for the patient and for the program that the chart was opened in, and each part of the
 * print for its own right. Nothing is sent before all of it is allowed and complete.</p>
 *
 * @see EChartPrintController
 */
@Controller
public class ChartNotePrintController {

    private static final String FILE_TIME = "yyyy-MM-dd.HH.mm.ss";

    private final SecurityInfoManager securityInfoManager;
    private final CaseManagementManager caseManagementManager;
    private final CdsLegacyProjectionService cdsLegacyProjectionService;
    private final ChartNoteAccessValidator noteAccess;
    private final PreventionManager preventionManager;
    private final AllergyDao allergyDao;
    private final ProviderDao providerDao;
    private final Hl7TextMessageDao hl7TextMessageDao;
    private final ExtPrintLoader printExtensions;
    private final ObjectProvider<PreventionDateService> preventionDates;
    private final ObjectProvider<CdsTemporalReadService> cdsTemporalReads;
    private final ObjectProvider<ProgramManager2> programManager2;

    public ChartNotePrintController(SecurityInfoManager securityInfoManager, CaseManagementManager caseManagementManager,
            CdsLegacyProjectionService cdsLegacyProjectionService, ChartNoteAccessValidator noteAccess,
            PreventionManager preventionManager,
            @org.springframework.beans.factory.annotation.Qualifier("allergyDao") AllergyDao allergyDao,
            ProviderDao providerDao, Hl7TextMessageDao hl7TextMessageDao,
            ExtPrintLoader printExtensions,
            ObjectProvider<PreventionDateService> preventionDates,
            ObjectProvider<CdsTemporalReadService> cdsTemporalReads,
            ObjectProvider<ProgramManager2> programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.caseManagementManager = caseManagementManager;
        this.cdsLegacyProjectionService = cdsLegacyProjectionService;
        this.noteAccess = noteAccess;
        this.preventionManager = preventionManager;
        this.allergyDao = allergyDao;
        this.providerDao = providerDao;
        this.hl7TextMessageDao = hl7TextMessageDao;
        this.printExtensions = printExtensions;
        this.preventionDates = preventionDates;
        this.cdsTemporalReads = cdsTemporalReads;
        this.programManager2 = programManager2;
    }

    /** The open editor sends its form here, and the note browser a link. */
    @GetOrPostMapping("/CaseManagementEntryPrint")
    @RequiresPrivilege("_demographic")
    public void print(@ModelAttribute ChartNotePrintForm form, LoggedInInfo user, Locale locale, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        String patient = requireReadableChart(request, user);
        if (!caseManagementManager.isClientInProgramDomain(user.getLoggedInProviderNo(), patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
        Calendar first = null;
        Calendar last = null;
        if (form.rangeOfDates()) {
            try {
                first = ChartPrintDateRange.parseDialogDate(form.pStartDate(), locale);
                last = ChartPrintDateRange.parseDialogDate(form.pEndDate(), locale);
                ChartPrintDateRange.from(first, last);
            } catch (IllegalArgumentException _) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid print date range");
            }
        }
        if (form.notes2print() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing note selection");
        }
        // Before the check for imported data: its answer would tell a user without the right that there is some.
        requireReadableSections(form, user, patient);
        if (!sendReasonIfImportedDataCannotBePrinted(form, patient, response)) {
            return;
        }

        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        try {
            new CaseManagementPrint(new CaseManagementPrint.Collaborators(
                    caseManagementManager, preventionManager, allergyDao, securityInfoManager,
                    providerDao, hl7TextMessageDao, printExtensions == null ? Map.of() : printExtensions.sections(),
                    () -> preventionDates == null ? null : preventionDates.getObject(),
                    () -> cdsTemporalReads == null ? null : cdsTemporalReads.getObject(),
                    () -> programManager2 == null ? null : programManager2.getObject()))
                    .doPrint(user, Integer.valueOf(patient), form.allNotes(), form.noteNumbers(),
                    form.profile(), form.prescriptions(), form.laboratoryResults(), form.preventions(), form.allergies(),
                    form.rangeOfDates(), first, last, request, pdf);
        } catch (CaseManagementPrint.NoteAccessDeniedException _) {
            throw new SecurityException("Selected note access denied");
        }
        LogAction.addLogStrict(user, "print", "echart", patient, patient, null);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"Encounter-" + CachedDateFormats.format(new Date(), FILE_TIME) + ".pdf\"");
        pdf.writeTo(response.getOutputStream());
    }

    /** Shows the selected notes in the frame of the note browser. */
    @GetMapping("/CaseManagementEntryDisplayNotes")
    @RequiresPrivilege("_demographic")
    public void displayNotes(@RequestParam(name = "notes2print", defaultValue = "") String notes2print, LoggedInInfo user,
            Locale locale, HttpServletRequest request, HttpServletResponse response) throws IOException {
        String patient = requireReadableChart(request, user);
        List<CaseManagementNote> notes = readableNotes(numbersOf(notes2print), patient, user, request);
        ResourceBundle texts = ResourceBundle.getBundle("oscarResources", locale);

        response.setContentType("text/html;charset=UTF-8");
        PrintWriter out = response.getWriter();
        out.println("<!DOCTYPE html><html><head><meta http-equiv='Content-Type' content='text/html; charset=UTF-8'></head><body>");
        for (CaseManagementNote note : notes) {
            String text = note.isLocked() ? lineForLockedNote(note, texts) : note.getNote();
            String shown = SafeEncode.forHtmlContent(text).replace("\n", "<br>");
            // The text is SafeEncode.forHtmlContent output followed only by fixed br tags.
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
            out.println(shown);
            out.println("<br><br>");
        }
        out.println("</body></html>");
    }

    /** The same checks as for the chart that opens the print. */
    private String requireReadableChart(HttpServletRequest request, LoggedInInfo user) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        for (String object : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            PatientRecordAccess.require(securityInfoManager, user, patient, object, SecurityInfoManager.READ);
        }
        ChartProgramContext.resolveForPrint(request, user);
        return patient;
    }

    private void requireReadableSections(ChartNotePrintForm form, LoggedInInfo user, String patient) {
        String missing = CaseManagementPrint.unreadablePrintedSection(
                object -> securityInfoManager.hasPrivilege(user, object, SecurityInfoManager.READ, patient),
                form.prescriptions(), form.laboratoryResults(), form.preventions(), form.allergies());
        if (missing != null) {
            throw new SecurityException("missing required sec object (" + missing + ")");
        }
    }

    /** {@code false} if the print would leave out something of the imported record; the user then has the reason. */
    private boolean sendReasonIfImportedDataCannotBePrinted(ChartNotePrintForm form, String patient,
            HttpServletResponse response) throws IOException {
        Set<String> categories = CaseManagementPrint.printedCdsCategories(form.allNotes(), form.noteNumbers(),
                form.profile(), form.prescriptions(), form.laboratoryResults(), form.preventions(), form.allergies());
        if (categories.isEmpty()) {
            return true;
        }
        try {
            cdsLegacyProjectionService.requireSupported(Integer.valueOf(patient), categories);
            return true;
        } catch (CdsLegacyProjectionException unsupported) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("text/plain;charset=UTF-8");
            response.setHeader("Cache-Control", "no-store");
            // A fixed text for the user, without anything of the record.
            response.getWriter().write(unsupported.getMessage());
            return false;
        }
    }

    /** All of them are read before the first note is, so that one bad number refuses the selection as a whole. */
    private static List<Long> numbersOf(String selection) {
        List<Long> numbers = new ArrayList<>();
        for (String number : selection.isEmpty() ? new String[0] : selection.split(",", -1)) {
            try {
                numbers.add(Long.valueOf(number));
            } catch (NumberFormatException _) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid note selection");
            }
            if (numbers.getLast() <= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid note selection");
            }
        }
        return numbers;
    }

    private List<CaseManagementNote> readableNotes(List<Long> numbers, String patient, LoggedInInfo user,
            HttpServletRequest request) {
        String program = ChartProgramContext.resolveForPrint(request, user);
        List<CaseManagementNote> notes = new ArrayList<>();
        for (Long number : numbers) {
            CaseManagementNote note = caseManagementManager.getNote(number.toString());
            if (note == null || !noteAccess.mayRead(user, patient, program, note)) {
                throw new SecurityException("Selected note access denied");
            }
            notes.add(note);
        }
        return notes;
    }

    /** A locked note shows when it was written and by whom, never its text. */
    private static String lineForLockedNote(CaseManagementNote note, ResourceBundle texts) {
        String observation = NoteObservationDate.format(note.getObservation_date());
        if (observation.isEmpty()) {
            observation = texts.getString("provider.providerencountersingle.unknown");
        }
        return observation + " " + note.getProviderName() + " " + texts.getString("encounter.noteBrowser.msgNoteLocked");
    }
}
