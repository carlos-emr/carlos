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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.web;

import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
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
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmDocumentSubClassDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmSubClassMappingDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmReportDisplayRequest;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/**
 * Clean-room Struts 7 Pattern 2 MVC action for {@code hospitalReportManager/Display}.
 *
 * <p>Enforces unforgeable server-side {@code INCLUDE_REQUEST_URI} gating (never trusting client
 * {@code inboxInline} parameters for authorization), checks {@code _hrm r} and per-patient
 * {@link HRMReportAccess} rules before reading document rows or XML files, records READ audit
 * logs and provider viewed state, and publishes an immutable {@link HrmReportDisplayViewModel}.</p>
 *
 * @since 2026-12-18
 */
public final class HrmReportDisplay2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final String RESULT_DISPLAY = "display";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentDao hrmDocumentDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final transient HRMDocumentToProviderDao hrmDocumentToProviderDao;
    private final transient HrmReportDisplayViewModelAssembler assembler;

    public HrmReportDisplay2Action(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HRMDocumentToProviderDao hrmDocumentToProviderDao,
            HrmDocumentSubClassDao hrmDocumentSubClassDao,
            HrmSubClassMappingDao hrmSubClassMappingDao,
            HRMCategoryDao hrmCategoryDao,
            HRMDocumentCommentDao hrmDocumentCommentDao,
            DemographicDao demographicDao,
            ProviderDao providerDao,
            HrmVersionService hrmVersionService) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.hrmDocumentToProviderDao = hrmDocumentToProviderDao;
        this.assembler = new HrmReportDisplayViewModelAssembler(
                hrmDocumentDao,
                hrmDocumentToDemographicDao,
                hrmDocumentToProviderDao,
                hrmDocumentSubClassDao,
                hrmSubClassMappingDao,
                hrmCategoryDao,
                hrmDocumentCommentDao,
                demographicDao,
                providerDao,
                hrmVersionService);
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        HrmReportDisplayRequest displayReq = HrmReportDisplayRequest.from(request);

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            if (displayReq.serverSideInclude()) {
                return NONE;
            }
            throw new SecurityException("missing required sec object (_hrm)");
        }

        Integer reportId = displayReq.reportId();
        if (reportId == null || reportId <= 0) {
            if (displayReq.serverSideInclude()) {
                return NONE;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        List<HRMDocumentToDemographic> demographicLinks =
                hrmDocumentToDemographicDao.findByHrmDocumentId(reportId);
        if (!HRMReportAccess.mayReadReport(securityInfoManager, loggedInInfo, demographicLinks)) {
            if (displayReq.serverSideInclude()) {
                request.setAttribute(
                        HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE,
                        HrmReportDisplayViewModel.inlineAccessDenied(
                                String.valueOf(reportId), displayReq.inboxInline(), displayReq.inWindow()));
                return RESULT_DISPLAY;
            }
            throw HRMReportAccess.denied();
        }

        HRMDocument document = hrmDocumentDao.find(reportId.intValue());
        if (document == null) {
            if (displayReq.serverSideInclude()) {
                return NONE;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        markViewedByCurrentProvider(reportId, providerNo);
        recordReadAudit(request, providerNo, reportId, demographicLinks, displayReq.demographicNo());

        HRMReport parsedReport = HRMReportParser.parseReport(loggedInInfo, document.getReportFile());
        if (parsedReport == null) {
            request.setAttribute(
                    HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE,
                    HrmReportDisplayViewModel.notFound(
                            String.valueOf(reportId), displayReq.inboxInline(), displayReq.inWindow()));
            return RESULT_DISPLAY;
        }

        HrmReportDisplayViewModel viewModel = assembler.assemble(
                loggedInInfo, displayReq, document, parsedReport, demographicLinks, request.getLocale());
        request.setAttribute(HrmReportDisplayViewModelAssembler.VIEW_MODEL_ATTRIBUTE, viewModel);
        return RESULT_DISPLAY;
    }

    private void markViewedByCurrentProvider(int reportId, String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return;
        }
        HRMDocumentToProvider link =
                hrmDocumentToProviderDao.findByHrmDocumentIdAndProviderNo(reportId, providerNo);
        if (link != null && !Integer.valueOf(1).equals(link.getViewed())) {
            link.setViewed(1);
            hrmDocumentToProviderDao.merge(link);
        }
    }

    private static void recordReadAudit(
            HttpServletRequest request,
            String providerNo,
            int reportId,
            List<HRMDocumentToDemographic> demographicLinks,
            String requestedDemographicNo) {
        HRMDocumentToDemographic chosen = HRMReportPatientLink.choose(demographicLinks, requestedDemographicNo);
        String auditDemoNo = (chosen != null && chosen.getDemographicNo() != null && chosen.getDemographicNo() > 0)
                ? String.valueOf(chosen.getDemographicNo())
                : null;
        if (auditDemoNo != null) {
            LogAction.addLog(providerNo, LogConst.READ, LogConst.CON_HRM,
                    String.valueOf(reportId), request.getRemoteAddr(), auditDemoNo);
        } else {
            LogAction.addLog(providerNo, LogConst.READ, LogConst.CON_HRM,
                    String.valueOf(reportId), request.getRemoteAddr());
        }
    }
}
