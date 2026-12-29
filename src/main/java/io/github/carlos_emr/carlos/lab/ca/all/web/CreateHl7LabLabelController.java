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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.Hl7LabLabelService;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 Pattern-2 prototype action serving {@code lab/CA/ALL/createLabLabel}.
 *
 * <p>Enforces {@code _lab} write privilege, POST-only HTTP 405, positive {@code lab_no} validation,
 * {@link LabPatientAccess#requireLab} patient-lock authorization, blank-label short-circuiting,
 * and empty-200 / 500 AJAX responses without ever emitting JSON or logging label text. The stored
 * label is taken off only by {@code removeLabel=true}, never by an empty {@code label}.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class CreateHl7LabLabelController extends PageSupport {

    /** Struts result returned for non-AJAX requests forwarding to {@code labDisplay.jsp}. */
    public static final String COMPLETE = "complete";

    private static final String BLANK_LABEL_ERROR = "A non-empty lab label is required.";
    private static final String SAVE_FAILED_ERROR = "Unable to update the lab label.";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient Hl7LabLabelService labLabelService;

    /**
     * Fallback no-arg constructor for Struts instantiation paths without Spring constructor wiring.
     */
    public CreateHl7LabLabelController() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(PatientLabRoutingDao.class),
                SpringUtils.getBean(Hl7LabLabelService.class));
    }

    /**
     * Constructor-injected entry point for Spring prototype creation and unit testing.
     *
     * @param securityInfoManager SecurityInfoManager privilege verification collaborator
     * @param patientLabRoutingDao PatientLabRoutingDao patient ownership lookup collaborator
     * @param labLabelService Hl7LabLabelService label persistence service
     */
    @Autowired
    public CreateHl7LabLabelController(
            SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao,
            Hl7LabLabelService labLabelService) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.labLabelService = labLabelService;
    }

    /**
     * Authorizes and validates a lab label update request and delegates persistence to
     * {@link Hl7LabLabelService}.
     *
     * @return String {@link #NONE} for AJAX or rejected requests, or {@link #COMPLETE} for non-AJAX forms
     * @throws IOException if writing an HTTP error status fails
     * @throws SecurityException if {@code _lab} write privilege or patient-lock access is denied
     */
    @RequestMapping(path = "/lab/CA/ALL/createLabLabel", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "complete", view = "/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // 1. Privilege check before any parameter parsing or DAO call.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        // 2. POST-only method guard before parsing lab_no or invoking any DAO.
        if (!isPost(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST is required.");
            return NONE;
        }

        // 3. Positive 32-bit lab_no validation before patient ownership check.
        Integer labNo = LabPatientAccess.positiveIdentity(request.getParameter("lab_no"));
        if (labNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid lab identifier.");
            return NONE;
        }

        // 4. Patient-lock authorization resolved strictly from server-side patientLabRouting.
        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "HL7");

        // 5. AJAX detection combining RequestNegotiation and truthy ajaxcall parameter.
        boolean ajax = RequestNegotiation.isAjax(request) || isTruthyAjaxParam(request.getParameter("ajaxcall"));

        // 6. Blank-label short-circuit BEFORE invoking the service or DAO. The label box starts empty,
        // so an empty label is a stray click; taking a label off has a parameter of its own.
        String label = request.getParameter("label");
        boolean remove = "true".equals(request.getParameter("removeLabel"));
        if (!remove && (label == null || label.trim().isEmpty())) {
            if (ajax) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, BLANK_LABEL_ERROR);
                return NONE;
            }
            request.setAttribute("error", BLANK_LABEL_ERROR);
            return COMPLETE;
        }

        // 7. Persist the change without ever logging clinician-entered label text or emitting JSON.
        try {
            if (remove) {
                labLabelService.removeLabLabel(labNo);
            } else {
                labLabelService.updateLabLabel(labNo, label);
            }
        } catch (RuntimeException e) {
            logger.error("Failed persisting HL7 lab label for lab {}: {}",
                    LogSafe.sanitizeObject(labNo), e.getClass().getSimpleName());
            if (ajax) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, SAVE_FAILED_ERROR);
                return NONE;
            }
            request.setAttribute("error", SAVE_FAILED_ERROR);
            return COMPLETE;
        }

        if (ajax) {
            response.setStatus(HttpServletResponse.SC_OK);
            return NONE;
        }
        return COMPLETE;
    }

    private static boolean isPost(String method) {
        return method != null && "POST".equals(method.toUpperCase(Locale.ROOT));
    }

    private static boolean isTruthyAjaxParam(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        return !trimmed.isEmpty() && !"false".equals(trimmed.toLowerCase(Locale.ROOT));
    }
}
