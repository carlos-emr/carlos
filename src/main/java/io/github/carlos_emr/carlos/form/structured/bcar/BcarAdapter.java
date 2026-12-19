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
package io.github.carlos_emr.carlos.form.structured.bcar;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.ConcurrentModificationException;
import java.util.Map;

/** Six BC-AR screens share a header, global values on page zero and two versioned child collections. */
public final class BcarAdapter implements NativeFormAdapter {
    private static final String TABLE = "formBCAR2020";

    private static final String PREFIX = "formBCAR2020pg";
    private static final String ATTACHMENTS = "formBCAR2020Attachments";

    @Override public java.util.Set<String> capabilities() {
        return java.util.Set.of(
                "age-at-date", "attachments", "bmi", "bulk-choice",
                "chart-import", "copy-fields", "date-arithmetic", "date-normalization",
                "date-picker", "demographic-prefill", "dependent-fields", "exclusive-choice",
                "gestational-age", "measurement-read", "measurement-write", "multi-page",
                "multi-select", "numeric-precision", "parent-children", "print-selection",
                "repeating-rows", "shared-grid", "static-fields", "tab-navigation",
                "template-print", "unit-conversion", "unsaved-navigation", "visit-grid");
    }

    @Override public java.util.Set<String> childTables() {
        return java.util.Set.of("formBCAR2020Data", "formBCAR2020Text");
    }
    @Override public boolean needsDemographicWrite() { return true; }
    @Override public int screenCount() { return 6; }
    @Override public boolean canFinishLegacyWindow() { return true; }
    @Override public String legacyTable(String view) { return supports(view, "BCAR2020", TABLE) ? TABLE : null; }
    @Override public String family() { return "page-value-service"; }

    @Override public boolean supports(String view, String formClass, String table) {
        return "BCAR2020".equals(formClass) && TABLE.equals(table) && view != null
                && (ATTACHMENTS.equals(view) || view.matches("formBCAR2020pg[1-5]"));
    }

    private static int page(String view) {
        return ATTACHMENTS.equals(view) ? 6 : Integer.parseInt(view.substring(PREFIX.length()));
    }

    private BcarLayout layout(Definition d) throws IOException {
        if (!supports(d.view(), d.formClass(), d.table())) throw new IOException("Unknown BC-AR screen");
        var result = BcarLayout.read(d.bindings(), d.asset("assets/workflow.json"));
        // The tab index, native route and database page number must all identify the same screen.
        if (d.views().size() != result.workflow().labels().size()) throw new IOException("Missing BC-AR route");
        for (int index = 0; index < d.views().size(); index++) {
            var route = d.views().get(index);
            if (!supports(route, d.formClass(), d.table()) || page(route) != index + 1) {
                throw new IOException("Incorrect BC-AR page order");
            }
        }
        return result;
    }

    @Override public void verify(Definition d) throws IOException {
        layout(d);
    }

    /**
     * Projects the requested revision onto the exact view selected by the host.
     *
     * @param actor logged-in provider with access to the chart
     * @param d verified definition for the requested screen
     * @param patient chart identifier
     * @param source revision ID, or zero for a new form
     * @param view legacy route, which must equal {@link Definition#view()}
     * @return page values, workflow and the fingerprint required when saving this opening
     * @throws IllegalArgumentException if the requested view differs from the definition
     * @throws IOException if the screen definition cannot be loaded
     * @throws SecurityException if the actor lacks access or the revision belongs to another patient
     */
    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view)
            throws IOException {
        if (!d.view().equals(view)) throw new IllegalArgumentException("Wrong BC-AR screen");
        var layout = layout(d);
        var opening = new BcarRepository().read(actor, layout, patient, source, false).opening(layout, page(view));
        return ATTACHMENTS.equals(view) ? BcarImports.include(actor, patient, opening, layout.workflow()) : opening;
    }

    /**
     * Appends a revision under the host's patient lock, in the same writable transaction as its receipt.
     *
     * @param actor logged-in provider authorized to update this chart
     * @param d verified definition for the opened screen
     * @param patient chart identifier
     * @param source revision ID used at opening, or zero for a new form
     * @param fingerprint original {@link Opening#fingerprint()} for this patient, source and screen
     * @param posted changes to writable fields on this screen
     * @return ID of the newly appended revision
     * @throws IllegalStateException if there is no active writable host transaction or storage is unavailable
     * @throws ConcurrentModificationException if the current page snapshot no longer matches the opening
     *         fingerprint, including a new revision or a change to displayed chart demographics
     * @throws IllegalArgumentException if a submitted field or value is invalid
     * @throws SecurityException if the actor lacks write access or the revision belongs to another patient
     */
    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                              Map<String, String> posted) {
        // The host acquires the patient lock and writes its receipt in this same transaction.
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("BC-AR requires the native save transaction");
        }
        try {
            var layout = layout(d);
            int page = page(d.view());
            var repository = new BcarRepository();
            var snapshot = repository.read(actor, layout, patient, source, true);
            if (!snapshot.fingerprint(page).equals(fingerprint)) {
                throw new ConcurrentModificationException("BC-AR version or demographics changed");
            }
            String provider = actor.getLoggedInProviderNo();
            return repository.append(patient, provider, snapshot.apply(layout, page, posted, provider));
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read BC-AR configuration", ex);
        }
    }
}
