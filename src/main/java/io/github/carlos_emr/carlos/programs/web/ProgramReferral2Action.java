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
 */
package io.github.carlos_emr.carlos.programs.web;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.dto.ProgramReferralFormDto;
import io.github.carlos_emr.carlos.programs.service.ClinicalProgramManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Struts 7 action for 1-click patient referrals into clinical programs from the eChart,
 * Master Demographic, or Schedule.
 *
 * @since 2026-12-13
 */
public class ProgramReferral2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final SecurityInfoManager securityInfoManager =
            SpringUtils.getBean(SecurityInfoManager.class);
    private final ProgramReferralManager referralManager =
            SpringUtils.getBean(ProgramReferralManager.class);
    private final ClinicalProgramManager clinicalProgramManager =
            SpringUtils.getBean(ClinicalProgramManager.class);

    private String method;
    private Integer demographicNo;
    private ProgramReferralFormDto referralForm = new ProgramReferralFormDto();

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String rawMethod = method != null ? method : request.getParameter("method");
        String action = StringUtils.trimToEmpty(rawMethod).toLowerCase(Locale.ROOT);
        requireProgramPrivilege(loggedInInfo, "w");
        if ("refer".equals(action)) {
            if (!"POST".equalsIgnoreCase(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            return refer(loggedInInfo, request);
        }
        return form(loggedInInfo, request);
    }

    private void requireProgramPrivilege(LoggedInInfo loggedInInfo, String right) {
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_program", right, null)) {
            throw new SecurityException("missing required sec object (_program)");
        }
    }

    private String form(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        if (referralForm.getDemographicNo() == null && demographicNo != null) {
            referralForm.setDemographicNo(demographicNo);
        }
        populateFormViewAttributes(loggedInInfo, request, referralForm.getDemographicNo());
        return "form";
    }

    private String refer(LoggedInInfo loggedInInfo, HttpServletRequest request) {
        if (referralForm.getDemographicNo() == null && demographicNo != null) {
            referralForm.setDemographicNo(demographicNo);
        }
        try {
            ClinicalProgramReferral created = referralManager.referPatient(loggedInInfo, referralForm);
            Integer savedDemoNo = referralForm.getDemographicNo();
            Integer targetProgramId = created.getProgramId();
            referralForm = new ProgramReferralFormDto();
            referralForm.setDemographicNo(savedDemoNo);
            List<ClinicalProgram> availablePrograms = populateFormViewAttributes(loggedInInfo, request, savedDemoNo);
            boolean confidentialTarget = false;
            if (targetProgramId != null && availablePrograms != null) {
                for (ClinicalProgram prog : availablePrograms) {
                    if (prog != null && targetProgramId.equals(prog.getId()) && prog.isConfidential()) {
                        confidentialTarget = true;
                        break;
                    }
                }
            }
            if (confidentialTarget) {
                addActionMessage("Referral request submitted for review.");
            } else {
                addActionMessage(
                        ClinicalProgramReferral.STATUS_ENROLLED.equals(created.getStatus())
                                ? "Patient directly enrolled in the selected clinical program."
                                : "Patient added to the clinical program waitlist.");
            }
            request.setAttribute("referralSaved", Boolean.TRUE);
            return "success";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            addActionError(ex.getMessage());
            populateFormViewAttributes(loggedInInfo, request, referralForm.getDemographicNo());
            return "form";
        }
    }

    private List<ClinicalProgram> populateFormViewAttributes(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            Integer demoNo) {
        if (demoNo != null && demoNo > 0) {
            request.setAttribute("patientDisplayName", referralManager.getPatientDisplayName(loggedInInfo, demoNo));
        }
        List<ClinicalProgram> availablePrograms = referralManager.getAvailableProgramsForReferral(loggedInInfo);
        List<Integer> ids = new ArrayList<>(availablePrograms.size());
        for (ClinicalProgram prog : availablePrograms) {
            ids.add(prog.getId());
        }
        java.util.Map<Integer, Long> rawCounts = clinicalProgramManager.getEnrolledCounts(loggedInInfo, ids);
        java.util.Set<Integer> staffProgramIds = clinicalProgramManager.getActiveStaffProgramIds(loggedInInfo);
        java.util.Map<Integer, Long> visibleEnrolledCounts = new java.util.HashMap<>();
        java.util.Map<Integer, Integer> visibleCapacities = new java.util.HashMap<>();
        java.util.Map<Integer, Boolean> atCapacityFlags = new java.util.HashMap<>();
        for (ClinicalProgram prog : availablePrograms) {
            boolean hideConfidentialMeta = prog.isConfidential() && !staffProgramIds.contains(prog.getId());
            if (hideConfidentialMeta) {
                atCapacityFlags.put(prog.getId(), Boolean.FALSE);
            } else {
                long count = rawCounts.getOrDefault(prog.getId(), 0L);
                boolean atCap = prog.getCapacity() != null && prog.getCapacity() > 0 && count >= prog.getCapacity();
                atCapacityFlags.put(prog.getId(), atCap);
                visibleEnrolledCounts.put(prog.getId(), count);
                if (prog.getCapacity() != null) {
                    visibleCapacities.put(prog.getId(), prog.getCapacity());
                }
            }
        }
        request.setAttribute("availablePrograms", availablePrograms);
        request.setAttribute("visibleEnrolledCounts", visibleEnrolledCounts);
        request.setAttribute("visibleCapacities", visibleCapacities);
        request.setAttribute("atCapacityFlags", atCapacityFlags);
        request.setAttribute("activeProviders", referralManager.getSelectableProviders(loggedInInfo));
        return availablePrograms;
    }

    @StrutsParameter
    public void setMethod(String method) {
        this.method = method;
    }

    @StrutsParameter
    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    @StrutsParameter(depth = 1)
    public ProgramReferralFormDto getReferralForm() {
        return referralForm;
    }
}
