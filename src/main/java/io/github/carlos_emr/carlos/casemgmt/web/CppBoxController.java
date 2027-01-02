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

import com.fasterxml.jackson.annotation.JsonInclude;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ChartIssueAccess;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The boxes of the chart with the cumulative patient profile (CPP): social history, medical history, concerns, reminders
 * and the like. A box lists the notes that are filed under its issue.
 */
@Controller
public class CppBoxController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final String CHART_RIGHTS =
            "asks for _eChart, _casemgmt.notes and the rights of the issue, for the patient";
    private static final String BOX = "casemgmt/viewNotes";
    private static final String BOX_FILE = "/WEB-INF/jsp/casemgmt/viewNotes.jsp";
    /** What the page of a box reads, and the one that it sets itself. */
    private static final List<String> BOX_ATTRIBUTES =
            List.of("identUrl", "addUrl", "cppIssue", "issueIds", "NoteExts", "Notes", "ctx", CppBoxViewModel.ATTRIBUTE);

    private final CaseManagementManager caseManagement;
    private final SecurityInfoManager security;
    private final UserPropertyDAO userPropertyDao;

    public CppBoxController(CaseManagementManager caseManagement, SecurityInfoManager security,
            UserPropertyDAO userPropertyDao) {
        this.caseManagement = caseManagement;
        this.security = security;
        this.userPropertyDao = userPropertyDao;
    }

    /** One box, or one list of the notes of several issues. */
    @GetOrPostMapping("/CaseManagementViewListNotes")
    @RequiresSignIn(CHART_RIGHTS)
    public String list(@RequestParam(name = "issue_code", required = false) String[] codes, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String patient = requireReadableChart(user, request);
        String provider = ChartRequestProvider.of(request, user);
        if (codes == null || codes.length == 0 || StringUtils.isAnyBlank(codes)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Set<String> readable = new HashSet<>();
        if (!mayRead(user, patient, List.of(codes), readable)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        requireProgramDomain(provider, patient);
        // The script of the chart asks for the box again with the same query.
        request.setAttribute("identUrl", request.getQueryString());
        request.setAttribute("addUrl", addUrl(request, provider, patient));
        if (!fillBox(request, user, provider, patient, program(request), codes, readable)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        publishBoxModel(request, user);
        // Tomcat closes the stream of a page that is forwarded to after its first eight kilobytes, and the box would
        // arrive cut off. isAjax, not a comparison of the header: CSRFGuard adds its own name to X-Requested-With.
        if (RequestNegotiation.isAjax(request)) {
            request.getRequestDispatcher(BOX_FILE).include(request, response);
            return null;
        }
        return BOX;
    }

    /**
     * Several boxes in one answer. Each has its own status, so that a box that the user may not read, or that cannot be
     * drawn, does not take the others with it.
     */
    @PostMapping("/CaseManagementViewListNotesBatch")
    @RequiresSignIn(CHART_RIGHTS)
    public void listBatch(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        String patient = requireReadableChart(user, request);
        String provider = ChartRequestProvider.of(request, user);
        List<WantedBox> wanted = requireBoxes(request);
        requireProgramDomain(provider, patient);
        String program = program(request);

        Map<String, Object> before = new HashMap<>();
        BOX_ATTRIBUTES.forEach(name -> before.put(name, request.getAttribute(name)));
        List<DrawnBox> drawn = new ArrayList<>();
        try {
            for (WantedBox box : wanted) {
                drawn.add(draw(box, user, provider, patient, program, request, response));
            }
        } finally {
            before.forEach(request::setAttribute);
        }
        JsonResponseWriter.write(response, Map.of("panels", drawn));
    }

    /** One box that the chart asks for, with the place, the title and the colour that the box gets there. */
    private record WantedBox(String id, String issueCode, String title, String colour) {
    }

    /** The answer for one box. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DrawnBox(String id, int status, String html) {
    }

    private static List<WantedBox> requireBoxes(HttpServletRequest request) {
        String[] ids = sent(request, "panelId");
        String[] codes = sent(request, "panelIssueCode");
        String[] titles = sent(request, "panelTitle");
        String[] colours = sent(request, "panelHc");
        if (ids.length == 0 || ids.length > CppBatchPanelSupport.MAX_BATCH_PANELS
                || codes.length != ids.length || titles.length != ids.length || colours.length != ids.length) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<WantedBox> boxes = new ArrayList<>();
        for (int i = 0; i < ids.length; i++) {
            if (!CppBatchPanelSupport.isValidPanelId(ids[i]) || StringUtils.isBlank(codes[i])
                    || !CppBatchPanelSupport.isValidPanelTitle(titles[i])
                    || !CppBatchPanelSupport.isValidPanelHc(colours[i])) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            boxes.add(new WantedBox(ids[i], codes[i], titles[i], colours[i]));
        }
        return boxes;
    }

    private static String[] sent(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values == null ? new String[0] : values;
    }

    private DrawnBox draw(WantedBox box, LoggedInInfo user, String provider, String patient, String program,
            HttpServletRequest request, HttpServletResponse response) {
        try {
            BOX_ATTRIBUTES.forEach(request::removeAttribute);
            String[] codes = {box.issueCode()};
            Set<String> readable = new HashSet<>();
            if (!mayRead(user, patient, List.of(codes), readable)
                    || !fillBox(request, user, provider, patient, program, codes, readable)) {
                return new DrawnBox(box.id(), HttpServletResponse.SC_FORBIDDEN, null);
            }
            return include(box, user, provider, patient, request, response);
        } catch (RuntimeException | ServletException | IOException failure) {
            logger.error("The box {} of the chart could not be drawn: {}", LogSafe.sanitize(box.id()),
                    LogSafe.exceptionTrace(failure));
            return new DrawnBox(box.id(), HttpServletResponse.SC_INTERNAL_SERVER_ERROR, null);
        }
    }

    private DrawnBox include(WantedBox box, LoggedInInfo user, String provider, String patient,
            HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        String appointment = request.getParameter("appointment_no");
        String identUrl = CppBatchPanelSupport.buildIdentUrl(box.colour(), ChartProgramContext.token(request), provider,
                patient, box.issueCode(), box.title(), box.id(), appointment);
        request.setAttribute("identUrl", identUrl);
        request.setAttribute("addUrl", addUrl(request, provider, patient));

        // The page of a box reads the parameters of a request for this box alone.
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("hc", box.colour());
        parameters.put("cmd", box.id());
        parameters.put("title", box.title());
        parameters.put("issue_code", box.issueCode());
        parameters.put("demographicNo", patient);
        if (appointment != null) {
            parameters.put("appointment_no", appointment);
        }
        RequestDispatcher page = request.getRequestDispatcher(BOX_FILE);
        CppBatchPanelSupport.BufferingPanelResponseWrapper answer =
                new CppBatchPanelSupport.BufferingPanelResponseWrapper(response);
        HttpServletRequest scoped = new CppBatchPanelSupport.ScopedPanelRequestWrapper(request, parameters, identUrl);
        publishBoxModel(scoped, user);
        page.include(scoped, answer);
        if (answer.isRedirected()) {
            return new DrawnBox(box.id(), HttpServletResponse.SC_FORBIDDEN, null);
        }
        return answer.getCapturedStatus() >= HttpServletResponse.SC_BAD_REQUEST
                ? new DrawnBox(box.id(), answer.getCapturedStatus(), null)
                : new DrawnBox(box.id(), HttpServletResponse.SC_OK, answer.getCapturedContent());
    }

    @SuppressWarnings("unchecked")
    private void publishBoxModel(HttpServletRequest request, LoggedInInfo user) {
        request.setAttribute(CppBoxViewModel.ATTRIBUTE, CppBoxViewModel.assemble(
                request,
                user,
                (Collection<CaseManagementNote>) request.getAttribute("Notes"),
                (List<CaseManagementNoteExt>) request.getAttribute("NoteExts"),
                (String) request.getAttribute("issueIds"),
                (String) request.getAttribute("addUrl"),
                (String) request.getAttribute("identUrl"),
                (String) request.getAttribute("cppIssue"),
                userPropertyDao));
    }

    /**
     * Hands the page the notes of these issues.
     *
     * @param readable the codes that the user may read; the stored spelling of a code is asked for as well, because the
     *                 database finds an issue whatever the case of its letters
     * @return false if the user may not read the notes of one of the issues; then nothing was read
     */
    private boolean fillBox(HttpServletRequest request, LoggedInInfo user, String provider, String patient, String program,
            String[] codes, Set<String> readable) {
        List<Issue> issues = caseManagement.getIssueInfoByCode(provider, codes);
        if (!mayRead(user, patient, issues.stream().map(Issue::getCode).toList(), readable)) {
            return false;
        }
        String[] ids = issues.stream().map(issue -> String.valueOf(issue.getId())).toArray(String[]::new);
        Collection<CaseManagementNote> notes = caseManagement.filterNotes(user, provider,
                caseManagement.getActiveNotes(patient, ids), program);
        caseManagement.getEditors(notes);
        request.setAttribute("cppIssue", issues.stream().map(issue -> issue.getId() + ";"
                + SafeEncode.forUriComponent(issue.getCode()) + ";" + SafeEncode.forUriComponent(issue.getDescription()))
                .collect(Collectors.joining(";")));
        request.setAttribute("issueIds", String.join(",", ids));
        request.setAttribute("NoteExts", extensions(notes));
        request.setAttribute("Notes", notes);
        return true;
    }

    private boolean mayRead(LoggedInInfo user, String patient, List<String> codes, Set<String> readable) {
        for (String code : codes) {
            if (!readable.contains(code)) {
                if (!ChartIssueAccess.canReadIssueCode(security, user, patient, code)) {
                    return false;
                }
                readable.add(code);
            }
        }
        return true;
    }

    /** The extensions that were fetched with the notes, for each note the newest first. */
    private static List<CaseManagementNoteExt> extensions(Collection<CaseManagementNote> notes) {
        List<CaseManagementNoteExt> extensions = new ArrayList<>();
        Comparator<CaseManagementNoteExt> newestFirst = Comparator.comparing(CaseManagementNoteExt::getId).reversed();
        for (CaseManagementNote note : notes) {
            if (note != null && note.getId() != null && note.getExtend() != null) {
                note.getExtend().stream().sorted(newestFirst).forEachOrdered(extensions::add);
            }
        }
        return extensions;
    }

    /** Where the script of the chart saves a note of the box; it adds the number of the note. */
    private static String addUrl(HttpServletRequest request, String provider, String patient) {
        String context = ChartProgramContext.token(request);
        return request.getContextPath() + "/CaseManagementEntryIssueNoteSave?"
                + (context == null ? "" : "chartContext=" + context + "&") + "providerNo=" + provider + "&demographicNo=" + patient
                + "&appointmentNo=" + request.getParameter("appointment_no") + "&noteId=";
    }

    private static String program(HttpServletRequest request) {
        return StringUtils.defaultIfEmpty(ChartProgramContext.resolve(request), "0");
    }

    private void requireProgramDomain(String provider, String patient) {
        if (!caseManagement.isClientInProgramDomain(provider, patient)) {
            throw new SecurityException("Patient program domain access denied");
        }
    }

    /** The patient of the request, if the user may read the chart and its notes. */
    private String requireReadableChart(LoggedInInfo user, HttpServletRequest request) {
        String patient = EncounterPatientContext.requireDemographicNo(request);
        PatientRecordAccess.require(security, user, patient, "_eChart", SecurityInfoManager.READ);
        PatientRecordAccess.require(security, user, patient, "_casemgmt.notes", SecurityInfoManager.READ);
        return patient;
    }
}
