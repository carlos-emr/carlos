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
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Read-only Struts 7 action streaming a consolidated Ontario eReferral / eConsult summary PDF
 * ({@code /ereferral/downloadPdf}).
 *
 * <p>Enforces Ontario-only availability, {@code _ereferral r}, and patient-chart {@code _demographic r}
 * privilege (#3903), refuses revoked referrals, and writes verified {@code %PDF-} bytes with
 * {@code Content-Type: application/pdf}, {@code X-Content-Type-Options: nosniff}, and
 * {@code Cache-Control: no-store}.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class EReferralPdfDownloadController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = LogManager.getLogger(EReferralPdfDownloadController.class);

    private transient CaseManagementManager caseManagementManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralQuestionnaireResponseDao questionnaireResponseDao;
    private final transient SdcQuestionnaireService sdcService;
    private final transient EReferralPdfComposer pdfComposer;
    private final transient SecurityInfoManager securityInfoManager;
    private transient EReferralCommunicationDao communicationDao;
    private transient DemographicDao demographicDao;
    private transient ConsultationRequestDao consultationRequestDao;

    @FormField
    private String serviceRequestId;

    public EReferralPdfDownloadController() {
        this(
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralQuestionnaireResponseDao.class),
                SpringUtils.getBean(SdcQuestionnaireService.class),
                SpringUtils.getBean(EReferralPdfComposer.class),
                SpringUtils.getBean(SecurityInfoManager.class));
        this.communicationDao = resolveOptionalBean(EReferralCommunicationDao.class);
        this.demographicDao = resolveOptionalBean(DemographicDao.class);
        this.consultationRequestDao = resolveOptionalBean(ConsultationRequestDao.class);
        this.caseManagementManager = resolveOptionalBean(CaseManagementManager.class);
    }

    public EReferralPdfDownloadController(
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralQuestionnaireResponseDao questionnaireResponseDao,
            SdcQuestionnaireService sdcService,
            EReferralPdfComposer pdfComposer,
            SecurityInfoManager securityInfoManager) {
        this.availability = availability;
        this.requestDao = requestDao;
        this.questionnaireResponseDao = questionnaireResponseDao;
        this.sdcService = sdcService;
        this.pdfComposer = pdfComposer;
        this.securityInfoManager = securityInfoManager;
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

    @RequestMapping(path = "/ereferral/downloadPdf", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        boolean hasGlobalRead = securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL, "r", null)
                || securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.CON, "r", null);
        if (!hasGlobalRead) {
            EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.PDF_SUMMARY, "_con/_ereferral");
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (serviceRequestId == null || serviceRequestId.isBlank()
                || !serviceRequestId.matches("^[A-Za-z0-9._-]{1,128}$")) {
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
                    EReferralAccessAudit.PDF_SUMMARY);
            throw new SecurityException("missing required sec object (_demographic)");
        }
        if (!SmartPrivileges.hasEReferralReadAccess(securityInfoManager, loggedInInfo, entity.getDemographicNo())) {
            EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.PDF_SUMMARY, "_con/_ereferral");
            throw new SecurityException("missing required sec object (_con/_ereferral)");
        }
        if (entity.isRevoked()) {
            EReferralAccessAudit.revoked(loggedInInfo, entity, EReferralAccessAudit.PDF_SUMMARY);
            response.sendError(HttpServletResponse.SC_GONE);
            return NONE;
        }

        var answers = sdcService.extractStoredAnswers(
                questionnaireResponseDao.findByEReferralRequestId(entity.getId()), entity.getDemographicNo());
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
        EReferralAccessAudit.done(loggedInInfo, LogConst.READ, entity, EReferralAccessAudit.PDF_SUMMARY);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/pdf");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition",
                "inline; filename=\"ereferral-" + serviceRequestId.replaceAll("[^A-Za-z0-9._-]", "_") + ".pdf\"");
        response.setContentLength(pdfBytes.length);
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- verified %PDF- binary eReferral summary stream with application/pdf and nosniff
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
