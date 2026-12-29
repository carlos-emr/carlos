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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportPatientLink;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 7 read-only action serving {@code /hospitalReportManager/Display} in both
 * standalone and server-side {@code <jsp:include>} inbox preview modes.
 *
 * <p>Enforces {@code _hrm r} privilege before parsing request parameters and determines
 * include-vs-standalone refusal behavior strictly from
 * {@link RequestDispatcher#INCLUDE_REQUEST_URI} (never client-controllable parameters).
 * Marks the viewer's provider link {@code viewed = 1} only after XML parsing succeeds.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class HrmReportDisplayController extends PageSupport {

    /** Struts result name forwarding to {@code displayHRMReport.jsp}. */
    public static final String RESULT_DISPLAY = "display";

    /** Request attribute name holding the immutable {@link HrmReportDisplayViewModel}. */
    public static final String VIEW_MODEL_ATTR = "hrmReportViewModel";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentDao hrmDocumentDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final transient HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final transient HrmReportDisplayViewModelAssembler viewModelAssembler;

    /**
     * Spring DI constructor for Struts/Spring instantiation.
     */
    @Autowired
    public HrmReportDisplayController(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmReportDisplayViewModelAssembler viewModelAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.viewModelAssembler = viewModelAssembler;
    }

    /**
     * Public no-argument fallback constructor resolving Spring-managed collaborators lazily
     * for standalone or test-harness instantiation.
     */
    public HrmReportDisplayController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                SpringUtils.getBean(HRMDocumentToProviderDao.class),
                resolveAssembler());
    }

    @RequestMapping(path = "/hospitalReportManager/Display", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "display", view = "/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        boolean serverSideInclude = request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null;

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            if (serverSideInclude) {
                return NONE;
            }
            throw new SecurityException("missing required sec object (_hrm)");
        }

        HrmReportDisplayRequest displayReq = HrmReportDisplayRequest.from(request);
        if (displayReq.reportId() == null) {
            if (!serverSideInclude) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
            return NONE;
        }

        int reportId = displayReq.reportId().intValue();
        List<HRMDocumentToDemographic> demoLinks = hrmDocumentToDemographicDao.findByHrmDocumentId(reportId);
        if (!HRMReportAccess.mayReadReport(securityInfoManager, loggedInInfo, demoLinks)) {
            if (serverSideInclude) {
                request.setAttribute(VIEW_MODEL_ATTR,
                        HrmReportDisplayViewModel.refused(reportId, displayReq.inboxInline(), displayReq.inWindow()));
                return RESULT_DISPLAY;
            }
            throw HRMReportAccess.denied();
        }

        HRMDocument document = findDocument(reportId);
        if (document == null) {
            if (!serverSideInclude) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
            }
            return NONE;
        }

        HRMReport hrmReport = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
        if (hrmReport == null) {
            request.setAttribute(VIEW_MODEL_ATTR,
                    HrmReportDisplayViewModel.unparseable(reportId, displayReq.inboxInline(), displayReq.inWindow()));
            request.setAttribute("hrmReportTooLarge", HRMReportParser.isTooLarge(document.getReportFile()));
            return RESULT_DISPLAY;
        }

        markCurrentProviderViewed(loggedInInfo, reportId);
        recordReadAudit(loggedInInfo, request, reportId, demoLinks, displayReq.requestedDemographicNo());

        HrmReportDisplayViewModel viewModel = viewModelAssembler.assemble(
                loggedInInfo, displayReq, document, hrmReport, demoLinks, request.getLocale());
        request.setAttribute(VIEW_MODEL_ATTR, viewModel);
        request.setAttribute("hrmENotification",
                io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.classify(
                        document, hrmReport, viewModel.patientLinked()));
        request.setAttribute("hrmStatusBanner",
                io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner.classify(
                        viewModel.reportStatus()));
        return RESULT_DISPLAY;
    }

    private HRMDocument findDocument(int reportId) {
        HRMDocument doc = hrmDocumentDao.find(reportId);
        if (doc != null) {
            return doc;
        }
        List<HRMDocument> rows = hrmDocumentDao.findById(reportId);
        return (rows == null || rows.isEmpty()) ? null : rows.get(0);
    }

    private void markCurrentProviderViewed(LoggedInInfo loggedInInfo, int reportId) {
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return;
        }
        List<HRMDocumentToProvider> rows =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNoList(reportId, providerNo);
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (HRMDocumentToProvider row : rows) {
            if (row != null && !Integer.valueOf(1).equals(row.getViewed())) {
                row.setViewed(1);
                hrmDocumentToProviderDao.merge(row);
            }
        }
    }

    private void recordReadAudit(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            int reportId,
            List<HRMDocumentToDemographic> demoLinks,
            String requestedDemo) {
        HRMDocumentToDemographic chosen = HRMReportPatientLink.choose(demoLinks, requestedDemo);
        String demoStr = (chosen != null && chosen.getDemographicNo() != null && chosen.getDemographicNo() > 0)
                ? String.valueOf(chosen.getDemographicNo())
                : null;
        LogAction.addLog(loggedInInfo, LogConst.READ, LogConst.CON_HRM, String.valueOf(reportId), demoStr, null);
    }

    private static HrmReportDisplayViewModelAssembler resolveAssembler() {
        HrmReportDisplayViewModelAssembler existing = optionalBean(HrmReportDisplayViewModelAssembler.class);
        if (existing != null) {
            return existing;
        }
        return new HrmReportDisplayViewModelAssembler(
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                SpringUtils.getBean(HRMDocumentToProviderDao.class),
                optionalBean(HRMDocumentCommentDao.class),
                optionalBean(HRMCategoryDao.class),
                optionalBean(HrmReportSubClassAssignmentRepository.class),
                optionalBean(HrmFacilitySubClassRuleRepository.class),
                optionalBean(DemographicDao.class),
                optionalBean(ProviderDao.class),
                optionalBean(HrmVersionService.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    private static <T> T optionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
