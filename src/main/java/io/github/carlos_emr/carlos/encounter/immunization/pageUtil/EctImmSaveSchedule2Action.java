/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.data.EctImmImmunizationData;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.UtilXML;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public final class EctImmSaveSchedule2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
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
                        String givenDate = nonNullParam(sCell + "_givenDate");
                        String refusedDate = nonNullParam(sCell + "_refusedDate");
                        String lot = nonNullParam(sCell + "_lot");
                        String provider = nonNullParam(sCell + "_provider");
                        String comments = nonNullParam(sCell + "_comments");
                        cell.setAttribute("givenDate", givenDate);
                        cell.setAttribute("refusedDate", refusedDate);
                        cell.setAttribute("lot", lot);
                        // "provider" is the attribute schedules were saved with; a namespace rename wrote
                        // "providers" for a while, which the readers still accept. Keep one attribute.
                        cell.setAttribute("provider", provider);
                        cell.removeAttribute("providers");
                        cell.setAttribute("comments", comments);
                    }

                    String comments = nonNullParam(sRow + "_comments_text");
                    NodeList cmnts = row.getElementsByTagName("comments");
                    if (cmnts.getLength() > 0)
                        cmnts.item(0).setTextContent(comments);
                    else
                        UtilXML.addNode(row, "comments", comments);
                }

            }

            String sXML = UtilXML.toXML(doc);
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

    private String nonNullParam(String name) {
        String value = request.getParameter(name);
        return value == null ? "" : value;
    }
}
