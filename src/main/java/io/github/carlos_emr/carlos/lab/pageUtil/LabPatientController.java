/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.web.OpenEChartViewModel;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Leads from a laboratory report to the chart of its patient, and changes under which patient the report is filed.
 *
 * <p>A change names the assignment that the user had on the screen. If somebody else has changed it since, nothing is
 * written and the answer is 409.</p>
 *
 * @since 2004-02-04
 */
@Controller
public class LabPatientController {

    private static final String LAB = "_lab";
    private static final String REDIRECT = "redirect:";
    private static final String CHART = "/oscarMDS/ViewOpenEChart";
    private static final String SEARCH = "/oscarMDS/ViewPatientSearch?search_mode=search_name&limit1=0&limit2=500";

    private final PatientLabRoutingDao routings;
    private final LabAssignmentReviewService assignments;
    private final MrpRoutingService matches;
    private final LabPatientUnlinkService unlinks;
    private final PatientSearchViewModelAssembler searchAssembler;

    public LabPatientController(PatientLabRoutingDao routings, LabAssignmentReviewService assignments,
                                MrpRoutingService matches, LabPatientUnlinkService unlinks,
                                PatientSearchViewModelAssembler searchAssembler) {
        this.routings = routings;
        this.assignments = assignments;
        this.matches = matches;
        this.unlinks = unlinks;
        this.searchAssembler = searchAssembler;
    }

    /**
     * The button "E-Chart" and the patient's name on a report. A report that belongs to nobody yet leads to the search
     * for its patient, by the {@code name} that the laboratory has sent.
     */
    @GetMapping("/oscarMDS/SearchPatient")
    @RequiresPrivilege(LAB)
    public String openPatient(@RequestParam(name = "segmentID", required = false) Integer labNo,
                              @RequestParam(required = false) String labType,
                              @RequestParam(required = false) String name) {
        if (labNo == null || labType == null) {
            return REDIRECT + SEARCH;
        }
        int patient = routings.findByLabNoAndLabType(labNo, labType).stream().findFirst()
                .map(PatientLabRouting::getDemographicNo).orElse(PatientLabRoutingDao.UNMATCHED);
        LocalAddress next = patient == PatientLabRoutingDao.UNMATCHED ? LocalAddress.of(SEARCH)
                : LocalAddress.of(CHART).with("demographicNo", patient);
        return REDIRECT + next.with("labNo", labNo).with("labType", labType).with("keyword", name);
    }

    @GetMapping("/oscarMDS/ViewOpenEChart")
    @RequiresPrivilege(LAB)
    public String showChart(@RequestParam(required = false) String demographicNo,
                            @RequestParam(required = false) String labNo,
                            @RequestParam(required = false) String labType,
                            @RequestParam(required = false) String keyword,
                            Model model) {
        if (demographicNo == null || !demographicNo.matches("\\d+")) {
            LocalAddress search = LocalAddress.of("/oscarMDS/ViewPatientSearch?search_mode=search_name&limit1=0&limit2=10");
            if (labNo != null) {
                search.with("labNo", labNo);
            }
            if (labType != null) {
                search.with("labType", labType);
            }
            if (keyword != null) {
                search.with("keyword", keyword);
            }
            return REDIRECT + search;
        }
        LocalDate today = LocalDate.now();
        String curDate = today.getYear() + "-" + today.getMonthValue() + "-" + today.getDayOfMonth();
        String chartUrl = LocalAddress.of("/encounter/IncomingEncounter")
                .with("demographicNo", demographicNo)
                .with("reason", "Lab Results-Notes")
                .with("curDate", curDate)
                .with("encType", "Lab Results")
                .with("status", "")
                .toString();
        model.addAttribute("page", new OpenEChartViewModel(chartUrl));
        return "oscarMDS/OpenEChart";
    }

    /**
     * The search for the patient of a report. The page posts itself for another name and for more of the list, and
     * keeps the assignment that the user saw at first.
     */
    @GetOrPostMapping("/oscarMDS/ViewPatientSearch")
    @RequiresPrivilege(LAB)
    public String showSearch(@RequestParam(required = false) Integer labNo,
                             @RequestParam(required = false) String labType,
                             @RequestParam(required = false) String assignmentRevision,
                             @RequestParam(required = false) String from,
                             @RequestParam(required = false) String keyword,
                             @RequestParam(name = "search_mode", required = false) String searchMode,
                             @RequestParam(required = false) String orderby,
                             @RequestParam(required = false) String limit1,
                             @RequestParam(required = false) String limit2,
                             LoggedInInfo user, HttpServletRequest request, Model model) {
        if (labNo != null) {
            LabAssignmentReviewService.Review current = review(labNo, labType, user);
            String seen = Objects.requireNonNullElse(assignmentRevision, current.matchRevision());
            model.addAttribute("labAssignment", current);
            model.addAttribute("assignmentRevision", seen);
            model.addAttribute("assignmentChanged", !seen.equals(current.matchRevision()));
        }
        Locale locale = request != null && request.getLocale() != null ? request.getLocale() : Locale.getDefault();
        model.addAttribute("page", searchAssembler.assemble(
                from,
                labNo == null ? "" : String.valueOf(labNo),
                labType,
                keyword,
                searchMode,
                orderby,
                limit1,
                limit2,
                locale));
        return "oscarMDS/PatientSearch";
    }

    /**
     * Files a report under the chosen patient. The script of the search asks for JSON, and closes the window only when
     * that confirms the change; a form without the script goes on to the chart.
     */
    @PostMapping("/oscarMDS/PatientMatch")
    @RequiresPrivilege(value = LAB, level = SecurityInfoManager.WRITE)
    public String match(@RequestParam int labNo, @RequestParam(required = false) String labType,
                        @RequestParam int demographicNo, @RequestParam(required = false) String assignmentRevision,
                        LoggedInInfo user, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        try {
            matches.matchSelectedPatientLab(String.valueOf(labNo), labType, demographicNo, assignmentRevision, user);
        } catch (IllegalArgumentException unknown) {
            throw badRequest(unknown);
        }
        if (asksForJson(request)) {
            JsonResponseWriter.write(response, Map.of("success", true));
            return null;
        }
        return REDIRECT + LocalAddress.of(CHART).with("demographicNo", demographicNo);
    }

    /**
     * Takes a report out of the chart of its patient. The service archives the readings that the report has filed there
     * and gives the report back to its providers as new.
     */
    @PostMapping("/lab/CA/ALL/UnlinkDemographic")
    @RequiresPrivilege(value = LAB, level = SecurityInfoManager.UPDATE)
    public void unlink(@RequestParam int labNo, @RequestParam(required = false) String reason,
                       @RequestParam(required = false) String assignmentRevision,
                       LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (labNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        LabPatientUnlinkService.Result result = unlinks.unlinkReport(user, labNo, reason, request.getRemoteAddr(),
                assignmentRevision);
        JsonResponseWriter.write(response, new Unlinked(result.unlinked(), result.unlinkedDemographicNo(), labNo,
                reason, result.archivedMeasurements()));
    }

    /** What the page of the report reads; it tells the user how many readings were archived. */
    record Unlinked(boolean success, int unlinkedDemographicNo, int labNo, String reason,
                    int archivedMeasurementCount) {
    }

    /** The scripts of the pages know this status and tell the user to open the report again. */
    @ExceptionHandler
    public void refuseStaleAssignment(LabAssignmentReviewService.Changed changed, HttpServletResponse response)
            throws IOException {
        response.sendError(HttpServletResponse.SC_CONFLICT, changed.getMessage());
    }

    private LabAssignmentReviewService.Review review(int labNo, String labType, LoggedInInfo user) {
        try {
            return assignments.review(labNo, labType, user);
        } catch (IllegalArgumentException unknown) {
            throw badRequest(unknown);
        }
    }

    /** The services say so of a report that does not exist, of an unknown kind of report and of an unknown patient. */
    private static ResponseStatusException badRequest(IllegalArgumentException unknown) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unknown);
    }

    @SuppressFBWarnings(value = "SERVLET_HEADER", justification = "Accept and X-Requested-With select the form of the answer only; POST and the right to write are required before the match")
    private static boolean asksForJson(HttpServletRequest request) {
        if ("XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
            return true;
        }
        try {
            return MediaType.parseMediaTypes(request.getHeader("Accept")).stream().anyMatch(accepted ->
                    MediaType.APPLICATION_JSON.equalsTypeAndSubtype(accepted) && accepted.getQualityValue() > 0);
        } catch (InvalidMediaTypeException _) {
            // The report is filed already, and an unreadable wish must not look like a failure of that.
            return false;
        }
    }
}
