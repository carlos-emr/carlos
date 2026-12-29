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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrBundlePage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrGatewayExchange;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrOutcomeIssue;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionRecord;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * What one row of {@code dhdr_transaction_log} holds for a call and for a search refused before
 * a call: every column the transaction log requirement names, cut to its column, with no patient
 * data in the free-text columns.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrTransactionLogPersisterUnitTest {

    private static final Instant STARTED = Instant.parse("2026-12-08T15:00:00Z");
    private static final Instant COMPLETED = Instant.parse("2026-12-08T15:00:03Z");

    private final DhdrTransactionLogDao dao = mock(DhdrTransactionLogDao.class);
    private final DhdrTransactionLogPersister persister = new DhdrTransactionLogPersister(dao);

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            ((DhdrTransactionLog) invocation.getArgument(0)).setId(55L);
            return null;
        }).when(dao).persist(any());
    }

    private DhdrTransactionLog persisted() {
        ArgumentCaptor<DhdrTransactionLog> row = ArgumentCaptor.forClass(DhdrTransactionLog.class);
        verify(dao).persist(row.capture());
        return row.getValue();
    }

    private static DhdrTransactionRecord record(DhdrSearchOutcome outcome, DhdrGatewayExchange exchange,
            DhdrBundlePage page, String emrMessage, String serviceLabel) {
        return new DhdrTransactionRecord("RETRIEVAL", serviceLabel, "999998", 42, outcome,
                DhdrSearchPeriod.daysBack(120), LocalDate.of(2026, 8, 10), null, "UAO-FAKE", "client-fake",
                exchange, page, emrMessage, STARTED, COMPLETED);
    }

    @Test
    @DisplayName("should record a call's identifiers, status, outcome, page and the gateway's support reference")
    void shouldRecordCall_withEveryColumn() {
        DhdrGatewayExchange exchange = new DhdrGatewayExchange(DhdrGatewayExchange.Kind.SUCCESS, 200, "{}",
                "req-sent", "req-back", "corr-1", "lob-1", "GW-REF", null, STARTED, COMPLETED);
        DhdrBundlePage page = new DhdrBundlePage(true, "bundle-1", List.of("doc-1", "doc-2"),
                List.of("MedicationDispense/a", "MedicationDispense/b"), List.of(),
                List.of(new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.OTHER, "warning", "processing", "W1",
                        "FAKE note about 9999999999")), null, 0);

        DhdrTransactionLogPersister.Receipt receipt = persister.record(
                record(DhdrSearchOutcome.NO_RECORDS, exchange, page, null, "DHDR EHR Service"));

        DhdrTransactionLog row = persisted();
        assertThat(receipt.transactionId()).isEqualTo(55L);
        assertThat(receipt.supportRef()).isEqualTo("GW-REF");
        assertThat(row.getStartedAt()).isEqualTo(STARTED);
        assertThat(row.getCompletedAt()).isEqualTo(COMPLETED);
        assertThat(row.getEhrService()).isEqualTo("DHDR EHR Service");
        assertThat(row.getTransactionType()).isEqualTo("RETRIEVAL");
        assertThat(row.getProviderNo()).isEqualTo("999998");
        assertThat(row.getDemographicNo()).isEqualTo(42);
        assertThat(row.getUao()).isEqualTo("UAO-FAKE");
        assertThat(row.getGatewayClientId()).isEqualTo("client-fake");
        assertThat(row.getStatus()).isEqualTo("SUCCESS");
        assertThat(row.getOutcome()).isEqualTo("NO_RECORDS");
        assertThat(row.getHttpStatus()).isEqualTo(200);
        assertThat(row.getEmrTransactionId()).isEqualTo("req-sent");
        assertThat(row.getGatewayTransactionId()).isEqualTo("req-back");
        assertThat(row.getCorrelationId()).isEqualTo("corr-1");
        assertThat(row.getEhrTransactionId()).isEqualTo("lob-1");
        assertThat(row.getSearchMode()).isEqualTo("DAYS_BACK");
        assertThat(row.getSearchFrom()).isEqualTo(LocalDate.of(2026, 8, 10));
        assertThat(row.getSearchTo()).isNull();
        assertThat(row.getResultCount()).isZero();
        assertThat(row.getBundleId()).isEqualTo("bundle-1");
        assertThat(row.getDocumentIds()).isEqualTo("doc-1\ndoc-2");
        assertThat(row.getDispenseRefs()).isEqualTo("MedicationDispense/a\nMedicationDispense/b");
        assertThat(row.getIssues()).contains("\"severity\":\"warning\"", "\"detailCode\":\"W1\"",
                "FAKE note about [removed]").doesNotContain("9999999999");
        assertThat(row.getLastUpdateUser()).isEqualTo("999998");
        assertThat(row.getLastUpdateDate()).isEqualTo(COMPLETED);
    }

    @Test
    @DisplayName("should make a support reference and use the default label for a search that sent nothing")
    void shouldRecordRefusal_withOwnSupportReference() {
        DhdrTransactionLogPersister.Receipt receipt = persister.record(
                record(DhdrSearchOutcome.MISSING_PATIENT_DATA, null, null, "FAKE\nmessage 1234567", null));

        DhdrTransactionLog row = persisted();
        assertThat(receipt.supportRef()).startsWith(DhdrTransactionLogPersister.SUPPORT_REF_PREFIX).hasSize(17);
        assertThat(row.getSupportRef()).isEqualTo(receipt.supportRef());
        assertThat(row.getStatus()).isEqualTo("NOT_SENT");
        assertThat(row.getEhrService()).isEqualTo(DhdrConfig.DEFAULT_SERVICE_LABEL);
        assertThat(row.getEmrMessage()).isEqualTo("FAKE message [removed]");
        assertThat(row.getHttpStatus()).isNull();
        assertThat(row.getIssues()).isNull();
        assertThat(row.getResultCount()).isNull();
    }

    @Test
    @DisplayName("should not record the page of an unreadable reply")
    void shouldSkipPage_whenUnreadable() {
        DhdrGatewayExchange exchange = new DhdrGatewayExchange(DhdrGatewayExchange.Kind.SUCCESS, 200, "x",
                null, null, null, null, "GW-REF", null, STARTED, COMPLETED);

        persister.record(record(DhdrSearchOutcome.UNREADABLE_RESPONSE, exchange, DhdrBundlePage.UNREADABLE,
                "UNREADABLE_RESPONSE", "DHDR"));

        DhdrTransactionLog row = persisted();
        assertThat(row.getStatus()).isEqualTo("FAILURE");
        assertThat(row.getResultCount()).isNull();
        assertThat(row.getDocumentIds()).isNull();
    }

    @Test
    @DisplayName("should cut identifiers that are longer than their columns")
    void shouldCutIdentifiers_toColumns() {
        DhdrGatewayExchange exchange = new DhdrGatewayExchange(DhdrGatewayExchange.Kind.SUCCESS, 200, "{}",
                "s".repeat(100), "g".repeat(200), "c".repeat(200), "l".repeat(200), "r".repeat(100), null,
                STARTED, COMPLETED);

        persister.record(record(DhdrSearchOutcome.NO_RECORDS, exchange, null, null, "x".repeat(100)));

        DhdrTransactionLog row = persisted();
        assertThat(row.getEmrTransactionId()).hasSize(64);
        assertThat(row.getGatewayTransactionId()).hasSize(128);
        assertThat(row.getCorrelationId()).hasSize(128);
        assertThat(row.getEhrTransactionId()).hasSize(128);
        assertThat(row.getSupportRef()).hasSize(64);
        assertThat(row.getEhrService()).hasSize(64);
    }

    @Test
    @DisplayName("should count the issues that do not fit instead of dropping them unseen")
    void shouldCountOmittedIssues_pastLimit() {
        List<DhdrOutcomeIssue> issues = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            issues.add(new DhdrOutcomeIssue(DhdrOutcomeIssue.Kind.OTHER, "error", "processing", "E" + i,
                    "D".repeat(400)));
        }

        String json = DhdrTransactionLogPersister.issuesJson(issues);

        assertThat(json.length()).isLessThanOrEqualTo(DhdrTransactionLogPersister.MAX_ISSUES_CHARACTERS + 32);
        assertThat(json).containsPattern("\\{\"omitted\":\\d+}]$");
        assertThat(DhdrTransactionLogPersister.issuesJson(List.of())).isNull();
    }

    @Test
    @DisplayName("should list identifiers one to a line, cut each and count what does not fit")
    void shouldListIdentifiers_withinLimits() {
        assertThat(DhdrTransactionLogPersister.identifierList(List.of("a", " ", "b"))).isEqualTo("a\nb");
        assertThat(DhdrTransactionLogPersister.identifierList(List.of("x".repeat(300))))
                .hasSize(DhdrTransactionLogPersister.MAX_LISTED_IDENTIFIER);

        List<String> many = Collections.nCopies(5_000, "y".repeat(255));
        String list = DhdrTransactionLogPersister.identifierList(many);
        assertThat(list).endsWith(" more)");
        assertThat(list.length()).isLessThanOrEqualTo(DhdrTransactionLogPersister.MAX_IDENTIFIER_LIST_CHARACTERS + 16);
    }

    @Test
    @DisplayName("should make a different support reference each time")
    void shouldMakeDistinctSupportReferences_forEachCall() {
        assertThat(DhdrTransactionLogPersister.newSupportRef()).isNotEqualTo(DhdrTransactionLogPersister.newSupportRef());
    }
}
