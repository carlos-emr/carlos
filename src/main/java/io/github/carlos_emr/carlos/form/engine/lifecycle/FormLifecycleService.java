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
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpSession;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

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
            String token = opened.editable() ? editors.open(session, user, opening) : null;
            var facts = new HashMap<>(opening.facts());
            facts.keySet().retainAll(PlanIndex.of(opening.plan()).browserFacts());
            return new OpenedForm(opening.plan(), opening.entry(), opening.page(), opening.demographicNo(), opening.record(), opening.initial(), token, facts,
                    opening.results(), opening.parameters(), opened.links(), opened.changes(), opened.notices(), opened.draft(), opening.day(), opening.zone(),
                    opening.language());
        });
    }

    @Override
    public SaveOutcome save(LoggedInInfo user, HttpSession session, SaveRequest request) throws FormRefusal {
        return readable(user, () -> editors.alone(session, user, request.token(), editor -> {
            SaveService.Saved saved = saves.save(user, editor, request);
            String next = editors.advance(session, user, editor, saved.next());
            return new SaveOutcome(saved.record(), next, saved.then(), saved.effects(), saved.notices(), saved.replayed());
        }));
    }

    @Override
    public void draft(LoggedInInfo user, HttpSession session, String token, AnswerPatch patch) throws FormRefusal {
        readable(user, () -> editors.alone(session, user, token, editor -> {
            records.requireAccess(user, editor.opening().demographicNo(), "w");
            drafts.keep(user, editor, patch);
            return null;
        }));
    }

    @Override
    public OperationResult invoke(LoggedInInfo user, HttpSession session, String token, String operation, Map<String, Object> arguments, String receipt)
            throws FormRefusal {
        return readable(user, () -> {
            Opening opening = editors.find(session, user, token).opening();
            Behaviour.OperationUse use = invocations.find(opening, operation);
            Map<String, Object> sent = arguments == null ? Map.of() : arguments;
            if (invocations.isWrite(opening, use)) {
                UUID id = SaveService.receipt(receipt);
                if (id == null) throw new FormRefusal(Code.INVALID, messages.engine(opening.language(), "refusal.invalid"));
                return editors.alone(session, user, token, editor -> invocations.write(user, editor, use, sent, id));
            }
            OperationResult result = invocations.read(user, opening, use, sent);
            // The calculations of a save use the rows that the clinician saw last. A failed retry leaves the earlier ones.
            if (result.state() == OperationResult.State.OK && PlanIndex.of(opening.plan()).results().contains(use.name())) {
                editors.update(session, token, now -> learn(now, use.name(), result));
            }
            return result;
        });
    }

    /**
     * The first result after a refusal or failure fills a new record, but does not by itself change what was recorded
     * earlier: a saved result is only calculated again when one of its answers changes.
     */
    private static Opening learn(Opening now, String name, OperationResult result) {
        var results = new HashMap<>(now.results());
        OperationResult earlier = results.put(name, result);
        var renewed = new HashSet<>(now.renewed());
        if (now.record() == null || earlier == null || earlier.state() == OperationResult.State.OK) renewed.add(name);
        return now.with(results, renewed);
    }

    @Override
    public byte[] report(LoggedInInfo user, HttpSession session, ReportCommand command) throws FormRefusal {
        return readable(user, () -> command.token() == null ? reports.saved(user, command)
                : reports.unsaved(user, editors.find(session, user, command.token()), command));
    }

    /** Neither the page nor the log gets the message of an unexpected failure, because it can quote an answer. */
    private <T> T readable(LoggedInInfo user, Work<T> work) throws FormRefusal {
        Editors.account(user);
        String language = RecordLoader.language(user);
        try {
            return work.run();
        } catch (StoreRefusal refusal) {
            MiscUtils.getLogger().warn("Form storage refused: {}", refusal.code());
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
