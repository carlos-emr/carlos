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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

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
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.NoParameters;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Struts 7 action handling consultation fax cover-page submission and cancel navigation
 * for route {@code encounter/oscarConsultationRequest/ConsultationFormFax}.
 *
 * <p>Implements {@link NoParameters} so Struts never binds request parameters onto action
 * properties; all fields are read directly into an immutable
 * {@link ConsultationFaxSubmissionInput} record.</p>
 *
 * @since 2026-12-19
 */
public class ConsultationFaxSubmit2Action extends ActionSupport implements NoParameters {

    private static final long serialVersionUID = 1L;
    private static final String RESULT_CANCEL = "cancel";
    private static final String MISSING_CON_PRIVILEGE = "missing required sec object (_con)";

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationFaxSubmissionService submissionService;

    /**
     * Public no-arg constructor resolving CARLOS Spring beans via {@link SpringUtils}
     * and instantiating {@link ConsultationFaxSubmissionService} directly.
     */
    public ConsultationFaxSubmit2Action() {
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
    public ConsultationFaxSubmit2Action(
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
    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
