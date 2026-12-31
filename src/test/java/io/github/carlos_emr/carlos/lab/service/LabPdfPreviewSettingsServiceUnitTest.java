/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.PessimisticLockException;
import java.sql.SQLException;
import java.util.stream.Stream;
import org.hibernate.exception.LockAcquisitionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

/**
 * Unit tests for {@link LabPdfPreviewSettingsService}.
 *
 * @since 2026-09-30
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("LabPdfPreviewSettingsService")
class LabPdfPreviewSettingsServiceUnitTest {

    private static final LabPdfPreviewSettings SETTINGS = new LabPdfPreviewSettings(true, 25L * 1024 * 1024);

    private SystemPreferencesDao dao;
    private PlatformTransactionManager transactions;
    private LabPdfPreviewSettingsService service;

    @BeforeEach
    void setUp() {
        dao = mock(SystemPreferencesDao.class);
        transactions = mock(PlatformTransactionManager.class);
        service = new LabPdfPreviewSettingsService(dao, transactions);
    }

    @Test
    @DisplayName("should return defaults when no preference rows exist")
    void shouldReturnDefaults_whenNoRowsExist() {
        assertThat(service.load()).isEqualTo(LabPdfPreviewSettings.DEFAULTS);
    }

    @Test
    @DisplayName("should read stored preference rows")
    void shouldReadStoredValues_whenRowsExist() {
        when(dao.findPreferenceByName(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview))
                .thenReturn(new SystemPreferences("lab_pdf_inline_preview", "false"));
        when(dao.findPreferenceByName(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_max_size))
                .thenReturn(new SystemPreferences("lab_pdf_max_size", "5MB"));

        assertThat(service.load()).isEqualTo(new LabPdfPreviewSettings(false, 5L * 1024 * 1024));
    }

    @Test
    @DisplayName("should treat a NULL preference value like a missing row")
    void shouldUseDefaults_whenStoredValueIsNull() {
        when(dao.findPreferenceByName(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview))
                .thenReturn(new SystemPreferences("lab_pdf_inline_preview", null));

        assertThat(service.load().inlinePreviewEnabled()).isTrue();
    }

    @Test
    @DisplayName("should store both settings through the DAO upsert, never find-then-insert")
    void shouldUpsertBothRows_whenSaving() {
        service.save(new LabPdfPreviewSettings(false, 2L * 1024 * 1024));

        InOrder order = inOrder(dao);
        order.verify(dao).upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview, "false");
        order.verify(dao).upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_max_size, "2097152");
        verify(dao, never()).findPreferenceByName(any());
        verify(dao, never()).persist(any());
        verify(dao, never()).merge(any());
    }

    @Test
    @DisplayName("should store true and a plain byte count when the preview is on")
    void shouldUpsertEnabledAndByteCount_whenPreviewOn() {
        service.save(new LabPdfPreviewSettings(true, 1024));

        verify(dao).upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_inline_preview, "true");
        verify(dao).upsertPreference(LAB_DISPLAY_PREFERENCE_KEYS.lab_pdf_max_size, "1024");
    }

    @Test
    @DisplayName("should save at REPEATABLE READ, which the race-free upsert depends on")
    void shouldRequestRepeatableRead_forSave() {
        assertThat(service.save(SETTINGS)).isTrue();

        ArgumentCaptor<TransactionDefinition> transaction = ArgumentCaptor.captor();
        verify(transactions).getTransaction(transaction.capture());
        assertThat(transaction.getValue().getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThat(transaction.getValue().isReadOnly()).isFalse();
        verify(transactions).commit(any());
    }

    static Stream<RuntimeException> deadlocks() {
        SQLException deadlock = new SQLException("Deadlock found", "40001", 1213);
        return Stream.of(new CannotAcquireLockException("x"), new PessimisticLockException("x"),
                new RuntimeException(deadlock), new PersistenceException("x", new LockAcquisitionException("x", deadlock)));
    }

    @ParameterizedTest
    @MethodSource("deadlocks")
    @DisplayName("should save at the next attempt, in a new transaction, after a deadlock")
    void shouldSaveAtTheNextAttempt_afterADeadlock(RuntimeException deadlock) {
        doThrow(deadlock).doNothing().when(dao).upsertPreference(any(), any());

        assertThat(service.save(SETTINGS)).isTrue();

        verify(transactions, times(2)).getTransaction(any());
        verify(transactions).rollback(any());
        verify(transactions).commit(any());
    }

    @Test
    @DisplayName("should give up after three deadlocks")
    void shouldGiveUp_afterThreeDeadlocks() {
        doThrow(new CannotAcquireLockException("deadlock")).when(dao).upsertPreference(any(), any());

        assertThat(service.save(SETTINGS)).isFalse();

        verify(transactions, times(3)).rollback(any());
        verify(transactions, never()).commit(any());
    }

    static Stream<RuntimeException> timeouts() {
        SQLException timeout = new SQLException("Lock wait timeout exceeded", "HY000", 1205);
        return Stream.of(new LockTimeoutException("x"), new RuntimeException(timeout),
                new PersistenceException("x", new org.hibernate.exception.LockTimeoutException("x", timeout)));
    }

    @ParameterizedTest
    @MethodSource("timeouts")
    @DisplayName("should not wait for the lock a second time when the time to wait ran out")
    void shouldNotTryAgain_afterALockWaitTimeout(RuntimeException timeout) {
        doThrow(timeout).when(dao).upsertPreference(any(), any());

        assertThat(service.save(SETTINGS)).isFalse();

        verify(transactions).rollback(any());
    }

    static Stream<RuntimeException> otherFailures() {
        return Stream.of(new IllegalStateException("synthetic"),
                new RuntimeException(new SQLException("Duplicate entry", "23000", 1062)));
    }

    @ParameterizedTest
    @MethodSource("otherFailures")
    @DisplayName("should pass on a failure that is no lock conflict")
    void shouldPassOnTheFailure_withoutAnotherAttempt(RuntimeException failure) {
        doThrow(failure).when(dao).upsertPreference(any(), any());

        assertThatThrownBy(() -> service.save(SETTINGS)).isSameAs(failure);

        verify(transactions).rollback(any());
    }
}
