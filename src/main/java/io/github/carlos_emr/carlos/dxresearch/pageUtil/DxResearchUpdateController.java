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

package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public class DxResearchUpdateController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    /** Refuses a day the calendar does not have, where a lenient parser takes a day of the next month. */
    private static final DateTimeFormatter CALENDAR_DAY = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final PartialDateDao partialDateDao;
    private final SecurityInfoManager securityInfoManager;
    private final DxresearchDAO dxresearchDAO;

    public DxResearchUpdateController(PartialDateDao partialDateDao, SecurityInfoManager securityInfoManager,
            DxresearchDAO dxresearchDAO) {
        this.partialDateDao = partialDateDao;
        this.securityInfoManager = securityInfoManager;
        this.dxresearchDAO = dxresearchDAO;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = {"/oscarResearch/oscarDxResearch/dxResearchUpdate",
            "/oscarResearch/dxresearch/dxResearchUpdate"}, method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "failure", view = "/WEB-INF/jsp/oscarResearch/oscarDxResearch/dxResearch.jsp")
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws ServletException, IOException {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_dxresearch", "u", null)) {
            throw new SecurityException("missing required sec object (_dxresearch u)");
        }

        String status = request.getParameter("status");
        String did = request.getParameter("did");
        String demographicNo = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("demographicNo"));
        String providerNo = request.getParameter("providerNo");
        String typedDate = StringUtils.trimToEmpty(request.getParameter("startdate"));

        if (did == null || !did.matches("\\d+")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid did parameter");
            return NONE;
        }
        if (demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid demographicNo parameter");
            return NONE;
        }
        if (providerNo == null || !providerNo.matches("\\d+")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid providerNo parameter");
            return NONE;
        }

        int demographicNoInt = Integer.parseInt(demographicNo);
        int providerNoInt = Integer.parseInt(providerNo);

        PatientRecordAccess.require(securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request),
                demographicNo, "_dxresearch", "u");
        Dxresearch research = dxresearchDAO.find(ConversionUtils.fromIntString(did));
        if (research == null || !Integer.valueOf(demographicNoInt).equals(research.getDemographicNo())) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (status != null && (status.equals("C") || status.equals("D"))) {
            research.setStatus(status.charAt(0));
        }
        // One form serves Update, Resolve and Delete, and the last two post no date: then the stored
        // date and its precision stay as they are.
        if (research.getStatus() == 'A' && !typedDate.isEmpty()) {
            String submitted = typedDate.replace('/', '-');
            LocalDate startDate = firstDay(submitted);
            if (startDate == null) {
                request.setAttribute("actionErrors", List.of(getText(
                        "oscarResearch.oscarDxResearch.dxResearch.msgStartDateNotSaved", new String[]{typedDate})));
                DxSetupResearchController.publishPatient(request, demographicNo, Integer.toString(providerNoInt));
                return "failure";
            }
            research.setStartDate(java.sql.Date.valueOf(startDate));
            partialDateDao.setPartialDate(submitted, PartialDate.DXRESEARCH, Integer.valueOf(did), PartialDate.DXRESEARCH_STARTDATE);
        }
        research.setUpdateDate(new Date());

        dxresearchDAO.merge(research);


        StringBuffer forward = new StringBuffer(request.getContextPath() + "/oscarResearch/dxresearch/setupDxResearch");
        forward.append("?demographicNo=").append(URLEncoder.encode(Integer.toString(demographicNoInt), StandardCharsets.UTF_8));
        forward.append("&providerNo=").append(URLEncoder.encode(Integer.toString(providerNoInt), StandardCharsets.UTF_8));
        forward.append("&quickList=");

        String ip = request.getRemoteAddr();
        String contentId = String.valueOf(research.getId());
        LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.UPDATE, "DX", contentId, ip, demographicNo);


        response.sendRedirect(forward.toString());
        return NONE;
    }

    /**
     * The day to store for a typed YYYY, YYYY-MM or YYYY-MM-DD (a one-digit month or day is read as
     * well), or {@code null} for any other text and for a date that does not exist.
     */
    private LocalDate firstDay(String submitted) {
        String day = partialDateDao.getFullDate(submitted);
        if (!day.matches("[1-9]\\d{3}-\\d{1,2}-\\d{1,2}")) { // NOSONAR javabugs:S2259 - getFullDate returns null only for null
            return null;
        }
        try {
            return LocalDate.parse(day, CALENDAR_DAY);
        } catch (DateTimeParseException noSuchDay) {
            return null;
        }
    }

}
