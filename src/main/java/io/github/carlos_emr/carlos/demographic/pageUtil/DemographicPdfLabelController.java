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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for demographic label generation. Replaces the
 * {@code demographiccontrol.jsp} {@code displaymode=pdflabel} route.
 * Forwards to {@code demographicpdflabel.jsp} which renders a print-oriented
 * HTML page displaying the patient demographic record. Despite the legacy
 * name, no PDF is generated — the page is designed for browser printing.
 *
 * @since 2026-04-04
 */
@PageController
public class DemographicPdfLabelController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;

    public DemographicPdfLabelController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates session, demographic read privileges, and canonical patient-record access
     * (including {@code _demographic$N} and {@code _eChart$N} lockouts when {@code demographic_no}
     * is supplied), then forwards to the print-oriented demographic label JSP.
     *
     * @return {@link #SUCCESS} on successful authorization
     * @throws SecurityException if the session is missing or the user lacks
     *         {@code _demographic} read privilege or patient record access
     */
    @RequestMapping(path = "/demographic/DemographicPdfLabel", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/demographic/demographicpdflabel.jsp")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicPdfLabelController: missing session");
            throw new SecurityException("missing required session");
        }
        PatientRecordAccess.requireCanonicalOrGeneral(
                securityInfoManager, loggedInInfo, request.getParameter("demographic_no"), "_demographic", "r");
        return SUCCESS;
    }
}
