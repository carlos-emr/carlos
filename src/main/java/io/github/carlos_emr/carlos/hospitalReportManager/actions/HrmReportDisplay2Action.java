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
package io.github.carlos_emr.carlos.hospitalReportManager.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Struts 7 MVC action mapped to {@code hospitalReportManager/Display}.
 *
 * <p>Enforces {@code _hrm} read privilege BEFORE parsing parameters, distinguishes standalone
 * requests from server-side {@code INCLUDE} strictly via {@code INCLUDE_REQUEST_URI} (never
 * client-controllable parameters), enforces per-patient {@link HRMReportAccess} before loading
 * the report row or XML file, and delegates ViewModel assembly to
 * {@link HrmReportDisplayViewModelAssembler}.</p>
 *
 * @since 2026-12-18
 */
@Component("hrmReportDisplay2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class HrmReportDisplay2Action extends ActionSupport {

    public static final String VIEW_MODEL_ATTR = "hrmReportViewModel";
    public static final String RESULT_DISPLAY = "display";

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient HRMDocumentDao hrmDocumentDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final transient HrmReportDisplayViewModelAssembler assembler;

    /**
     * Public no-arg fallback constructor for Struts harnesses and standalone instantiation.
     */
    public HrmReportDisplay2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(HRMDocumentDao.class),
                SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                new HrmReportDisplayViewModelAssembler(
                        SpringUtils.getBean(SecurityInfoManager.class),
                        SpringUtils.getBean(HRMDocumentDao.class),
                        SpringUtils.getBean(HRMDocumentToDemographicDao.class),
                        optionalBean(HRMDocumentToProviderDao.class),
                        optionalBean(HRMDocumentCommentDao.class),
                        optionalBean(HRMCategoryDao.class),
                        optionalBean(HrmReportSubClassAssignmentRepository.class),
                        optionalBean(HrmFacilitySubClassRuleRepository.class),
                        optionalBean(DemographicDao.class),
                        optionalBean(ProviderDao.class),
                        optionalBean(HrmVersionService.class)));
    }

    /**
     * Dependency-injection constructor for Spring 7 + Struts 7 and unit tests.
     */
    @Autowired
    public HrmReportDisplay2Action(
            SecurityInfoManager securityInfoManager,
            HRMDocumentDao hrmDocumentDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao,
            HrmReportDisplayViewModelAssembler assembler) {
        this.securityInfoManager = securityInfoManager;
        this.hrmDocumentDao = hrmDocumentDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
        this.assembler = assembler;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // Determine server-side INCLUDE strictly via INCLUDE_REQUEST_URI (never client inboxInline).
        boolean serverSideInclude =
                request.getAttribute(jakarta.servlet.RequestDispatcher.INCLUDE_REQUEST_URI) != null;

        // Step 1: Enforce _hrm read privilege BEFORE parsing request parameters.
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            if (serverSideInclude) {
                return NONE;
            }
            throw new SecurityException("missing required sec object (_hrm)");
        }

        // Step 2: Parse active parameters only.
        HrmReportDisplayRequest displayRequest = HrmReportDisplayRequest.from(request);
        Integer reportId = HRMReportAccess.number(displayRequest.rawReportId());
        if (reportId == null || reportId <= 0) {
            if (serverSideInclude) {
                return NONE;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Step 3: Enforce per-patient HRMReportAccess BEFORE reading report row or XML file.
        if (!HRMReportAccess.mayReadReport(
                securityInfoManager, hrmDocumentToDemographicDao, loggedInInfo, reportId)) {
            if (serverSideInclude) {
                request.setAttribute(VIEW_MODEL_ATTR,
                        HrmReportDisplayViewModel.refusedInline(
                                reportId, displayRequest.inboxInline(), displayRequest.inWindow()));
                return RESULT_DISPLAY;
            }
            throw HRMReportAccess.denied();
        }

        // Step 4: Load HRMDocument row.
        HRMDocument document = hrmDocumentDao.find(reportId.intValue());
        if (document == null) {
            if (serverSideInclude) {
                return NONE;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Step 5: Parse, audit, track viewed post-parse, and assemble ViewModel.
        HrmReportDisplayViewModel viewModel =
                assembler.assemble(loggedInInfo, request, displayRequest, document);
        request.setAttribute(VIEW_MODEL_ATTR, viewModel);
        return RESULT_DISPLAY;
    }

    private static <T> T optionalBean(Class<T> beanClass) {
        try {
            return SpringUtils.getBean(beanClass);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
