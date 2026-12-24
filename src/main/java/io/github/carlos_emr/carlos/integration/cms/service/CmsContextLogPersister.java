/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextLogDao;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogRecord;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.cms.support.CmsLogRedaction;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Objects;

/**
 * Writes one row of the CMS context log (CM07.01) in a transaction of its own, so it is committed
 * before the next attempt starts and survives whatever happens to the request afterwards.
 *
 * <p>The row holds no patient name, health card number, date of birth, message body or token.
 * Text that came from outside CARLOS loses every run of six or more digits and its control
 * characters, and every value is cut to its column, which production MariaDB would otherwise do
 * silently and strict mode would answer by refusing the whole row.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class CmsContextLogPersister {

    /** The service name the log's rows carry. */
    public static final String SERVICE_NAME = "CMS";

    /** Start of a support reference CARLOS makes for an event that never reached the gateway client. */
    static final String SUPPORT_REF_PREFIX = "CMS-";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final CmsContextLogDao logDao;
    private final Clock clock;

    /**
     * @param logDao CmsContextLogDao the log
     * @param clock  Clock the ONE ID clock
     */
    public CmsContextLogPersister(CmsContextLogDao logDao, @Qualifier("oneIdClock") Clock clock) {
        this.logDao = Objects.requireNonNull(logDao, "logDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @param record CmsLogRecord what to record
     * @return String the support reference stored on the row
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String record(CmsLogRecord record) {
        Objects.requireNonNull(record, "record");
        Instant now = clock.instant();
        CmsContextLog row = new CmsContextLog();
        row.setCreatedAt(now);
        row.setProviderNo(record.providerNo());
        row.setServiceName(SERVICE_NAME);
        row.setAction(CmsLogRedaction.identifier(record.action(), 64));
        row.setAttemptNo(Math.max(1, record.attemptNo()));
        row.setHubTopic(CmsLogRedaction.identifier(record.hubTopic(), 255));
        row.setStatus(CmsLogRedaction.identifier(record.status(), 16));
        row.setHttpStatus(record.httpStatus());
        row.setErrorCodes(record.errorCodes().isEmpty()
                ? null : CmsLogRedaction.identifier(String.join(",", record.errorCodes()), 512));
        row.setCmsMessage(CmsLogRedaction.message(record.cmsMessage(), 1024));
        row.setEmrMessage(CmsLogRedaction.message(record.emrMessage(), 512));
        row.setXRequestId(CmsLogRedaction.identifier(record.requestId(), 64));
        row.setXCorrelationId(CmsLogRedaction.identifier(record.correlationId(), 128));
        row.setXLobTxId(CmsLogRedaction.identifier(record.lobTransactionId(), 128));
        row.setGatewayClientId(CmsLogRedaction.identifier(record.gatewayClientId(), 255));
        row.setDemographicNo(record.demographicNo());
        String supportRef = CmsLogRedaction.identifier(record.supportRef(), 64);
        row.setSupportRef(supportRef != null ? supportRef : newSupportRef());
        row.setLastUpdateUser(record.providerNo());
        row.setLastUpdateDate(now);
        logDao.persist(row);
        return row.getSupportRef();
    }

    /**
     * @return String a new support reference for an event that never reached the gateway client
     */
    static String newSupportRef() {
        byte[] random = new byte[9];
        SECURE_RANDOM.nextBytes(random);
        return SUPPORT_REF_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }
}
