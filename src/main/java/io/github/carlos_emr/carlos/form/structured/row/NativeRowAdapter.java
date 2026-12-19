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

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ConcurrentModificationException;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Single-screen native tables with one patient owner and one immutable revision per save. */
public final class NativeRowAdapter implements NativeFormAdapter {
    @Override public String family() { return "native-row"; }
    @Override public boolean canFinishLegacyWindow() { return true; }
    @Override public Set<String> capabilities() {
        return Set.of("age-display", "browser-print", "choice-group", "clinic-prefill", "date-normalization",
                "date-picker", "date-shortcut",
                "demographic-prefill", "edition-layout", "exclusive-choice", "explicit-defaults", "helper-images",
                "historical-defaults", "provider-prefill", "provider-signature", "referral-lookup", "repeat-groups", "repeating-rows",
                "save-and-print", "shared-grid", "signature-text", "static-fields", "template-print", "visit-grid");
    }

    @Override public String legacyRoute(FrmRecord record) {
        for (var form : NativeRowForm.values()) if (form.legacy.isInstance(record)) return form.view();
        return null;
    }

    @Override public String legacyTable(String view) {
        var form = NativeRowForm.find(view);
        return form == null ? null : form.table;
    }

    @Override public boolean supports(String view, String formClass, String table) {
        var form = NativeRowForm.find(view);
        return form != null && form.table.equals(table) && form.formClass.equals(formClass);
    }

    @Override public void verify(Definition definition) throws IOException {
        NativeRowContract.verify(NativeRowForm.find(definition.view()), definition);
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view)
            throws IOException {
        if (!d.view().equals(view)) throw new IOException("Unexpected native screen");
        return transact(actor, d, patient, source, false, (_, snapshot) -> snapshot.opening());
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source,
                              String fingerprint, Map<String, String> posted) {
        return transact(actor, d, patient, source, true, (store, snapshot) -> {
            if (!snapshot.fingerprint().equals(fingerprint)) {
                throw new ConcurrentModificationException("Native history or chart changed");
            }
            if (snapshot.form() == NativeRowForm.LETTERHEAD && posted.containsKey(NativeRowReferral.KEY)) {
                NativeRowReferral.validateSelection(posted.get(NativeRowReferral.KEY), snapshot.referralAccess(),
                        NativeRowReferral::matches);
            }
            var candidate = snapshot.apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return store.append(patient, snapshot.latest(), candidate);
        });
    }

    /** A print-and-save command leaves the editor open on the exact revision just printed. */
    @Override public Opening resumeAutosave(LoggedInInfo actor, Definition d, int patient, int savedId) {
        if (savedId <= 0 || !supportsPrint(d.view(), "printall")) {
            throw new IllegalArgumentException("Print continuation unavailable");
        }
        return transact(actor, d, patient, savedId, false, (_, current) -> {
            if (current.source() != current.latest()) {
                throw new ConcurrentModificationException("Printed revision was superseded");
            }
            return current.opening();
        });
    }

    @Override public boolean supportsPrint(String view, String submit) {
        var form = NativeRowForm.find(view);
        return form != null && submit != null && submit.equals(NativeRowPdf.action(form));
    }

    @Override public byte[] preview(LoggedInInfo actor, Definition d, int patient, int source,
                                    String fingerprint, Map<String, String> posted) throws IOException {
        if (!supportsPrint(d.view(), "preview")) throw new IllegalArgumentException("Preview unavailable");
        var staged = transact(actor, d, patient, source, false, (_, snapshot) -> {
            if (!snapshot.fingerprint().equals(fingerprint)) {
                throw new ConcurrentModificationException("Native history or chart changed");
            }
            var candidate = snapshot.apply(d.bindings(), posted, actor.getLoggedInProviderNo());
            return new NativeRowSnapshot(snapshot.form(), patient, source, snapshot.latest(), candidate, snapshot.details());
        });
        return NativeRowPdf.render(staged);
    }

    @Override public byte[] savedReport(LoggedInInfo actor, Definition d, int patient, int savedId) throws IOException {
        if (savedId <= 0 || !supportsPrint(d.view(), "printall") && !supportsPrint(d.view(), "preview")) {
            throw new IllegalArgumentException("Committed report unavailable");
        }
        var snapshot = transact(actor, d, patient, savedId, false, (_, current) -> current);
        return NativeRowPdf.render(snapshot);
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(NativeRowStore store, NativeRowSnapshot snapshot) throws SQLException;
    }

    private <T> T transact(LoggedInInfo actor, Definition d, int patient, int source, boolean writing,
                           Operation<T> operation) {
        if (actor == null || patient <= 0 || source < 0 || !supports(d.view(), d.formClass(), d.table())
                || !family().equals(d.family())) throw new IllegalArgumentException("Invalid native identity");
        if (writing && (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly())) {
            throw new IllegalStateException("Native save transaction required");
        }
        var form = NativeRowForm.find(d.view());
        var template = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        return Objects.requireNonNull(template.execute(_ -> {
            var security = SpringUtils.getBean(SecurityInfoManager.class);
            String chart = Integer.toString(patient);
            PatientRecordAccess.require(security, actor, chart, "_form", "r");
            PatientRecordAccess.require(security, actor, chart, "_demographic", "r");
            if (writing) PatientRecordAccess.require(security, actor, chart, "_form", "w");
            var dataSource = SpringUtils.getBean(DataSource.class);
            var connection = DataSourceUtils.getConnection(dataSource);
            try {
                if (!DataSourceUtils.isConnectionTransactional(connection, dataSource)) {
                    throw new IllegalStateException("Detached native connection");
                }
                var store = new NativeRowStore(connection, form);
                store.verify();
                int latest = store.latest(patient, writing);
                boolean referralAccess = form == NativeRowForm.LETTERHEAD
                        && security.hasPrivilege(actor, "_billing", "r", null);
                var initial = source == 0 ? NativeRowPrefill.load(form, actor, patient, referralAccess) : null;
                var raw = initial == null ? store.read(patient, source, writing) : initial.values();
                var snapshot = new NativeRowSnapshot(form, patient, source, latest, raw,
                        NativeRowPrefill.details(form, raw), referralAccess, initial != null && initial.referralUnavailable());
                return operation.run(store, snapshot);
            } catch (SQLException failure) {
                // Driver diagnostics may contain the contents of a clinical row.
                throw new IllegalStateException("Native form storage failed (" + failure.getSQLState() + ")");
            } finally {
                DataSourceUtils.releaseConnection(connection, dataSource);
            }
        }));
    }
}
