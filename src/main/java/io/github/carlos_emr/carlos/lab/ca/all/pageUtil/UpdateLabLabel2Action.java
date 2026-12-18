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
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.lab.service.LabLabelService;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Pattern-2 Spring prototype Struts 7 action for {@code lab/CA/ALL/createLabLabel}.
 *
 * <p>Enforces {@code _lab} write privilege, POST-only method guard, positive {@code lab_no}
 * validation, patient-lock ownership via {@link LabPatientAccess#requireLab}, blank-label
 * short-circuiting, and non-JSON empty AJAX responses without logging PHI.</p>
 *
 * @since 2026-12-18
 */
@Component(UpdateLabLabel2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class UpdateLabLabel2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "updateLabLabel2Action";
    public static final String RESULT_COMPLETE = "complete";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient LabLabelService labLabelService;

    private String lab_no;
    private String label;
    private String accessionNum;
    private String ajaxcall;

    public UpdateLabLabel2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(PatientLabRoutingDao.class),
                SpringUtils.getBean(LabLabelService.class));
    }

    @Autowired
    public UpdateLabLabel2Action(
            SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao,
            LabLabelService labLabelService) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.labLabelService = labLabelService;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "HTTP method check against ASCII POST token and null sentinel")
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String rawLabNo = resolveParam(request, "lab_no", lab_no);
        Integer parsedLabNo = LabPatientAccess.positiveIdentity(rawLabNo);
        if (parsedLabNo == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, parsedLabNo, "HL7");

        String effectiveAjax = resolveParam(request, "ajaxcall", ajaxcall);
        boolean isAjax = (effectiveAjax != null && !"null".equalsIgnoreCase(effectiveAjax.trim()))
                || RequestNegotiation.isAjax(request);

        String effectiveLabel = resolveParam(request, "label", label);
        if (effectiveLabel == null || effectiveLabel.trim().isEmpty()) {
            if (isAjax) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            request.setAttribute("error", "Lab label must not be blank.");
            return RESULT_COMPLETE;
        }

        try {
            labLabelService.updateLabel(parsedLabNo, effectiveLabel);
        } catch (RuntimeException e) {
            logger.error("Failed to persist HL7 lab label for lab {}: {}",
                    parsedLabNo, LogSafe.exceptionTrace(e));
            if (isAjax) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return NONE;
            }
            request.setAttribute("error", "Unable to save lab label.");
            return RESULT_COMPLETE;
        }

        if (isAjax) {
            response.setStatus(HttpServletResponse.SC_OK);
            return NONE;
        }
        return RESULT_COMPLETE;
    }

    private static String resolveParam(HttpServletRequest request, String name, String fallbackField) {
        String param = request.getParameter(name);
        return param != null ? param : fallbackField;
    }

    public String getLab_no() {
        return lab_no;
    }

    public void setLab_no(String lab_no) {
        this.lab_no = lab_no;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public String getAccessionNum() {
        return accessionNum;
    }

    public void setAccessionNum(String accessionNum) {
        this.accessionNum = accessionNum;
    }

    public String getAjaxcall() {
        return ajaxcall;
    }

    public void setAjaxcall(String ajaxcall) {
        this.ajaxcall = ajaxcall;
    }
}
