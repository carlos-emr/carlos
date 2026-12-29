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

import io.github.carlos_emr.carlos.form.engine.expression.Values;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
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
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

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
     * @param next the same window with the saved record, read-only when that cannot be edited any more
     * @param waiting suggested answers that this save left out
     * @param assigned answers that a write of this save has given, as they are stored
     * @param stored as in {@link SaveOutcome#stored}
     * @param untouched as in {@link SaveOutcome#untouched}
     * @param results as in {@link SaveOutcome#results}
     */
    record Saved(StoredRecord record, Opening next, String then, List<EffectState> effects, List<Notice> notices, Map<String, String> waiting,
                 Map<String, Answer> assigned, Answers stored, List<SaveOutcome.Untouched> untouched, Map<String, OperationResult> results, boolean replayed) { }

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
        boolean known = request.page() == null || plan.pages().stream().anyMatch(page -> page.id().equals(request.page()));
        if (submission == null || receipt == null || !known) throw refusal(opening, Code.INVALID, "refusal.invalid");
        String command = CommandDigest.of(opening, request);

        ledger.lockPatient(opening.demographicNo());
        // The rights can have changed since the form was opened.
        records.requireAccess(user, opening.demographicNo(), opening.plan().right(), "w");
        if (!records.mayWrite(user, opening.demographicNo(), plan, opening.record())) throw refusal(opening, Code.DENIED, "refusal.denied");
        if (opening.readOnly()) throw refusal(opening, Code.DENIED, "refusal.readOnly");
        var earlier = ledger.receipt(receipt);
        Saved saved;
        if (earlier.isPresent()) {
            saved = replay(user, editor, earlier.get(), command, submission, request);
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

    /** The drafts that a window still has after its save was confirmed. Without another editor nobody could settle one that is left. */
    private List<Opening.KeptDraft> draftsAfter(Editor editor, SaveRequest request, boolean isDone) {
        if (request.keepDraft()) return editor.opening().drafts();
        if (!isDone) return DraftService.discardSaved(drafts, editor, request);
        DraftService.discard(drafts, editor);
        return List.of();
    }

    /** The answer to a request that was committed before. The record is not written and no effect runs again, but the chart is read as it is now. */
    private Saved replay(LoggedInInfo user, Editor editor, Receipt receipt, String command, Behaviour.Submission submission, SaveRequest request) throws FormRefusal {
        Opening opening = editor.opening();
        if (receipt.securityNo() != editor.securityNo() || !receipt.providerNo().equals(editor.providerNo())
                || receipt.demographicNo() != opening.demographicNo()) {
            throw new SecurityException("missing required sec object (" + opening.plan().right() + ")");
        }
        if (!receipt.command().equals(command)) throw refusal(opening, Code.CONFLICT, "refusal.conflict");
        StoredRecord record = records.backend(opening.plan()).read(opening.plan(), opening.demographicNo(), receipt.result())
                .orElseThrow(() -> refusal(opening, Code.UNAVAILABLE, "refusal.storage"));
        LocalDate day = record.edited() == null ? opening.today(clock) : record.edited().toLocalDate();
        List<Delivery> entries = deliveries.find(receipt.id());
        // What was left out then stays left out, also when the user has the right to it by now, and the other way round.
        Set<String> confirmed = entries.stream().filter(entry -> entry.effect().equals(Evidence.EFFECT)).findFirst().map(entry -> Evidence.read(entry.result()).accepted()).orElse(Set.of());
        Predicate<Behaviour.Effect> wasWritten = effect -> !confirmed.contains(EFFECT + effect.id());
        Decision decision = decide(opening, submission, request, day, wasWritten);
        decision = assigned(opening, submission, decision, given(opening.plan(), decision, record), day, wasWritten);
        Set<Window.Step> left = leftBehind(opening, request, decision, decision.stored().on(day), opening.call(user, record.ref(), receipt.id().toString(), day)).keySet();
        return result(user, opening.withDrafts(draftsAfter(editor, request, isDone(opening, submission, record))), submission, request, record, decision, left, receipt.id(), notices(Remarks.of(entries)), true);
    }

    private Decision decide(Opening opening, Behaviour.Submission submission, SaveRequest request, LocalDate today, Predicate<Behaviour.Effect> mayWrite)
            throws FormRefusal {
        EditResolver.Resolved resolved = edits.resolve(opening, request.patch(), request.refreshItems(), request.page());
        Evaluation work = resolved.work();
        Map<String, String> waiting = stillWaiting(opening, work, request.page());
        var held = new HashSet<>(waiting.keySet());
        held.addAll(evaluator.waitingResults(work, waiting.keySet()));
        var confirmed = new HashSet<>(opening.waiting().keySet());
        confirmed.removeAll(waiting.keySet());
        evaluator.missingResults(work, confirmed, held);
        var left = new HashSet<>(held);
        left.addAll(opening.unavailable());
        Answers answers = EditResolver.without(work.current().answers().answers(), opening.stored(), left);
        var stored = work.with(new FormContext(work.opened().known(), new AnswerState(EditResolver.without(opening.shown(), opening.stored(), left))),
                new FormContext(work.current().known().submitted(submission.name()), new AnswerState(answers)));
        return new Decision(resolved, waiting, held, answers, stored,
                PlannedEffects.of(stored.on(today), work, opening.window(), request.timed() ? null : submission.name(), mayWrite, effect -> entry(stored, effect), this::unreadable));
    }

    /**
     * The decision with the answers that a write of this save has given. What the other effects do depends on them, so that is
     * decided again.
     */
    private Decision assigned(Opening opening, Behaviour.Submission submission, Decision decision, Map<String, Answer> given, LocalDate today,
                              Predicate<Behaviour.Effect> mayWrite) {
        if (given.isEmpty()) return decision;
        Evaluation work = decision.resolved().work();
        for (Evaluation each : List.of(work, decision.stored())) given.forEach(each.current().answers()::set);
        decision.waiting().keySet().removeAll(given.keySet());
        decision.held().removeAll(given.keySet());
        var effects = PlannedEffects.of(decision.stored().on(today), work, opening.window(), submission.name(), mayWrite, effect -> entry(decision.stored(), effect), this::unreadable);
        return new Decision(decision.resolved(), decision.waiting(), decision.held(), decision.stored().current().answers().answers(), decision.stored(),
                effects.after(decision.effects(), giving(opening.plan()).keySet()));
    }

    /** What an entry in the chart is called in a sentence: the words of the package, or the questions that it is made of. */
    private String entry(Evaluation work, Behaviour.Effect effect) {
        return effect.label() != null ? messages.text(work.plan(), work.language(), effect.label(), work.current())
                : messages.entry(work.plan(), work.language(), PlannedEffects.about(work.plan(), effect));
    }

    private OperationRunner.Unreadable unreadable(Behaviour.Effect effect, FormContext scope) {
        return operations.unreadable(effect.operation(), effect.input(), Set.of(), scope);
    }

    /** Effects whose result becomes an answer, in the order of the package. */
    private static Map<String, Behaviour.Effect> giving(FormPlan plan) {
        var found = new LinkedHashMap<String, Behaviour.Effect>();
        plan.behaviour().effects().stream().filter(effect -> !effect.assign().isEmpty()).forEach(effect -> found.put(effect.id(), effect));
        return found;
    }

    /** What the writes of this save have given, as the record holds it. */
    private static Map<String, Answer> given(FormPlan plan, Decision decision, StoredRecord record) {
        var giving = giving(plan);
        var given = new LinkedHashMap<String, Answer>();
        decision.effects().run().stream().filter(step -> giving.containsKey(step.effect())).flatMap(step -> giving.get(step.effect()).assign().keySet().stream())
                .forEach(item -> given.put(item, record.answers().values().getOrDefault(item, Answer.NULL)));
        return given;
    }

    private Saved result(LoggedInInfo user, Opening opening, Behaviour.Submission submission, SaveRequest request, StoredRecord saved, Decision decision,
                         Set<Window.Step> left, UUID receipt, List<Notice> notices, boolean replayed) {
        var effects = new LinkedHashMap<String, EffectState>();
        List<Delivery> queued = deliveries.find(receipt).stream().filter(delivery -> delivery.state() == DeliveryStore.State.PENDING).toList();
        for (Behaviour.Effect effect : opening.plan().behaviour().effects()) {
            // Work for another system is only queued in the transaction of the save.
            if (decision.effects().run().stream().anyMatch(step -> step.effect().equals(effect.id()))) {
                boolean pending = queued.stream().anyMatch(delivery -> delivery.operation().equals(effect.operation()));
                effects.put(effect.id(), new EffectState(effect.id(), entry(decision.stored(), effect), pending ? "pending" : "done"));
            }
            if (decision.effects().reasons().containsKey(effect.id())) effects.put(effect.id(), new EffectState(effect.id(), entry(decision.stored(), effect), "skipped"));
        }
        decision.effects().waiting().forEach(effect -> effects.put(effect.id(), effect));
        Opening next = next(opening, submission, request, saved, decision, left);
        Set<String> again = next.readOnly() ? Set.of() : decision.effects().run().stream().map(Window.Step::effect).collect(Collectors.toSet());
        if (!again.isEmpty()) next = readAgain(user, next, again, receipt);
        var results = new HashMap<>(next.results());
        results.keySet().retainAll(next.renewed());
        Map<String, Answer> given = given(opening.plan(), decision, saved);
        Answers stored = stored(opening, request, decision, saved, given.keySet());
        return new Saved(saved, next, submission.then(), List.copyOf(effects.values()), notices, decision.waiting(), given, stored, next.window().untouched(stored),
                results, replayed);
    }

    /**
     * What the entries of this save have changed is read with the stored answers, because the next save compares with these.
     *
     * @param effects those that were carried out
     */
    private Opening readAgain(LoggedInInfo user, Opening next, Set<String> effects, UUID receipt) {
        LocalDate today = next.today(clock);
        var results = new HashMap<>(next.results());
        var context = new FormContext(next.known(next.page(), new WorkLimit()).on(today).reading(results), new AnswerState(next.shown()));
        Map<String, Map<String, Object>> asked = operations.loadAgain(effects, context, next.call(user, null, receipt.toString(), today), results);
        // The commit would fail without a reason that anybody can read, and the clinician would not know whether it is saved.
        if (TransactionAspectSupport.currentTransactionStatus().isRollbackOnly()) {
            throw new IllegalStateException("The transaction of a save ended while the chart was read again");
        }
        results.keySet().retainAll(asked.keySet());
        return next.renewed(results, asked);
    }

    /**
     * What the record holds in the place of an answer that the window shows, such as 0 for a flag that nobody has answered, or a
     * result that only the server has calculated. The window has to know it: nobody may store what the clinician cannot see, and
     * from here on both sides calculate and check with the same answers. A suggestion that was left out is still what the window
     * shows.
     *
     * @param assigned questions whose new answer the reply names by itself
     */
    private static Answers stored(Opening opening, SaveRequest request, Decision decision, StoredRecord saved, Set<String> assigned) {
        FormPlan plan = opening.plan();
        Answers sent = decision.answers();
        Answers shown = opening.shown();
        var known = new HashSet<>(request.patch().values().keySet());
        known.addAll(request.refreshItems());
        known.addAll(assigned);
        List<String> single = plan.questions().values().stream().filter(question -> question.group() == null).map(Question::linkId).toList();
        Map<String, Answer> values = different(single, opening, decision, saved.answers().values(), item -> (known.contains(item) ? sent : shown).values());
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        for (FormPlan.Group group : plan.groups().values()) {
            Map<String, Map<String, Answer>> edited = byKey(request.patch().rows().get(group.linkId()));
            Map<String, Map<String, Answer>> opened = byKey(shown.rows().get(group.linkId()));
            List<Answers.Row> before = sent.rows().getOrDefault(group.linkId(), List.of());
            List<Answers.Row> now = saved.answers().rows().getOrDefault(group.linkId(), List.of());
            var changed = new ArrayList<Answers.Row>();
            for (int i = 0; i < now.size(); i++) {
                Answers.Row row = before.get(i);
                Set<String> entered = edited.getOrDefault(row.key(), Map.of()).keySet();
                Map<String, Answer> earlier = opened.getOrDefault(row.key(), Map.of());
                Map<String, Answer> found = different(group.items(), opening, decision, now.get(i).values(), item -> entered.contains(item) ? row.values() : earlier);
                if (!found.isEmpty()) changed.add(new Answers.Row(now.get(i).key(), found));
            }
            if (!changed.isEmpty()) rows.put(group.linkId(), changed);
        }
        return new Answers(values, rows);
    }

    private static Map<String, Map<String, Answer>> byKey(List<Answers.Row> rows) {
        return rows == null ? Map.of() : rows.stream().collect(Collectors.toMap(Answers.Row::key, Answers.Row::values));
    }

    /** @param shown where to find the answer that the window shows for a question */
    private static Map<String, Answer> different(Collection<String> items, Opening opening, Decision decision, Map<String, Answer> stored,
                                                 Function<String, Map<String, Answer>> shown) {
        var found = new LinkedHashMap<String, Answer>();
        for (String item : items) {
            if (decision.held().contains(item) || opening.unavailable().contains(item)) continue;
            Answer now = stored.getOrDefault(item, Answer.NULL);
            if (!AnswerValues.unchanged(shown.apply(item).get(item), now)) found.put(item, now);
        }
        return found;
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
        // Whoever saves another visit of a form that has many is only asked.
        if ((base != null || plan.registration().longitudinal()) && !Objects.equals(records.newest(plan, opening.demographicNo(), base), opening.newest())) {
            throw refusal(opening, Code.STALE, "refusal.stale");
        }
        return base;
    }

    private Saved append(LoggedInInfo user, Editor editor, SaveRequest request, Behaviour.Submission submission, UUID receipt, String command,
                         StoredRecord base) throws FormRefusal {
        Opening opening = editor.opening();
        FormPlan plan = opening.plan();
        if (request.timed() && (opening.changesRelease() || submission.complete() || !REVISION.equals(plan.behaviour().lifecycle().autosave()))) {
            throw refusal(opening, Code.INVALID, "refusal.timed");
        }
        LocalDate today = opening.today(clock);
        Predicate<Behaviour.Effect> mayWrite = effect -> operations.mayWrite(effect.operation(), effect.input(), user, plan, opening.demographicNo());
        Decision decision = decide(opening, submission, request, today, mayWrite);
        FormBackend backend = records.backend(plan);
        Evaluation work = decision.resolved().work();
        Evaluation stored = decision.stored();
        Evaluation now = stored.on(today);
        if (request.timed() && !decision.resolved().edited()) throw refusal(opening, Code.INVALID, "refusal.unchanged");

        // The timer obeys the rules of the save that it stands for. What it cannot save stays a private draft of the clinician.
        Set<String> stages = submission.complete() ? Set.of("save", "complete") : Set.of("save");
        var questions = new ArrayList<Issue>();
        var issues = new ArrayList<>(decision.resolved().issues());
        issues.addAll(evaluator.verifyValues(work, opening.stored(), decision.answers()));
        issues.addAll(evaluator.basedOnSuggestions(work, decision.held()));
        issues.addAll(evaluator.verifyRequired(stored, stages, opening.unavailable(), questions));
        PlanEvaluator.Findings findings = evaluator.check(now, decision.resolved().window(), stages);
        issues.addAll(findings.errors());
        questions.addAll(findings.questions());
        // A result that does not belong to its answers is only stored after the clinician has read that.
        (request.timed() ? issues : questions).addAll(evaluator.unresolved(work));
        if (!issues.isEmpty()) throw refused(opening, issues, false);
        if (opening.changesRelease()) {
            String review = "release:" + CommandDigest.review(opening, submission.name(), decision.answers());
            questions.add(new Issue(null, review, messages.engine(opening.language(), "rule.releaseReview", plan.release()), true));
        }
        questions.addAll(leftOut(opening, decision));
        (base == null ? records.since(user, plan, opening.demographicNo(), opening.newest()) : records.newer(user, plan, opening.demographicNo(), base)).ifPresent(newer -> questions.add(new Issue(null, NEWER + newer.ref().id(),
                newer.sentence(messages, opening.language(), "rule.newer"), true)));
        if (base == null) {
            plan.storage().columns().forEach((name, column) -> {
                Missing unknown = stored.unavailable(stored.current(), column.value(), null);
                if (unknown != null) questions.add(new Issue(null, COLUMN + name, messages.engine(opening.language(), "rule.column." + PlanEvaluator.name(unknown), name), true));
            });
        }
        backend.withheld(plan, columns(plan, base, now)).forEach(name -> questions.add(new Issue(null, COLUMN + name, messages.engine(opening.language(), "rule.column.withheld", name), true)));
        Set<String> confirmed = confirm(opening, questions, request.acceptedChecks());

        // From here on something is written. Every refusal undoes it.
        var remarks = new ArrayList<String>();
        Map<String, Answer> given = give(decision.effects(), now, opening.early(user, receipt.toString(), today), remarks);
        if (!given.isEmpty()) {
            decision = assigned(opening, submission, decision, given, today, mayWrite);
            Set<String> asked = confirmed;
            leftOut(opening, decision).stream().filter(question -> !asked.contains(question.check())).forEach(questions::add);
            confirmed = confirm(opening, questions, request.acceptedChecks());
        }
        Answers answers = decision.answers();
        var revision = new Revision(opening.demographicNo(), base, answers, request.patch(), columns(plan, base, now), editor.providerNo(),
                editor.securityNo(), opening.appointmentNo(), LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS), submission.name(),
                submission.complete(), opening.language(), request.page(), opening.day());
        StoredRecord saved;
        try {
            saved = backend.append(plan, revision);
        } catch (StoreRefusal refusal) {
            if (refusal.code() != StoreRefusal.Code.NOT_STORABLE) throw refusal;
            throw refused(opening, evaluator.notStorable(stored, refusal.items()), false);
        }
        verify(plan, revision, saved);
        OperationContext call = opening.call(user, saved.ref(), receipt.toString(), today);
        carryOut(decision.effects(), now, call, remarks);
        Map<Window.Step, String> left = leftBehind(opening, request, decision, now, call);
        remarks.addAll(left.values());
        ledger.write(new Receipt(receipt, editor.securityNo(), editor.providerNo(), opening.demographicNo(), saved.ref(), base == null ? 0 : base.ref().id(),
                plan.id(), plan.edition(), plan.manifest(), command));
        var evidence = new Evidence(confirmed, outdated(work, answers, saved));
        var kept = new Delivery(receipt, Evidence.EFFECT, Evidence.EFFECT, opening.demographicNo(), editor.securityNo(), editor.providerNo(), saved.ref(),
                DeliveryStore.State.ACKNOWLEDGED, command, null, evidence.text());
        if (!evidence.isEmpty()) deliveries.write(kept);
        if (!remarks.isEmpty()) deliveries.write(Remarks.entry(kept, remarks));
        // A timer kept them before this save. What they have beyond it was taken back since.
        if (!request.keepDraft()) DraftService.discard(drafts, editor);
        var warnings = new ArrayList<>(findings.warnings());
        warnings.addAll(remarks);
        return result(user, request.keepDraft() ? opening : opening.withDrafts(List.of()), submission, request, saved, decision, left.keySet(), receipt, notices(warnings), false);
    }

    private static List<Notice> notices(List<String> warnings) {
        return warnings.stream().map(text -> new Notice("warning", text)).toList();
    }

    /** Suggested answers that nobody has confirmed or changed. No record holds them. */
    static Map<String, String> suggested(Opening opening, Evaluation work) {
        var waiting = new HashMap<>(opening.waiting());
        waiting.keySet().removeIf(item -> {
            var place = Place.of(item);
            return work.isChanged(place) || work.submitted().containsKey(place) || work.calculated().contains(place);
        });
        return waiting;
    }

    /**
     * Those of them that this save leaves out. A suggestion that waits for its page is saved when that page is open, and also
     * when any other answer of the page is new or different in this save: the page then counts as filled in, and the suggestion
     * would never be made again. Without a page the save stands for all pages.
     */
    private static Map<String, String> stillWaiting(Opening opening, Evaluation work, String page) {
        Map<String, String> waiting = suggested(opening, work);
        var saved = new HashSet<String>();
        for (Question question : opening.plan().questions().values()) {
            String item = question.linkId();
            if (work.isChanged(item) || opening.waiting().containsKey(item) && !waiting.containsKey(item)) saved.add(question.page());
        }
        waiting.values().removeIf(each -> !each.isEmpty() && (page == null || each.equals(page) || saved.contains(each)));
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

    private static Opening next(Opening opening, Behaviour.Submission submission, SaveRequest request, StoredRecord saved, Decision decision, Set<Window.Step> left) {
        var initial = new LinkedHashMap<>(opening.initial());
        initial.keySet().retainAll(decision.held());
        // What was said about an entry that stays in the chart is said once.
        var done = new HashSet<>(decision.effects().handled());
        done.addAll(left);
        return opening.after(saved, request.page(), decision.answers(), outdated(decision.resolved().work(), decision.answers(), saved), initial,
                decision.waiting(), done, isDone(opening, submission, saved));
    }

    /** The record cannot be edited any more after this save. */
    private static boolean isDone(Opening opening, Behaviour.Submission submission, StoredRecord saved) {
        return saved.readOnly() || submission.readOnlyAfter() || opening.plan().behaviour().lifecycle().readOnlyAfterSave();
    }

    /** Entries in the chart that this save cannot make. The clinician has to know that. */
    private List<Issue> leftOut(Opening opening, Decision decision) {
        PlannedEffects planned = decision.effects();
        return opening.plan().behaviour().effects().stream().filter(effect -> planned.reasons().containsKey(effect.id())).map(effect -> {
            String reason = planned.forbidden().contains(effect.id()) ? "forbidden" : PlanEvaluator.name(planned.reasons().get(effect.id()));
            String item = planned.unreadable().containsKey(effect.id()) ? planned.unreadable().get(effect.id())
                    : PlannedEffects.about(opening.plan(), effect).stream().filter(opening.plan().questions()::containsKey).findFirst().orElse(null);
            return new Issue(item, EFFECT + effect.id(),
                    messages.engine(opening.language(), "rule.effect." + reason, entry(decision.stored(), effect),
                            item == null ? "" : messages.question(opening.plan(), opening.language(), item, 0)), true);
        }).toList();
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
     * The writes whose result belongs into the revision, before that is written.
     *
     * @param remarks takes what the clinician has to know about them
     */
    private Map<String, Answer> give(PlannedEffects planned, Evaluation work, OperationContext call, List<String> remarks) throws FormRefusal {
        FormPlan plan = work.plan();
        var given = new LinkedHashMap<String, Answer>();
        var giving = giving(plan);
        for (Window.Step step : planned.run()) {
            Behaviour.Effect effect = giving.get(step.effect());
            if (effect == null) continue;
            List<Map<String, Object>> rows = write(effect, step, planned, work, call, remarks).rows();
            var context = new FormContext(work.current().known().with("row", rows.isEmpty() ? Map.of() : rows.getFirst()), work.current().answers());
            effect.assign().forEach((item, value) -> given.put(item, AnswerValues.answer(plan.questions().get(item), value.evaluate(context), work.before(Place.of(item)))));
        }
        return given;
    }

    /** All other writes to other parts of the chart, in the order of the package. */
    private void carryOut(PlannedEffects planned, Evaluation work, OperationContext call, List<String> remarks) throws FormRefusal {
        var effects = new HashMap<String, Behaviour.Effect>();
        work.plan().behaviour().effects().stream().filter(effect -> effect.assign().isEmpty()).forEach(effect -> effects.put(effect.id(), effect));
        for (Window.Step step : planned.run()) {
            if (effects.containsKey(step.effect())) write(effects.get(step.effect()), step, planned, work, call, remarks);
        }
    }

    /**
     * Entries that this record has made in the chart before and that stay there, although the answers behind them were changed
     * or removed. Only the operation knows whether the chart still has one.
     *
     * @return what the clinician has to know, for each step of an effect
     */
    private Map<Window.Step, String> leftBehind(Opening opening, SaveRequest request, Decision decision, Evaluation now, OperationContext call) {
        var found = new LinkedHashMap<Window.Step, String>();
        // The timer makes no entries, and the clinician is told by the save that does.
        if (request.timed()) return found;
        for (Behaviour.Effect effect : opening.plan().behaviour().effects()) {
            if (!effect.submissions().contains(request.submission())) continue;
            opening.window().earlier(effect.id(), PlanEvaluator.rowGroup(opening.plan(), effect.edited())).forEach((step, answers) -> {
                var before = in(new FormContext(now.current().known(), new AnswerState(answers)), step);
                var after = in(now.current(), step);
                boolean isMade = decision.effects().run().contains(step);
                // Where nobody knows whether to make an entry the clinician was asked, and one whose questions are untouched is still right.
                if (decision.effects().unknown().contains(step) || !isMade && after != null && isWanted(effect, after)) return;
                String text = before != null && isWanted(effect, before) ? operations.leftBehind(effect, before, isMade ? after : null, call) : null;
                if (text != null) found.put(step, text);
            });
        }
        return found;
    }

    /** Null when the answers do not have the row of the step. */
    private static FormContext in(FormContext answers, Window.Step step) {
        if (step.row() == null) return answers;
        return answers.answers().row(step.group(), step.row()) == null ? null : answers.inRow(step.group(), step.row());
    }

    private static boolean isWanted(Behaviour.Effect effect, FormContext scope) {
        return effect.when() == null || Boolean.TRUE.equals(effect.when().evaluate(scope));
    }

    private OperationResult write(Behaviour.Effect effect, Window.Step step, PlannedEffects planned, Evaluation work, OperationContext call, List<String> remarks)
            throws FormRefusal {
        FormContext scope = step.row() == null ? work.current() : work.current().inRow(step.group(), step.row());
        try {
            var result = operations.write(effect.operation(), effect.input(), effect.label(), work.current(), scope, Map.of(), call.entered(planned.entered().contains(step)));
            if (result.message() != null) remarks.add(result.message());
            return result;
        } catch (FormRefusal refusal) {
            // The clinician can only correct the answers that the entry is made of, so the page has to lead there.
            throw new FormRefusal(Code.CHECK, refusal.getMessage(), PlannedEffects.about(work.plan(), effect).stream().filter(work.plan().questions()::containsKey)
                    .map(item -> new Issue(item, step.row() != null && step.group().equals(work.plan().questions().get(item).group()) ? step.row() : null, EFFECT + effect.id(),
                            messages.engine(work.language(), "rule.effect.refused", refusal.getMessage()), false)).toList());
        }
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
        List<Difference> unexplained = records.backend(plan).unexplained(plan, revision, saved, different);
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
