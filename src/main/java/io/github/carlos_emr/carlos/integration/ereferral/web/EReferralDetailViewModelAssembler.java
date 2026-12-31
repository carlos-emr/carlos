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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralClinicalDetailLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralCorrectionLoader;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralEarlierTexts;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Puts together what the page of one referral shows, and which of its buttons this user gets.
 *
 * <p>Of a revoked referral only its state, the patient from the chart and what the partner knows are left.</p>
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralDetailViewModelAssembler {

    private final SecurityInfoManager rights;
    private final EReferralCommunicationDao messages;
    private final EReferralFormLoader forms;
    private final EReferralMessageLogDao messageLog;
    private final EReferralConfigDao settings;
    private final DemographicDao patients;
    private final ConsultationRequestDao consultations;

    public EReferralDetailViewModelAssembler(SecurityInfoManager rights, EReferralCommunicationDao messages,
            EReferralFormLoader forms, EReferralMessageLogDao messageLog, EReferralConfigDao settings,
            DemographicDao patients, ConsultationRequestDao consultations) {
        this.rights = rights;
        this.messages = messages;
        this.forms = forms;
        this.messageLog = messageLog;
        this.settings = settings;
        this.patients = patients;
        this.consultations = consultations;
    }

    /** @return the values of {@code integration/ereferral/detail.jsp} by their names there */
    Map<String, Object> assemble(LoggedInInfo user, EReferralRequest referral) {
        boolean revoked = referral.isRevoked();
        List<EReferralCommunication> written = revoked
                ? List.of() : messages.findByEReferralRequestId(referral.getId());
        EReferralFormLoader.Forms stored = revoked ? EReferralFormLoader.Forms.NONE : forms.load(referral);
        List<EReferralMessageLog> deliveries =
                messageLog.findByServiceRequestRef(referral.getFhirServiceRequestId());
        EReferralConfig config = settings.findSingleton().orElse(null);

        Map<String, Object> page = new HashMap<>();
        page.put("ereferralRequest", referral);
        // Shown for a revoked referral as well: the name comes from the chart, not from the referral.
        page.put("ereferralPatient", patient(referral.getDemographicNo()));
        page.put("ereferralClinicalDetails", revoked
                ? null : new EReferralClinicalDetailLoader(consultations).load(referral));
        page.put("ereferralCorrection", revoked ? null : EReferralCorrectionLoader.load(referral, stored.forms()));
        page.put("ereferralCommunications", written);
        page.put("ereferralEarlierTexts", written.stream().collect(Collectors.toMap(
                EReferralCommunication::getFhirCommunicationId,
                message -> EReferralEarlierTexts.read(message.getEarlierTextsJson()))));
        page.put("ereferralNeedsToBeSeen",
                !revoked && !messages.findNeedsToBeSeen(List.of(referral.getId())).isEmpty());
        page.put("ereferralDeliveryStates", deliveryStates(deliveries, written));
        page.put("ereferralMessagesDelivered", config != null && config.isMessageDeliveryConfigured());
        page.put("ereferralPartnerNotTold",
                revoked && EReferralRevocationService.isPartnerNotTold(deliveries, config));
        page.put("ereferralQuestionnaires", stored.forms());
        page.put("ereferralFormAnswers", stored.answers());
        page.put("ereferralFormUnreadable", stored.unreadable());
        addButtons(page, user, referral);
        return page;
    }

    private EReferralPatientDto patient(Integer demographicNo) {
        Demographic patient = demographicNo == null ? null : patients.getDemographicById(demographicNo);
        return patient == null ? null : EReferralPatientDto.of(patient);
    }

    private void addButtons(Map<String, Object> page, LoggedInInfo user, EReferralRequest referral) {
        boolean canWrite = mayWrite(user)
                && SmartPrivileges.hasEReferralWriteAccessReadOnly(rights, user, referral.getDemographicNo());
        page.put("ereferralCanWrite", canWrite);
        page.put("ereferralCanSend", canWrite && referral.allowsMessaging());
        boolean canTransition = canWrite && !referral.isRevoked() && referral.getStatus() != null;
        page.put("ereferralCanConvert", canTransition
                && EReferralRequest.WORKFLOW_ECONSULT.equals(referral.getWorkflowKind())
                && !EReferralRequest.isTerminalStatus(referral.getStatus()));
        var review = canTransition ? EReferralWorkflowService.pendingReview(referral).orElse(null) : null;
        page.put("ereferralCanReconcile", review != null);
        page.put("ereferralCorrectionMessageId", review != null ? review.messageId() : null);
        page.put("ereferralCorrectionVersion", review != null ? review.version() : null);
    }

    private boolean mayWrite(LoggedInInfo user) {
        return rights.hasPrivilegeReadOnly(user, SmartPrivileges.CON, SecurityInfoManager.WRITE, null)
                || rights.hasPrivilegeReadOnly(user, SmartPrivileges.EREFERRAL, SecurityInfoManager.WRITE, null);
    }

    /** Text key of the delivery state of each message this clinic wrote, by the FHIR id of the message. */
    private static Map<String, String> deliveryStates(List<EReferralMessageLog> entries,
            List<EReferralCommunication> written) {
        Map<String, EReferralMessageLog> deliveries = new HashMap<>();
        for (EReferralMessageLog entry : entries) {
            if (EReferralMessageLog.DIRECTION_OUTBOUND.equals(entry.getDirection())) {
                deliveries.put(entry.getMessageHeaderId(), entry);
            }
        }
        Map<String, String> states = new HashMap<>();
        for (EReferralCommunication message : written) {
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
