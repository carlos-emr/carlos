/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * {@code GET /ereferral/printPacket}: read-only consolidated eReferral + SDC Questionnaire PDF
 * packet download ({@code _con r} or {@code _ereferral r} + #3903 {@code _demographic r} + CAISI).
 *
 * @since 2026-12-21
 */
public class PrintEReferralPacket2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralQuestionnaireResponseDao qrDao;
    private final transient SdcQuestionnaireService sdcService;
    private final transient EReferralPdfComposer pdfComposer;
    private transient EReferralCommunicationDao communicationDao;
    private transient DemographicDao demographicDao;
    private transient ConsultationRequestDao consultationRequestDao;
    private transient EReferAttachmentDao attachmentDao;
    private transient CaseManagementManager caseManagementManager;

    private String serviceRequestId;

    public PrintEReferralPacket2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralQuestionnaireResponseDao.class),
                SpringUtils.getBean(SdcQuestionnaireService.class),
                SpringUtils.getBean(EReferralPdfComposer.class));
        this.communicationDao = resolveOptionalBean(EReferralCommunicationDao.class);
        this.demographicDao = resolveOptionalBean(DemographicDao.class);
        this.consultationRequestDao = resolveOptionalBean(ConsultationRequestDao.class);
        this.attachmentDao = resolveOptionalBean(EReferAttachmentDao.class);
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public PrintEReferralPacket2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralQuestionnaireResponseDao qrDao,
            SdcQuestionnaireService sdcService,
            EReferralPdfComposer pdfComposer) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.qrDao = Objects.requireNonNull(qrDao, "qrDao");
        this.sdcService = Objects.requireNonNull(sdcService, "sdcService");
        this.pdfComposer = Objects.requireNonNull(pdfComposer, "pdfComposer");
    }

    public void setCommunicationDao(EReferralCommunicationDao communicationDao) {
        this.communicationDao = communicationDao;
    }

    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    public void setConsultationRequestDao(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
    }

    public void setAttachmentDao(EReferAttachmentDao attachmentDao) {
        this.attachmentDao = attachmentDao;
    }

    /** Injects optional {@link CaseManagementManager} for CAISI program-domain isolation. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    @StrutsParameter
    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (serviceRequestId == null || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        Optional<EReferralRequest> foundOpt = requestDao.findByFhirServiceRequestId(serviceRequestId);
        if (foundOpt.isEmpty()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        EReferralRequest entity = foundOpt.get();
        String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : null;
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.isInProgramDomain(caseManagementManager, providerNo, entity.getDemographicNo())) {
            throw new SecurityException("missing required sec object (_demographic/_con)");
        }
        if (entity.isRevoked()) {
            response.sendError(HttpServletResponse.SC_GONE);
            return NONE;
        }

        List<SdcQuestionnaireService.ExtractedAnswer> answers = new ArrayList<>();
        for (EReferralQuestionnaireResponse row : qrDao.findByEReferralRequestId(entity.getId())) {
            if (row.getResponseJson() != null && !row.getResponseJson().isBlank()) {
                QuestionnaireResponse qr = sdcService.parseQuestionnaireResponse(row.getResponseJson());
                answers.addAll(sdcService.extractAnswers(qr));
            }
        }

        String patientLabel = buildPatientLabel(entity.getDemographicNo());
        String reasonText = resolveClinicalReason(entity);
        List<EReferralCommunication> communications = communicationDao != null && entity.getId() != null
                ? communicationDao.findByEReferralRequestId(entity.getId())
                : List.of();
        List<EReferralPdfComposer.AttachmentEntry> attachments = resolveAttachmentManifest(entity);

        byte[] pdfBytes = pdfComposer.compose(entity, patientLabel, reasonText, answers, communications, attachments);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition",
                "inline; filename=\"ereferral-packet-" + serviceRequestId.replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf\"");
        response.setContentLength(pdfBytes.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- verified %PDF- binary eReferral packet stream with application/pdf and nosniff
        response.getOutputStream().write(pdfBytes);
        return NONE;
    }

    private String buildPatientLabel(Integer demographicNo) {
        if (demographicDao == null || demographicNo == null || demographicNo <= 0) {
            return null;
        }
        Demographic demo = demographicDao.getDemographicById(demographicNo);
        if (demo == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (demo.getLastName() != null && !demo.getLastName().isBlank()) {
            sb.append(demo.getLastName().trim());
        }
        if (demo.getFirstName() != null && !demo.getFirstName().isBlank()) {
            if (!sb.isEmpty()) {
                sb.append(", ");
            }
            sb.append(demo.getFirstName().trim());
        }
        String dob = demo.getFormattedDob();
        if (dob != null && !dob.isBlank()) {
            sb.append(" (DOB: ").append(dob.trim()).append(')');
        }
        if (demo.getHin() != null && !demo.getHin().isBlank()) {
            String digits = demo.getHin().replaceAll("\\s+", "");
            String masked = digits.length() > 4 ? "****" + digits.substring(digits.length() - 4) : "****";
            sb.append(" | HCN: ").append(masked);
        }
        return sb.isEmpty() ? null : sb.toString();
    }

    private String resolveClinicalReason(EReferralRequest entity) {
        if (consultationRequestDao != null && entity.getConsultationRequestId() != null) {
            ConsultationRequest consult = consultationRequestDao.find(entity.getConsultationRequestId());
            if (consult != null && consult.getReasonForReferral() != null
                    && !consult.getReasonForReferral().isBlank()) {
                return consult.getReasonForReferral().trim();
            }
        }
        return null;
    }

    private List<EReferralPdfComposer.AttachmentEntry> resolveAttachmentManifest(EReferralRequest entity) {
        if (attachmentDao == null || entity.getDemographicNo() == null || entity.getDemographicNo() <= 0) {
            return List.of();
        }
        EReferAttachment batch = attachmentDao.getRecentByDemographic(entity.getDemographicNo(), new Date(0L));
        if (batch == null || batch.isArchived() || batch.getAttachments() == null) {
            return List.of();
        }
        List<EReferralPdfComposer.AttachmentEntry> entries = new ArrayList<>();
        for (EReferAttachmentData item : batch.getAttachments()) {
            if (item != null && item.getId() != null) {
                String label = (item.getId().getLabType() != null ? item.getId().getLabType() : "Attachment")
                        + " #" + item.getId().getLabId();
                entries.add(new EReferralPdfComposer.AttachmentEntry(label, "application/octet-stream", null));
            }
        }
        return entries;
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }
}
