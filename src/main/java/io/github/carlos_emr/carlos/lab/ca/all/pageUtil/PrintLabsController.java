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


/*
 * PrintLabsController.java
 *
 * Created on November 27, 2007, 9:42 AM
 *
 */

package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * @author wrighd
 */

@PageController
public class PrintLabsController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final PatientLabRoutingDao patientLabRoutingDao;

    public PrintLabsController(SecurityInfoManager securityInfoManager, PatientLabRoutingDao patientLabRoutingDao) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
    }

    @RequestMapping(path = "/lab/CA/ALL/PrintPDF", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "error", view = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp", onFailure = true)
    public String execute() {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String segmentID = request.getParameter("segmentID");
        Integer labNo = LabPatientAccess.positiveIdentity(segmentID);
        if (labNo == null) {
            logger.warn("PrintLabsController called with invalid segmentID: {}", LogSafe.sanitize(segmentID)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        // Resolve the real owner before logging, parsing HL7, setting PDF headers or creating files.
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao,
                LoggedInInfo.getLoggedInInfoFromSession(request), labNo, "HL7");

        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.READ, LogConst.CON_HL7_LAB, segmentID, request.getRemoteAddr(),
                LabPatientAccess.auditPatient(patientLabRoutingDao, labNo, "HL7"));

        try {
            response.setHeader("Cache-Control", "no-store");
            MessageHandler handler = Factory.getHandler(segmentID);
            // Sanitize patient name for Content-Disposition header to prevent header injection (CRLF, quotes)
            String safeName = handler.getPatientName().replaceAll("[\\r\\n\"\\\\]", "").replaceAll("\\s", "_");
            if (handler.getHeaders().get(0).equals("CELLPATHR")) {//if it is a VIHA RTF lab
                response.setContentType("text/rtf");  //octet-stream
                response.setHeader("Content-Disposition", "attachment; filename=\"" + safeName + "_LabReport.rtf\"");
                LabPDFCreator pdf = new LabPDFCreator(request, response.getOutputStream());
                pdf.printRtf();
            } else {
                response.setContentType("application/pdf");  //octet-stream
                response.setHeader("Content-Disposition", "attachment; filename=\"" + safeName + "_LabReport.pdf\"");

                //first write to a file
                File f = io.github.carlos_emr.carlos.utility.PathValidationUtils.createSecureTempFile("labReport", ".pdf");
                try {
                    LabPDFCreator pdf;
                    try (FileOutputStream fos = new FileOutputStream(f)) {
                        pdf = new LabPDFCreator(request, fos);
                        pdf.printPdf();
                    }
                    pdf.addEmbeddedDocuments(f, response.getOutputStream());
                } finally {
                    if (f.exists() && !f.delete()) {
                        f.deleteOnExit();
                        logger.warn("Failed to delete temporary lab report PDF for segmentID {}; scheduled deletion on JVM exit", LogSafe.sanitizeObject(labNo));
                    }
                }
            }
        } catch (IOException ioe) {
            logger.error("IOException occurred inside PrintLabsController: {}", LogSafe.exceptionTrace(ioe));
            request.setAttribute("printError", Boolean.valueOf(true));
            return "error";
        } catch (Exception e) {
            logger.error("Unknown Exception occurred inside PrintLabsController: {}", LogSafe.exceptionTrace(e));
            request.setAttribute("printError", Boolean.valueOf(true));
            return "error";
        }

        return null;

    }


}
