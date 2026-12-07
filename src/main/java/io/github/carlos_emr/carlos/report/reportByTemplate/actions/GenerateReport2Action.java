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
//This action generates the report after the user filled in all the params


package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;


import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Created on December 21, 2006, 10:47 AM
 *
 * @author apavel (Paul)
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

public class GenerateReport2Action extends ActionSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    public GenerateReport2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    GenerateReport2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Runs the report the request names (the {@code type} parameter picks its reporter) and, when it succeeds,
     * keeps its CSV on the server for the export buttons ({@link ReportCsvDownloads#offer}).
     *
     * @return {@link #SUCCESS} for the result page, or {@code "fail"} when the reporter refused or failed
     * @throws SecurityException when the signed-in provider has neither {@code _admin} nor {@code _report} read
     */
    @Override
    public String execute() {

        HttpSession session = request.getSession(false);
        LoggedInInfo loggedInInfo;
        try {
            loggedInInfo = session == null ? null : LoggedInInfo.getLoggedInInfoFromSession(session);
        } catch (IllegalStateException ended) {
            throw new SecurityException("The report session has ended", ended);
        }
        if (loggedInInfo == null) {
            throw new SecurityException("missing required sec object (_admin or _report)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin or _report)");
        }

        Reporter reporter = ReportFactory.getReporter(request.getParameter("type"));

        if (reporter.generateReport(request)) {
            // Keep the CSV on the server for the export buttons; the result page carries only a token.
            ReportCsvDownloads.offer(request, loggedInInfo.getLoggedInProviderNo(), session);
            return SUCCESS;
        }

        return "fail";


    }

}
