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

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.WorkLimit;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.ChartChange;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.OfferedDraft;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Page;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.report.ReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Prepares a new or saved record for the screen, a report or an export. It only reads. */
@Service
public class RecordOpener {
    private static final Pattern NUMBER = Pattern.compile("[1-9][0-9]{0,9}");
    private static final String ELLIPSIS = "\u2026";
    private final RecordLoader records;
    private final FactSource facts;
    private final OperationRunner operations;
    private final OperationCatalogue catalogue;
    private final PlanEvaluator evaluator;
    private final DraftService drafts;
    private final OscarAppointmentDao appointments;
    private final DeliveryStore deliveries;
    private final MessageComposer messages;
    private final Clock clock;

    @Autowired
    public RecordOpener(RecordLoader records, FactSource facts, OperationRunner operations, OperationCatalogue catalogue, PlanEvaluator evaluator,
                        DraftService drafts, OscarAppointmentDao appointments, DeliveryStore deliveries, MessageComposer messages) {
        this(records, facts, operations, catalogue, evaluator, drafts, appointments, deliveries, messages, Clock.systemDefaultZone());
    }

    RecordOpener(RecordLoader records, FactSource facts, OperationRunner operations, OperationCatalogue catalogue, PlanEvaluator evaluator,
                 DraftService drafts, OscarAppointmentDao appointments, DeliveryStore deliveries, MessageComposer messages, Clock clock) {
        this.records = records;
        this.facts = facts;
        this.operations = operations;
        this.catalogue = catalogue;
        this.evaluator = evaluator;
        this.drafts = drafts;
        this.appointments = appointments;
        this.deliveries = deliveries;
        this.messages = messages;
        this.clock = clock;
    }

    java.time.ZoneId zone() {
        return clock.getZone();
    }

    /**
     * @param now the moment from which the day of the opening was taken
     * @param editable the user can save this record now
     */
    record Opened(Opening opening, Instant now, boolean editable, List<ChartChange> changes, List<Notice> notices, OfferedDraft draft, Map<String, String> links,
                  Set<String> denied) { }

    Opened open(LoggedInInfo user, OpenRequest request) throws FormRefusal {
        records.requireAccess(user, request.demographicNo(), records.right(request.formId()), "r");
        var notices = new ArrayList<Notice>();
        RecordLoader.Loaded loaded = find(user, request, notices);
        FormPlan plan = loaded.plan();
        StoredRecord record = loaded.record();
        String language = messages.language(plan, user.getLocale());
        if (loaded.problem() != null) notices.add(new Notice("warning", loaded.problem()));
        Optional<RecordLoader.Newer> newer = records.newer(user, plan, request.demographicNo(), record);
        // An older revision of the same record is history. In a mapped source it can be a record of its own, so it stays editable there.
        boolean history = newer.isPresent() && !RecordLoader.isMapped(plan);
        boolean editable = !request.readOnly() && loaded.writable() && !history && (record == null
                || !record.readOnly() && !plan.behaviour().lifecycle().readOnlyAfterSave());
        if (!editable && !request.readOnly() && record == null) throw records.denied(user);

        // Nobody knows from which entry a saved record was made. The values of another one would show and print it wrongly.
        Registration.Entry entry = record != null && request.entry() == null ? null : entry(plan, request.entry(), language);
        LaunchParameters parameters = LaunchParameters.accept(plan, entry, request.parameters() == null ? Map.of() : request.parameters());
        if (!parameters.refused().isEmpty()) warn(notices, language, "notice.parameters");
        RecordRef newest = records.newest(plan, request.demographicNo(), record);
        newer.ifPresent(found -> notices.add(new Notice("warning", found.sentence(messages, language, history ? "notice.older" : "notice.newer"), found.url())));
        Set<String> unavailable = unavailable(plan, record);
        DraftService.Offer draft = editable ? drafts.offer(Editors.account(user), plan, language, request.demographicNo(), record, unavailable) : null;

        Instant now = clock.instant();
        var base = new Opening(plan, entry == null ? null : entry.id(), page(plan, request.page(), entry, record), request.demographicNo(), appointment(request),
                now.atZone(clock.getZone()).toLocalDate(), clock.getZone(), language, parameters.values(), !editable, record, newest, outdated(plan, record),
                unavailable, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), null,
                draft == null ? List.of() : List.of(new Opening.KeptDraft(draft.base(), draft.saved(), draft.isPartly())), null);
        // Operations and facts know the record, so one that is meant for a new record cannot replace what this one holds.
        OperationContext call = base.call(user, null, null, base.day());
        Map<String, Object> chart = facts.read(call, PlanIndex.of(plan).facts());
        var filling = new Filling(base, chart, call, notices);
        filling.run(editable || record == null, editable && record != null);
        // Every visit of a mapped source can be edited. Without its date, a clinician could take the values of today for those of the visit.
        LocalDateTime visit = record == null ? null : record.created() == null ? record.edited() : record.created();
        if (newer.isPresent() && !filling.changes.isEmpty() && visit != null) warn(notices, language, "notice.chartOlder", visit.toLocalDate());
        Opening opening = filling.opening();
        var shown = new FormContext(opening.known(opening.page(), new WorkLimit()), new AnswerState(opening.shown()));
        Set<String> undecided = evaluator.undecided(shown);
        if (!undecided.isEmpty()) warn(notices, language, "rule.requiredUnknown.unreadable", messages.questions(plan, language, undecided));
        Set<String> copies = evaluator.undecidedCopies(shown);
        if (!copies.isEmpty()) warn(notices, language, "rule.unavailable.unreadable", messages.questions(plan, language, copies));
        var hidden = evaluator.hidden(shown);
        if (!hidden.isEmpty()) {
            notices.add(new Notice("info", messages.engine(language, "notice.hidden", messages.questions(plan, language, hidden))));
        }
        var offered = draft == null ? null
                : new OfferedDraft(draft.patch(), draft.saved().truncatedTo(ChronoUnit.SECONDS), DraftService.page(plan, draft.patch()), draft.notice());
        return new Opened(opening, now, editable, filling.changes, List.copyOf(notices), offered, links(opening, call), operations.denied(plan, user, request.demographicNo()));
    }

    /**
     * Read just the saved answers and identity for a corrected copy. No opening operations, draft, prefill,
     * chart refresh or recalculation. The approved report must be independent of live clinical data.
     */
    Opening forCorrection(LoggedInInfo user, FormPlan plan, StoredRecord record) {
        LocalDate day = LocalDate.now(clock);
        var call = new OperationContext(user, plan.id(), record.demographicNo(), null, day, clock.getZone(), record.ref(), null, true, plan.right());
        return new Opening(plan, null, null, record.demographicNo(), null, day, clock.getZone(), messages.language(plan, user.getLocale()), Map.of(),
                true, record, record.ref(), outdated(plan, record), unavailable(plan, record), Map.of(), Map.of(),
                facts.read(call, ReportRenderer.IDENTITY), Map.of(), Map.of(), Map.of(), null, List.of(), null);
    }

    /** Results that the clinician accepted at the last save although they do not belong to the answers beside them. */
    private Map<Place, Missing> outdated(FormPlan plan, StoredRecord record) {
        if (record == null) return Map.of();
        var found = new LinkedHashMap<Place, Missing>();
        deliveries.find(record.demographicNo(), record.ref(), Evidence.EFFECT).map(entry -> Evidence.read(entry.result()).outdated()).orElse(Map.of())
                .forEach((place, state) -> {
                    Question question = plan.questions().get(place.item());
                    if (question != null && (question.group() == null) == (place.row() == null)) found.put(place, state);
                });
        return found;
    }

    private RecordLoader.Loaded find(LoggedInInfo user, OpenRequest request, List<Notice> notices) throws FormRefusal {
        String wanted = request.record();
        if (wanted != null && !Set.of("new", "latest", "latestOrNew").contains(wanted)) {
            if (!NUMBER.matcher(wanted).matches() || Long.parseLong(wanted) > Integer.MAX_VALUE) throw records.notFound(user);
            return records.load(user, request.demographicNo(), request.formId(), request.source(), Integer.parseInt(wanted));
        }
        RecordLoader.Loaded fresh = "latest".equals(wanted) ? null : records.forNewRecord(user, request.demographicNo(), request.formId());
        if (fresh != null && ("new".equals(wanted) || wanted == null && !fresh.plan().registration().longitudinal())) return fresh;
        RecordLoader.Latest latest = records.latest(user, request.demographicNo(), request.formId());
        String language = RecordLoader.language(user);
        // The records of a merged chart belong to its own number and are opened from there. They never take the place of the patient's own.
        if (latest.merged() != null) {
            if (latest.own() == null && fresh == null) throw new FormRefusal(Code.NOT_FOUND, messages.engine(language, "notice.merged"));
            LocalDateTime edited = latest.merged().edited();
            notices.add(new Notice("warning", latest.own() == null || edited == null ? messages.engine(language, "notice.merged")
                    : messages.engine(language, "notice.mergedNewer", edited.toLocalDate()), latest.merged().url()));
        }
        HistoryEntry entry = latest.own();
        if (entry == null) {
            if (fresh == null) throw records.notFound(user);
            return fresh;
        }
        if (entry.problem() != null) throw new FormRefusal(Code.UNAVAILABLE, entry.problem().clinical());
        return records.load(user, request.demographicNo(), request.formId(), entry.ref().source(), entry.ref().id());
    }

    private Registration.Entry entry(FormPlan plan, String wanted, String language) throws FormRefusal {
        List<Registration.Entry> entries = plan.registration().entries();
        if (wanted == null) return entries.isEmpty() ? null : entries.getFirst();
        return entries.stream().filter(entry -> entry.id().equals(wanted)).findFirst()
                .orElseThrow(() -> new FormRefusal(Code.INVALID, messages.engine(language, "refusal.invalid")));
    }

    /** The page that the address, the entry or the last save names. Null when none does: the page itself then chooses, and the package can have a rule for it. */
    private static String page(FormPlan plan, String wanted, Registration.Entry entry, StoredRecord record) {
        Set<String> known = plan.pages().stream().map(Page::id).collect(Collectors.toSet());
        return Stream.of(wanted, entry == null ? null : entry.page(), record == null ? null : record.page())
                .filter(page -> page != null && known.contains(page)).findFirst().orElse(null);
    }

    /** A question without a place at this site, or with a stored text that is damaged, is not an unanswered one. */
    private Set<String> unavailable(FormPlan plan, StoredRecord record) {
        var questions = new HashSet<>(records.backend(plan).unavailable(plan));
        if (record != null) questions.addAll(record.unreadable());
        return questions;
    }

    /** An appointment of another patient is ignored: its date and reason must not reach this chart. */
    private Integer appointment(OpenRequest request) {
        if (request.appointmentNo() == null || request.appointmentNo() <= 0) return null;
        var found = appointments.find(request.appointmentNo());
        return found == null || found.getDemographicNo() != request.demographicNo() ? null : request.appointmentNo();
    }

    /** The links of a window as an opening at this moment would give them to this user. */
    Map<String, String> links(LoggedInInfo user, Opening opening) {
        return links(opening, opening.call(user, null, null, opening.day()));
    }

    private Map<String, String> links(Opening opening, OperationContext call) {
        var context = new FormContext(opening.known(opening.page(), new WorkLimit()), new AnswerState(opening.shown()));
        var links = new LinkedHashMap<String, String>();
        opening.plan().behaviour().links().forEach((name, link) -> {
            var with = new HashMap<String, Object>();
            if (link.asset() != null) {
                with.put("manifest", opening.plan().manifest());
                with.put("path", link.asset());
            }
            try {
                link.with().forEach((parameter, value) -> {
                    // A value that is missing stays in the list: the address must not lead to something more general.
                    with.put(parameter, context.unavailable(value) == null ? value.evaluate(context) : null);
                });
                catalogue.url(link.to(), with, call).ifPresent(url -> links.put(name, url));
            } catch (RuntimeException failure) {
                // A form is usable without a link. The class is enough to find the cause.
                MiscUtils.getLogger().error("Link {} of form {} failed: {}", name, opening.plan().id(), failure.getClass().getName());
            }
        });
        return links;
    }

    private void warn(List<Notice> notices, String language, String key, Object... arguments) {
        notices.add(new Notice("warning", messages.engine(language, key, arguments)));
    }

    /** Everything that is shown on top of the stored answers. */
    private final class Filling {
        private final Opening base;
        private final FormPlan plan;
        private final Map<String, Object> chart;
        private final OperationContext call;
        private final List<Notice> notices;
        private final Map<String, OperationResult> results = new LinkedHashMap<>();
        private Map<String, Map<String, Object>> asked = Map.of();
        private final Map<String, String> waiting = new HashMap<>();
        private final Map<String, Answer> refresh = new LinkedHashMap<>();
        private final List<ChartChange> changes = new ArrayList<>();
        private final Map<Place, Missing> outdated;
        /** Questions that stay empty because chart information behind them could not be read, by its state. */
        private final Map<Missing, Set<String>> unknown = new EnumMap<>(Missing.class);
        private final Set<String> shortened = new LinkedHashSet<>();
        private final Set<String> replaced = new LinkedHashSet<>();
        private final Set<String> leftOut = new LinkedHashSet<>();
        private final WorkLimit limit = new WorkLimit();
        private final AnswerState state;
        private Map<String, Answer> initial = Map.of();

        private Filling(Opening base, Map<String, Object> chart, OperationContext call, List<Notice> notices) {
            this.base = base;
            this.plan = base.plan();
            this.chart = chart;
            this.call = call;
            this.notices = notices;
            this.state = new AnswerState(base.stored());
            this.outdated = new LinkedHashMap<>(base.outdated());
        }

        private void run(boolean fill, boolean compareWithChart) {
            // Values that an operation can use come first, then the operations, then what is made of their results.
            Set<String> late = afterOperations();
            if (fill) prefill(item -> !late.contains(item));
            asked = operations.load(context(state), call, results);
            if (fill) prefill(late::contains);
            if (base.record() == null) live();
            tell("notice.prefill.");
            if (base.record() != null) {
                FormContext stored = context(state);
                evaluator.contradictions(new Evaluation(stored, stored, Map.of(), Set.of(), Map.of()))
                        .forEach(names -> warn(notices, base.language(), "notice.contradiction", names));
            }
            if (fill) calculate();
            if (compareWithChart) recalculate();
            if (compareWithChart) live();
            if (compareWithChart && base.changesRelease()) reviewScores();
            tellLengths();
            if (compareWithChart) {
                compare();
                tell("notice.compare.");
            }
            var shown = new LinkedHashMap<String, Answer>();
            state.answers().values().forEach((item, answer) -> {
                if (!answer.equals(base.stored().values().get(item))) shown.put(item, answer);
            });
            initial = shown;
        }

        private Opening opening() {
            return base.filled(chart, results, asked, outdated, initial, waiting, refresh);
        }

        private FormContext context(AnswerState answers) {
            // The results are read through this map, so an operation sees those that were loaded before it.
            return new FormContext(new FormContext.Known(plan, base.stored(), chart, results, base.parameters(),
                    FormContext.record(plan, base.record(), base.readOnly(), base.page()), null, base.zone(), base.language(), base.unavailable(), limit), answers);
        }

        /** One sentence for each reason, so that nobody takes an empty question for an empty chart. */
        private void tell(String key) {
            unknown.forEach((state, items) -> warn(notices, base.language(), key + PlanEvaluator.name(state), messages.questions(plan, base.language(), items)));
            unknown.clear();
        }

        /** Nothing from the chart is cut or left out without a word. */
        private void tellLengths() {
            if (!replaced.isEmpty()) warn(notices, base.language(), "notice.chartCharacters", messages.questions(plan, base.language(), replaced));
            if (!shortened.isEmpty()) warn(notices, base.language(), "notice.chartCut", messages.questions(plan, base.language(), shortened));
            if (!leftOut.isEmpty()) warn(notices, base.language(), "notice.chartLeftOut", messages.questions(plan, base.language(), leftOut));
        }

        private boolean isUnknown(String item, Missing state) {
            if (state != null) unknown.computeIfAbsent(state, _ -> new LinkedHashSet<>()).add(item);
            return state != null;
        }

        /** Questions that have a prefill made of the result of an operation. */
        private Set<String> afterOperations() {
            var late = new HashSet<String>();
            plan.behaviour().prefill().stream().filter(prefill -> usesResult(prefill.value()) || usesResult(prefill.when()))
                    .forEach(prefill -> late.add(prefill.item()));
            return late;
        }

        private boolean usesResult(Expression expression) {
            return expression != null && expression.references().stream().anyMatch(reference -> reference.kind() == Kind.RESULT
                    || reference.kind() == Kind.DERIVED && usesResult(plan.behaviour().derived().get(reference.name())));
        }

        /**
         * A new record takes every prefill. A saved record only takes those of a page that nobody has filled in yet.
         * The first one that applies to a question decides. When nobody can tell whether it applies, no later one takes its place.
         */
        private void prefill(Predicate<String> now) {
            Set<String> open = openPages(PlanIndex.of(plan).givenByTheForm());
            var decided = new HashSet<String>();
            FormContext context = context(state);
            for (Behaviour.Prefill prefill : plan.behaviour().prefill()) {
                Question question = plan.questions().get(prefill.item());
                if (base.unavailable().contains(prefill.item()) || question.group() != null || !now.test(prefill.item()) || decided.contains(prefill.item())) continue;
                if (base.record() != null && !("page".equals(prefill.record()) && open.contains(question.page())
                        && !AnswerValues.isRecorded(base.stored().values().get(prefill.item())))) continue;
                Missing missing = context.unavailable(prefill.when());
                if (missing == null && prefill.when() != null && !Boolean.TRUE.equals(prefill.when().evaluate(context))) continue;
                decided.add(prefill.item());
                if (isUnknown(prefill.item(), missing != null ? missing : context.unavailable(prefill.value()))) continue;
                Object value = prefill.value().evaluate(context);
                if (value == null) {
                    if (prefill.missing() != null) notices.add(new Notice("warning", messages.text(plan, base.language(), prefill.missing(), context)));
                    continue;
                }
                Answer answer = fitting(question, AnswerValues.answer(question, value, state.get(prefill.item())), prefill.overflow());
                if (answer == null) continue;
                state.set(prefill.item(), answer);
                if ("page".equals(prefill.record())) waiting.put(prefill.item(), question.page());
                if ("offered".equals(prefill.record())) waiting.put(prefill.item(), "");
            }
        }

        /**
         * Pages without any recorded answer.
         *
         * @param ignored questions that do not count, because their answers say nothing about whether somebody has filled in the page
         */
        private Set<String> openPages(Set<String> ignored) {
            var open = new HashSet<String>();
            plan.pages().forEach(page -> open.add(page.id()));
            for (Question question : plan.questions().values()) {
                if (ignored.contains(question.linkId())) continue;
                boolean answered = question.group() == null ? AnswerValues.isAnswer(base.stored().values().get(question.linkId()))
                        : !base.stored().rows().getOrDefault(question.group(), List.of()).isEmpty();
                if (answered) open.remove(question.page());
            }
            return open;
        }

        private Answer fitting(Question question, Answer given, String overflow) {
            Answer answer = supported(question, given);
            if (!answer.equals(given)) replaced.add(question.linkId());
            AnswerValues.Broken broken = AnswerValues.broken(question, answer);
            if (broken == null) return answer;
            String name = messages.question(plan, base.language(), question.linkId(), 0);
            if (!"length".equals(broken.key())) {
                warn(notices, base.language(), "notice.chartUnusable", name);
                return null;
            }
            int limit = question.maxLength();
            String text = answer.text();
            return switch (overflow == null ? "refuse" : overflow) {
                case "cut", "ellipsis" -> {
                    shortened.add(question.linkId());
                    yield shortened(question, answer, overflow);
                }
                case "blank" -> {
                    leftOut.add(question.linkId());
                    yield null;
                }
                default -> {
                    // Shown in full. The save refuses it until the clinician has decided what to leave out.
                    warn(notices, base.language(), "notice.chartTooLong", name, limit, AnswerValues.length(text));
                    yield answer;
                }
            };
        }

        /** An older table cannot hold every character. In a copy that nobody can edit, that must not make the form impossible to save. */
        private Answer supported(Question question, Answer answer) {
            if (!question.readOnly() || !answer.isRecorded() || answer.text() == null) return answer;
            return Answer.of(records.backend(plan).supported(plan, question.linkId(), answer.text()));
        }

        /** The answer as the record can hold it, where the package allows to shorten it. */
        private static Answer shortened(Question question, Answer answer, String overflow) {
            if (!"cut".equals(overflow) && !"ellipsis".equals(overflow)) return answer;
            AnswerValues.Broken broken = AnswerValues.broken(question, answer);
            if (broken == null || !"length".equals(broken.key())) return answer;
            String text = answer.text();
            return Answer.of("cut".equals(overflow) ? text.substring(0, text.offsetByCodePoints(0, question.maxLength()))
                    : text.substring(0, text.offsetByCodePoints(0, question.maxLength() - 1)) + ELLIPSIS);
        }

        /** Results that follow from the prefilled values. Opening a record never touches a result whose answers it holds. */
        private void calculate() {
            var filled = new AnswerState(state.answers());
            if (base.record() == null) {
                evaluator.settle(Evaluation.ofNewRecord(context(new AnswerState(Answers.EMPTY)), context(filled)));
            } else {
                evaluator.settle(new Evaluation(context(new AnswerState(base.stored())), context(filled), Map.of(), Set.of(), Map.of()));
            }
            if (base.record() == null) {
                filled.answers().values().forEach(state::set);
                return;
            }
            Set<String> open = openPages(Set.of());
            var prefilled = new HashSet<>(waiting.keySet());
            Map<String, Set<String>> sources = PlanEvaluator.sourcesOfResults(plan);
            for (String item : plan.behaviour().order()) {
                Question question = plan.questions().get(item);
                if (question == null || question.group() != null || !AnswerValues.isRecorded(filled.get(item))) continue;
                Behaviour.Calculation calculation = plan.behaviour().calculations().get(item);
                // A copy that does not apply now has kept its answer.
                boolean typed = calculation != null && !calculation.locked() && AnswerValues.isRecorded(base.stored().values().get(item));
                boolean follows = !Collections.disjoint(sources.getOrDefault(item, Set.of()), prefilled);
                if (follows && !typed) prefilled.add(item);
                if (follows && !typed || calculation != null && open.contains(question.page())) state.set(item, filled.get(item));
            }
        }

        /**
         * A result that did not belong to its answers and can be calculated again now. It becomes a suggestion, because opening
         * a record does not change what was recorded. When it is the same as before, nothing is wrong with it any more.
         */
        private void recalculate() {
            if (outdated.isEmpty()) return;
            for (String item : plan.behaviour().order()) {
                Behaviour.Calculation calculation = plan.behaviour().calculations().get(item);
                Place place = Place.of(item);
                if (calculation == null || !calculation.automatic() || !outdated.containsKey(place)) continue;
                FormContext context = context(state);
                // A result that was made of this one waits for it.
                var behind = new LinkedHashMap<>(outdated);
                behind.keySet().removeIf(each -> waiting.containsKey(each.item()));
                Missing missing = new Evaluation(context, context, Map.of(), Set.of(), behind).unknown(calculation.value(), null);
                Object value = missing == null ? calculation.value().evaluate(context) : null;
                if (value == null) continue;
                Question question = plan.questions().get(item);
                Answer answer = AnswerValues.answer(question, value, base.stored().values().get(item));
                if (AnswerValues.broken(question, answer) != null) continue;
                if (AnswerValues.sameValue(question, base.stored().values().get(item), answer)) {
                    outdated.remove(place);
                } else {
                    state.set(item, answer);
                    waiting.put(item, "");
                }
            }
        }

        /**
         * An explicit change of presenter can correct a formula even though none of its inputs has changed. Offer a result
         * only for a locked score based entirely on recorded, readable, single answers. Never use a prefill, a lookup,
         * another calculation or the current chart to reconstruct the earlier visit. Acceptance follows the ordinary
         * suggestion path and the save also requires confirmation of the change of release.
         */
        private void reviewScores() {
            warn(notices, base.language(), "notice.releaseReview", plan.release());
            var original = context(new AnswerState(base.stored()));
            var uncertain = new LinkedHashSet<String>();
            for (Behaviour.Calculation calculation : plan.behaviour().calculations().values()) {
                String item = calculation.item();
                Question question = plan.questions().get(item);
                if (!calculation.automatic() || !calculation.locked() || question.type() != Question.Type.DECIMAL
                        || question.group() != null || question.isHidden()) continue;
                Answer before = base.stored().values().get(item);
                if (before == null || before.state() != Answer.State.VALUE) continue;
                var sources = calculation.value().references();
                if (sources.isEmpty() || !recorded(item) || sources.stream().anyMatch(ref -> ref.kind() != Kind.ITEM
                        || plan.behaviour().calculations().containsKey(ref.name()) || !recorded(ref.name()))) {
                    uncertain.add(item);
                    continue;
                }
                Object value = calculation.value().evaluate(original);
                Answer proposed = value == null ? null : AnswerValues.answer(question, value, before);
                if (proposed == null || AnswerValues.broken(question, proposed) != null) {
                    uncertain.add(item);
                } else if (!AnswerValues.sameValue(question, before, proposed)) {
                    warn(notices, base.language(), "notice.scoreReview", messages.question(plan, base.language(), item, 0), before.text(), proposed.text());
                    state.set(item, proposed);
                    waiting.put(item, "");
                }
            }
            if (!uncertain.isEmpty()) warn(notices, base.language(), "notice.scoreUnknown", messages.questions(plan, base.language(), uncertain));
        }

        private boolean recorded(String item) {
            Answer saved = base.stored().values().get(item);
            return saved != null && saved.state() == Answer.State.VALUE && saved.equals(state.get(item))
                    && !base.unavailable().contains(item) && !outdated.containsKey(Place.of(item))
                    && !plan.behaviour().live().containsKey(item) && !waiting.containsKey(item)
                    && AnswerValues.broken(plan.questions().get(item), saved) == null;
        }

        /** The chart value replaces the copy in the record when the form is saved, and fills a new record. A failed read is not an empty chart. */
        private void live() {
            FormContext context = context(state);
            plan.behaviour().live().forEach((item, expression) -> {
                Missing missing = context.unavailable(expression);
                if (missing != null) {
                    // A saved record still shows its copy. In a new one the box is empty, and the clinician has to know why.
                    if (base.record() == null) isUnknown(item, missing);
                    return;
                }
                Question question = plan.questions().get(item);
                Object value = expression.evaluate(context);
                // The clinician cannot shorten what he cannot edit, so a long text must not make the form impossible to save.
                // A part of a health number is the number of somebody else, and a part of a code another code, so the box is empty then, also when an earlier number was in it.
                boolean isNumber = expression.readsNumber();
                Answer answer = value == null ? Answer.NULL
                        : fitting(question, AnswerValues.answer(question, value, state.get(item)), !question.readOnly() ? null : isNumber ? "blank" : "cut");
                if (answer == null && isNumber && leftOut.contains(item)) answer = Answer.NULL;
                if (answer != null && !AnswerValues.sameValue(question, state.get(item), answer)) state.set(item, answer);
            });
        }

        private void compare() {
            Behaviour.ChartRefresh offered = plan.behaviour().chartRefresh();
            if (offered == null) return;
            FormContext context = context(state);
            for (Behaviour.RefreshItem each : offered.items()) {
                Question question = plan.questions().get(each.item());
                if (base.unavailable().contains(each.item()) || isUnknown(each.item(), context.unavailable(each.value()))) continue;
                Object value = each.value().evaluate(context);
                // Nothing in the chart is no reason to offer to erase what was recorded.
                if (value == null) continue;
                // The record holds the shortened text. That alone is no difference to the chart.
                String overflow = plan.behaviour().prefill().stream().filter(prefill -> prefill.item().equals(each.item()) && prefill.overflow() != null)
                        .map(Behaviour.Prefill::overflow).findFirst().orElse(null);
                Answer answer = shortened(question, supported(question, AnswerValues.answer(question, value, state.get(each.item()))), overflow);
                if (AnswerValues.sameValue(question, state.get(each.item()), answer)) continue;
                if (AnswerValues.broken(question, answer) != null) {
                    warn(notices, base.language(), "notice.chartUnusable", messages.question(plan, base.language(), each.item(), 0));
                    continue;
                }
                String label = each.label() == null ? messages.question(plan, base.language(), each.item(), 0)
                        : messages.text(plan, base.language(), each.label(), context);
                changes.add(new ChartChange(each.item(), label, messages.answer(question, base.language(), state.get(each.item())),
                        messages.answer(question, base.language(), answer), answer));
                // A warning only informs. The clinician changes the answer by hand.
                if (!"warn".equals(offered.mode())) refresh.put(each.item(), answer);
            }
        }
    }
}
