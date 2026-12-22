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

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore.Delivery;
import io.github.carlos_emr.carlos.form.engine.store.DraftStore;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Difference;
import io.github.carlos_emr.carlos.form.engine.store.FormLedger;
import io.github.carlos_emr.carlos.form.engine.store.FormLedger.Receipt;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.Revision;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves one revision. The record, its clinical effects and the receipt are written in one transaction: a refusal or a
 * failure at any point leaves nothing behind. Everything that the browser decided is decided again here, on the record
 * that is locked.
 */
@Service
public class SaveService {
    private static final String REVISION = "revision";
    /** Entry that names the checks and missing results that the clinician accepted with a save. No effect id contains a colon. */
    static final String CONFIRMED = "form:confirmed";
    private static final String ENCOUNTER = "encounter.append@1";
    private final RecordLoader records;
    private final EditResolver edits;
    private final PlanEvaluator evaluator;
    private final OperationRunner operations;
    private final FormLedger ledger;
    private final DraftStore drafts;
    private final DeliveryStore deliveries;
    private final MessageComposer messages;
    private final Clock clock;

    @Autowired
    public SaveService(RecordLoader records, EditResolver edits, PlanEvaluator evaluator, OperationRunner operations,
                       FormLedger ledger, DraftStore drafts, DeliveryStore deliveries, MessageComposer messages) {
        this(records, edits, evaluator, operations, ledger, drafts, deliveries, messages, Clock.systemDefaultZone());
    }

    SaveService(RecordLoader records, EditResolver edits, PlanEvaluator evaluator, OperationRunner operations,
                FormLedger ledger, DraftStore drafts, DeliveryStore deliveries, MessageComposer messages, Clock clock) {
        this.records = records;
        this.edits = edits;
        this.evaluator = evaluator;
        this.operations = operations;
        this.ledger = ledger;
        this.drafts = drafts;
        this.deliveries = deliveries;
        this.messages = messages;
        this.clock = clock;
    }

    /** @param next what the next editor starts from, null when the record cannot be edited any more */
    record Saved(StoredRecord record, Opening next, String then, List<EffectState> effects, List<Notice> notices, boolean replayed) { }

    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Saved save(LoggedInInfo user, Editor editor, SaveRequest request) throws FormRefusal {
        Opening opening = editor.opening();
        FormPlan plan = opening.plan();
        Behaviour.Submission submission = plan.behaviour().submissions().get(request.submission());
        UUID receipt = receipt(request.receipt());
        if (submission == null || receipt == null) throw refusal(opening, Code.INVALID, "refusal.invalid");
        String command = CommandDigest.of(opening, request);

        ledger.lockPatient(opening.demographicNo());
        // The rights can have changed since the form was opened.
        records.requireAccess(user, opening.demographicNo(), "w");
        if (!records.mayWrite(user, opening.demographicNo(), plan, opening.record())) throw refusal(opening, Code.DENIED, "refusal.denied");
        var known = ledger.receipt(receipt);
        if (known.isPresent()) return replay(editor, known.get(), command, submission, request);
        if (editor.superseded()) throw refusal(opening, Code.STALE, "refusal.stale");
        records.requireUsable(plan, user, opening.language());
        StoredRecord base = lock(user, opening);
        return append(user, editor, request, submission, receipt, command, base);
    }

    /** The answer to a request that was committed before. Nothing is written and no effect runs again. */
    private Saved replay(Editor editor, Receipt receipt, String command, Behaviour.Submission submission, SaveRequest request) throws FormRefusal {
        Opening opening = editor.opening();
        if (receipt.securityNo() != editor.securityNo() || !receipt.providerNo().equals(editor.providerNo())
                || receipt.demographicNo() != opening.demographicNo()) {
            throw new SecurityException("missing required sec object (_form)");
        }
        if (!receipt.command().equals(command)) throw refusal(opening, Code.CONFLICT, "refusal.conflict");
        StoredRecord record = records.backend(opening.plan()).read(opening.plan(), opening.demographicNo(), receipt.result())
                .orElseThrow(() -> refusal(opening, Code.UNAVAILABLE, "refusal.storage"));
        // The same edits leave the same prefilled answers for a later save.
        Evaluation work = edits.resolve(opening, request.patch(), request.refreshItems(), request.submission(), request.page()).work();
        return new Saved(record, next(opening, submission, record, request, stillWaiting(opening, work, request.page()), work), submission.then(),
                List.of(), List.of(), true);
    }

    /** The record that the clinician edited must be unchanged and still be the one that a reader would find first. */
    private StoredRecord lock(LoggedInInfo user, Opening opening) throws FormRefusal {
        FormPlan plan = opening.plan();
        FormBackend backend = records.backend(plan);
        StoredRecord base = null;
        if (opening.record() != null) {
            base = backend.lock(plan, opening.demographicNo(), opening.record().ref()).orElseThrow(() -> refusal(opening, Code.STALE, "refusal.stale"));
            if (!base.fingerprint().equals(opening.record().fingerprint())) throw refusal(opening, Code.STALE, "refusal.stale");
            if (base.readOnly()) throw refusal(opening, Code.DENIED, "refusal.readOnly");
            if (!records.mayWrite(user, opening.demographicNo(), plan, base)) throw refusal(opening, Code.DENIED, "refusal.denied");
        }
        if (!Objects.equals(records.newest(plan, opening.demographicNo(), base), opening.newest())) throw refusal(opening, Code.STALE, "refusal.stale");
        return base;
    }

    private Saved append(LoggedInInfo user, Editor editor, SaveRequest request, Behaviour.Submission submission, UUID receipt, String command,
                         StoredRecord base) throws FormRefusal {
        Opening opening = editor.opening();
        FormPlan plan = opening.plan();
        EditResolver.Resolved resolved = edits.resolve(opening, request.patch(), request.refreshItems(), request.submission(), request.page());
        Evaluation work = resolved.work();
        if (request.timed()) {
            if (submission.complete() || !REVISION.equals(plan.behaviour().lifecycle().autosave())) throw refusal(opening, Code.INVALID, "refusal.timed");
            if (!resolved.edited()) throw refusal(opening, Code.INVALID, "refusal.unchanged");
        }
        Map<String, String> waiting = stillWaiting(opening, work, request.page());
        Set<String> held = held(work, waiting);
        Answers answers = EditResolver.stored(work, opening.stored(), held);
        // Requirements and checks judge what is stored, not a prefilled answer that the clinician has not confirmed yet.
        var stored = new Evaluation(new FormContext(work.opened().known(), new AnswerState(EditResolver.without(opening.shown(), opening.stored(), held))),
                new FormContext(work.current().known(), new AnswerState(answers)), work.submitted(), opening.renewed());

        var issues = new ArrayList<>(resolved.issues());
        issues.addAll(evaluator.verifyValues(work, opening.stored(), answers));
        List<Issue> unresolved = evaluator.unresolved(work);
        var notices = new ArrayList<Notice>();
        Set<String> confirmed = Set.of();
        if (request.timed()) {
            issues.addAll(unresolved);
            if (!issues.isEmpty()) throw refused(opening, issues, false);
        } else {
            Set<String> stages = submission.complete() ? Set.of("save", "complete") : Set.of("save");
            issues.addAll(evaluator.verifyRequired(stored, stages));
            PlanEvaluator.Findings findings = evaluator.check(stored, stages);
            issues.addAll(findings.errors());
            if (!issues.isEmpty()) throw refused(opening, issues, false);
            var questions = new ArrayList<>(findings.questions());
            questions.addAll(unresolved);
            confirmed = confirm(opening, questions, request.acceptedChecks());
            findings.warnings().forEach(text -> notices.add(new Notice("warning", text)));
        }

        var revision = new Revision(opening.demographicNo(), base, answers, request.patch(), columns(plan, base, stored.current()), editor.providerNo(),
                editor.securityNo(), opening.appointmentNo(), LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS), submission.name(),
                submission.complete(), opening.language());
        StoredRecord saved;
        try {
            saved = records.backend(plan).append(plan, revision);
        } catch (StoreRefusal refusal) {
            if (refusal.code() != StoreRefusal.Code.NOT_STORABLE) throw refusal;
            throw refused(opening, evaluator.notStorable(stored, refusal.items()), false);
        }
        verify(plan, revision, saved);
        List<EffectState> effects = request.timed() ? List.of()
                : effects(submission, stored, opening.call(user, saved.ref(), receipt.toString()), receipt);
        RecordRef previous = base == null ? null : base.ref();
        ledger.write(new Receipt(receipt, editor.securityNo(), editor.providerNo(), opening.demographicNo(), saved.ref(), base == null ? 0 : base.ref().id(),
                plan.id(), plan.edition(), plan.manifest(), command));
        if (!confirmed.isEmpty()) {
            deliveries.write(new Delivery(receipt, CONFIRMED, CONFIRMED, opening.demographicNo(), editor.securityNo(), editor.providerNo(), saved.ref(),
                    DeliveryStore.State.ACKNOWLEDGED, command, null, InvocationService.text(confirmed.stream().map(id -> Map.<String, Object>of("check", id)).toList())));
        }
        drafts.discard(editor.securityNo(), opening.demographicNo(), plan.id(), previous);
        if (opening.draft() != null) drafts.discard(editor.securityNo(), opening.demographicNo(), plan.id(), opening.draft().base());

        return new Saved(saved, next(opening, submission, saved, request, waiting, work), submission.then(), effects, List.copyOf(notices), false);
    }

    /** Everything that is shown and not part of this save. */
    private Set<String> held(Evaluation work, Map<String, String> waiting) {
        var held = new HashSet<>(waiting.keySet());
        held.addAll(evaluator.waitingResults(work, waiting.keySet()));
        return held;
    }

    /** Prefilled answers that this save does not include. */
    private static Map<String, String> stillWaiting(Opening opening, Evaluation work, String page) {
        var waiting = new HashMap<>(opening.waiting());
        waiting.entrySet().removeIf(entry -> work.isChanged(entry.getKey()) || work.submitted().containsKey(AnswerState.Place.of(entry.getKey()))
                || !entry.getValue().isEmpty() && (page == null || entry.getValue().equals(page)));
        return waiting;
    }

    private Opening next(Opening opening, Behaviour.Submission submission, StoredRecord saved, SaveRequest request, Map<String, String> waiting,
                         Evaluation work) {
        if (saved.readOnly() || submission.readOnlyAfter() || opening.plan().behaviour().lifecycle().readOnlyAfterSave()) return null;
        var initial = new LinkedHashMap<>(opening.initial());
        initial.keySet().retainAll(held(work, waiting));
        var offered = new LinkedHashMap<>(opening.refresh());
        request.refreshItems().forEach(offered::remove);
        return opening.after(saved, request.page(), initial, waiting, offered);
    }

    /**
     * Accepted questions are compared with those that fail now: an acceptance of something else means that the browser is out
     * of date.
     *
     * @return what the clinician was asked and has confirmed
     */
    private Set<String> confirm(Opening opening, List<Issue> questions, Collection<String> accepted) throws FormRefusal {
        List<Issue> open = questions.stream().filter(question -> !accepted.contains(question.check())).toList();
        if (!open.isEmpty()) throw refused(opening, open, true);
        var asked = new LinkedHashSet<String>();
        questions.forEach(question -> asked.add(question.check()));
        if (accepted.stream().anyMatch(id -> !asked.contains(id) && !id.startsWith(PlanEvaluator.CALCULATION))) {
            throw refusal(opening, Code.CHECK, "refusal.staleConfirm");
        }
        return asked;
    }

    private static Map<String, String> columns(FormPlan plan, StoredRecord base, EvaluationContext context) {
        var values = new LinkedHashMap<String, String>();
        plan.storage().columns().forEach((name, column) -> {
            if (base == null || column.perRevision()) values.put(name, column.value() == null ? null : Values.text(column.value().evaluate(context)));
        });
        return values;
    }

    /** Writes to other parts of the chart, in the order of the package. Any refusal undoes the save as well. */
    private List<EffectState> effects(Behaviour.Submission submission, Evaluation work, OperationContext call, UUID receipt) throws FormRefusal {
        FormPlan plan = work.plan();
        var states = new ArrayList<EffectState>();
        for (Behaviour.Effect effect : plan.behaviour().effects()) {
            if (!effect.submissions().contains(submission.name())) continue;
            var expressions = new ArrayList<Expression>();
            if (effect.when() != null) expressions.add(effect.when());
            effect.input().values().forEach(value -> {
                if (value instanceof Expression expression) expressions.add(expression);
            });
            String group = PlanEvaluator.rowGroup(plan, List.of(), expressions.toArray(Expression[]::new));
            List<String> rows = group == null ? Collections.singletonList(null)
                    : work.current().answers().rows(group).stream().map(Answers.Row::key).toList();
            boolean ran = false;
            for (String row : rows) {
                if (!effect.edited().isEmpty() && effect.edited().stream().noneMatch(item -> PlanEvaluator.isChanged(work, item, group, row))) continue;
                EvaluationContext scope = row == null ? work.current() : work.current().inRow(group, row);
                if (effect.when() != null && !Boolean.TRUE.equals(effect.when().evaluate(scope))) continue;
                operations.write(effect.operation(), effect.input(), work.current(), scope, Map.of(), call);
                ran = true;
            }
            if (ran) states.add(new EffectState(effect.id(), state(effect.operation(), receipt)));
        }
        var text = plan.behaviour().lifecycle().encounterText();
        if (submission.complete() && text != null) {
            String note = messages.text(plan, work.language(), text, work.current());
            if (note != null && !note.isBlank()) {
                operations.write(ENCOUNTER, Map.of("text", note), work.current(), work.current(), Map.of(), call);
                states.add(new EffectState("encounterText", state(ENCOUNTER, receipt)));
            }
        }
        return states;
    }

    /** Work for another system is only queued in this transaction. */
    private String state(String operation, UUID receipt) {
        return deliveries.find(receipt).stream().anyMatch(delivery -> delivery.operation().equals(operation) && delivery.state() == DeliveryStore.State.PENDING)
                ? "pending" : "done";
    }

    /**
     * The backend has compared the exact values already. This makes sure that no answer is missing, exchanged or changed in
     * meaning, except where the package declares what a column holds instead.
     */
    private void verify(FormPlan plan, Revision revision, StoredRecord saved) {
        Answers sent = revision.answers();
        boolean isNew = revision.base() == null;
        var different = new ArrayList<Difference>();
        for (var question : plan.questions().values()) {
            if (question.group() == null) compare(question, sent.values(), saved.answers().values(), isNew, different);
        }
        boolean complete = saved.demographicNo() == revision.demographicNo();
        for (var group : plan.groups().values()) {
            List<Answers.Row> one = sent.rows().getOrDefault(group.linkId(), List.of());
            List<Answers.Row> two = saved.answers().rows().getOrDefault(group.linkId(), List.of());
            complete &= one.size() == two.size();
            for (int i = 0; i < one.size() && i < two.size(); i++) {
                boolean isAdded = isNew || one.get(i).key().startsWith(EditResolver.NEW_ROW);
                for (String item : group.items()) compare(plan.questions().get(item), one.get(i).values(), two.get(i).values(), isAdded, different);
            }
        }
        List<Difference> unexplained = records.backend(plan).unexplained(plan, revision, different);
        if (!complete || !unexplained.isEmpty()) {
            throw new IllegalStateException("The stored revision of form " + plan.id() + " differs from the submitted one: "
                    + unexplained.stream().map(Difference::linkId).distinct().toList());
        }
    }

    private static void compare(Question question, Map<String, Answer> sent, Map<String, Answer> stored, boolean isNew, List<Difference> different) {
        Answer one = sent.get(question.linkId());
        Answer two = stored.get(question.linkId());
        if (!AnswerValues.sameValue(question, one, two)) different.add(new Difference(question.linkId(), one, two, isNew));
    }

    /** Null when the text is not a UUID in its normal form. */
    static UUID receipt(String text) {
        try {
            UUID receipt = text == null ? null : UUID.fromString(text);
            return receipt != null && receipt.toString().equals(text) ? receipt : null;
        } catch (IllegalArgumentException _) {
            return null;
        }
    }

    private FormRefusal refused(Opening opening, List<Issue> issues, boolean confirm) {
        return new FormRefusal(Code.CHECK, messages.engine(opening.language(), confirm ? "refusal.confirm" : "refusal.check"), issues);
    }

    private FormRefusal refusal(Opening opening, Code code, String key) {
        return new FormRefusal(code, messages.engine(opening.language(), key));
    }
}
