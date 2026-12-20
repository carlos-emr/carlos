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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.io.IOException;
import java.util.Map;
import java.util.Set;

/**
 * Storage boundary for verified packages. Callers establish clinic, patient and operation
 * authorization. Adapters recheck access and ownership for each clinical read or write.
 */
public interface NativeFormAdapter {
    /** Only a missing or incompatible installation, never a submitted value or a clinical record. */
    final class StorageUnavailable extends IllegalStateException {
        @java.io.Serial
        private static final long serialVersionUID = 1L;

        public StorageUnavailable() {
            super("Native form installation does not match the storage contract");
        }
    }

    /** A whole edit second must identify the same instant in the database and the XML archive. */
    final class ArchiveTimeMismatch extends IllegalStateException {
        @java.io.Serial
        private static final long serialVersionUID = 1L;

        public ArchiveTimeMismatch() {
            super("The database cannot represent the native form archive time unambiguously");
        }
    }

    /** Consistent chart values and display context. The fingerprint remains in the server-side editor. */
    record Opening(String created, String studyId, String fingerprint, LegacyFormValues values,
                   Set<String> extensionKeys, Map<String, Object> context, Map<String, String> issues,
                   boolean readOnly) {
        public Opening {
            extensionKeys = Set.copyOf(extensionKeys);
            context = Map.copyOf(context);
            issues = Map.copyOf(issues);
        }
        @Override public String toString() { return "Opening[redacted]"; }
    }

    /**
     * Optional editor capability. The host requests a proposal only after authorizing a writable,
     * existing revision. On manual acceptance the adapter must rederive the proposal inside the
     * append transaction. Only a comparison token may come back through the dedicated header.
     */
    interface ChartRefresh {
        String VERSION = "nativeChartRefresh";

        /** @return an empty map when there is no applicable update */
        Map<String, Object> chartRefresh(LoggedInInfo actor, Definition definition, int patient,
                                         int source, Opening opening);
    }

    /** Approved request and draft keys for defaults on a new, authorized screen only. */
    record Launch(String parameter, String sessionPrefix, String readOnlyParameter) {}

    /** No request can select a data source or session attribute. Only trusted adapters may opt in. */
    default Launch launch(String view) { return null; }

    /** Interpret the permitted clinical answers on a detached draft without changing the session. */
    default Opening initialize(Definition definition, Opening base, String preset,
                               boolean handoff, java.util.Properties draft) {
        throw new IllegalArgumentException("Unexpected native launch");
    }

    /** @return trusted storage family identifier used by the host catalogue */
    String family();
    /** Platform operations this adapter can provide to declarative packages. */
    Set<String> capabilities();
    /** @return whether the complete route, form class and table combination is registered */
    boolean supports(String view, String formClass, String table);
    /**
     * Validate package compatibility before opening a chart.
     * @throws IOException for unsupported mappings
     */
    void verify(Definition definition) throws IOException;
    /**
     * Verify a history layout selected from a previously verified package by its exact recorded release.
     * @param definition selected historical layout and the containing package's assets
     * @throws IOException for incompatible historical mappings
     */
    default void verifyHistorical(Definition definition) throws IOException { verify(definition); }
    /**
     * @param actor authenticated clinician
     * @param definition verified definition selected for the source revision
     * @param patient authorized chart number
     * @param source zero for a new form or a positive saved revision ID
     * @param view selected native route, including the page for routed forms
     * @return scoped opening for display and subsequent revision checks
     * @throws IOException if the definition or required context cannot be loaded
     */
    Opening open(LoggedInInfo actor, Definition definition, int patient, int source, String view) throws IOException;
    /**
     * Append within the caller's authorized writable transaction shared with the ledger.
     * Reject stale state before writing so a receipt and its revision commit together.
     * @param actor authenticated clinician
     * @param definition pinned definition used to open the editor
     * @param patient authorized chart number
     * @param source zero for initial values or the original positive revision ID
     * @param fingerprint server-held opening fingerprint to compare with the locked source
     * @param posted scoped submitted values, still subject to adapter validation
     * @return the new native parent record ID
     */
    int save(LoggedInInfo actor, Definition definition, int patient, int source, String fingerprint,
             Map<String, String> posted);
    /** Whether this route accepts the requested report action on a verified editor POST. */
    default boolean supportsPrint(String view, String submit) { return false; }

    /** Render an unsaved patch against its authorized, unchanged source without appending a row. */
    default byte[] preview(LoggedInInfo actor, Definition definition, int patient, int source,
                           String fingerprint, Map<String, String> posted) throws IOException {
        throw new UnsupportedOperationException("Native preview unavailable");
    }

    /** The approved selection codes for a report requiring a specific clinical graph or section. */
    default Set<String> reportSelections(String view) { return Set.of(); }

    /** Preview one selected report without appending a version or consuming the editing session. */
    default byte[] previewSelected(LoggedInInfo actor, Definition definition, int patient, int source,
                                   String fingerprint, Map<String, String> posted, String selection) throws IOException {
        throw new UnsupportedOperationException("Report selection unavailable");
    }

    /** Reauthorize and render one selected historical report. */
    default byte[] savedSelection(LoggedInInfo actor, Definition definition, int patient, int source,
                                  String selection) throws IOException {
        throw new UnsupportedOperationException("Historical report selection unavailable");
    }

    /** Reauthorize and render precisely the revision identified by the committed receipt. */
    default byte[] savedReport(LoggedInInfo actor, Definition definition, int patient, int savedId)
            throws IOException {
        throw new UnsupportedOperationException("Native report unavailable");
    }

    /** Render the selected page or the complete guide. Multi-page reports require an explicit capability. */
    default byte[] savedReport(LoggedInInfo actor, Definition definition, int patient, int savedId, boolean all)
            throws IOException {
        if (all) throw new UnsupportedOperationException("Complete report unavailable");
        return savedReport(actor, definition, patient, savedId);
    }

    /** @return whether this adapter supports conditional completion rules */
    default boolean supportsCompletionRules() { return false; }
    /** Additional transactional child tables. Identifiers are compiled into the storage service. */
    default Set<String> childTables() { return Set.of(); }

    /** Older formname handlers have no editor token. Each family defines its safe transition. */
    default String legacyRoute(FrmRecord record) { return null; }
    /** Pre-installation editor identity matched by the original single-record handler. */
    default String legacyEditorRoute(String view) { return view; }
    /** Apply any family-specific exclusion to a legacy view or submission, including before installation. */
    default void authorizeLegacy(LoggedInInfo actor, String view) {}
    /** @return whether an authorized pre-installation editor may finish through the old handler */
    default boolean canFinishLegacyWindow() { return false; }
    /** @return legacy report commands that may run without appending a revision */
    default Set<String> legacyReports() { return Set.of(); }

    /** @return number of separately routed views, which may differ from the number of panels */
    default int screenCount() { return 1; }

    /** Families sharing one adapter may bind different numbers of screens for each approved route. */
    default int screenCount(String view) { return screenCount(); }

    /** Whether separately routed screens are adjacent pages rather than alternative views. */
    default boolean hasPageLinks() { return screenCount() > 1; }

    /** Bind a compiled route group to its verified definition, without reading a patient. */
    default Definition bindViews(Definition definition) throws IOException { return definition; }

    /** Choose an approved page after resolving the selected revision and its historical package. */
    default String initialView(LoggedInInfo actor, Definition definition, int patient, int source) {
        return definition.view();
    }
    /** @return whether the adapter consumes a patch with untouched keys omitted */
    default boolean sparse() { return true; }
    /**
     * Reauthorize and reopen exactly the committed revision. Refuse continuation if the
     * revision is missing, belongs to another chart, has been superseded or cannot be edited.
     * @param actor authenticated clinician
     * @param d pinned definition
     * @param patient authorized chart number
     * @param saved committed positive record ID
     * @return a fresh opening with the current fingerprint
     * @throws IOException if the required context cannot be loaded
     * @throws UnsupportedOperationException for adapters without autosave
     */
    default Opening resumeAutosave(LoggedInInfo actor, Definition d, int patient, int saved) throws IOException {
        throw new UnsupportedOperationException("Autosave unavailable");
    }
    /** @return whether a form write additionally requires demographic write permission */
    default boolean needsDemographicWrite() { return false; }
    /** @return whether the host may attempt automatic saves and continuation */
    default boolean autosave() { return false; }
    /** @return registered parent table for this view, or null for an unrelated route */
    String legacyTable(String view);
    /** @return whether this adapter owns the legacy view */
    default boolean legacyView(String view) { return legacyTable(view) != null; }
}
