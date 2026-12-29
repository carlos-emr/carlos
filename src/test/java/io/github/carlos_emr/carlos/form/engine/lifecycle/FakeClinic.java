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

import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationContext;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.DeliveryStore;
import io.github.carlos_emr.carlos.form.engine.store.DraftStore;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend;
import io.github.carlos_emr.carlos.form.engine.store.FormLedger;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.Revision;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A clinic with FAKE patients: the real services of the lifecycle in front of the stores of a database, or of stores in
 * memory that take part in a transaction, so that a rollback is visible.
 */
final class FakeClinic {
    static final int PATIENT = FakeForms.CHART;
    static final int OTHER_PATIENT = 8;

    /** Facts that only this clinic has. */
    private static final Map<String, ValueType> OWN_FACTS = Map.of("chart.weight", ValueType.DECIMAL, "chart.packs", ValueType.DECIMAL, "chart.smoker", ValueType.TEXT,
            "chart.hint", ValueType.TEXT, "chart.note", ValueType.TEXT, "patient.name", ValueType.TEXT);

    /** Everything that a transaction can change. */
    private static final class Tables {
        private final Map<RecordRef, StoredRecord> records = new LinkedHashMap<>();
        private final Map<RecordRef, RecordRef> successors = new HashMap<>();
        private final List<FormLedger.Receipt> receipts = new ArrayList<>();
        private final Map<String, DraftStore.Draft> drafts = new LinkedHashMap<>();
        private final List<DeliveryStore.Delivery> deliveries = new ArrayList<>();
        /** What operations wrote into other parts of the chart. */
        private final List<Map<String, Object>> chart = new ArrayList<>();

        private Tables copy() {
            var copy = new Tables();
            copy.records.putAll(records);
            copy.successors.putAll(successors);
            copy.receipts.addAll(receipts);
            copy.drafts.putAll(drafts);
            copy.deliveries.addAll(deliveries);
            copy.chart.addAll(chart);
            return copy;
        }
    }

    /** @param state everything that a refused request must leave as it was */
    record Stores(List<FormBackend> backends, RecordDirectory directory, FormLedger ledger, DraftStore drafts, DeliveryStore deliveries,
                  PlatformTransactionManager transactions, Supplier<Object> state) { }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-03-10T15:00:00Z");
        private ZoneId zone = ZoneOffset.UTC;

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            Objects.requireNonNull(zone, "zone");
            if (this.zone.equals(zone)) return this;
            return new Clock() {
                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return MovableClock.this.withZone(other);
                }

                @Override
                public Instant instant() {
                    return MovableClock.this.instant();
                }
            };
        }

        /** No two moments are the same. */
        @Override
        public Instant instant() {
            now = now.plusNanos(1_000);
            return now;
        }
    }

    private final class Transactions extends AbstractPlatformTransactionManager {
        private static final long serialVersionUID = 1L;
        private transient Tables before;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        /** As every real one, it joins the transaction that is open. */
        @Override
        protected boolean isExistingTransaction(Object transaction) {
            return TransactionSynchronizationManager.isActualTransactionActive();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            isolation = definition.getIsolationLevel();
            before = tables.copy();
            begun++;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (commitFailure == null) {
                committed++;
                return;
            }
            RuntimeException failure = commitFailure;
            commitFailure = null;
            if (!committedAnyway) undo();
            throw failure;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            undo();
        }

        private void undo() {
            var undone = new HashSet<>(tables.records.keySet());
            undone.removeAll(before.records.keySet());
            forms.undo(undone);
            tables = before;
        }
    }

    final FakeForms forms = new FakeForms();
    final Map<String, Object> facts = new HashMap<>();
    /** Where this clinic reads the facts of its charts, instead of {@link #facts}. */
    FactSource chart;
    final Map<String, FakeOperation> operations = new LinkedHashMap<>();
    final MockHttpSession session = new MockHttpSession();
    final List<ReportRequest> printed = new ArrayList<>();
    final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    final ProviderDao providers = mock(ProviderDao.class);
    final MovableClock clock = new MovableClock();
    LoggedInInfo user = user("101", 11);
    Tables tables = new Tables();
    int begun;
    int committed;
    int isolation;
    /** Thrown by the next append after it has written. */
    RuntimeException failAfterAppend;
    /** Thrown once by the next commit. */
    RuntimeException commitFailure;
    /** Whether the database has carried out that commit although nobody was told. */
    boolean committedAnyway;
    /** Every revision that a save handed to the store, also when it was rolled back. */
    final List<Revision> revisions = new ArrayList<>();
    /** What the database makes of a revision. */
    UnaryOperator<StoredRecord> readBack = UnaryOperator.identity();
    /** What the table holds for a question without an answer, such as 0 in the column of a flag. */
    final Map<String, String> storedAs = new LinkedHashMap<>();
    /** Room in the columns that the save fills by itself and that hold a number whole or not at all. */
    final Map<String, Integer> room = new HashMap<>();
    /** Thrown when the receipt is written. */
    RuntimeException failOnReceipt;
    /** What the table of the record makes of a text. Like most tables of the earlier program, it holds Western European letters only. */
    UnaryOperator<String> letters = text -> text.replaceAll("[^\\x00-\\xff]", "?");
    /** Questions for which this clinic has no place, because a table of its history does not exist. */
    final Set<String> withoutPlace = new HashSet<>();
    /** What keeps the database from saving with a presentation whose records can be read. */
    final Map<FormPlan, StorageMismatch> unwritable = new IdentityHashMap<>();
    /** Patient whose forms {@link #open} opens. */
    int patient = PATIENT;
    final FormLifecycle lifecycle;
    private final Stores stores;

    FakeClinic() {
        this(null);
    }

    /** @param given null for stores in memory */
    FakeClinic(Stores given) {
        stores = given == null ? new Stores(List.of(new Backend()), forms, new Ledger(), new Drafts(), new Deliveries(), new Transactions(), this::memory) : given;
        when(forms.security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenAnswer(call ->
                forms.grants.contains(call.getArgument(1) + ":" + call.getArgument(2)) && !forms.locked.contains(call.<Integer>getArgument(3)));
        when(forms.security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenAnswer(call ->
                forms.grants.contains(call.getArgument(1) + ":" + call.getArgument(2)) && !forms.locked.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(forms.security.isAllowedAccessToPatientRecord(any(), anyInt())).thenAnswer(call -> !forms.locked.contains(call.<Integer>getArgument(1)));
        when(providers.getProviderName(anyString())).thenAnswer(call -> "FAKE Dr " + call.getArgument(0));
        var messages = new MessageComposer();
        var evaluator = new PlanEvaluator(messages);
        var availability = new FormAvailability(forms, stores.backends());
        var records = new RecordLoader(forms, availability, forms.access(), forms.history(availability, stores.directory()), stores.directory(), stores.backends(), forms.security, providers, messages);
        var runner = new OperationRunner(new Catalogue(), forms.security, messages);
        var drafts = proxy(new DraftService(stores.drafts(), records, messages, clock));
        var opener = new RecordOpener(records, new Facts(), runner, new Catalogue(), evaluator, drafts, appointments, stores.deliveries(), messages, clock);
        var edits = new EditResolver(evaluator, messages);
        var saves = proxy(new SaveService(records, edits, evaluator, runner, stores.ledger(), stores.drafts(), stores.deliveries(), messages, clock));
        var invocations = proxy(new InvocationService(records, runner, stores.ledger(), stores.deliveries(), messages, clock));
        var reports = new ReportService(opener, records, edits, evaluator, request -> {
            printed.add(request);
            return "%PDF-FAKE".getBytes(StandardCharsets.US_ASCII);
        }, messages, clock);
        lifecycle = new FormLifecycleService(new Editors(messages), opener, records, saves, drafts, invocations, reports, messages);
    }

    /** The same kind of proxy that the application makes for {@code @Transactional}. */
    @SuppressWarnings("unchecked")
    private <T> T proxy(T service) {
        var factory = new ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(stores.transactions(), new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }

    static LoggedInInfo user(String provider, int account) {
        var user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider(provider));
        var security = new Security();
        security.setSecurityNo(account);
        user.setLoggedInSecurity(security);
        user.setLocale(Locale.CANADA);
        return user;
    }

    /** The form as this clinic would install it. The operations that it uses have to be known before. */
    FormPlan compile(String form) {
        return AuthoredForm.compile(form, new Facts(), new Catalogue());
    }

    FormPlan install(String form) {
        return install(compile(form));
    }

    FormPlan install(FormPlan plan) {
        forms.active.put(plan.id(), plan);
        forms.releases.put(plan.manifest(), plan);
        String source = plan.numbering();
        // No store writes a record of a source that the site does not describe and grant.
        if (!source.equals(plan.id()) && forms.source(source).isEmpty()) {
            forms.describe(source);
            forms.granted.put(plan.manifest(), Set.of(source));
        }
        return plan;
    }

    void day(String date) {
        clock.now = Instant.parse(date + "T15:00:00Z");
    }

    /** @param zone the one of the clinic */
    void moment(String instant, String zone) {
        clock.now = Instant.parse(instant);
        clock.zone = ZoneId.of(zone);
    }

    // What a clinician does

    OpenedForm open(String form, String record) throws FormRefusal {
        return lifecycle.open(user, session, new OpenRequest(form, patient, record, null, null, null, null, Map.of(), false));
    }

    static Edit edit(String token) {
        return new Edit(token);
    }

    SaveOutcome save(Edit edit) throws FormRefusal {
        return lifecycle.save(user, session, edit.request());
    }

    /** The refusal of a save that must not succeed, together with proof that nothing was written. */
    FormRefusal refused(Edit edit) {
        Object before = stores.state().get();
        try {
            save(edit);
        } catch (FormRefusal refusal) {
            if (!before.equals(stores.state().get())) throw new AssertionError("A refused save has written something");
            return refusal;
        }
        throw new AssertionError("The save was not refused");
    }

    /** What a request answers inside an open transaction of its caller, which rolls it back afterwards. Null when it was not refused. */
    FormRefusal refusalInside(ThrowingCallable request) {
        var caller = new TransactionTemplate(stores.transactions());
        caller.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return caller.execute(status -> {
            status.setRollbackOnly();
            return catchThrowableOfType(FormRefusal.class, request);
        });
    }

    private Object memory() {
        return List.of(Map.copyOf(tables.records), List.copyOf(tables.receipts), List.copyOf(tables.chart), List.copyOf(tables.deliveries), Map.copyOf(tables.drafts));
    }

    List<StoredRecord> records() {
        return List.copyOf(tables.records.values());
    }

    List<FormLedger.Receipt> receipts() {
        return tables.receipts;
    }

    List<Map<String, Object>> chart() {
        return tables.chart;
    }

    List<DeliveryStore.Delivery> deliveries() {
        return tables.deliveries;
    }

    Map<String, DraftStore.Draft> drafts() {
        return tables.drafts;
    }

    /** A record as another program or an earlier release left it. */
    RecordRef existing(FormPlan plan, Map<String, Answer> values, Map<String, List<Answers.Row>> rows) {
        return new Backend().store(plan, PATIENT, null, new Answers(values, rows), "101", plan.manifest(), null, null).ref();
    }

    /** A record with a stored text that nobody can read. */
    void damaged(FormPlan plan, Map<String, Answer> values, Set<String> unreadable) {
        RecordRef ref = existing(plan, values, Map.of());
        StoredRecord from = tables.records.get(ref);
        tables.records.put(ref, new StoredRecord(ref, from.demographicNo(), from.author(), from.created(), from.edited(), from.manifest(), from.origin(), from.answers(),
                List.of(new StoredRecord.Undisplayed("drugs", "FAKE drugs", "FAKE [{")), from.fingerprint(), true, true, null, from.beginning(), null, unreadable));
    }

    /** The row of a record disappears, as when somebody restores a part of the database. */
    void lose(int id) {
        tables.records.keySet().removeIf(ref -> ref.id() == id);
    }

    /** A record in a table of the earlier program. */
    void inSource(String source, int id, Map<String, Answer> values) {
        var ref = new RecordRef(source, id);
        LocalDateTime day = LocalDateTime.parse("2020-01-02T09:00:00");
        tables.records.put(ref, new StoredRecord(ref, PATIENT, "101", day, day, null, "oscar19", new Answers(values, Map.of()), List.of(), "print-" + source + id, true, false, null, StoredRecord.Beginning.EARLIER_PROGRAM));
    }

    /** Builds one save request. */
    static final class Edit {
        private final String token;
        private final Map<String, Answer> values = new LinkedHashMap<>();
        private final Map<String, List<Answers.Row>> rows = new LinkedHashMap<>();
        private final Set<String> accepted = new LinkedHashSet<>();
        private final Set<String> refresh = new LinkedHashSet<>();
        private String submission = "save";
        private String page;
        private boolean timed;
        private boolean keepDraft;
        String receipt = UUID.randomUUID().toString();

        private Edit(String token) {
            this.token = token;
        }

        /** {@code null} clears the answer. */
        Edit set(String item, Object value) {
            values.put(item, value == null ? Answer.NULL : Answer.of(value.toString()));
            return this;
        }

        Edit rows(String group, Answers.Row... list) {
            rows.put(group, List.of(list));
            return this;
        }

        Edit accept(String... ids) {
            accepted.addAll(List.of(ids));
            return this;
        }

        Edit refresh(String... items) {
            refresh.addAll(List.of(items));
            return this;
        }

        Edit page(String id) {
            page = id;
            return this;
        }

        Edit complete() {
            submission = "saveExit";
            return this;
        }

        Edit submission(String name) {
            submission = name;
            return this;
        }

        Edit timed() {
            timed = true;
            return this;
        }

        Edit keepDraft() {
            keepDraft = true;
            return this;
        }

        Edit receipt(String id) {
            receipt = id;
            return this;
        }

        AnswerPatch patch() {
            return new AnswerPatch(values, rows);
        }

        SaveRequest request() {
            return new SaveRequest(token, receipt, submission, page, patch(), Set.copyOf(accepted), Set.copyOf(refresh), timed, keepDraft);
        }
    }

    static Answers.Row row(String key, Object... values) {
        var answers = new LinkedHashMap<String, Answer>();
        for (int i = 0; i < values.length; i += 2) answers.put(values[i].toString(), values[i + 1] == null ? Answer.NULL : Answer.of(values[i + 1].toString()));
        return new Answers.Row(key, answers);
    }

    static Map<String, Answer> values(Object... values) {
        return row("", values).values();
    }

    // Stores

    /** Like the stores, which refuse a transaction that cannot write. */
    static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("No write transaction");
        }
    }

    private final class Backend implements FormBackend {
        @Override
        public boolean supports(FormPlan plan) {
            return true;
        }

        @Override
        public void verify(FormPlan plan) throws StorageMismatch {
            if (unwritable.containsKey(plan)) throw unwritable.get(plan);
        }

        @Override
        public void verifyReadable(FormPlan plan) { }

        @Override
        public Set<String> withheld(FormPlan plan, Map<String, String> values) {
            return room.entrySet().stream().filter(column -> values.get(column.getKey()) != null && values.get(column.getKey()).length() > column.getValue())
                    .map(Map.Entry::getKey).collect(Collectors.toSet());
        }

        @Override
        public Optional<StoredRecord> latest(FormPlan plan, int demographicNo) {
            return tables.records.values().stream().filter(record -> record.demographicNo() == demographicNo && record.ref().source().equals(plan.numbering()))
                    .reduce((_, second) -> second);
        }

        @Override
        public String supported(FormPlan plan, String linkId, String text) {
            return letters.apply(text);
        }

        @Override
        public Set<String> unavailable(FormPlan plan) {
            return withoutPlace;
        }

        @Override
        public Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref) {
            return Optional.ofNullable(tables.records.get(ref)).filter(record -> record.demographicNo() == demographicNo);
        }

        @Override
        public RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref) {
            RecordRef newest = ref;
            while (tables.successors.containsKey(newest)) newest = tables.successors.get(newest);
            return newest;
        }

        @Override
        public Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref) {
            requireTransaction();
            return read(plan, demographicNo, ref);
        }

        @Override
        public StoredRecord append(FormPlan plan, Revision revision) {
            requireTransaction();
            revisions.add(revision);
            StoredRecord saved = store(plan, revision.demographicNo(), revision.base(), keyed(plan, revision.answers()), revision.providerNo(), plan.manifest(), revision.complete(), revision.page());
            if (failAfterAppend != null) throw failAfterAppend;
            return readBack.apply(saved);
        }

        @Override
        public List<Difference> unexplained(FormPlan plan, Revision revision, List<Difference> differences) {
            return differences.stream().filter(each -> AnswerValues.isRecorded(each.sent()) || !storedAs.containsKey(each.linkId())
                    || !Answer.of(storedAs.get(each.linkId())).equals(each.stored())).toList();
        }

        private Map<String, Answer> stored(FormPlan plan, String group, Map<String, Answer> answers) {
            var values = new LinkedHashMap<>(answers);
            storedAs.forEach((item, text) -> {
                if (Objects.equals(plan.questions().get(item).group(), group) && !AnswerValues.isRecorded(values.get(item))) values.put(item, Answer.of(text));
            });
            return values;
        }

        /** The store gives new rows their permanent keys. */
        private Answers keyed(FormPlan plan, Answers answers) {
            var rows = new LinkedHashMap<String, List<Answers.Row>>();
            answers.rows().forEach((group, list) -> {
                int next = list.stream().map(Answers.Row::key).filter(key -> !key.startsWith("new-")).mapToInt(Integer::parseInt).max().orElse(0);
                var keyed = new ArrayList<Answers.Row>();
                for (Answers.Row row : list) keyed.add(new Answers.Row(row.key().startsWith("new-") ? Integer.toString(++next) : row.key(), stored(plan, group, row.values())));
                rows.put(group, keyed);
            });
            return new Answers(stored(plan, null, answers.values()), rows);
        }

        private StoredRecord store(FormPlan plan, int patient, StoredRecord base, Answers answers, String author, String manifest, Boolean complete, String page) {
            var ref = new RecordRef(plan.numbering(), tables.records.size() + 1);
            var now = LocalDateTime.now(clock).plusSeconds(ref.id());
            var record = new StoredRecord(ref, patient, base == null ? author : base.author(), base == null ? now : base.created(), now, manifest, base == null ? "carlos" : base.origin(), answers,
                    List.of(), "print-" + ref.id(), true, false, complete,
                    base == null ? new StoredRecord.Beginning(manifest, plan.release()) : base.beginning(), page, Set.of(), "carlos");
            tables.records.put(ref, record);
            if (base != null) tables.successors.put(base.ref(), ref);
            // Only the list of the chart, which is read outside of a transaction.
            if (ref.source().equals(plan.id())) forms.saved(ref, plan.id(), manifest, now.toString(), author);
            else forms.savedInSource(ref, plan.id(), manifest, now.toString(), author);
            return record;
        }
    }

    private final class Ledger implements FormLedger {
        @Override
        public void lockPatient(int demographicNo) {
            requireTransaction();
        }

        @Override
        public Optional<Receipt> receipt(UUID id) {
            requireTransaction();
            return tables.receipts.stream().filter(receipt -> receipt.id().equals(id)).findFirst();
        }

        @Override
        public void write(Receipt receipt) {
            requireTransaction();
            if (receipt(receipt.id()).isPresent()) throw new IllegalStateException("Duplicate receipt");
            tables.receipts.add(receipt);
            if (failOnReceipt != null) throw failOnReceipt;
        }
    }

    private final class Drafts implements DraftStore {
        private static String key(int account, int patient, String form, RecordRef base) {
            return account + "/" + patient + "/" + form + "/" + (base == null ? "" : base.id());
        }

        @Override
        public List<Draft> find(int securityNo, int demographicNo, String formId) {
            return tables.drafts.entrySet().stream().filter(entry -> entry.getKey().startsWith(securityNo + "/" + demographicNo + "/" + formId + "/"))
                    .map(Map.Entry::getValue).toList().reversed();
        }

        @Override
        public void keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft) {
            requireTransaction();
            tables.drafts.remove(key(securityNo, demographicNo, formId, draft.base()));
            tables.drafts.put(key(securityNo, demographicNo, formId, draft.base()), draft);
        }

        @Override
        public void discard(int securityNo, int demographicNo, String formId, RecordRef base) {
            requireTransaction();
            tables.drafts.remove(key(securityNo, demographicNo, formId, base));
        }
    }

    private final class Deliveries implements DeliveryStore {
        @Override
        public List<Delivery> find(UUID receipt) {
            return tables.deliveries.stream().filter(delivery -> delivery.receipt().equals(receipt)).toList();
        }

        @Override
        public Optional<Delivery> find(int demographicNo, RecordRef record, String effect) {
            return tables.deliveries.stream().filter(delivery -> delivery.demographicNo() == demographicNo && record.equals(delivery.record())
                    && effect.equals(delivery.effect())).reduce((_, second) -> second);
        }

        @Override
        public void write(Delivery delivery) {
            requireTransaction();
            tables.deliveries.add(delivery);
        }
    }

    // Chart

    private final class Facts implements FactSource {
        @Override
        public ValueType type(String name) {
            return OWN_FACTS.containsKey(name) ? OWN_FACTS.get(name) : DeclaredOperations.facts().type(name);
        }

        @Override
        public boolean isNumber(String name) {
            return DeclaredOperations.facts().isNumber(name);
        }

        @Override
        public Map<String, Object> read(OperationContext context, Set<String> names) {
            if (chart != null) return chart.read(context, names);
            var found = new HashMap<>(facts);
            found.put("today", context.today());
            found.keySet().retainAll(names);
            found.values().removeIf(Objects::isNull);
            return found;
        }
    }

    private final class Catalogue implements OperationCatalogue {
        @Override
        public Optional<FormOperation> find(String id) {
            return Optional.ofNullable(operations.get(id));
        }

        @Override
        public Set<String> ids() {
            return operations.keySet();
        }

        @Override
        public Map<String, FormOperation.Port> link(String target) {
            return switch (target) {
                case "fakeOrders" -> Map.of("name", port(ValueType.TEXT, false));
                case "asset" -> Map.of("path", port(ValueType.TEXT, true));
                default -> Map.of();
            };
        }

        @Override
        public Optional<String> url(String target, Map<String, Object> parameters, OperationContext context) {
            return target.startsWith("none") ? Optional.empty() : Optional.of("/" + target + "?" + parameters);
        }
    }

    interface Behaviour {
        OperationResult run(OperationContext context, Map<String, Object> input) throws OperationFailure;
    }

    /** An operation of the test. Its last call can be inspected. */
    static final class FakeOperation implements FormOperation {
        private final String id;
        private final Kind kind;
        private final Map<String, Port> input;
        private final List<Privilege> privileges;
        private Set<String> details = Set.of();
        private java.util.function.Function<Map<String, Object>, List<Privilege>> conditionalPrivileges;
        private Map<String, ValueType> output = Map.of();
        private Set<String> changes = Set.of();
        private boolean rows;
        Behaviour behaviour;
        /** What it says about the entry of an earlier save. */
        BiFunction<Map<String, Object>, Map<String, Object>, OperationResult.Remark> earlier;
        final List<OperationContext> calls = new ArrayList<>();
        final List<Map<String, Object>> inputs = new ArrayList<>();

        private FakeOperation(String id, Kind kind, Map<String, Port> input, List<Privilege> privileges, Behaviour behaviour) {
            this.id = id;
            this.kind = kind;
            this.input = input;
            this.privileges = privileges;
            this.behaviour = behaviour;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public Kind kind() {
            return kind;
        }

        @Override
        public Map<String, Port> input() {
            return input;
        }

        /** Declares the fields of the one row that it gives. The compiler needs their types. */
        FakeOperation gives(Map<String, ValueType> fields) {
            output = fields;
            return this;
        }

        /** Declares the fields of the rows that it gives. */
        FakeOperation lists(Map<String, ValueType> fields) {
            output = fields;
            rows = true;
            return this;
        }

        /** Declares the operations that give something else after this write. */
        FakeOperation changing(String... ids) {
            changes = Set.of(ids);
            return this;
        }

        @Override
        public Set<String> changes() {
            return changes;
        }

        @Override
        public OperationResult.Remark leftBehind(OperationContext context, Map<String, Object> before, Map<String, Object> now) {
            return earlier == null ? null : earlier.apply(before, now);
        }

        @Override
        public Map<String, ValueType> output() {
            return output;
        }

        @Override
        public Set<String> numbers() {
            return Set.of();
        }

        @Override
        public boolean rows() {
            return rows || output.isEmpty();
        }

        FakeOperation details(String... names) {
            details = Set.of(names);
            return this;
        }

        FakeOperation privilegesWhen(java.util.function.Function<Map<String, Object>, List<Privilege>> extra) {
            conditionalPrivileges = extra;
            return this;
        }

        @Override
        public boolean isDetail(String name) {
            return details.contains(name);
        }

        @Override
        public List<Privilege> privileges() {
            return privileges;
        }

        @Override
        public List<Privilege> privileges(String right, Map<String, Object> fixed) {
            if (conditionalPrivileges == null || fixed == null || fixed.isEmpty()) return privileges(right);
            var all = new ArrayList<>(privileges(right));
            all.addAll(conditionalPrivileges.apply(fixed));
            return List.copyOf(all);
        }

        @Override
        public OperationResult execute(OperationContext context, Map<String, Object> values) throws OperationFailure {
            calls.add(context);
            inputs.add(values);
            return behaviour.run(context, values);
        }
    }

    FakeOperation reads(String id, Behaviour behaviour, Map<String, FormOperation.Port> input, FormOperation.Privilege... privileges) {
        var operation = new FakeOperation(id, FormOperation.Kind.READ, input, List.of(privileges), behaviour);
        operations.put(id, operation);
        return operation;
    }

    /** A write that adds its input to the chart. */
    FakeOperation writes(String id, Map<String, FormOperation.Port> input, FormOperation.Privilege... privileges) {
        var operation = new FakeOperation(id, FormOperation.Kind.WRITE, input, List.of(privileges), (_, values) -> {
            requireTransaction();
            tables.chart.add(new HashMap<>(values));
            return OperationResult.ok(List.of(Map.of("id", tables.chart.size())));
        });
        operations.put(id, operation);
        return operation;
    }

    OperationCatalogue catalogue() {
        return new Catalogue();
    }

    static FormOperation.Port port(ValueType type, boolean required) {
        return new FormOperation.Port(type, required, false);
    }

    static OperationResult one(Object... fields) {
        var row = new LinkedHashMap<String, Object>();
        for (int i = 0; i < fields.length; i += 2) row.put(fields[i].toString(), fields[i + 1]);
        return OperationResult.ok(List.of(row));
    }

    static LocalDate date(String text) {
        return LocalDate.parse(text);
    }

    void appointment(int id, int patient) {
        var found = new Appointment();
        found.setDemographicNo(patient);
        when(appointments.find((Object) id)).thenReturn(found);
    }
}
