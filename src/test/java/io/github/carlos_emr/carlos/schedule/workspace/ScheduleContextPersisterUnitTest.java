/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;

/**
 * Saving the schedule view picked in the Schedule Workspace's group selector (#7452): the same
 * {@code provider_preference.mygroup_no} the legacy selector saves, creating the row when the
 * provider has none, and handing back the stored row for the session copy.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Tag("schedule")
@DisplayName("ScheduleContextPersister")
class ScheduleContextPersisterUnitTest {

    private static final String PROVIDER = "999998";

    private ProviderPreferenceDao providerPreferenceDao;
    private PlatformTransactionManager transactionManager;
    private ScheduleContextPersister persister;

    @BeforeEach
    void setUp() {
        providerPreferenceDao = mock(ProviderPreferenceDao.class);
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        persister = new ScheduleContextPersister(providerPreferenceDao, transactionManager);
    }

    @Test
    @DisplayName("should create the preference row when the provider has none")
    void shouldPersistNewPreference_whenProviderHasNone() {
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(null);

        ProviderPreference saved = persister.saveGroup(PROVIDER, "FAKE-GROUP");

        ArgumentCaptor<ProviderPreference> persisted = ArgumentCaptor.forClass(ProviderPreference.class);
        verify(providerPreferenceDao).persist(persisted.capture());
        verify(providerPreferenceDao, never()).merge(any());
        assertThat(persisted.getValue()).isSameAs(saved);
        assertThat(saved.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getMyGroupNo()).isEqualTo("FAKE-GROUP");
    }

    @Test
    @DisplayName("should change only the view on the provider's existing preference row")
    void shouldMergeExistingPreference_withNewGroup() {
        ProviderPreference stored = new ProviderPreference();
        stored.setProviderNo(PROVIDER);
        stored.setMyGroupNo(".default");
        stored.setStartHour(7);
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(stored);

        ProviderPreference saved = persister.saveGroup(PROVIDER, "999997");

        verify(providerPreferenceDao).merge(stored);
        verify(providerPreferenceDao, never()).persist(any());
        assertThat(saved).isSameAs(stored);
        assertThat(saved.getMyGroupNo()).isEqualTo("999997");
        assertThat(saved.getStartHour()).isEqualTo(7);
    }

    @Test
    @DisplayName("should commit each save in a read-committed transaction of its own")
    void shouldCommitOwnTransaction_forEverySave() {
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(new ProviderPreference());

        persister.saveGroup(PROVIDER, "FAKE-GROUP");

        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(definition.capture());
        assertThat(definition.getValue().getPropagationBehavior())
                .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(definition.getValue().getIsolationLevel())
                .isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        verify(transactionManager).commit(any());
    }

    @Test
    @DisplayName("should update the row another session created first when its own insert fails on the key")
    void shouldUpdateCommittedRow_whenFirstInsertLosesTheRace() {
        ProviderPreference createdMeanwhile = new ProviderPreference();
        createdMeanwhile.setProviderNo(PROVIDER);
        createdMeanwhile.setMyGroupNo("FAKE-OTHER");
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(null, createdMeanwhile);
        doThrow(new DataIntegrityViolationException("FAKE duplicate key")).doNothing()
                .when(transactionManager).commit(any());

        ProviderPreference saved = persister.saveGroup(PROVIDER, "FAKE-GROUP");

        verify(providerPreferenceDao).persist(any());
        verify(providerPreferenceDao).merge(createdMeanwhile);
        verify(transactionManager, times(2)).getTransaction(any());
        assertThat(saved).isSameAs(createdMeanwhile);
        assertThat(saved.getMyGroupNo()).isEqualTo("FAKE-GROUP");
    }

    @Test
    @DisplayName("should retry a key conflict once only")
    void shouldPropagateConflict_whenRetryFailsToo() {
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(null);
        DataIntegrityViolationException second = new DataIntegrityViolationException("FAKE second");
        doThrow(new DataIntegrityViolationException("FAKE first")).doThrow(second)
                .when(transactionManager).commit(any());

        assertThatThrownBy(() -> persister.saveGroup(PROVIDER, "FAKE-GROUP")).isSameAs(second);
        verify(transactionManager, times(2)).getTransaction(any());
    }

    @Test
    @DisplayName("should hand back the collections the legacy schedule pages read from the session copy")
    void shouldReturnLoadedCollections_forSessionCopy() {
        when(providerPreferenceDao.findForUpdate(PROVIDER)).thenReturn(new ProviderPreference());

        ProviderPreference saved = persister.saveGroup(PROVIDER, ".default");

        assertThat(saved.getAppointmentScreenForms()).isNotNull();
        assertThat(saved.getAppointmentScreenEForms()).isNotNull();
        assertThat(saved.getAppointmentScreenQuickLinks()).isNotNull();
    }
}
