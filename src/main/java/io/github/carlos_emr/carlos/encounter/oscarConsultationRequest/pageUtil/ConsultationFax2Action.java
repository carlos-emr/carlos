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
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * Clean-room Struts 7 MVC action for {@code encounter/oscarConsultationRequest/ConsultationFormFax}.
 *
 * <p>Enforces strict privilege and method gate ordering ({@code _con} READ -> {@code cancel}
 * short-circuit -> {@code _fax} WRITE/READ -> POST-only 405 -> feature flag -> patient/consultation
 * ownership -> {@code reqId} conflict check) before delegating batch queuing to
 * {@link ConsultationFaxSubmissionService}.</p>
 *
 * @since 2026-12-18
 */
public final class ConsultationFax2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationRequestDao consultationRequestDao;
    private final ConsultationFaxSubmissionService submissionService;

    private String method;
    private String recipient;
    private String from;
    private String recipientFaxNumber;
    private String sendersPhone;
    private String sendersFax;
    private String senderFaxNumber;
    private String comments;
    private String requestId;
    private String transType;
    private String demographicNo;
    private String[] faxRecipients;
    private boolean coverpage;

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

    ConsultationFax2Action(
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
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)) {
            throw new SecurityException("missing required sec object (_con)");
        }

        // Step 2: cancel short-circuit (no _fax check, no POST gate, no side effects)
        if ("cancel".equals(method)) {
            return "cancel";
        }

        // Step 3: _fax WRITE & READ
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

        // Step 5: Feature flag
        if (!CarlosProperties.getInstance().isConsultationFaxEnabled()) {
            throw new SecurityException("consultation fax is disabled");
        }

        // Step 6: Patient & Consultation Ownership
        int demographicNoValue = parseRequiredInt(demographicNo, "invalid demographic number");
        if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNoValue)
                || !securityInfoManager.hasPrivilege(
                        loggedInInfo, "_con", SecurityInfoManager.WRITE, String.valueOf(demographicNoValue))) {
            throw new SecurityException("missing required patient consultation write privilege");
        }

        int reqIdValue = parseRequiredInt(requestId, "invalid consultation request id");
        ConsultationRequest consultation = findConsultation(reqIdValue);
        if (consultation == null
                || consultation.getDemographicId() == null
                || consultation.getDemographicId().intValue() != demographicNoValue) {
            throw new SecurityException("consultation request does not belong to patient");
        }

        // Step 7: Anti-Alias Conflict Check
        String rawReqIdParam = request.getParameter("reqId");
        if (rawReqIdParam != null && !rawReqIdParam.trim().equals(String.valueOf(reqIdValue))) {
            throw new SecurityException("conflicting consultation request");
        }

        ConsultationFaxSubmissionService.SubmissionInput input =
                new ConsultationFaxSubmissionService.SubmissionInput(
                        reqIdValue,
                        demographicNoValue,
                        recipient,
                        recipientFaxNumber,
                        from,
                        sendersPhone,
                        senderFaxNumber,
                        comments,
                        transType,
                        faxRecipients,
                        coverpage);
        return submissionService.submit(loggedInInfo, request, response, input);
    }

    private ConsultationRequest findConsultation(int reqIdValue) {
        ConsultationRequest found = consultationRequestDao.find(reqIdValue);
        return found != null ? found : consultationRequestDao.find(Integer.valueOf(reqIdValue));
    }

    private static int parseRequiredInt(String raw, String message) {
        if (raw == null || raw.isBlank()) {
            throw new SecurityException(message);
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new SecurityException(message, e);
        }
    }

    public String getMethod() {
        return method;
    }

    @StrutsParameter
    public void setMethod(String method) {
        this.method = method;
    }

    public String getRecipient() {
        return recipient;
    }

    @StrutsParameter
    public void setRecipient(String recipient) {
        this.recipient = recipient;
    }

    public String getFrom() {
        return from;
    }

    @StrutsParameter
    public void setFrom(String from) {
        this.from = from;
    }

    public String getRecipientFaxNumber() {
        return recipientFaxNumber;
    }

    @StrutsParameter
    public void setRecipientFaxNumber(String recipientFaxNumber) {
        this.recipientFaxNumber = recipientFaxNumber;
    }

    public String getSendersPhone() {
        return sendersPhone;
    }

    @StrutsParameter
    public void setSendersPhone(String sendersPhone) {
        this.sendersPhone = sendersPhone;
    }

    public String getSendersFax() {
        return sendersFax;
    }

    @StrutsParameter
    public void setSendersFax(String sendersFax) {
        this.sendersFax = sendersFax;
    }

    public String getSenderFaxNumber() {
        return senderFaxNumber;
    }

    @StrutsParameter
    public void setSenderFaxNumber(String senderFaxNumber) {
        this.senderFaxNumber = senderFaxNumber;
    }

    public String getComments() {
        return comments;
    }

    @StrutsParameter
    public void setComments(String comments) {
        this.comments = comments;
    }

    public String getRequestId() {
        return requestId;
    }

    @StrutsParameter
    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getTransType() {
        return transType;
    }

    @StrutsParameter
    public void setTransType(String transType) {
        this.transType = transType;
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    @StrutsParameter
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String[] getFaxRecipients() {
        return faxRecipients == null ? null : faxRecipients.clone();
    }

    @StrutsParameter
    public void setFaxRecipients(String[] faxRecipients) {
        this.faxRecipients = faxRecipients == null ? null : faxRecipients.clone();
    }

    public boolean isCoverpage() {
        return coverpage;
    }

    @StrutsParameter
    public void setCoverpage(boolean coverpage) {
        this.coverpage = coverpage;
    }
}
