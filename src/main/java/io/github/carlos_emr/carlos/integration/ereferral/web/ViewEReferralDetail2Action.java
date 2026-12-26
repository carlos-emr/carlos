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

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralEarlierTexts;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * {@code GET /ereferral/viewDetail}: read-only clinician view showing referral details, SDC
 * {@code QuestionnaireResponse} records, communication thread, and consolidated PDF print link
 * ({@code _con r} + #3903 patient chart {@code _demographic r}).
 *
 * @since 2026-12-21
 */
public class ViewEReferralDetail2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOG = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralRequestDao requestDao;
    private final transient EReferralCommunicationDao communicationDao;
    private final transient EReferralQuestionnaireResponseDao qrDao;
    private final transient EReferralMessageLogDao messageLogDao;
    private transient ConsultationRequestDao consultationRequestDao;
    private final transient DemographicDao demographicDao;
    private final transient SmartPlatformConfigDao configDao;
    private final transient SdcQuestionnaireService sdcService;

    private String serviceRequestId;

    public ViewEReferralDetail2Action() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartFeatureAvailability.class),
                SpringUtils.getBean(EReferralRequestDao.class),
                SpringUtils.getBean(EReferralCommunicationDao.class),
                SpringUtils.getBean(EReferralQuestionnaireResponseDao.class),
                SpringUtils.getBean(EReferralMessageLogDao.class),
                SpringUtils.getBean(DemographicDao.class),
                SpringUtils.getBean(SmartPlatformConfigDao.class),
                SpringUtils.getBean(SdcQuestionnaireService.class));
        this.consultationRequestDao = SpringUtils.getBean(ConsultationRequestDao.class);
    }

    public ViewEReferralDetail2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralRequestDao requestDao,
            EReferralCommunicationDao communicationDao,
            EReferralQuestionnaireResponseDao qrDao,
            EReferralMessageLogDao messageLogDao,
            DemographicDao demographicDao,
            SmartPlatformConfigDao configDao,
            SdcQuestionnaireService sdcService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.requestDao = Objects.requireNonNull(requestDao, "requestDao");
        this.communicationDao = Objects.requireNonNull(communicationDao, "communicationDao");
        this.qrDao = Objects.requireNonNull(qrDao, "qrDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.sdcService = Objects.requireNonNull(sdcService, "sdcService");
    }

    public void setConsultationRequestDao(ConsultationRequestDao consultationRequestDao) {
        this.consultationRequestDao = consultationRequestDao;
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

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, null)) {
            EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.DETAILS, "_con");
            throw new SecurityException("missing required sec object (_con)");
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
        if (entity.getDemographicNo() != null && entity.getDemographicNo() > 0) {
            if (!SmartPrivileges.hasPatientChartAccess(
                    securityInfoManager, loggedInInfo, entity.getDemographicNo())) {
                EReferralAccessAudit.chartClosed(
                        loggedInInfo, serviceRequestId, entity.getDemographicNo(), EReferralAccessAudit.DETAILS);
                throw new SecurityException("missing required sec object (_demographic)");
            }
            if (!securityInfoManager.hasPrivilege(
                    loggedInInfo, "_con", SecurityInfoManager.READ, String.valueOf(entity.getDemographicNo()))) {
                EReferralAccessAudit.noRight(loggedInInfo, serviceRequestId, EReferralAccessAudit.DETAILS, "_con");
                throw new SecurityException("missing required sec object (_con)");
            }
        }

        // Shown for a revoked referral as well: the name comes from the chart, not from the referral.
        Demographic patient = entity.getDemographicNo() != null
                ? demographicDao.getDemographicById(entity.getDemographicNo()) : null;

        List<EReferralCommunication> comms = entity.isRevoked()
                ? List.of() : communicationDao.findByEReferralRequestId(entity.getId());
        List<EReferralQuestionnaireResponse> qrs = entity.isRevoked()
                ? List.of() : qrDao.findByEReferralRequestId(entity.getId());

        request.setAttribute("ereferralLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("ereferralRequest", entity);
        request.setAttribute("ereferralClinicalDetails", entity.isRevoked()
                ? null : new EReferralClinicalDetailLoader(consultationRequestDao).load(entity));
        request.setAttribute("ereferralCorrection", entity.isRevoked()
                ? null : EReferralCorrectionLoader.load(entity, qrs));
        request.setAttribute("ereferralPatient", patient != null ? EReferralPatientDto.of(patient) : null);
        request.setAttribute("ereferralCommunications", comms);
        request.setAttribute("ereferralEarlierTexts", comms.stream().collect(Collectors.toMap(
                EReferralCommunication::getFhirCommunicationId,
                message -> EReferralEarlierTexts.read(message.getEarlierTextsJson()))));
        request.setAttribute("ereferralNeedsToBeSeen", !entity.isRevoked()
                && !communicationDao.findNeedsToBeSeen(List.of(entity.getId())).isEmpty());
        request.setAttribute("ereferralDeliveryStates", deliveryStates(comms));
        SmartPlatformConfig config = configDao.findSingleton().orElse(null);
        request.setAttribute("ereferralMessagesDelivered", config != null && config.isMessageDeliveryConfigured());
        request.setAttribute("ereferralPartnerNotTold", entity.isRevoked() && EReferralRevocationService
                .isPartnerNotTold(messageLogDao.findByServiceRequestRef(serviceRequestId), config));
        showForms(request, qrs);
        String patientScope = entity.getDemographicNo() != null && entity.getDemographicNo() > 0
                ? String.valueOf(entity.getDemographicNo()) : null;
        request.setAttribute("ereferralCanWrite",
                Boolean.valueOf(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, patientScope)));
        EReferralAccessAudit.done(loggedInInfo, LogConst.READ, entity, EReferralAccessAudit.DETAILS);
        return SUCCESS;
    }

    /**
     * Hands the page the answers of each stored form. A form that cannot be read only sets a flag, so that the
     * rest of the referral is still shown. The stored HTML of a form is never used.
     */
    private void showForms(HttpServletRequest request, List<EReferralQuestionnaireResponse> forms) {
        List<List<SdcQuestionnaireService.ExtractedAnswer>> answersByForm = new ArrayList<>();
        boolean unreadable = false;
        for (EReferralQuestionnaireResponse form : forms) {
            if (form.getResponseJson() == null || form.getResponseJson().isBlank()) {
                continue;
            }
            try {
                List<SdcQuestionnaireService.ExtractedAnswer> answers = sdcService.extractAnswers(
                        sdcService.parseQuestionnaireResponse(form.getResponseJson()));
                if (!answers.isEmpty()) {
                    answersByForm.add(answers);
                }
            } catch (RuntimeException e) {
                unreadable = true;
                // Only the kind of error: the message of a parser can repeat what the form says.
                LOG.warn("Stored eReferral form {} cannot be shown: {}",
                        LogSafe.sanitizeObject(form.getId()), e.getClass().getSimpleName());
            }
        }
        request.setAttribute("ereferralFormAnswers", answersByForm);
        request.setAttribute("ereferralFormUnreadable", unreadable);
    }

    /** Text key of the delivery state of each message this clinic wrote, by the FHIR id of the message. */
    private Map<String, String> deliveryStates(List<EReferralCommunication> messages) {
        Map<String, EReferralMessageLog> deliveries = new HashMap<>();
        for (EReferralMessageLog entry : messageLogDao.findByServiceRequestRef(serviceRequestId)) {
            if (EReferralMessageLog.DIRECTION_OUTBOUND.equals(entry.getDirection())) {
                deliveries.put(entry.getMessageHeaderId(), entry);
            }
        }
        Map<String, String> states = new HashMap<>();
        for (EReferralCommunication message : messages) {
            if (EReferralMessageLog.DIRECTION_OUTBOUND.equals(message.getDirection())) {
                EReferralMessageLog delivery = deliveries.get("mh-" + message.getFhirCommunicationId());
                // Without an entry the message was saved while CARLOS had nowhere to send it.
                states.put(message.getFhirCommunicationId(),
                        "ereferral.delivery." + (delivery == null ? "notSent" : deliveryState(delivery)));
            }
        }
        return states;
    }

    private static String deliveryState(EReferralMessageLog delivery) {
        return switch (delivery.getOutcome()) {
            case EReferralMessageLog.OUTCOME_RETRY_PENDING, EReferralMessageLog.OUTCOME_IN_FLIGHT -> "queued";
            case EReferralMessageLog.OUTCOME_SENT -> "sent";
            case EReferralMessageLog.OUTCOME_CANCELLED -> "notSent";
            default -> "failed";
        };
    }
}
