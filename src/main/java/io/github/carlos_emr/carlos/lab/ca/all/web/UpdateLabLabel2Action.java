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
package io.github.carlos_emr.carlos.lab.ca.all.web;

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
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/**
 * Struts 7 action for {@code lab/CA/ALL/createLabLabel}.
 *
 * <p>Enforces {@code _lab} write privilege and {@link LabPatientAccess} patient-lock authorization
 * strictly before persisting a lab label, and never logs clinician-entered label text.</p>
 *
 * @since 2026-12-18
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class UpdateLabLabel2Action extends ActionSupport {

    public static final String RESULT_COMPLETE = "complete";
    public static final String EMPTY_LABEL_ERROR = "Please enter a label";
    public static final String SAVE_FAILURE_ERROR = "There was an error creating a label.";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient LabLabelService labLabelService;

    private String lab_no;
    private String label;
    private String accessionNum;
    private String ajaxcall;

    @Autowired
    public UpdateLabLabel2Action(
            SecurityInfoManager securityInfoManager,
            PatientLabRoutingDao patientLabRoutingDao,
            LabLabelService labLabelService) {
        this.securityInfoManager = securityInfoManager;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.labLabelService = labLabelService;
    }

    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Case-insensitive check against literal sentinel \"null\" for AJAX response selection")
    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        String rawLabNo = lab_no != null ? lab_no : request.getParameter("lab_no");
        Integer labNo = LabPatientAccess.positiveIdentity(rawLabNo);
        if (labNo == null) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "HL7");

        String effectiveLabel = label != null ? label : request.getParameter("label");
        if (effectiveLabel == null || effectiveLabel.isEmpty()) {
            request.setAttribute("error", EMPTY_LABEL_ERROR);
        }

        try {
            labLabelService.updateLabel(labNo, effectiveLabel);
        } catch (RuntimeException e) {
            logger.error("Failed to save HL7 lab label: {}", LogSafe.exceptionTrace(e));
            request.setAttribute("error", SAVE_FAILURE_ERROR);
        }

        String effectiveAjax = ajaxcall != null ? ajaxcall : request.getParameter("ajaxcall");
        if (effectiveAjax != null && !"null".equalsIgnoreCase(effectiveAjax)) {
            return null;
        }
        return RESULT_COMPLETE;
    }

    public String getLab_no() {
        return lab_no;
    }

    @StrutsParameter
    public void setLab_no(String lab_no) {
        this.lab_no = lab_no;
    }

    public String getLabel() {
        return label;
    }

    @StrutsParameter
    public void setLabel(String label) {
        this.label = label;
    }

    public String getAccessionNum() {
        return accessionNum;
    }

    @StrutsParameter
    public void setAccessionNum(String accessionNum) {
        this.accessionNum = accessionNum;
    }

    public String getAjaxcall() {
        return ajaxcall;
    }

    @StrutsParameter
    public void setAjaxcall(String ajaxcall) {
        this.ajaxcall = ajaxcall;
    }
}
