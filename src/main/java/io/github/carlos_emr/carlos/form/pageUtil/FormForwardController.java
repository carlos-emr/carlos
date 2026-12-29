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

package io.github.carlos_emr.carlos.form.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.LogSafe;

import java.io.IOException;
import java.net.URLDecoder;
import java.sql.SQLException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.codec.CharEncoding;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.form.engine.web.RemovedForms;
import io.github.carlos_emr.carlos.form.gate.FormShortcutRouteResolver;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class FormForwardController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final RemovedForms removedForms;

    public FormForwardController(SecurityInfoManager securityInfoManager, RemovedForms removedForms) {
        this.securityInfoManager = securityInfoManager;
        this.removedForms = removedForms;
    }

    /**
     * forward to the current specified form, e.g. ../form/formar.jsp?demographic_no=
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/form/forwardshortcutname", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demographicNo = request.getParameter("demographic_no");

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, demographicNo)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        String formName = request.getParameter("formname");
        String appointmentNo = request.getParameter("appointmentNo");
        String formId = request.getParameter("formId");
        String provNo = request.getParameter("provNo");

        try {
            if (formName == null || formName.isBlank()) {
                throw new IllegalArgumentException("Invalid form name");
            }
            String strFrm = URLDecoder.decode(formName, CharEncoding.UTF_8);
            String redirect = request.getContextPath()
                    + FormShortcutRouteResolver.resolve(demographicNo, strFrm, formId, appointmentNo, provNo);
            response.sendRedirect(redirect);
        } catch (SQLException e) {
            logger.error("Failed to resolve form shortcut path: {}", LogSafe.exceptionTrace(e));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to resolve form path");
        } catch (IllegalArgumentException e) {
            if (logger.isWarnEnabled()) {
                logger.warn("Invalid form shortcut path requested");
            }
            // A name that the site still knows gets an explanation: its records are kept although nothing opens them.
            if (!removedForms.explainName(request, response, formName)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form path");
            }
        }
        return NONE;
    }

}
