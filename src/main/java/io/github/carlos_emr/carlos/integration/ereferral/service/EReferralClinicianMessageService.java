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
package io.github.carlos_emr.carlos.integration.ereferral.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralActorRole;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps a message that a clinician writes about a referral, and queues it for the partner when CARLOS can send it.
 *
 * @since 2026-12-31
 */
@Service
@Lazy
public class EReferralClinicianMessageService {

    private final EReferralRequestDao referrals;
    private final EReferralConfigDao settings;
    private final EReferralCommunicationDao messages;
    private final EReferralMessageLogDao messageLog;
    private final Clock clock;

    public EReferralClinicianMessageService(EReferralRequestDao referrals, EReferralConfigDao settings,
            EReferralCommunicationDao messages, EReferralMessageLogDao messageLog,
            @Qualifier("smartClock") Clock clock) {
        this.referrals = referrals;
        this.settings = settings;
        this.messages = messages;
        this.messageLog = messageLog;
        this.clock = clock;
    }

    /**
     * Stores the message and its place in the queue together, while the referral is locked: a revocation at the same
     * time either comes first, and then nothing is stored, or finds the message and erases it.
     *
     * @param authorized the referral as it was when the right of the clinician was checked
     * @return false when it takes no messages any more, is about another patient by now, or when the settings name a
     *         partner that CARLOS cannot send to
     */
    @Transactional
    public boolean send(EReferralRequest authorized, String text, String providerNo) {
        EReferralRequest referral = referrals
                .findByFhirServiceRequestIdForUpdate(authorized.getFhirServiceRequestId()).orElse(null);
        if (referral == null || !referral.allowsMessaging()
                || !Objects.equals(referral.getId(), authorized.getId())
                || !Objects.equals(referral.getDemographicNo(), authorized.getDemographicNo())) {
            return false;
        }
        Optional<EReferralConfig> config = settings.findSingleton();
        Optional<String> partner = config.flatMap(EReferralConfig::directPartnerEndpoint);
        if (partner.isEmpty() && config.filter(EReferralConfig::isDirectMessagingEnabled)
                .map(EReferralConfig::getPccgEndpointUrl).filter(value -> !value.isBlank()).isPresent()) {
            return false;
        }
        boolean fromProvider = EReferralActorRole.RMS_TARGET.getWireCode().equals(referral.getActorRole());
        LocalDateTime now = LocalDateTime.now(clock.withZone(ZoneOffset.UTC));
        EReferralCommunication message = new EReferralCommunication();
        message.setFhirCommunicationId("comm-" + UUID.randomUUID());
        message.setEreferralRequestId(referral.getId());
        message.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        message.setSenderRole(fromProvider ? "PROVIDER" : "REQUESTER");
        message.setSentAt(now);
        message.setPayloadRedacted(false);
        message.setMessageText(text.trim());
        message.setLastUpdateUser(providerNo);
        message.setLastUpdateDate(now);
        messages.persist(message);
        // Without a partner to send to, the message stays with the referral here.
        partner.ifPresent(address -> queue(message, referral, address, fromProvider, now));
        return true;
    }

    private void queue(EReferralCommunication message, EReferralRequest referral, String partner,
            boolean fromProvider, LocalDateTime now) {
        EReferralEventCode event = fromProvider
                ? EReferralEventCode.SEND_COMMUNICATION_FROM_PROVIDER
                : EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER;
        EReferralMessageLog queued = new EReferralMessageLog();
        queued.setMessageHeaderId("mh-" + message.getFhirCommunicationId());
        queued.setEventCode(event.getCode());
        queued.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        queued.setServiceRequestRef(referral.getFhirServiceRequestId());
        queued.setPartnerAddress(partner);
        queued.setCorrelationId(UUID.randomUUID().toString());
        queued.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        queued.setRetryCount(0);
        queued.setNextRetryAt(now);
        queued.setDeadLettered(false);
        queued.setCreatedAt(now);
        queued.setLastUpdateUser(message.getLastUpdateUser());
        queued.setLastUpdateDate(now);
        messageLog.persist(queued);
    }
}
