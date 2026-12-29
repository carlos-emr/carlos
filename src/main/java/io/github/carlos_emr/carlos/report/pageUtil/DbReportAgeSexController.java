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

package io.github.carlos_emr.carlos.report.pageUtil;

import java.time.LocalDate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for regenerating the age/sex report data.
 *
 * <p>Migrated from {@code oscarReport/dbReportAgeSex.jsp}. Accepts POST only and
 * enforces {@code _report} or {@code _admin.reporting} write privilege before
 * rebuilding the age/sex records for the clinic's date and forwarding to the report view.
 *
 * @since 2026-04-05
 */
@PageController
public class DbReportAgeSexController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final HttpServletRequest request = CurrentRequest.getRequest();
    private final HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final ReportAgeSexDao reportAgeSexDao;

    public DbReportAgeSexController(SecurityInfoManager securityInfoManager, ReportAgeSexDao reportAgeSexDao) {
        this.securityInfoManager = securityInfoManager;
        this.reportAgeSexDao = reportAgeSexDao;
    }

    /**
     * Deletes and repopulates age/sex report data, then forwards to the report view.
     *
     * @return {@code "success"} mapped to {@code /WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp}
     * @throws Exception if an unexpected error occurs during data population
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/oscarReport/DbReportAgeSex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.WRITE, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_report or _admin.reporting)");
        }

        try {
            reportAgeSexDao.rebuild(LocalDate.now());
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to regenerate age/sex report data — data may be inconsistent", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Failed to regenerate report data");
            return NONE;
        }

        return SUCCESS;
    }
}
