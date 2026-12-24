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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * The context log row: every field written, returned text redacted and cut to its column, and a
 * support reference made when the gateway client gave none.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsContextLogPersisterUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");

    private final CmsContextLogDao logDao = mock(CmsContextLogDao.class);
    private final CmsContextLogPersister persister =
            new CmsContextLogPersister(logDao, Clock.fixed(NOW, ZoneOffset.UTC));

    private CmsContextLog written() {
        ArgumentCaptor<CmsContextLog> row = ArgumentCaptor.forClass(CmsContextLog.class);
        verify(logDao).persist(row.capture());
        return row.getValue();
    }

    @Test
    @DisplayName("should write every field of an attempt")
    void shouldWriteEveryField_forAttempt() {
        String supportRef = persister.record(new CmsLogRecord("999998", "Patient-open", 2, "TOPIC", "NO_ANSWER", 503,
                List.of("CMS_ERROR_SYSTEM", "CMS_ERROR_CACHE"), "patient 1234567890 failed", "NO_ANSWER: HTTP_5XX",
                "req-1", "corr-1", "lob-1", "client-1", 42, "GW-9"));

        CmsContextLog row = written();
        assertThat(supportRef).isEqualTo("GW-9");
        assertThat(row.getCreatedAt()).isEqualTo(NOW);
        assertThat(row.getProviderNo()).isEqualTo("999998");
        assertThat(row.getServiceName()).isEqualTo("CMS");
        assertThat(row.getAction()).isEqualTo("Patient-open");
        assertThat(row.getAttemptNo()).isEqualTo(2);
        assertThat(row.getHubTopic()).isEqualTo("TOPIC");
        assertThat(row.getStatus()).isEqualTo("NO_ANSWER");
        assertThat(row.getHttpStatus()).isEqualTo(503);
        assertThat(row.getErrorCodes()).isEqualTo("CMS_ERROR_SYSTEM,CMS_ERROR_CACHE");
        assertThat(row.getCmsMessage()).isEqualTo("patient [removed] failed");
        assertThat(row.getEmrMessage()).isEqualTo("NO_ANSWER: HTTP_5XX");
        assertThat(row.getXRequestId()).isEqualTo("req-1");
        assertThat(row.getXCorrelationId()).isEqualTo("corr-1");
        assertThat(row.getXLobTxId()).isEqualTo("lob-1");
        assertThat(row.getGatewayClientId()).isEqualTo("client-1");
        assertThat(row.getDemographicNo()).isEqualTo(42);
        assertThat(row.getSupportRef()).isEqualTo("GW-9");
        assertThat(row.getLastUpdateUser()).isEqualTo("999998");
        assertThat(row.getLastUpdateDate()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("should cut long values to their columns and make a support reference")
    void shouldCutValues_toColumns() {
        String supportRef = persister.record(new CmsLogRecord("999998", "x".repeat(80), 0, "t".repeat(300),
                "NOT_SENT", null, List.of("A".repeat(64), "B".repeat(64), "C".repeat(64), "D".repeat(64),
                "E".repeat(64), "F".repeat(64), "G".repeat(64), "H".repeat(64), "I".repeat(64)),
                "m".repeat(2000), "e".repeat(600), "r".repeat(70), "c".repeat(200), "l".repeat(200),
                "g".repeat(300), null, null));

        CmsContextLog row = written();
        assertThat(row.getAction()).hasSize(64);
        assertThat(row.getAttemptNo()).isEqualTo(1);
        assertThat(row.getHubTopic()).hasSize(255);
        assertThat(row.getErrorCodes()).hasSize(512);
        assertThat(row.getCmsMessage()).hasSize(1024);
        assertThat(row.getEmrMessage()).hasSize(512);
        assertThat(row.getXRequestId()).hasSize(64);
        assertThat(row.getXCorrelationId()).hasSize(128);
        assertThat(row.getXLobTxId()).hasSize(128);
        assertThat(row.getGatewayClientId()).hasSize(255);
        assertThat(row.getErrorCodes()).isNotNull();
        assertThat(supportRef).startsWith("CMS-").isEqualTo(row.getSupportRef());
        assertThat(supportRef.length()).isLessThanOrEqualTo(64);
    }
}
