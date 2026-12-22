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
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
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
import io.github.carlos_emr.carlos.form.engine.store.Revision;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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
    /** Start of the ids with which the clinician accepts that an entry is left out, or that a newer record is not contained. */
    private static final String EFFECT = "effect:";
    private static final String NEWER = "newer:";
    private static final String COLUMN = "column:";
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

    /**
     * @param next what the next editor starts from, null when the record cannot be edited any more
     * @param waiting suggested answers that this save left out
     */
    record Saved(StoredRecord record, Opening next, String then, List<EffectState> effects, List<Notice> notices, Map<String, String> waiting, boolean replayed) { }

    /**
     * What a request means for the answers that the editor was opened with. A repeated request gives the same again.
     *
     * @param waiting suggested answers that this save leaves out
     * @param held those and everything that was made of them
     * @param answers what is written
     * @param stored the edits as far as they are written: requirements and checks judge these and not a suggested answer that
     *        the clinician has not confirmed yet
     */
    private record Decision(EditResolver.Resolved resolved, Map<String, String> waiting, Set<String> held, Answers answers, Evaluation stored,
                            PlannedEffects effects) { }

    /**
     * @param written set when everything has been written and only the commit is left, after which a failure no longer proves
     *        that nothing was saved
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public Saved save(LoggedInInfo user, Editor editor, SaveRequest request, AtomicBoolean written) throws FormRefusal {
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
        if (opening.readOnly()) throw refusal(opening, Code.DENIED, "refusal.readOnly");
        var known = ledger.receipt(receipt);
        Saved saved;
        if (known.isPresent()) {
            saved = replay(editor, known.get(), command, submission, request);
        } else {
            if (editor.superseded()) throw refusal(opening, Code.STALE, "refusal.stale");
            records.requireUsable(plan, user, opening.language());
            saved = append(user, editor, request, submission, receipt, command, lock(user, opening));
        }
        written.set(true);
        return saved;
    }

    /** Whether a save of this account was committed under a receipt, for an editor that is no longer open. The ledger locks what it reads. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean isKnown(LoggedInInfo user, String receipt) {
        UUID id = receipt(receipt);
        int account = Editors.account(user);
        return id != null && ledger.receipt(id).filter(found -> found.securityNo() == account && found.providerNo().equals(user.getLoggedInProviderNo())).isPresent();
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
        LocalDate day = record.edited() == null ? opening.today(clock) : record.edited().toLocalDate();
        return result(opening, submission, request, record, decide(opening, submission, request, day), receipt.id(),
                notices(Remarks.of(deliveries.find(receipt.id()))), true);
    }

    private Decision decide(Opening opening, Behaviour.Submission submission, SaveRequest request, LocalDate today) throws FormRefusal {
        EditResolver.Resolved resolved = edits.resolve(opening, request.patch(), request.refreshItems(), request.page());
        Evaluation work = resolved.work();
        Map<String, String> waiting = stillWaiting(opening, work, request.page());
        var held = new HashSet<>(waiting.keySet());
        held.addAll(evaluator.waitingResults(work, waiting.keySet()));
        var left = new HashSet<>(held);
        left.addAll(opening.unavailable());
        Answers answers = EditResolver.without(work.current().answers().answers(), opening.stored(), left);
        var stored = work.with(new FormContext(work.opened().known(), new AnswerState(EditResolver.without(opening.shown(), opening.stored(), left))),
                new FormContext(work.current().known().submitted(submission.name()), new AnswerState(answers)));
        return new Decision(resolved, waiting, held, answers, stored,
                PlannedEffects.of(stored.on(today), work, opening.window(), request.timed() ? null : submission.name()));
    }

    private Saved result(Opening opening, Behaviour.Submission submission, SaveRequest request, StoredRecord saved, Decision decision, UUID receipt,
                         List<Notice> notices, boolean replayed) {
        var effects = new LinkedHashMap<String, EffectState>();
        List<Delivery> queued = deliveries.find(receipt).stream().filter(delivery -> delivery.state() == DeliveryStore.State.PENDING).toList();
        for (Behaviour.Effect effect : opening.plan().behaviour().effects()) {
            // Work for another system is only queued in the transaction of the save.
            if (decision.effects().run().stream().anyMatch(step -> step.effect().equals(effect.id()))) {
                boolean pending = queued.stream().anyMatch(delivery -> delivery.operation().equals(effect.operation()));
                effects.put(effect.id(), new EffectState(effect.id(), pending ? "pending" : "done"));
            }
            if (decision.effects().reasons().containsKey(effect.id())) effects.put(effect.id(), new EffectState(effect.id(), "skipped"));
        }
        decision.effects().waiting().forEach(effect -> effects.put(effect.id(), effect));
        return new Saved(saved, next(opening, submission, request, saved, decision), submission.then(), List.copyOf(effects.values()), notices,
                decision.waiting(), replayed);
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
        if (request.timed() && (submission.complete() || !REVISION.equals(plan.behaviour().lifecycle().autosave()))) {
            throw refusal(opening, Code.INVALID, "refusal.timed");
        }
        LocalDate today = opening.today(clock);
        Decision decision = decide(opening, submission, request, today);
        Evaluation work = decision.resolved().work();
        Evaluation stored = decision.stored();
        Evaluation now = stored.on(today);
        Answers answers = decision.answers();
        if (request.timed() && !decision.resolved().edited()) throw refusal(opening, Code.INVALID, "refusal.unchanged");

        // The timer obeys the rules of the save that it stands for. What it cannot save stays a private draft of the clinician.
        Set<String> stages = submission.complete() ? Set.of("save", "complete") : Set.of("save");
        var questions = new ArrayList<Issue>();
        var issues = new ArrayList<>(decision.resolved().issues());
        issues.addAll(evaluator.verifyValues(work, opening.stored(), answers));
        issues.addAll(evaluator.basedOnSuggestions(work, decision.held()));
        issues.addAll(evaluator.verifyRequired(stored, stages, opening.unavailable(), questions));
        PlanEvaluator.Findings findings = evaluator.check(now, decision.resolved().window(), stages);
        issues.addAll(findings.errors());
        questions.addAll(findings.questions());
        // A result that does not belong to its answers is only stored after the clinician has read that.
        (request.timed() ? issues : questions).addAll(evaluator.unresolved(work));
        if (!issues.isEmpty()) throw refused(opening, issues, false);
        decision.effects().reasons().forEach((effect, state) -> questions.add(new Issue(null, EFFECT + effect,
                messages.engine(opening.language(), "rule.effect." + PlanEvaluator.name(state), effect), true)));
        records.newer(user, plan, opening.demographicNo(), base).ifPresent(newer -> questions.add(new Issue(null, NEWER + newer.ref().id(),
                newer.sentence(messages, opening.language(), "rule.newer"), true)));
        if (base == null) {
            plan.storage().columns().forEach((name, column) -> {
                Missing unknown = stored.unavailable(stored.current(), column.value(), null);
                if (unknown != null) questions.add(new Issue(null, COLUMN + name, messages.engine(opening.language(), "rule.column." + PlanEvaluator.name(unknown), name), true));
            });
        }
        Set<String> confirmed = confirm(opening, questions, request.acceptedChecks());

        var revision = new Revision(opening.demographicNo(), base, answers, request.patch(), columns(plan, base, now), editor.providerNo(),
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
        List<String> remarks = carryOut(decision.effects(), now, opening.call(user, saved.ref(), receipt.toString(), today));
        ledger.write(new Receipt(receipt, editor.securityNo(), editor.providerNo(), opening.demographicNo(), saved.ref(), base == null ? 0 : base.ref().id(),
                plan.id(), plan.edition(), plan.manifest(), command));
        var evidence = new Evidence(confirmed, outdated(work, answers, saved));
        var kept = new Delivery(receipt, Evidence.EFFECT, Evidence.EFFECT, opening.demographicNo(), editor.securityNo(), editor.providerNo(), saved.ref(),
                DeliveryStore.State.ACKNOWLEDGED, command, null, evidence.text());
        if (!evidence.isEmpty()) deliveries.write(kept);
        if (!remarks.isEmpty()) deliveries.write(Remarks.entry(kept, remarks));
        if (!request.keepDraft()) {
            drafts.discard(editor.securityNo(), opening.demographicNo(), plan.id(), base == null ? null : base.ref());
            if (opening.draft() != null) drafts.discard(editor.securityNo(), opening.demographicNo(), plan.id(), opening.draft().base());
        }
        var warnings = new ArrayList<>(findings.warnings());
        warnings.addAll(remarks);
        return result(opening, submission, request, saved, decision, receipt, notices(warnings), false);
    }

    private static List<Notice> notices(List<String> warnings) {
        return warnings.stream().map(text -> new Notice("warning", text)).toList();
    }

    /** Suggested answers that this save does not include. */
    static Map<String, String> stillWaiting(Opening opening, Evaluation work, String page) {
        var waiting = new HashMap<>(opening.waiting());
        waiting.entrySet().removeIf(entry -> {
            var place = Place.of(entry.getKey());
            return work.isChanged(place) || work.submitted().containsKey(place) || work.calculated().contains(place)
                    || !entry.getValue().isEmpty() && (page == null || entry.getValue().equals(page));
        });
        return waiting;
    }

    /** Results that do not belong to the answers beside them, with the rows as they were stored. */
    private static Map<Place, Missing> outdated(Evaluation work, Answers sent, StoredRecord saved) {
        var keys = Window.keys(sent, saved.answers());
        var found = new LinkedHashMap<Place, Missing>();
        work.outdated().forEach((place, state) -> found.put(place.row() == null ? place
                : new Place(place.item(), keys.get(work.question(place).group()).get(place.row())), state));
        return found;
    }

    private Opening next(Opening opening, Behaviour.Submission submission, SaveRequest request, StoredRecord saved, Decision decision) {
        if (saved.readOnly() || submission.readOnlyAfter() || opening.plan().behaviour().lifecycle().readOnlyAfterSave()) return null;
        var initial = new LinkedHashMap<>(opening.initial());
        initial.keySet().retainAll(decision.held());
        var offered = new LinkedHashMap<>(opening.refresh());
        request.refreshItems().forEach(offered::remove);
        return opening.after(saved, request.page(), decision.answers(), outdated(decision.resolved().work(), decision.answers(), saved), initial,
                decision.waiting(), offered, decision.effects().handled(), request.keepDraft());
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
        // What the engine itself asks about can have become known since. The ids of a package have no colon.
        if (accepted.stream().anyMatch(id -> !asked.contains(id) && id.indexOf(':') < 0)) {
            throw refusal(opening, Code.CHECK, "refusal.staleConfirm");
        }
        return asked;
    }

    private static Map<String, String> columns(FormPlan plan, StoredRecord base, Evaluation stored) {
        var values = new LinkedHashMap<String, String>();
        plan.storage().columns().forEach((name, column) -> {
            if (base != null && !column.perRevision()) return;
            boolean unknown = stored.unavailable(stored.current(), column.value(), null) != null;
            // What the record has already stays. Nothing is ever derived from chart information that could not be read.
            if (unknown && base != null) return;
            values.put(name, column.value() == null || unknown ? null : Values.text(column.value().evaluate(stored.current())));
        });
        return values;
    }

    /**
     * Writes to other parts of the chart, in the order of the package. Any refusal undoes the save as well.
     *
     * @return what the clinician has to know about them
     */
    private List<String> carryOut(PlannedEffects planned, Evaluation work, OperationContext call) throws FormRefusal {
        var remarks = new ArrayList<String>();
        var effects = new HashMap<String, Behaviour.Effect>();
        work.plan().behaviour().effects().forEach(effect -> effects.put(effect.id(), effect));
        for (Window.Step step : planned.run()) {
            Behaviour.Effect effect = effects.get(step.effect());
            EvaluationContext scope = step.row() == null ? work.current() : work.current().inRow(step.group(), step.row());
            String remark = operations.write(effect.operation(), effect.input(), work.current(), scope, Map.of(), call.entered(planned.entered().contains(step))).message();
            if (remark != null) remarks.add(remark);
        }
        return remarks;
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
