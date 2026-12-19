/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Exercise the Spring boundary with a real transaction manager and a private database per test. */
@Tag("integration")
@Tag("form")
class NativeRowTransactionIntegrationTest {
    private static final NativeRowForm FORM = NativeRowForm.SELF_ASSESSMENT;
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final NativeRowAdapter adapter = new NativeRowAdapter();
    private final Definition form = new Definition(adapter.family(), FORM.view(), FORM.formClass, FORM.table,
            bindings(FORM), "a".repeat(64), "Assessment", "{}", Map.of(), null, List.of(FORM.view()));
    private Connection db;
    private DataSource source;
    private TransactionTemplate transaction;
    private MockedStatic<SpringUtils> spring;
    private int original;

    @BeforeEach
    void setup() throws SQLException {
        db = database();
        install(db, FORM);
        original = new NativeRowStore(db, FORM).append(22, 0, imported(FORM));
        db.commit();
        db.setAutoCommit(true);
        source = new SingleConnectionDataSource(db, true);
        var manager = new DataSourceTransactionManager(source);
        transaction = new TransactionTemplate(manager);
        spring = mockStatic(SpringUtils.class);
        spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
        spring.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(manager);
        spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(access);
        when(actor.getLoggedInProviderNo()).thenReturn("323");
        when(access.hasPrivilege(actor, "_form", "r", "22")).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "22")).thenReturn(true);
        when(access.hasPrivilege(actor, "_form", "w", "22")).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(true);
    }

    @AfterEach
    void close() throws SQLException {
        if (spring != null) spring.close();
        if (db != null) db.close();
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
        assertFalse(TransactionSynchronizationManager.hasResource(source));
    }

    private int latest() {
        return NativeRowTransaction.authorized(actor, 22, false,
                (connection, _) -> new NativeRowStore(connection, FORM).latest(22, false));
    }

    private int save(String fingerprint) {
        return adapter.save(actor, form, 22, original, fingerprint, Map.of("faculty", "Nouvelle école"));
    }

    @Test
    void chartRevisionCommitsWithItsCallerAndRejectsStaleResubmission() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        var saved = transaction.execute(_ -> save(opening.fingerprint()));
        assertNotNull(saved);
        assertTrue(saved > original);
        assertEquals(saved.intValue(), latest());
        NativeRowTransaction.authorized(actor, 22, false, (connection, _) -> {
            var store = new NativeRowStore(connection, FORM);
            assertEquals("Nouvelle école", store.read(22, saved, false).get("faculty"));
            assertEquals("323", store.read(22, saved, false).get("provider_no"));
            assertEquals("café", store.read(22, original, false).get("faculty"));
            return true;
        });
        assertThrows(ConcurrentModificationException.class,
                () -> transaction.execute(_ -> save(opening.fingerprint())));
        assertEquals(saved.intValue(), latest());
    }

    @Test
    void aLaterLedgerFailureRollsBackTheWholeSave() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        var error = assertThrows(IllegalStateException.class, () -> transaction.execute(_ -> {
            int saved = save(opening.fingerprint());
            assertTrue(saved > original);
            assertEquals(saved, latest());
            throw new IllegalStateException("No ledger receipt");
        }));
        assertEquals("No ledger receipt", error.getMessage());
        assertEquals(original, latest());
        assertEquals(opening.fingerprint(), adapter.open(actor, form, 22, original, form.view()).fingerprint());
    }

    @Test
    void translateDriverErrorWithoutReturningClinicalValues() {
        var error = assertThrows(IllegalStateException.class, () -> transaction.execute(_ ->
                NativeRowTransaction.authorized(actor, 22, true, (connection, security) -> {
                    assertSame(access, security);
                    assertFalse(connection.getAutoCommit());
                    new NativeRowStore(connection, FORM).append(22, original, imported(FORM));
                    throw new SQLException("Synthetic chart content", "23000");
                })));
        assertEquals("Native form storage failed (23000)", error.getMessage());
        assertNull(error.getCause());
        assertEquals(original, latest());
    }

    @Test
    void writesRequireAnExistingWritableTransactionAndBothChartPermissions() throws Exception {
        var opening = adapter.open(actor, form, 22, original, form.view());
        verify(access, never()).hasPrivilege(actor, "_form", "w", "22");
        var fingerprint = opening.fingerprint();
        assertThrows(IllegalStateException.class, () -> save(fingerprint));
        transaction.setReadOnly(true);
        assertThrows(IllegalStateException.class, () -> transaction.execute(_ -> save(fingerprint)));
        transaction.setReadOnly(false);
        when(access.hasPrivilege(actor, "_form", "w", "22")).thenReturn(false);
        assertThrows(SecurityException.class, () -> transaction.execute(_ -> save(fingerprint)));
        assertEquals(original, latest());
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(false);
        var view = form.view();
        assertThrows(SecurityException.class, () -> adapter.open(actor, form, 22, original, view));
        when(access.isAllowedAccessToPatientRecord(actor, 22)).thenReturn(true);
        when(access.hasPrivilege(actor, "_demographic", "r", "22")).thenReturn(false);
        assertThrows(SecurityException.class, () -> adapter.open(actor, form, 22, original, view));
    }
}
