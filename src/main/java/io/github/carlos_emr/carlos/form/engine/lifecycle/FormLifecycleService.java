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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpSession;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Connects the editors of a session with the services that do the work, and turns every failure into a refusal that the
 * clinician can read. The transactions are inside: an editor only moves on after its save is committed.
 */
@Service
public class FormLifecycleService implements FormLifecycle {
    private final Editors editors;
    private final RecordOpener opener;
    private final RecordLoader records;
    private final SaveService saves;
    private final DraftService drafts;
    private final InvocationService invocations;
    private final ReportService reports;
    private final MessageComposer messages;

    public FormLifecycleService(Editors editors, RecordOpener opener, RecordLoader records, SaveService saves, DraftService drafts,
                                InvocationService invocations, ReportService reports, MessageComposer messages) {
        this.editors = editors;
        this.opener = opener;
        this.records = records;
        this.saves = saves;
        this.drafts = drafts;
        this.invocations = invocations;
        this.reports = reports;
        this.messages = messages;
    }

    private interface Work<T> {
        T run() throws FormRefusal;
    }

    @Override
    public OpenedForm open(LoggedInInfo user, HttpSession session, OpenRequest request) throws FormRefusal {
        return readable(user, () -> {
            RecordOpener.Opened opened = opener.open(user, request);
            Opening opening = opened.opening();
            // A page that only reads needs an editor when it can ask for chart information.
            String token = opened.editable() || !opening.plan().behaviour().operations().isEmpty() ? editors.open(session, user, opening) : null;
            var facts = new HashMap<>(opening.facts());
            facts.keySet().retainAll(PlanIndex.of(opening.plan()).browserFacts());
            return new OpenedForm(opening.plan(), opening.entry(), opening.page(), opening.demographicNo(), opening.record(), opening.initial(),
                    opening.waiting(), outdated(opening), opening.unavailable(), opened.editable() ? token : null, opened.editable() ? null : token, facts,
                    opening.results(), opened.denied(), opening.parameters(), opened.links(), opened.changes(), opened.notices(), opened.draft(), opening.day(), opened.now(),
                    opening.zone(), opening.language());
        });
    }

    /** Those that are shown as they were stored. A result that could be calculated again now is shown as a suggestion. */
    private static List<OpenedForm.Outdated> outdated(Opening opening) {
        return opening.outdated().keySet().stream().filter(place -> !opening.waiting().containsKey(place.item()))
                .map(place -> new OpenedForm.Outdated(place.item(), place.row())).toList();
    }

    @Override
    public void requireSame(LoggedInInfo user, HttpSession session, String token, String formId, int demographicNo) throws FormRefusal {
        readable(user, () -> {
            if (!editors.isOpen(session, user, token)) return null;
            Opening opening = editors.find(session, user, token).opening();
            if (opening.plan().id().equals(formId) && opening.demographicNo() == demographicNo) return null;
            throw records.notFound(user);
        });
    }

    @Override
    public SaveOutcome save(LoggedInInfo user, HttpSession session, SaveRequest request) throws FormRefusal {
        return readable(user, () -> repeatable(user, session, request.token(), () -> saves.isKnown(user, request.receipt()), "refusal.alreadySaved",
                () -> editors.alone(session, user, request.token(), editor -> save(user, session, editor, request))));
    }

    /** Without its editor a repeated request cannot be answered as the first one was. But nobody may believe that it was lost, and do it again. */
    private <T> T repeatable(LoggedInInfo user, HttpSession session, String token, BooleanSupplier isKnown, String text, Work<T> work) throws FormRefusal {
        try {
            return work.run();
        } catch (FormRefusal refusal) {
            if (refusal.code() != Code.INVALID || editors.isOpen(session, user, token) || !isKnown.getAsBoolean()) throw refusal;
            throw new FormRefusal(Code.CONFLICT, messages.engine(RecordLoader.language(user), text));
        }
    }

    private SaveOutcome save(LoggedInInfo user, HttpSession session, Editor editor, SaveRequest request) throws FormRefusal {
        SaveService.Saved saved = certain(user, written -> saves.save(user, editor, request, written));
        String next = null;
        Map<String, String> links = Map.of();
        try {
            next = editors.advance(session, user, editor, saved.next().readOnly() ? null : saved.next());
            links = opener.links(user, saved.next());
        } catch (RuntimeException failure) {
            // The record is saved. Only this window cannot go on, or it has no links.
            MiscUtils.getLogger().warn("The editor cannot continue after a save: {}", failure.getClass().getName());
        }
        return new SaveOutcome(saved.next().plan(), saved.record(), next, saved.then(), saved.effects(), saved.notices(), saved.waiting(), rowKeys(editor.opening().plan(), saved.record()),
                saved.assigned(), saved.stored(), saved.untouched(), outdated(saved.next()), saved.results(), !saved.next().drafts().isEmpty(), links, saved.replayed());
    }

    private static Map<String, List<String>> rowKeys(FormPlan plan, StoredRecord record) {
        var keys = new LinkedHashMap<String, List<String>>();
        plan.groups().keySet().forEach(group -> keys.put(group, record.answers().rows().getOrDefault(group, List.of()).stream().map(Answers.Row::key).toList()));
        return keys;
    }

    private interface Transaction<T> {
        T run(AtomicBoolean written) throws FormRefusal;
    }

    @Override
    public void window(LoggedInInfo user, HttpSession session, String token, boolean open) throws FormRefusal {
        readable(user, () -> {
            editors.find(session, user, token);
            if (!open) editors.leave(session, token);
            return null;
        });
    }

    /**
     * The services join a transaction that is open. Nothing would be committed yet when the clinician is told that it is done, and
     * the caller could still take it back.
     */
    private static void requireOwnTransaction() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("A form request that writes needs its own transaction");
    }

    /** When the commit itself fails, nobody knows whether the database has carried it out. The browser then repeats the same receipt. */
    private <T> T certain(LoggedInInfo user, Transaction<T> transaction) throws FormRefusal {
        requireOwnTransaction();
        var written = new AtomicBoolean();
        try {
            return transaction.run(written);
        } catch (RuntimeException failure) {
            if (!written.get()) throw failure;
            MiscUtils.getLogger().error("The commit of a form request failed: {}", trace(failure));
            throw new FormRefusal(Code.UNCERTAIN, messages.engine(RecordLoader.language(user), "refusal.uncertain"));
        }
    }

    @Override
    public boolean draft(LoggedInInfo user, HttpSession session, String token, AnswerPatch patch) throws FormRefusal {
        return readable(user, () -> editors.alone(session, user, token, editor -> {
            Opening opening = editor.opening();
            records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "w");
            if (editor.superseded()) throw new FormRefusal(Code.STALE, messages.engine(opening.language(), "refusal.stale"));
            if (opening.readOnly() || !records.mayWrite(user, opening.demographicNo(), opening.plan(), opening.record())) throw records.denied(user);
            requireOwnTransaction();
            var own = drafts.keep(user, editor, patch);
            editors.update(session, token, now -> now.withDrafts(own));
            return !own.isEmpty();
        }));
    }

    @Override
    public Invoked invoke(LoggedInInfo user, HttpSession session, String token, String operation, Map<String, Object> arguments, String receipt)
            throws FormRefusal {
        return readable(user, () -> repeatable(user, session, token, () -> invocations.isKnown(user, receipt), "refusal.alreadyDone", () -> {
            Opening opening = editors.find(session, user, token).opening();
            Map<String, Object> sent = arguments == null ? Map.of() : arguments;
            Behaviour.OperationUse use = invocations.find(opening, operation, sent);
            if (invocations.isWrite(opening, use)) {
                UUID id = SaveService.receipt(receipt);
                if (id == null) throw new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
                return new Invoked(editors.alone(session, user, token, editor -> certain(user, written -> invocations.write(user, editor, use, sent, id, written))), false);
            }
            OperationRunner.Answered answered = invocations.read(user, opening, use, sent);
            boolean isRead = PlanIndex.of(opening.plan()).results().contains(use.name());
            Opening known = isRead ? editors.update(session, token, now -> learn(now, use.name(), answered)) : null;
            return new Invoked(answered.result(), known != null && known.isRenewed(use.name()));
        }));
    }

    /**
     * The calculations of a save use what the clinician saw last. A failed retry of the same question leaves the earlier rows;
     * those rows do not answer another question, so then there are none.
     */
    private static Opening learn(Opening now, String name, OperationRunner.Answered answered) {
        OperationResult result = answered.result();
        boolean isOk = result.state() == OperationResult.State.OK;
        if (!isOk && AnswerValues.same(now.asked().get(name), answered.input())) return now;
        var results = new HashMap<>(now.results());
        results.put(name, isOk ? result : new OperationResult(result.state(), List.of(), result.message(), result.incomplete()));
        var asked = new HashMap<>(now.asked());
        asked.put(name, answered.input());
        return now.with(results, asked);
    }

    @Override
    public byte[] report(LoggedInInfo user, HttpSession session, ReportCommand command) throws FormRefusal {
        return readable(user, () -> command.token() == null ? reports.saved(user, command)
                : reports.unsaved(user, editors.find(session, user, command.token()), command));
    }

    @Override
    public ExportedForm export(LoggedInInfo user, String formId, int demographicNo, int recordId, String source) throws FormRefusal {
        return readable(user, () -> {
            records.requireAccess(user, demographicNo, records.right(formId), "r");
            RecordLoader.Loaded loaded = records.asRecorded(user, demographicNo, formId, source, recordId);
            boolean amended = records.backend(loaded.plan()).amended(loaded.plan(), loaded.record());
            return new ExportedForm(loaded.plan(), loaded.record(), opener.zone(), amended);
        });
    }

    /** Neither the page nor the log gets the message of an unexpected failure, because it can quote an answer. */
    private <T> T readable(LoggedInInfo user, Work<T> work) throws FormRefusal {
        Editors.account(user);
        String language = RecordLoader.language(user);
        try {
            return work.run();
        } catch (StoreRefusal refusal) {
            // Its message names a table or a column, never an answer. Only an administrator can do something about those.
            MiscUtils.getLogger().warn("Form storage refused: {}, {}", refusal.code(), refusal.getMessage());
            throw switch (refusal.code()) {
                case NOT_STORABLE -> new FormRefusal(Code.CHECK, messages.engine(language, "refusal.check"));
                case READ_ONLY -> new FormRefusal(Code.DENIED, messages.engine(language, "refusal.readOnly"));
                case ALTERED -> new FormRefusal(Code.STALE, messages.engine(language, "refusal.stale"));
                case UNAVAILABLE -> new FormRefusal(Code.UNAVAILABLE, messages.engine(language, "refusal.storage"));
            };
        } catch (SecurityException denied) {
            throw denied;
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Form request failed: {}", trace(failure));
            throw new FormRefusal(Code.UNAVAILABLE, messages.engine(language, "refusal.failed"));
        }
    }

    /** Classes and the first engine line, without messages. */
    private static String trace(Throwable failure) {
        var text = new StringBuilder();
        for (Throwable each = failure; each != null && text.length() < 1000; each = each.getCause()) {
            text.append(each.getClass().getName());
            for (StackTraceElement line : each.getStackTrace()) {
                if (!line.getClassName().contains(".form.engine.")) continue;
                text.append(" at ").append(line);
                break;
            }
            text.append("; ");
        }
        return text.toString();
    }
}
