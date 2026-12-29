/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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


package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.UtilXML;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public final class EctImmSaveScheduleController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final SecurityInfoManager securityInfoManager;

    public EctImmSaveScheduleController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/encounter/immunization/saveSchedule", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "reload", view = "/WEB-INF/jsp/encounter/immunization/Schedule.jsp")
    @Outcome(name = "configure", forward = "/encounter/immunization/loadConfig")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute()
            throws ServletException, IOException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        if ("Configure".equalsIgnoreCase(request.getParameter("hdnAction")))
            return "configure";

        if ("ShowAll".equalsIgnoreCase(request.getParameter("hdnAction"))) {
            request.setAttribute("showDeleted", "true");
            return "reload";
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        int expectedVersion;
        try {
            expectedVersion = Integer.parseInt(request.getParameter("scheduleVersion"));
            if (expectedVersion <= 0) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "A schedule version is required. Reload the schedule.");
            return NONE;
        }
        // The one patient Schedule.jsp names (demographic_no), checked as saveConfig and
        // deleteSchedule check theirs: the save wrote any patient number posted to it, or none.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, invalidPatient.getMessage());
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, Integer.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        try {
            // Load the authoritative server-side schedule XML for this patient and version instead
            // of trusting client-supplied xmlDoc structure (prevents forging column/row markup).
            EctImmImmunizationData imm = new EctImmImmunizationData();
            Immunizations currentSchedule = imm.getCurrentSchedule(demographicNo);
            if (currentSchedule == null
                    || currentSchedule.getId() == null
                    || currentSchedule.getId().intValue() != expectedVersion
                    || currentSchedule.getImmunizations() == null) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "The immunization schedule changed. Reload it before saving, deleting, or restoring.");
                return NONE;
            }

            Document doc = UtilXML.parseXML(currentSchedule.getImmunizations());
            if (doc == null) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to parse immunization schedule.");
                return NONE;
            }
            NodeList sets = doc.getElementsByTagName("immunizationSet");
            for (int i = 0; i < sets.getLength(); i++) {
                Element set = (Element) sets.item(i);
                NodeList rows = set.getElementsByTagName("row");
                for (int j = 0; j < rows.getLength(); j++) {
                    Element row = (Element) rows.item(j);
                    String sRow = "tdSet" + i + "_Row" + j;
                    if (row.getAttribute("name") == null || row.getAttribute("name").isEmpty()) {
                        String rowName = request.getParameter(sRow + "_name_text");
                        if (rowName != null) {
                            row.setAttribute("name", rowName);
                        }
                    }
                    NodeList cells = row.getElementsByTagName("cell");
                    for (int k = 0; k < cells.getLength(); k++) {
                        Element cell = (Element) cells.item(k);
                        String index = cell.getAttribute("index");
                        String sCell = sRow + "_Col" + index;
                        String givenDate = request.getParameter(sCell + "_givenDate");
                        String refusedDate = request.getParameter(sCell + "_refusedDate");
                        String lot = request.getParameter(sCell + "_lot");
                        String provider = request.getParameter(sCell + "_provider");
                        String comments = request.getParameter(sCell + "_comments");
                        if (givenDate != null) {
                            cell.setAttribute("givenDate", givenDate);
                        }
                        if (refusedDate != null) {
                            cell.setAttribute("refusedDate", refusedDate);
                        }
                        if (lot != null) {
                            cell.setAttribute("lot", lot);
                        }
                        if (provider != null) {
                            // "provider" is the attribute schedules were saved with; a namespace rename wrote
                            // "providers" for a while, which the readers still accept. Keep one attribute.
                            cell.setAttribute("provider", provider);
                            cell.removeAttribute("providers");
                        }
                        if (comments != null) {
                            cell.setAttribute("comments", comments);
                        }
                    }

                    updateRowComment(row, request.getParameter(sRow + "_comments_text"));
                }

            }

            String sXML = UtilXML.toXML(doc);
            if (sXML.isEmpty()) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to serialize immunization schedule.");
                return NONE;
            }
            if (!imm.saveImmunizations(demographicNo, loggedInInfo.getLoggedInProviderNo(), sXML, expectedVersion)) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "The immunization schedule changed. Reload it before saving, deleting, or restoring.");
                return NONE;
            }
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error", ex);
            throw new ServletException("Exception occurred in SaveScheduleAction", ex);
        }

        return "reload";
    }

    private static void updateRowComment(Element row, String submitted) {
        if (submitted == null) {
            return;
        }
        Node comment = row.getElementsByTagName("comments").item(0);
        if (comment == null) {
            UtilXML.addNode(row, "comments", submitted);
            return;
        }
        // Recheck the stored DOM even for an old form that posted an empty input.
        var current = UtilXML.getEditableText(comment);
        // A single-line HTML input strips CR and LF, even when the user never edits it.
        // Compare the value the browser displays, retaining the original DOM on a match.
        if (current.isPresent() && !current.get().replace("\r", "").replace("\n", "").equals(submitted)) {
            comment.setTextContent(submitted);
        }
    }
}
