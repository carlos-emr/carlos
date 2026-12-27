/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmCredentialVaultService;
import io.github.carlos_emr.carlos.integration.hrm.ingest.HrmIngestionPipelineService;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmAlertEvent;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollRun;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmFeatureAvailability;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmSftpPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClientFactory;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Exercises the HRM polling DAOs at the JPA boundary. The fixture verifies query shape, parameters,
 * locking requests and audit changes. Native database tests must verify actual locking and ordering.
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM polling persistence contracts")
@ExtendWith(MockitoExtension.class)
class HrmPollingDaoUnitTest {

    private static final Instant NOW = Instant.parse("2026-05-18T14:30:00Z");
    private static final String PROVIDER = "999998";

    @Mock
    private EntityManager entityManager;

    @InjectMocks
    private HrmAlertEventDao alerts;

    @InjectMocks
    private HrmPollItemDao items;

    @InjectMocks
    private HrmPollRunDao runs;

    @InjectMocks
    private HrmSftpConfigDao configs;

    @Test
    void shouldSkipQueries_whenAuditIdentifiersAreMissing() {
        assertThat(alerts.findById(null)).isEmpty();
        assertThat(runs.findById(null)).isEmpty();
        assertThat(items.findByPollRunId(null)).isEmpty();
        verifyNoInteractions(entityManager);
    }

    @Test
    void shouldDistinguishMissingAndExistingAuditRows_whenLookingUpById() {
        HrmPollRun run = new HrmPollRun();
        run.setId(15L);
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(17L);
        when(entityManager.find(HrmPollRun.class, 15L)).thenReturn(run);
        when(entityManager.find(HrmPollRun.class, 16L)).thenReturn(null);
        when(entityManager.find(HrmAlertEvent.class, 17L)).thenReturn(alert);
        when(entityManager.find(HrmAlertEvent.class, 18L)).thenReturn(null);

        assertThat(runs.findById(15L)).containsSame(run);
        assertThat(alerts.findById(17L)).containsSame(alert);
        assertThat(runs.findById(16L)).isEmpty();
        assertThat(alerts.findById(18L)).isEmpty();
    }

    @ParameterizedTest(name = "requested {0}, alert limit {1}, run limit {2}")
    @CsvSource({"-1,50,20", "0,50,20", "7,7,7", "500,500,500", "501,500,500"})
    void shouldBoundEachOrderedHistoryQuery_whenListingAlertsAndRuns(
            int requested, int alertLimit, int runLimit,
            @Mock TypedQuery<HrmAlertEvent> pending,
            @Mock TypedQuery<HrmAlertEvent> recent,
            @Mock TypedQuery<HrmPollRun> history) {
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(17L);
        HrmAlertEvent acknowledged = new HrmAlertEvent();
        acknowledged.setId(16L);
        acknowledged.setAcknowledgedAt(NOW);
        HrmPollRun run = new HrmPollRun();
        run.setId(15L);
        when(entityManager.createQuery(
                        "SELECT a FROM HrmAlertEvent a WHERE a.acknowledgedAt IS NULL ORDER BY a.createdAt DESC, a.id DESC",
                        HrmAlertEvent.class))
                .thenReturn(pending);
        when(entityManager.createQuery(
                        "SELECT a FROM HrmAlertEvent a ORDER BY a.createdAt DESC, a.id DESC", HrmAlertEvent.class))
                .thenReturn(recent);
        when(entityManager.createQuery(
                        "SELECT r FROM HrmPollRun r ORDER BY r.startedAt DESC, r.id DESC", HrmPollRun.class))
                .thenReturn(history);
        when(pending.getResultList()).thenReturn(List.of(alert));
        when(recent.getResultList()).thenReturn(List.of(alert, acknowledged));
        when(history.getResultList()).thenReturn(List.of(run));

        assertThat(alerts.findUnacknowledged(requested)).containsExactly(alert);
        assertThat(alerts.findRecent(requested)).containsExactly(alert, acknowledged);
        assertThat(runs.findRecent(requested)).containsExactly(run);
        verify(pending).setMaxResults(alertLimit);
        verify(recent).setMaxResults(alertLimit);
        verify(history).setMaxResults(runLimit);
    }

    @Test
    void shouldBindOnlyTheRequestedRun_whenReadingItemsInIdOrder(@Mock TypedQuery<HrmPollItem> query) {
        HrmPollItem item = new HrmPollItem();
        item.setId(19L);
        item.setPollRunId(15L);
        when(entityManager.createQuery(
                        "SELECT i FROM HrmPollItem i WHERE i.pollRunId = :pollRunId ORDER BY i.id ASC",
                        HrmPollItem.class))
                .thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(item));

        assertThat(items.findByPollRunId(15L)).containsExactly(item);
        verify(query).setParameter("pollRunId", 15L);
    }

    @ParameterizedTest(name = "requested retained hashes {0}, effective limit {1}")
    @CsvSource(value = {"0,unlimited", "-1,unlimited", "7,7"}, nullValues = "unlimited")
    void shouldBoundTheRetainedQueue_whenListingPriorSuccessfulFiles(
            int requested, Integer expected, @Mock TypedQuery<String> query) {
        String first = "a".repeat(64);
        String second = "b".repeat(64);
        when(entityManager.createQuery(
                        "SELECT i.remoteFilenameSha256 FROM HrmPollItem i "
                                + "WHERE i.remoteDeleted = false "
                                + "AND i.remoteFilenameSha256 IS NOT NULL "
                                + "AND i.outcome IN (:committedOutcomes) "
                                + "GROUP BY i.remoteFilenameSha256 "
                                + "ORDER BY MAX(i.id) DESC",
                        String.class))
                .thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(first, second));

        assertThat(items.findRetainedProcessedFilenameHashes(requested)).containsExactly(first, second);
        if (expected == null) {
            // The orchestrator asks for every hash: a cap would let a retained file be fetched again.
            verify(query, never()).setMaxResults(anyInt());
        } else {
            verify(query).setMaxResults(expected);
        }
    }

    @Test
    void shouldDeclineIncompleteAcknowledgements_withoutAccessingPersistence() {
        assertThat(alerts.acknowledge(null, PROVIDER, NOW)).isFalse();
        assertThat(alerts.acknowledge(17L, null, NOW)).isFalse();
        assertThat(alerts.acknowledge(17L, "  ", NOW)).isFalse();
        assertThat(alerts.acknowledge(17L, PROVIDER, null)).isFalse();
        verifyNoInteractions(entityManager);
    }

    @Test
    void shouldKeepFirstProviderAndTime_whenAnAlertIsAcknowledgedTwice() {
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(17L);
        when(entityManager.find(HrmAlertEvent.class, 17L)).thenReturn(alert);
        when(entityManager.find(HrmAlertEvent.class, 18L)).thenReturn(null);

        assertThat(alerts.acknowledge(18L, PROVIDER, NOW)).isFalse();
        assertThat(alerts.acknowledge(17L, "  " + PROVIDER + "  ", NOW)).isTrue();
        assertThat(alerts.acknowledge(17L, "999997", NOW.plusSeconds(60))).isTrue();

        assertThat(alert.getAcknowledgedBy()).isEqualTo(PROVIDER);
        assertThat(alert.getAcknowledgedAt()).isEqualTo(NOW);
        assertThat(alert.getLastUpdateUser()).isEqualTo(PROVIDER);
        assertThat(alert.getLastUpdateDate()).isEqualTo(NOW);
        // The row stays managed in the caller's transaction, so the commit writes it without a merge.
        verify(entityManager, never()).merge(any());
    }

    @Test
    void shouldPropagatePersistenceFailure_whenAnAcknowledgementCannotBeStored() {
        HrmAlertEvent alert = new HrmAlertEvent();
        alert.setId(17L);
        when(entityManager.find(HrmAlertEvent.class, 17L)).thenReturn(alert);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        LoggedInInfo administrator = mock(LoggedInInfo.class);
        when(administrator.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(security.hasPrivilege(administrator, "_hrm.administrator", "w", null)).thenReturn(true);
        // The changed row is written when the transaction commits, so that is where a write fails.
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        TransactionStatus status = new SimpleTransactionStatus();
        when(transactions.getTransaction(any())).thenReturn(status);
        PersistenceException failure = new PersistenceException("Synthetic write failure");
        doThrow(failure).when(transactions).commit(status);
        HrmSftpPollingOrchestrator orchestrator = new HrmSftpPollingOrchestrator(
                new HrmFeatureAvailability(() -> "ON"), configs, mock(HrmPollLockDao.class), runs, items, alerts,
                mock(HrmCredentialVaultService.class), mock(HrmIngestionPipelineService.class),
                mock(HrmSftpClientFactory.class), security, transactions, Clock.fixed(NOW, ZoneOffset.UTC));

        try (MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThatThrownBy(() -> orchestrator.acknowledgeAlert(administrator, 17L)).isSameAs(failure);
            audit.verifyNoInteractions();
        }
    }

    @Test
    void shouldDistinguishOrdinaryAndLockedReads_whenLoadingSingletonConfiguration() {
        HrmSftpConfig config = new HrmSftpConfig();
        when(entityManager.find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID)).thenReturn(config);
        when(entityManager.find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(config);

        assertThat(configs.findSingleton()).containsSame(config);
        assertThat(configs.findSingletonForUpdate()).containsSame(config);
        verify(entityManager).find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID);
        verify(entityManager).find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void shouldAssignSingletonIdAndPersist_whenNoConfigurationExists() {
        HrmSftpConfig config = new HrmSftpConfig();
        config.setId(null);

        assertThat(configs.findSingleton()).isEmpty();
        assertThat(configs.findSingletonForUpdate()).isEmpty();
        assertThat(configs.saveOrUpdate(config)).isSameAs(config);
        assertThat(config.getId()).isEqualTo(HrmSftpConfig.SINGLETON_ID);
        verify(entityManager).persist(config);
        verify(entityManager, never()).merge(config);
    }

    @Test
    void shouldReturnManagedInstance_whenUpdatingExistingSingleton() {
        HrmSftpConfig detached = new HrmSftpConfig();
        HrmSftpConfig managed = new HrmSftpConfig();
        when(entityManager.find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID)).thenReturn(managed);
        when(entityManager.merge(detached)).thenReturn(managed);

        assertThat(configs.saveOrUpdate(detached)).isSameAs(managed);
        verify(entityManager, never()).persist(detached);
    }
}
