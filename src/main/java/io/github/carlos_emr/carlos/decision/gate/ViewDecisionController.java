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
package io.github.carlos_emr.carlos.decision.gate;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Privilege + HTTP-method gate for clinical decision-support JSPs (annual
 * review and antenatal planners, checklists, risk editors).
 *
 * Every JSP in {@code /WEB-INF/jsp/decision/} is routed through this action.
 * All execution paths require {@code _form r}. When the request carries a
 * {@code submit} parameter whose trimmed value (case-insensitive, {@link
 * Locale#ROOT}) starts with "save", the action additionally requires the
 * request be POST and {@code _form w} -- this closes the GET-triggered
 * mutation vector the original JSPs presented, where scriptlet code would
 * persist {@code DesAnnualReviewPlan}/{@code Desaprisk} rows or overwrite
 * XML config files based solely on query-string parameters.
 *
 * The actual save logic remains in the JSP scriptlets (pending a future
 * refactor into dedicated save actions); this gate prevents the scriptlets
 * from running on an unauthenticated GET.
 *
 * <p><b>Coupling note:</b> the gate's "save" prefix detection must stay in
 * sync with the scriptlet-side {@code submit} checks (currently
 * {@code equals(" Save ")} and {@code equals("Save and Exit")}). If a JSP
 * is added that mutates under a different {@code submit} value -- or under
 * no {@code submit} value at all -- the gate will NOT block it. Prefer
 * extracting new save logic into a dedicated {@code *2Action} rather than
 * relying on this prefix heuristic.
 */
@PageController
public final class ViewDecisionController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    public ViewDecisionController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/decision/annualreview/annualreviewplanner",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/annualreview/annualreviewplanner.jsp")
    public String annualreviewplanner(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/annualreview/annualreviewplannerprint",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/annualreview/annualreviewplannerprint.jsp")
    public String annualreviewplannerprint(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/antenatal/antenatalplanner", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp")
    public String antenatalplanner(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/antenatal/antenatalplannerprint",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/antenatal/antenatalplannerprint.jsp")
    public String antenatalplannerprint(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/antenatal/obarchecklistedit_99_12",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/antenatal/obarchecklistedit_99_12.jsp")
    public String obarchecklistedit9912(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/antenatal/obarriskedit_99_12", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/antenatal/obarriskedit_99_12.jsp")
    public String obarriskedit9912(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", null)) {
            throw new SecurityException("missing required sec object (_form r)");
        }

        String patient = request.getParameter("demographic_no");
        if (patient != null) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_form", "r");
        }
        String submit = request.getParameter("submit");
        if (submit != null && submit.trim().toLowerCase(Locale.ROOT).startsWith("save")) {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                try {
                    response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                } catch (IOException e) {
                    // Response may already be committed (broken pipe, client abort).
                    // Log for observability; the gate has already prevented the scriptlet
                    // save path by returning NONE below.
                    logger.warn("Failed to send 405 on non-POST save attempt", e);
                }
                return NONE;
            }
            if (patient != null) {
                PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_form", "w");
            }
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", null)) {
                throw new SecurityException("missing required sec object (_form w)");
            }
        }

        return SUCCESS;
    }
}
