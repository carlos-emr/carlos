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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Action handling consultation fax cover-page submission and cancel navigation
 * for route {@code encounter/oscarConsultationRequest/ConsultationFormFax}.
 *
 * <p>It has no bound form field: all fields are read directly into an immutable
 * {@link ConsultationFaxSubmissionInput} record.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class ConsultationFaxSubmitController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final String RESULT_CANCEL = "cancel";
    private static final String MISSING_CON_PRIVILEGE = "missing required sec object (_con)";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationFaxSubmissionService submissionService;

    /**
     * Public no-arg constructor resolving CARLOS Spring beans via {@link SpringUtils}
     * and instantiating {@link ConsultationFaxSubmissionService} directly.
     */
    public ConsultationFaxSubmitController() {
        SecurityInfoManager sec = SpringUtils.getBean(SecurityInfoManager.class);
        this.securityInfoManager = sec;
        this.submissionService = new ConsultationFaxSubmissionService(
                sec,
                SpringUtils.getBean(ConsultationRequestDao.class),
                SpringUtils.getBean(FaxConfigDao.class),
                SpringUtils.getBean(FaxManager.class),
                SpringUtils.getBean(ClinicDAO.class),
                SpringUtils.getBean(DocumentAttachmentManager.class),
                SpringUtils.getBean(NioFileManager.class),
                SpringUtils.getBean(ConsultationManager.class));
    }

    /**
     * Dependency-injection constructor for Spring-managed and unit-tested execution.
     *
     * @param securityInfoManager SecurityInfoManager authorization checker
     * @param submissionService   ConsultationFaxSubmissionService submission orchestrator
     */
    @Autowired
    public ConsultationFaxSubmitController(
            SecurityInfoManager securityInfoManager,
            ConsultationFaxSubmissionService submissionService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager);
        this.submissionService = Objects.requireNonNull(submissionService);
    }

    /**
     * Enforces {@code _con} READ privilege, handles {@code method="cancel"} immediately,
     * and delegates fax submission to {@link ConsultationFaxSubmissionService}.
     *
     * @return String Struts result code
     */
    @RequestMapping(path = "/encounter/oscarConsultationRequest/ConsultationFormFax",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "preview", view = "/WEB-INF/jsp/fax/CoverPage.jsp")
    @Outcome(name = "faxUncertain", view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/FaxSubmissionUncertain.jsp")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConfirmConsultationRequest.jsp")
    @Outcome(name = "error", forward = "/encounter/ViewRequest?error=true", onFailure = true)
    @Outcome(name = "cancel", forward = "/encounter/ViewRequest")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException(MISSING_CON_PRIVILEGE);
        }

        ConsultationFaxSubmissionInput input = ConsultationFaxSubmissionInput.fromRequest(request);
        if ("cancel".equals(input.method())) {
            return RESULT_CANCEL;
        }

        return submissionService.submit(loggedInInfo, request, response, input);
    }
}
