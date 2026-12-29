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

import org.springframework.beans.factory.annotation.Autowired;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader.ClinicalDetails;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * {@code GET /ereferral/printPacket}: read-only consolidated eReferral + SDC Questionnaire PDF
 * packet download ({@code _con r} + #3903 {@code _demographic r}).
 *
 * @since 2026-12-21
 */
@PageController
public class PrintEReferralPacketController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LogManager.getLogger(PrintEReferralPacketController.class);

    private transient CaseManagementManager caseManagementManager;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralQuestionnaireResponseDao qrDao;
    private final transient SdcQuestionnaireService sdcService;
    private final transient EReferralPdfComposer pdfComposer;
    private transient EReferralCommunicationDao communicationDao;
    private transient DemographicDao demographicDao;
    private transient ConsultationRequestDao consultationRequestDao;

    @FormField
    private String serviceRequestId;

    public PrintEReferralPacketController() {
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
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public PrintEReferralPacketController(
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

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    @RequestMapping(path = "/ereferral/printPacket", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, SecurityInfoManager.READ, null);
        if (!hasGlobalRead) {
            EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.PDF_PACKET, "_con/_ereferral");
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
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
        if (!SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())
                || !SmartPrivileges.isInProgramDomain(caseManagementManager,
                        loggedInInfo.getLoggedInProviderNo(), entity.getDemographicNo())) {
            EReferralAccessAudit.chartClosed(loggedInInfo, serviceRequestId, entity.getDemographicNo(),
                    EReferralAccessAudit.PDF_PACKET);
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())) {
            EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.PDF_PACKET, "_con/_ereferral");
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (entity.isRevoked()) {
            EReferralAccessAudit.revoked(loggedInInfo, entity, EReferralAccessAudit.PDF_PACKET);
            response.sendError(HttpServletResponse.SC_GONE);
            return NONE;
        }

        var answers = sdcService.extractStoredAnswers(
                qrDao.findByEReferralRequestId(entity.getId()), entity.getDemographicNo());
        if (answers.isEmpty()) {
            LOG.warn("Referral PDF withheld because a stored form could not be verified");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        String patientLabel = buildPatientLabel(entity.getDemographicNo());
        ClinicalDetails details = new EReferralClinicalDetailLoader(consultationRequestDao).load(entity);
        List<EReferralCommunication> communications = communicationDao != null && entity.getId() != null
                ? communicationDao.findByEReferralRequestId(entity.getId())
                : List.of();

        // No attachments: the ones that wait for Ocean name only the patient and can belong to another referral.
        byte[] pdfBytes = pdfComposer.compose(entity, patientLabel, details, answers.get(), communications, List.of());
        EReferralAccessAudit.done(loggedInInfo, LogConst.READ, entity, EReferralAccessAudit.PDF_PACKET);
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

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }
}
