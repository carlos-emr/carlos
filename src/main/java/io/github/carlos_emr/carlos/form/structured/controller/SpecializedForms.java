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
package io.github.carlos_emr.carlos.form.structured.controller;

import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.specialized.SpecializedFormAdapter;
import io.github.carlos_emr.carlos.form.structured.viewmodel.NativeFormPage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.IntSupplier;

/** Shared release binding for existing Struts workflows that own their clinical requests and writes. */
public final class SpecializedForms {
    public static final String VIEW = "/WEB-INF/jsp/form/structured/specialized.jsp";
    private static final String HISTORY = "specialized-read";
    private static final String EDIT = "specialized-edit";

    private SpecializedForms() {}

    /**
     * Call only after the original controller has authorized the operation and resolved the chart.
     * An empty result permits an uninstalled legacy handler. A request carrying an installed editor
     * can never downgrade to that handler or change the actor, record, route or release.
     */
    public static Optional<Binding> select(HttpServletRequest request, LoggedInInfo actor, String view,
                                           int patient, int source, String operation) throws IOException {
        return select(request, actor, view, patient, source, operation, "");
    }

    /** An optional server-derived state key binds a page or workflow version to the POST. */
    public static Optional<Binding> select(HttpServletRequest request, LoggedInInfo actor, String view,
                                           int patient, int source, String operation, String scope) throws IOException {
        validate(scope);
        if (patient <= 0 || source < 0 || operation == null || operation.isBlank()
                || !NativeFormRegistry.supportsLegacy(view)) {
            throw new IllegalArgumentException("Invalid specialized form request");
        }
        var tokens = request.getParameterValues("structuredEditor");
        var selected = NativeFormRegistry.resolve(view, patient, source);
        if (selected.isEmpty()) {
            if (tokens != null) throw new RehabSubmission.Stale();
            return Optional.empty();
        }
        authorizeChart(actor, patient);
        var editors = NativeEditors.forSession(request.getSession(false));
        var ledger = SpringUtils.getBean(NativeFormLedger.class);
        var d = selected.get();
        if (!(d.adapter() instanceof SpecializedFormAdapter adapter)) {
            throw new IOException("Wrong controller for form");
        }
        if (source > 0) {
            d = NativeFormRegistry.historical(d, ledger.provenance(actor, d.table(), patient, source));
        }
        boolean opening = "open".equals(operation);
        String editor = editorToken(request, operation, adapter, tokens, opening);
        var target = new Target(d, patient, source);
        boolean history = !opening && historyEditor(editors, actor, target, operation, editor, scope);
        return Optional.of(new Binding(editors, ledger, actor, target, operation, editor, history));
    }

    private record Target(Definition definition, int patient, int source) {
        @Override public String toString() { return "Target[redacted]"; }
    }

    private static void authorizeChart(LoggedInInfo actor, int patient) {
        var account = actor == null ? null : actor.getLoggedInSecurity();
        if (account == null || account.getSecurityNo() == null || account.getSecurityNo() <= 0
                || actor.getLoggedInProviderNo() == null || actor.getLoggedInProviderNo().isBlank()) {
            throw new SecurityException("Authenticated clinician required");
        }
        var security = SpringUtils.getBean(SecurityInfoManager.class);
        String chart = Integer.toString(patient);
        PatientRecordAccess.require(security, actor, chart, "_demographic", "r");
        PatientRecordAccess.require(security, actor, chart, "_form", "r");
    }

    private static String editorToken(HttpServletRequest request, String operation, SpecializedFormAdapter adapter,
                                      String[] tokens, boolean opening) {
        if (opening && tokens != null || !opening && (!"POST".equals(request.getMethod())
                || !adapter.operations().contains(operation) || tokens == null || tokens.length != 1)) {
            throw new RehabSubmission.Stale();
        }
        return opening ? "" : tokens[0];
    }

    private static boolean historyEditor(NativeEditors editors, LoggedInInfo actor, Target target, String operation,
                                         String editor, String scope) {
        var ticket = editors.pending(editor, actor, target.patient(), target.source());
        if (ticket == null || !ticket.key().equals(target.definition().key())) throw new RehabSubmission.Stale();
        boolean history = (HISTORY + "/" + scope).equals(ticket.fingerprint());
        if (!history && !(EDIT + "/" + scope).equals(ticket.fingerprint())) throw new RehabSubmission.Stale();
        if (history && !readOnlyAction(target.definition(), operation)) {
            throw new SecurityException("Unsupported specialized form operation");
        }
        return history;
    }

    private static void validate(String scope) {
        if (scope == null || !scope.matches("[A-Za-z0-9._:/-]{0,128}")) {
            throw new IllegalArgumentException("Invalid editor scope");
        }
    }

    private static boolean readOnlyAction(Definition d, String operation) {
        return d.asset("assets/workflow.json").at("/controller/readOnly").valueStream()
                .anyMatch(key -> operation.equals(key.textValue()));
    }

    /** Request scoped. The HTTP session retains a bounded editor ticket and no form answers. */
    public static final class Binding {
        private final NativeEditors editors;
        private final NativeFormLedger ledger;
        private final LoggedInInfo actor;
        private final Definition definition;
        private final int patient;
        private final int source;
        private final String operation;
        private final String editor;
        private final boolean history;

        private Binding(NativeEditors editors, NativeFormLedger ledger, LoggedInInfo actor, Target target,
                        String operation, String editor, boolean history) {
            this.editors = editors;
            this.ledger = ledger;
            this.actor = actor;
            this.definition = target.definition();
            this.patient = target.patient();
            this.source = target.source();
            this.operation = operation;
            this.editor = editor;
            this.history = history;
        }

        public Definition definition() { return definition; }
        public int patient() { return patient; }
        public int source() { return source; }
        public String editor() { return editor; }
        public boolean readOnly() { return history; }

        /** Historical reports may need a ticket to print. It can never authorize a save. */
        public NativeFormPage project(Opening opening, Locale locale) throws IOException {
            return project(opening, locale, definition.view());
        }

        /** Explicit trusted controller mapping relative to the CARLOS application context. */
        public NativeFormPage project(Opening opening, Locale locale, String postPath) throws IOException {
            return project(opening, locale, postPath, "");
        }

        /** Bind this editor to the caller's non-clinical state key, never to patient answers. */
        public NativeFormPage project(Opening opening, Locale locale, String postPath, String scope) throws IOException {
            validate(scope);
            // Segments cannot consume a slash or the action suffix. Match each one just once.
            if (postPath == null || !postPath.matches("[A-Za-z0-9_-]++(?:/[A-Za-z0-9_-]++)*+(?:[.]do)?")) {
                throw new IllegalArgumentException("Invalid form destination");
            }
            boolean readOnly = history || opening.readOnly();
            var token = editors.issue(actor, definition, patient, source, (readOnly ? HISTORY : EDIT) + "/" + scope);
            var workflow = definition.asset("assets/workflow.json");
            var links = Map.<String, Object>of("controller", workflow.path("controller"),
                    "component", definition.family(), "patient", patient, "source", source);
            var page = new NativeFormPageAssembler().assemble(definition, opening, patient, source,
                    readOnly ? "" : token, locale, links);
            return new NativeFormPage(page.title(), page.language(), page.formClass(), postPath, patient,
                    source, page.created(), page.studyId(), token, page.scriptData());
        }

        /**
         * Append the clinical snapshot in the existing controller's writable transaction. The receipt
         * must cover all submitted values, including ordered repeated fields or their canonical digest.
         * Recheck the clinical privileges and baseline inside the callback before the first write.
         */
        public int save(Map<String, String> receipt, IntSupplier append) {
            if (history || editor.isEmpty() || receipt.isEmpty()) throw new SecurityException("No active editor");
            if (!TransactionSynchronizationManager.isActualTransactionActive()
                    || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
                throw new IllegalStateException("Specialized form save requires a writable transaction");
            }
            var posted = new HashMap<>(receipt);
            if (posted.putIfAbsent("nativeOperation", operation) != null) {
                throw new IllegalArgumentException("Reserved operation key");
            }
            var command = new NativeFormLedger.Command(UUID.fromString(editor), definition.table(), patient, source,
                    definition.release(), posted);
            return ledger.save(actor, command, definition.adapter().childTables(), append);
        }

        @Override public String toString() { return "SpecializedFormBinding[redacted]"; }
    }
}
