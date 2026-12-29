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
package io.github.carlos_emr.carlos.integration.olis.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollLock;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisRequestNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Verify the OLIS persistence requests and audit values at the JPA boundary. */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS persistence, lease ownership and audit requests")
@ExtendWith(MockitoExtension.class)
class OlisPersistenceUnitTest {
    private static final Instant NOW = Instant.parse("2026-06-01T14:00:00Z");
    private static final String PROVIDER = "999998";
    private static final int CHART = 555005;

    @Mock
    private EntityManager em;

    @InjectMocks
    private OlisConfigDao configs;

    @InjectMocks
    private OlisPollLockDao locks;

    @InjectMocks
    private OlisPollRunDao runs;

    @InjectMocks
    private OlisProviderPollStateDao targets;

    @InjectMocks
    private OlisAlertEventDao alerts;

    @InjectMocks
    private OlisConsentOverrideLogDao overrides;

    @InjectMocks
    private OlisTransactionLogDao transactions;

    @InjectMocks
    private OlisRequestNomenclatureDao requests;

    @InjectMocks
    private OlisResultNomenclatureDao results;

    private OlisAuditLogService audit() {
        return new OlisAuditLogService(transactions, overrides, alerts, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void shouldUseOneConfigurationRow_andRequestWriteLockBeforeUpdates() {
        OlisConfig fresh = new OlisConfig();
        assertThat(configs.findSingleton()).isEmpty();
        assertThat(configs.saveOrUpdate(fresh)).isSameAs(fresh);
        assertThat(fresh.getId()).isEqualTo(OlisConfig.SINGLETON_ID);
        verify(em).persist(same(fresh));

        when(em.find(OlisConfig.class, OlisConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(fresh);
        assertThat(configs.findSingletonForUpdate()).containsSame(fresh);
        OlisConfig updated = new OlisConfig();
        when(em.find(OlisConfig.class, OlisConfig.SINGLETON_ID)).thenReturn(fresh);
        when(em.merge(same(updated))).thenReturn(fresh);

        assertThat(configs.saveOrUpdate(updated)).isSameAs(fresh);
        verify(em, never()).persist(same(updated));
        verify(em, times(2)).flush();
    }

    @Test
    void shouldRespectAnActiveLease_andAllowTakeoverAtExactExpiry() {
        Duration lease = Duration.ofSeconds(60);
        assertThat(locks.tryAcquireLease("poll", "A", NOW, Duration.ZERO, PROVIDER)).isFalse();
        verifyNoInteractions(em);
        assertThat(locks.tryAcquireLease("poll", "A", NOW, lease, PROVIDER)).isTrue();
        ArgumentCaptor<OlisPollLock> created = ArgumentCaptor.forClass(OlisPollLock.class);
        verify(em).persist(created.capture());
        OlisPollLock lock = created.getValue();
        assertThat(lock.getOwnerNode()).isEqualTo("A");
        assertThat(lock.getExpiresAt()).isEqualTo(NOW.plusSeconds(60));
        when(em.find(OlisPollLock.class, "poll", LockModeType.PESSIMISTIC_WRITE)).thenReturn(lock);

        assertThat(locks.tryAcquireLease("poll", "B", NOW.plusSeconds(59), lease, PROVIDER)).isFalse();
        assertThat(lock.getOwnerNode()).isEqualTo("A");
        verify(em, never()).merge(lock);
        assertThat(locks.tryAcquireLease("poll", "B", NOW.plusSeconds(60), lease, PROVIDER)).isTrue();
        assertThat(lock.getOwnerNode()).isEqualTo("B");
        assertThat(lock.getExpiresAt()).isEqualTo(NOW.plusSeconds(120));
        // The locked row is managed: the flush writes the new owner without a merge.
        verify(em, never()).merge(lock);
        verify(em, times(2)).flush();
    }

    @Test
    void shouldUpdateExistingRunWithoutInsertingASecondRow() {
        OlisPollRun run = new OlisPollRun();
        assertThat(runs.saveOrUpdate(run)).isSameAs(run);
        run.setId(4L);
        OlisPollRun managed = new OlisPollRun();
        when(em.merge(run)).thenReturn(managed);
        assertThat(runs.saveOrUpdate(run)).isSameAs(managed);
        verify(em).persist(run);
        verify(em, times(2)).flush();
    }

    @Test
    void shouldMatchPollTargetsByAllThreeIdentifiers(@Mock TypedQuery<OlisProviderPollState> query) {
        String scope = OlisProviderPollState.SCOPE_PROVIDER_Z04;
        OlisProviderPollState target = new OlisProviderPollState();
        when(em.createQuery(contains("s.licenseNumber = :licenseNumber"), eq(OlisProviderPollState.class)))
                .thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(target));

        assertThat(targets.findByTargetKey(scope, "MDL", "FAKE-1")).containsSame(target);
        verify(query).setParameter("scopeType", scope);
        verify(query).setParameter("licenseType", "MDL");
        verify(query).setParameter("licenseNumber", "FAKE-1");
    }

    @Test
    void shouldBindTheExactPatientProviderAndWindow_forFhirConsent(@Mock TypedQuery<OlisConsentOverrideLog> query) {
        OlisAuditLogService service = audit();
        var transport = OlisTransactionLog.Transport.FHIR_R4;
        assertThat(service.hasActiveConsentOverride(PROVIDER, 0, transport, null)).isFalse();
        verifyNoInteractions(em);
        when(em.createQuery(contains("c.decision = 'CONTINUE'"), eq(OlisConsentOverrideLog.class)))
                .thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(new OlisConsentOverrideLog()));

        assertThat(service.hasActiveConsentOverride(" 999998 ", CHART, transport, Duration.ZERO)).isTrue();
        verify(query).setParameter("providerNo", PROVIDER);
        verify(query).setParameter("demographicNo", CHART);
        verify(query).setParameter("since", NOW.minusSeconds(3600));
        verify(query).setParameter("transport", "FHIR_R4");
        verify(query).setParameter("outcomeCode", "OVERRIDE_REPORTED");
        verify(query).setMaxResults(1);
    }

    @Test
    void shouldPersistAuditCountsAndOperatorTimestamp_andPropagateWriteFailures() {
        OlisAuditLogService service = audit();
        OlisTransactionLog tx = service.recordTransaction(PROVIDER, CHART, OlisTransactionLog.Transport.FHIR_R4,
                "SEARCH", OlisTransactionLog.Outcome.SUCCESS, 200, "synthetic-1", null, null, null,
                null, false, 3, 14L, null, null);
        assertThat(tx.getCreatedAt()).isEqualTo(NOW);
        assertThat(tx.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(tx.getDemographicNo()).isEqualTo(CHART);
        assertThat(tx.getResultCount()).isEqualTo(3);
        assertThat(tx.getDurationMs()).isEqualTo(14);
        verify(em).persist(tx);
        doThrow(new PersistenceException("synthetic failure")).when(em).flush();
        assertThatThrownBy(() -> service.recordConsentOverride(new OlisConsentOverrideLog()))
                .isInstanceOf(PersistenceException.class).hasMessage("synthetic failure");
    }

    @Test
    void shouldTrackTheAlertAcknowledgementSeparatelyFromCreation() {
        OlisAlertEvent alert = audit().recordAlert(OlisAlertEvent.AlertType.POLL_OUTAGE,
                OlisAlertEvent.Severity.WARNING, "Unavailable", null);
        assertThat(alert.isAcknowledged()).isFalse();
        assertThat(alert.getLastUpdateUser()).isEqualTo("SYSTEM");
        verify(em).persist(alert);
        when(em.find(OlisAlertEvent.class, 12L)).thenReturn(alert);
        when(em.merge(alert)).thenReturn(alert);
        assertThat(alerts.acknowledge(12L, PROVIDER, NOW.plusSeconds(4))).containsSame(alert);
        assertThat(alert.isAcknowledged()).isTrue();
        assertThat(alert.getAcknowledgedAt()).isEqualTo(NOW.plusSeconds(4));
        assertThat(alert.getAcknowledgedBy()).isEqualTo(PROVIDER);
        verify(em, times(2)).flush();
    }

    @Test
    void shouldKeepRequestCodesSeparateFromResultCodes_andUpdateUnitsInPlace() {
        OlisRequestNomenclature request = new OlisRequestNomenclature();
        request.setCode("FAKE-TEST");
        OlisResultNomenclature existing = new OlisResultNomenclature();
        existing.setCode("FAKE-TEST");
        existing.setUnits("mg");
        OlisResultNomenclature revision = new OlisResultNomenclature();
        revision.setCode("FAKE-TEST");
        revision.setUnits("g");
        when(em.find(OlisRequestNomenclature.class, "FAKE-TEST")).thenReturn(null);
        when(em.find(OlisResultNomenclature.class, "FAKE-TEST")).thenReturn(existing);
        when(em.merge(same(existing))).thenReturn(existing);

        assertThat(requests.upsert(request)).isSameAs(request);
        assertThat(results.upsert(revision)).isSameAs(existing);
        assertThat(results.findByCode(" FAKE-TEST ")).containsSame(existing);
        assertThat(existing.getUnits()).isEqualTo("g");
        verify(em).persist(same(request));
        verify(em, never()).persist(same(revision));
    }
}
