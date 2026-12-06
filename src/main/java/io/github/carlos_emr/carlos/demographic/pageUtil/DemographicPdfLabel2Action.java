/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Struts2 action for demographic label generation. Replaces the
 * {@code demographiccontrol.jsp} {@code displaymode=pdflabel} route.
 * Forwards to {@code demographicpdflabel.jsp} which renders a print-oriented
 * HTML page displaying the patient demographic record. Despite the legacy
 * name, no PDF is generated — the page is designed for browser printing.
 *
 * @since 2026-04-04
 */
public class DemographicPdfLabel2Action extends ActionSupport {

    private static final Logger logger = MiscUtils.getLogger();

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    /**
     * Validates session, demographic read privileges, and canonical patient-record access
     * (including {@code _demographic$N} and {@code _eChart$N} lockouts when {@code demographic_no}
     * is supplied), then forwards to the print-oriented demographic label JSP.
     *
     * @return {@link #SUCCESS} on successful authorization, or {@link #NONE} on invalid patient ID
     * @throws SecurityException if the session is missing or the user lacks
     *         {@code _demographic} read privilege or patient record access
     */
    @Override
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            logger.warn("DemographicPdfLabel2Action: missing session");
            throw new SecurityException("missing required session");
        }
        String rawDemoNo = request.getParameter("demographic_no");
        if (rawDemoNo != null && !rawDemoNo.isEmpty()) {
            String canonicalDemoNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(rawDemoNo);
            if (canonicalDemoNo == null) {
                throw new SecurityException("missing required sec object (_demographic)");
            }
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, canonicalDemoNo, "_demographic", "r");
        } else if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", null)) {
            logger.warn("DemographicPdfLabel2Action: provider {} lacks _demographic read privilege",
                    loggedInInfo.getLoggedInProviderNo());
            throw new SecurityException("missing required sec object (_demographic)");
        }
        return SUCCESS;
    }
}
