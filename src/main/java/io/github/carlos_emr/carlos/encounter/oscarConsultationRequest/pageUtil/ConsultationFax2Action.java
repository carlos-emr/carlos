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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.NoParameters;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Struts 7 {@link NoParameters} MVC action mapped to
 * {@code encounter/oscarConsultationRequest/ConsultationFormFax}.
 *
 * <p>Enforces exact security gate ordering: {@code _con} READ, {@code cancel} short-circuit,
 * {@code _fax} READ &amp; WRITE, HTTP POST-only gate, feature enablement, single-query
 * consultation and patient ownership verification, and anti-alias {@code reqId} validation.</p>
 *
 * @since 2026-12-18
 */
@Component("consultationFax2Action")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ConsultationFax2Action extends ActionSupport implements NoParameters {

    private static final long serialVersionUID = 1L;
    private static final String RESULT_CANCEL = "cancel";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ConsultationRequestDao consultationRequestDao;
    private final transient ConsultationFaxSubmissionService submissionService;

    /**
     * Public no-arg constructor for Struts reflective instantiation and contract harnesses.
     */
    public ConsultationFax2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ConsultationRequestDao.class),
                new ConsultationFaxSubmissionService(
                        SpringUtils.getBean(FaxConfigDao.class),
                        SpringUtils.getBean(FaxManager.class),
                        SpringUtils.getBean(ClinicDAO.class),
                        SpringUtils.getBean(DocumentAttachmentManager.class),
                        SpringUtils.getBean(NioFileManager.class),
                        SpringUtils.getBean(ConsultationManager.class)));
    }

    /**
     * Dependency-injection constructor for Spring and unit tests.
     *
     * @param securityInfoManager    authorization manager
     * @param consultationRequestDao consultation DAO
     * @param submissionService      consultation fax submission collaborator
     */
    @Autowired
    public ConsultationFax2Action(
            SecurityInfoManager securityInfoManager,
            ConsultationRequestDao consultationRequestDao,
            ConsultationFaxSubmissionService submissionService) {
        this.securityInfoManager = securityInfoManager;
        this.consultationRequestDao = consultationRequestDao;
        this.submissionService = submissionService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Step 1: _con READ
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        ConsultationFaxSubmissionRequest submission = ConsultationFaxSubmissionRequest.fromRequest(request);

        // Step 2: cancel short-circuit (no _fax check, no POST check, no side effects)
        if ("cancel".equals(submission.method())) {
            return RESULT_CANCEL;
        }

        // Step 3: _fax WRITE and _fax READ
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.WRITE, null)
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_fax", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }

        // Step 4: POST-only gate
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Method not allowed");
            return NONE;
        }

        // Step 5: Consultation fax feature flag
        if (!CarlosProperties.getInstance().isConsultationFaxEnabled()) {
            throw new SecurityException("consultation fax is disabled");
        }

        // Step 6: Patient access, patient-scoped _con WRITE, and single consultation DAO lookup
        int demographicNoValue = parseRequiredInt(submission.demographicNo(), "invalid demographic number");
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNoValue)
                || !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_con", SecurityInfoManager.WRITE, Integer.toString(demographicNoValue))) {
            throw new SecurityException("missing required sec object (_con)");
        }

        int reqIdValue = parseRequiredInt(submission.requestId(), "invalid consultation request id");
        ConsultationRequest consultation = consultationRequestDao.find(Integer.valueOf(reqIdValue));
        if (consultation == null
                || consultation.getDemographicId() == null
                || consultation.getDemographicId().intValue() != demographicNoValue) {
            throw new SecurityException("missing required sec object (_con)");
        }

        // Step 7: Anti-alias conflict check for raw reqId parameter
        String rawReqIdAlias = submission.reqIdAlias();
        if (rawReqIdAlias != null && !rawReqIdAlias.isBlank()
                && !rawReqIdAlias.trim().equals(Integer.toString(reqIdValue))) {
            throw new SecurityException("conflicting consultation request");
        }

        return submissionService.submit(
                loggedInInfo, request, response, submission, reqIdValue, demographicNoValue);
    }

    private static int parseRequiredInt(String raw, String message) {
        if (raw == null || raw.isBlank()) {
            throw new SecurityException(message);
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new SecurityException(message);
        }
    }
}
