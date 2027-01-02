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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.demographic.PatientHeaderViewModelAssembler;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerMeasurementPersister.ValidationFailure;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionResult;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionService;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Saves the values and the note that were entered on the CARLOS Health Tracker. The work is done in
 * {@code io.github.carlos_emr.carlos.encounter.oscarMeasurements.healthtracker}.
 *
 * <p><b>Appointment link.</b> The tracker carries the chart's appointment through navigation and submission.
 * Verify it still belongs to this patient before writing either measurements or a note. The latest schedule
 * selection in the session can belong to a different visit of the same patient (#7486).
 *
 * <p><b>Privilege choice.</b> {@code _measurement w}, as for {@link MeasurementEntryController}. The page
 * additionally hides its Save controls behind {@code _flowsheet w}, but what is written here is measurement rows.
 *
 * <p><b>Answer.</b> A clean save redirects back to the tracker so that a browser refresh cannot post it again;
 * duplicate suppression in {@link HealthTrackerMeasurementPersister} is the second line of defence there. After
 * a rejected value the tracker is shown at once, because the reasons would not survive a redirect.
 *
 * @since 2026-09-20
 */
@Controller
public class HealthTrackerUpdateController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final FlowSheetCustomizationDao flowSheetCustomizationDao;
    private final HealthTrackerSubmissionService submissionService;
    private final OscarAppointmentDao appointmentDao;
    private final EctProgramManager programs;
    private final PatientHeaderViewModelAssembler patientHeaders;
    private final CarlosHealthTrackerViewModelAssembler healthTrackerAssembler;

    public HealthTrackerUpdateController(SecurityInfoManager securityInfoManager,
                               FlowSheetCustomizationDao flowSheetCustomizationDao,
                               HealthTrackerSubmissionService submissionService,
                               OscarAppointmentDao appointmentDao, EctProgramManager programs,
                               PatientHeaderViewModelAssembler patientHeaders,
                               CarlosHealthTrackerViewModelAssembler healthTrackerAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.flowSheetCustomizationDao = flowSheetCustomizationDao;
        this.submissionService = submissionService;
        this.appointmentDao = appointmentDao;
        this.programs = programs;
        this.patientHeaders = patientHeaders;
        this.healthTrackerAssembler = healthTrackerAssembler;
    }

    /**
     * @param date    when the values were observed that have no date of their own; today if it is empty
     * @param ycoord  how far the page was scrolled, so that the clinician comes back to the same place
     */
    @PostMapping("/encounter/oscarMeasurements/HealthTrackerUpdate")
    @RequiresPrivilege(value = "_measurement", level = SecurityInfoManager.WRITE)
    public String save(@RequestParam(name = "demographic_no") int demographicNo,
                       @RequestParam(defaultValue = "") String template, @RequestParam(defaultValue = "") String date,
                       @RequestParam(defaultValue = "") String ycoord, HttpServletRequest request, LoggedInInfo user,
                       Model model, PageMessages messages) {
        if (demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        requireAccess(user, demographicNo, request);
        String provider = user.getLoggedInProviderNo();
        MeasurementFlowSheet flowSheet = flowSheet(template, provider, demographicNo);
        int appointmentNo = visit(request, demographicNo);

        HealthTrackerSubmissionResult result = submissionService.submit(flowSheet, request::getParameter,
                demographicNo, user, appointmentNo, EctProgram.programFor(programs, provider),
                date.isBlank() ? UtilDateUtilities.getToday("yyyy-MM-dd") : date);

        if (result.hasRejections() || !result.failures().isEmpty()) {
            MeasurementTemplateFlowSheetConfig templateConfig = MeasurementTemplateFlowSheetConfig.getInstance();
            Map<String, MeasurementFlowSheet> systemFlowsheets = new LinkedHashMap<>();
            Hashtable<String, String> displayNames = templateConfig.getFlowsheetDisplayNames();
            if (displayNames != null) {
                for (String name : displayNames.keySet()) {
                    MeasurementFlowSheet candidate = templateConfig.getFlowSheet(name);
                    if (candidate != null) {
                        systemFlowsheets.put(name, candidate);
                    }
                }
            }
            model.addAttribute("patientHeader", patientHeaders.assemble(String.valueOf(demographicNo)));
            model.addAttribute("testOutput", rejectionReport(messages, result));
            model.addAttribute("page", healthTrackerAssembler.assemble(
                    request, user, flowSheet, templateConfig, systemFlowsheets));
            return "encounter/oscarMeasurements/HealthTracker";
        }
        LocalAddress tracker = LocalAddress.of("/encounter/oscarMeasurements/ViewHealthTracker")
                .with("demographic_no", demographicNo).with("appointmentNo", appointmentNo).with("template", template);
        return "redirect:" + (ycoord.matches("\\d{1,7}") ? tracker.with("ycoord", ycoord) : tracker);
    }

    /**
     * The declared right is chart-wide; this one is about <em>this</em> patient. The demographic number is
     * submitted, so without it a provider holding {@code _measurement w} could post another patient's number and
     * have measurements and a signed progress note written into a chart they may not open.
     */
    private void requireAccess(LoggedInInfo user, int demographicNo, HttpServletRequest request) {
        if (!securityInfoManager.hasPrivilege(user, "_measurement", SecurityInfoManager.WRITE, String.valueOf(demographicNo))
                || !securityInfoManager.isAllowedAccessToPatientRecord(user, demographicNo)) {
            logger.warn("Denied Health Tracker save for a patient record the provider may not access, from {}",
                    () -> LogSafe.sanitize(request.getRemoteAddr()));
            throw new SecurityException("missing required sec object (_measurement)");
        }
    }

    private MeasurementFlowSheet flowSheet(String template, String provider, int demographicNo) {
        MeasurementFlowSheet flowSheet = template.isBlank() ? null : MeasurementTemplateFlowSheetConfig.getInstance()
                .getFlowSheet(template, provider, demographicNo,
                        flowSheetCustomizationDao.getFlowSheetCustomizations(template, provider, demographicNo));
        if (flowSheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return flowSheet;
    }

    /** @return the visit that the chart was opened for; 0 if there is none */
    private int visit(HttpServletRequest request, int demographicNo) {
        int appointmentNo;
        try {
            appointmentNo = HealthTrackerVisit.fromRequest(request);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (appointmentNo != 0 && !EncounterPatientContext.isAvailableVisit(
                appointmentDao.find(appointmentNo), Integer.toString(demographicNo))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        return appointmentNo;
    }

    /** The values that were refused, followed by the distinct reasons they were refused for. */
    private static String rejectionReport(PageMessages messages, HealthTrackerSubmissionResult result) {
        String reasons = result.failures().stream()
                .map(failure -> describe(messages, failure))
                .distinct()
                .collect(Collectors.joining("\n"));
        return Stream.of(String.join("\n", result.rejected()), reasons)
                .filter(part -> !part.isEmpty())
                .collect(Collectors.joining("\n\n"));
    }

    /** A missing translation must not hide from the clinician that a value was refused. */
    private static String describe(PageMessages messages, ValidationFailure failure) {
        try {
            return messages.text(failure.messageKey(), failure.arguments().toArray());
        } catch (RuntimeException _) {
            logger.warn("No text for the Health Tracker validation failure {}", LogSafe.sanitize(failure.messageKey()));
            return failure.messageKey();
        }
    }
}
