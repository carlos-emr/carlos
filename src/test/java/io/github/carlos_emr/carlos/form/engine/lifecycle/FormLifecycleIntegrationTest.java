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

import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.edit;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.one;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.port;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.FakeOperation;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm.Notice;
import io.github.carlos_emr.carlos.form.engine.lifecycle.SaveOutcome.EffectState;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContracts;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationFailure;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.StoreDatabase;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Opening and saving through every service down to the rows of a real MariaDB, under each {@code sql_mode}. The rows are
 * read by a connection of the test. The form is a compiled FAKE package with an order's clinician, a result that needs
 * chart data, and an entry in the chart.
 */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class FormLifecycleIntegrationTest {
    private static final String FORM = "shape-map";
    private static final String RECORDS = "formFakeShapes";
    private static final String MARKS = "formFakeShapeMarks";
    private static final String CELLS = "formFakeShapeCells";
    private static final String CHART = "formFakeChart";

    @Parameter
    String mode;
    @TempDir
    Path directory;
    private StoreDatabase database;
    private FakeClinic site;
    private FakeOperation orderer;
    private FakeOperation rate;
    private FakeOperation measure;
    private boolean isReplyLost;

    @BeforeEach
    void prepare() throws Exception {
        database = new StoreDatabase(mode);
        database.script("/native-forms/samples/tables.sql");
        // Columns that no question knows, of types that a careless copy changes.
        database.sql("ALTER TABLE " + RECORDS + " ADD x_zero datetime NOT NULL DEFAULT '0000-00-00 00:00:00', ADD x_blob varbinary(20) DEFAULT NULL, ADD x_text varchar(40) DEFAULT NULL,"
                + " ADD x_moment timestamp NULL DEFAULT NULL, ADD x_fine datetime(6) DEFAULT NULL, ADD x_real double DEFAULT NULL, ADD x_required varchar(20) NOT NULL, ADD x_count int(11) NOT NULL");
        database.table("CREATE TABLE " + CHART + " (id int(10) NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int(10) NOT NULL, record_id int(10) DEFAULT NULL, receipt varchar(36) NOT NULL,"
                + " type varchar(20) NOT NULL, content varchar(60) NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        database.grant("/native-forms/samples/inventory.json");
        site = new FakeClinic(new FakeClinic.Stores(database.backends(), database.directory(), database.ledger(), database.drafts(), database.deliveries(),
                transactions(database.transactions()), this::everything));
        site.patient = PATIENT;
        site.reads("measurement.history@1", (_, _) -> OperationResult.ok(List.of()), Map.of("types", new FormOperation.Port(ValueType.TEXTS, true, true),
                "instructions", new FormOperation.Port(ValueType.TEXTS, true, true), "limit", new FormOperation.Port(ValueType.DECIMAL, false, true))).lists(Map.of("date", ValueType.DATE, "value", ValueType.TEXT));
        measure = site.writes("measurement.append@1", Map.of("type", new FormOperation.Port(ValueType.TEXT, true, true), "value", port(ValueType.TEXT, true),
                "instruction", port(ValueType.TEXT, false), "date", port(ValueType.DATE, false)));
        measure.behaviour = (context, input) -> {
            JdbcClient.create(database.dataSource()).sql("INSERT INTO " + CHART + " (demographic_no, record_id, receipt, type, content) VALUES (?, ?, ?, ?, ?)")
                    .params(context.demographicNo(), context.record() == null ? null : context.record().id(), context.receipt(), input.get("type"), input.get("value")).update();
            return OperationResult.ok(List.of());
        };
        // The rule of the host's operation: it names a clinician for a new order only.
        orderer = site.reads("directory.orderingPractitioner@1", (context, _) -> {
            if (context.record() != null) throw new OperationFailure("orderClinician");
            return one("name", "FAKE Dr " + context.user().getLoggedInProviderNo());
        }, Map.of()).gives(Map.of("name", ValueType.TEXT));
        rate = site.reads("fake.rate@1", (_, _) -> one("value", new BigDecimal("2")), Map.of(), new FormOperation.Privilege("_fakeRate", "r"))
                .gives(Map.of("value", ValueType.DECIMAL));
        site.forms.grants.add("_fakeRate:r");
        FormPlan plan = compile(SamplePackage.of(FORM)
                .set("manifest.json", "/requires/operations", "['directory.orderingPractitioner@1', 'fake.rate@1', 'measurement.append@1', 'measurement.history@1']")
                .set("behaviour", "/prefill/-", "{'item': 'remark', 'value': {'result': 'orderer', 'field': 'name'}, 'record': 'always'}")
                .set("behaviour", "/calculations/-", "{'item': 'area', 'value': {'mul': [{'item': 'edgeTop'}, {'result': 'rate', 'field': 'value'}]}}")
                .set("behaviour", "/operations/orderer", "{'operation': 'directory.orderingPractitioner@1', 'load': 'open'}")
                .set("behaviour", "/operations/rate", "{'operation': 'fake.rate@1', 'load': 'open'}")
                .set("behaviour", "/operations/measureNow", "{'operation': 'measurement.append@1', 'load': 'demand', 'input': {'type': 'FAKENOW', 'value': {'item': 'remark'}}}"), "order");
        site.forms.granted.put(plan.manifest(), Set.of("fakeShapes"));
    }

    /** The real transactions. Once when {@link #isReplyLost} says so, the database commits and its reply does not arrive. */
    private PlatformTransactionManager transactions(PlatformTransactionManager real) {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return real.getTransaction(definition);
            }

            @Override
            public void commit(TransactionStatus status) {
                real.commit(status);
                if (!isReplyLost) return;
                isReplyLost = false;
                throw new TransactionSystemException("FAKE connection lost");
            }

            @Override
            public void rollback(TransactionStatus status) {
                real.rollback(status);
            }
        };
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) database.close();
    }

    private FormPlan compile(SamplePackage sample, String name) throws Exception {
        Path target = directory.resolve(name);
        sample.write(target);
        var catalogue = site.catalogue();
        OperationContracts contracts = new OperationContracts() {
            @Override
            public java.util.Optional<? extends OperationContract> find(String id) {
                return catalogue.find(id);
            }

            @Override
            public Set<String> ids() {
                return catalogue.ids();
            }

            @Override
            public Map<String, OperationContract.Port> link(String targetName) {
                return catalogue.link(targetName);
            }
        };
        return site.install(new DefaultPackageCompiler(new DefaultExpressionCompiler(), new DeclaredContracts(), contracts).compile(target));
    }

    // Rows, seen by the test's own connection

    private Object everything() {
        var rows = new LinkedHashMap<String, Object>();
        for (String table : List.of(RECORDS, MARKS, CELLS, CHART)) rows.put(table, database.bytes(table, "1 = 1"));
        for (String table : List.of("native_form_instance", "native_form_revision", "native_form_answer", "native_form_ledger", "native_form_draft", "native_form_delivery")) {
            rows.put(table, database.bytes(table, "demographic_no = " + PATIENT));
        }
        return rows;
    }

    private int count(String table) {
        String condition = table.startsWith("native") || table.equals(CHART) ? " WHERE demographic_no = " + PATIENT : "";
        return Integer.parseInt(database.one("SELECT COUNT(*) FROM " + table + condition));
    }

    /** Rows of a record in another relation without the two columns that must differ. */
    private List<Map<String, String>> children(String table, int record) {
        List<Map<String, String>> rows = database.bytes(table, "shape_id = " + record + " ORDER BY id");
        rows.forEach(row -> row.keySet().removeAll(List.of("id", "shape_id")));
        return rows;
    }

    private TreeSet<String> changedColumns(int before, int after) {
        Map<String, String> old = database.only(RECORDS, "ID = " + before);
        Map<String, String> now = database.only(RECORDS, "ID = " + after);
        assertThat(now).containsOnlyKeys(old.keySet());
        var changed = new TreeSet<>(now.keySet());
        changed.removeIf(column -> Objects.equals(old.get(column), now.get(column)));
        return changed;
    }

    private OpenedForm open(int record) throws FormRefusal {
        return site.open(FORM, record == 0 ? "new" : Integer.toString(record));
    }

    private Edit start() throws FormRefusal {
        return edit(open(0).token());
    }

    /** A new order of the current user with 3 as length: the area is 3 times 2. */
    private SaveOutcome order() throws FormRefusal {
        return site.save(start().set("edgeTop", "3").set("shapeSize", "1").set("circleSeen", "true").page("map"));
    }

    /** What an earlier release left, with values that no answer can express. */
    private int legacy() {
        int id = database.sql("INSERT INTO " + RECORDS + " (demographic_no, provider_no, formCreated, formEdited, measured_on, shape_size, outline, edge_sum, area, remark, layout_version, old_label,"
                + " x_zero, x_blob, x_text, x_moment, x_fine, x_real, x_required, x_count) VALUES (?, '101', '2015-01-02', '2015-01-02 10:00:00', '0000-00-00', '9', 2, 'n/a', 'about 4', 'O''Neil \"x\"  ', '1',"
                + " 'FAKE \u00E9 ', '2020-02-31 00:00:00', x'00FF27', ' \u20AC \\\\ ', '2019-11-03 01:30:00', '2020-01-02 03:04:05.000100', 0.1, '', -1)", PATIENT);
        for (Object[] mark : new Object[][] {{"circle", 2}, {"square", null}, {"unknown", 1}}) {
            database.sql("INSERT INTO " + MARKS + " (shape_id, form_class, field_name, val) VALUES (?, 'FakeShapes', ?, ?)", id, mark[0], mark[1]);
        }
        database.sql("INSERT INTO " + CELLS + " (shape_id, page_no, row_no, col_no, content) VALUES (?, 1, 1, 1, '5'), (?, 1, 1, 2, ''), (?, 9, 9, 9, 'FAKE far')", id, id, id);
        return id;
    }

    // 1. One answer changes, everything else stays

    @Test
    void shouldChangeOneColumn_ofARecordOfAnEarlierRelease() throws Exception {
        int id = legacy();
        Map<String, String> original = database.only(RECORDS, "ID = " + id);
        OpenedForm opened = open(id);
        assertThat(opened.initial()).isEmpty();

        StoredRecord saved = site.save(edit(opened.token()).set("remark", "FAKE \u20AC")).record();

        assertThat(changedColumns(id, saved.ref().id())).containsExactly("ID", "formEdited", "remark");
        assertThat(database.one("SELECT remark FROM " + RECORDS + " WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE \u20AC");
        assertThat(children(MARKS, saved.ref().id())).isEqualTo(children(MARKS, id)).hasSize(3);
        assertThat(children(CELLS, saved.ref().id())).isEqualTo(children(CELLS, id)).hasSize(3);
        assertThat(database.only(RECORDS, "ID = " + id)).isEqualTo(original);
        assertThat(open(saved.ref().id()).record().answers()).isEqualTo(saved.answers());
    }

    @Test
    void shouldKeepEverythingElse_whenANewRecordIsReopenedAndEdited() throws Exception {
        StoredRecord first = order().record();
        assertThat(first.answers().values()).containsEntry("remark", Answer.of("FAKE Dr 101")).containsEntry("area", Answer.of("6")).containsEntry("measuredOn", Answer.of("2026-03-10"));
        OpenedForm reopened = open(first.ref().id());
        assertThat(reopened.record().answers()).isEqualTo(first.answers());

        StoredRecord second = site.save(edit(reopened.token()).set("shapeSize", "3")).record();

        assertThat(changedColumns(first.ref().id(), second.ref().id())).isSubsetOf("ID", "formEdited", "shape_size").contains("shape_size");
        assertThat(children(MARKS, second.ref().id())).isEqualTo(children(MARKS, first.ref().id()));
        assertThat(children(CELLS, second.ref().id())).isEqualTo(children(CELLS, first.ref().id()));
        assertThat(open(second.ref().id()).record().answers()).isEqualTo(second.answers());
        assertThat(count(RECORDS)).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none,0,false", "false,0,false", "true,1,true"})
    void shouldStoreAFlag_asThePackageDeclares(String sent, String column, String answer) throws Exception {
        Edit edit = start().set("edgeTop", "3");
        StoredRecord saved = site.save(sent == null ? edit : edit.set("outline", sent)).record();

        assertThat(database.one("SELECT outline FROM " + RECORDS + " WHERE ID = ?", saved.ref().id())).isEqualTo(column);
        assertThat(open(saved.ref().id()).record().answers().values()).containsEntry("outline", Answer.of(answer));
        // The next save leaves it as it is.
        StoredRecord next = site.save(edit(open(saved.ref().id()).token()).set("shapeSize", "3")).record();
        assertThat(changedColumns(saved.ref().id(), next.ref().id())).doesNotContain("outline");
    }

    @Test
    void shouldStoreAnEmptiedFlag_inTheNextRevision() throws Exception {
        StoredRecord ticked = site.save(start().set("edgeTop", "3").set("outline", "true")).record();

        StoredRecord emptied = site.save(edit(open(ticked.ref().id()).token()).set("outline", null)).record();

        assertThat(database.one("SELECT outline FROM " + RECORDS + " WHERE ID = ?", emptied.ref().id())).isEqualTo("0");
        assertThat(changedColumns(ticked.ref().id(), emptied.ref().id())).isSubsetOf("ID", "formEdited", "outline").contains("outline");
    }

    /** The row has no ledger entry, so nobody knows which program wrote it. Only a new visit gets the words of today. */
    @Test
    void shouldKeepTheWordsOfAnOldVisit_afterItWasEdited() throws Exception {
        FormPlan today = site.forms.active.get(FORM);
        FormPlan earlier = site.install(EditorAccessUnitTest.with(today, compile(SamplePackage.of(FORM), "earlier"), "unknown")).alternates().get("earlier");
        int id = legacy();
        OpenedForm old = open(id);
        assertThat(old.plan()).isSameAs(earlier);

        int edited = site.save(edit(old.token()).set("remark", "FAKE corrected")).record().ref().id();

        assertThat(open(edited).plan()).isSameAs(earlier);
        assertThat(FormContext.record(earlier, open(edited).record(), false, null)).containsEntry("origin", "unknown");
        assertThat(open(edited).record().revisionOrigin()).isEqualTo("carlos");
        assertThat(open(id).plan()).isSameAs(earlier);
        assertThat(open(0).plan()).isNotSameAs(earlier);
        assertThat(open(order().record().ref().id()).plan()).isNotSameAs(earlier);
    }

    /** As in the original programs, so that the day of creation is the one that the page shows beside the signature. */
    @Test
    void shouldCreateARecord_onTheDayOfItsOpening() throws Exception {
        Edit late = start().set("edgeTop", "3");
        site.day("2026-03-11");

        int first = site.save(late).record().ref().id();
        assertThat(database.one("SELECT CONCAT(formCreated, '/', DATE(formEdited)) FROM " + RECORDS + " WHERE ID = ?", first)).isEqualTo("2026-03-10/2026-03-11");

        site.day("2026-03-12");
        int second = site.save(edit(open(first).token()).set("shapeSize", "2")).record().ref().id();
        assertThat(database.one("SELECT CONCAT(formCreated, '/', DATE(formEdited)) FROM " + RECORDS + " WHERE ID = ?", second)).isEqualTo("2026-03-10/2026-03-12");
    }

    /** The place for unsaved work is one row. Only its moment tells whose it is, so it has to be read back exactly. */
    @Test
    void shouldKeepTheDraftOfOneWindow_whenAnotherOneIsOpen() throws Exception {
        String first = open(0).token();
        String second = open(0).token();
        for (String text : List.of("FAKE one", "FAKE two")) site.lifecycle.draft(site.user, site.session, first, new AnswerPatch(values("remark", text), Map.of()));

        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.draft(site.user, site.session, second, new AnswerPatch(values("remark", "FAKE other"), Map.of())));
        assertThat(refusal.code()).isEqualTo(Code.CONFLICT);
        site.save(edit(second).set("edgeTop", "3"));

        OpenedForm later = open(0);
        assertThat(later.draft().patch().values()).isEqualTo(values("remark", "FAKE two"));
        site.save(edit(later.token()).set("remark", "FAKE two"));
        assertThat(count("native_form_draft")).isZero();
    }

    /** The session has ended, by time or because the browser was closed, and nothing was saved. The package says nothing about unsaved work. */
    @ParameterizedTest
    @ValueSource(strings = {"new", "saved"})
    void shouldOfferTheKeptDraft_afterTheSameUserHasSignedInAgain(String kind) throws Exception {
        String record = "new".equals(kind) ? "new" : Integer.toString(order().record().ref().id());
        String ended = site.open(FORM, record).token();
        var typed = new AnswerPatch(values("remark", "FAKE caf\u00E9 \u2013 \u20AC\nsecond line", "edgeLeft", "7"), Map.of());
        site.lifecycle.draft(site.user, site.session, ended, typed);
        Object stored = everything();
        site.session.invalidate();

        var session = new MockHttpSession();
        OpenedForm again = site.lifecycle.open(FakeClinic.user("101", 11), session, request(record));
        OpenedForm other = site.lifecycle.open(FakeClinic.user("202", 22), new MockHttpSession(), request(record));

        assertThat(again.draft().patch()).isEqualTo(typed);
        assertThat(again.initial()).doesNotContainKey("edgeLeft");
        assertThat(other.draft()).isNull();
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(site.user, session, edit(ended).set("edgeLeft", "8").request())).code()).isEqualTo(Code.INVALID);
        assertThat(everything()).isEqualTo(stored);
    }

    // 2. One submission gives one record

    /** The page keeps a draft while the outcome of a save is unknown. Only answers that are in no record stay in it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepTheDraftOfAnUncertainSave_onlyWithLaterAnswers(boolean isLater) throws Exception {
        Edit submission = start().set("edgeTop", "3");
        isReplyLost = true;
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.save(submission)).code()).isEqualTo(Code.UNCERTAIN);
        AnswerPatch sent = submission.request().patch();
        var typed = new LinkedHashMap<>(sent.values());
        if (isLater) typed.put("edgeLeft", Answer.of("7"));
        site.lifecycle.draft(site.user, site.session, submission.request().token(), new AnswerPatch(typed, sent.rows()));
        assertThat(count("native_form_draft")).isOne();

        SaveOutcome confirmed = site.save(submission);

        assertThat(confirmed).returns(true, SaveOutcome::replayed).returns(isLater, SaveOutcome::hasDraft);
        assertThat(count("native_form_draft")).isEqualTo(isLater ? 1 : 0);
        assertThat(site.save(edit(confirmed.token()).set("edgeLeft", "7")).hasDraft()).isFalse();
        assertThat(count("native_form_draft")).isZero();
    }

    /** The page is told of the draft that was left. It puts what is unsaved now in its place, or removes it when that is nothing. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldOfferNoSavedAnswerInANewForm_whenThePageHasSettledTheDraft(boolean isUnsaved) throws Exception {
        Edit submission = start().set("edgeTop", "3");
        isReplyLost = true;
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.save(submission)).code()).isEqualTo(Code.UNCERTAIN);
        AnswerPatch sent = submission.request().patch();
        var typed = new LinkedHashMap<>(sent.values());
        typed.put("edgeLeft", Answer.of("7"));
        site.lifecycle.draft(site.user, site.session, submission.request().token(), new AnswerPatch(typed, sent.rows()));
        SaveOutcome confirmed = site.save(submission);
        assertThat(confirmed).returns(true, SaveOutcome::replayed).returns(true, SaveOutcome::hasDraft);
        AnswerPatch unsaved = isUnsaved ? new AnswerPatch(Map.of("edgeLeft", Answer.of("8")), Map.of()) : AnswerPatch.NONE;

        site.lifecycle.draft(site.user, site.session, confirmed.token(), unsaved);

        assertThat(open(0).draft()).isNull();
        assertThat(count("native_form_draft")).isEqualTo(isUnsaved ? 1 : 0);
        if (isUnsaved) assertThat(open(confirmed.record().ref().id()).draft()).returns(unsaved, OpenedForm.OfferedDraft::patch).returns(false, OpenedForm.OfferedDraft::isOlder);
    }

    @Test
    void shouldRollBackDraftCleanup_whenAnotherWindowClaimsTheReplacementBase() throws Exception {
        Edit submission = start().set("edgeTop", "3");
        isReplyLost = true;
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.save(submission)).code()).isEqualTo(Code.UNCERTAIN);
        AnswerPatch pending = new AnswerPatch(values("edgeLeft", "7"), Map.of());
        site.lifecycle.draft(site.user, site.session, submission.request().token(), pending);
        SaveOutcome confirmed = site.save(submission);
        assertThat(confirmed).returns(true, SaveOutcome::replayed).returns(true, SaveOutcome::hasDraft);

        // The first window still owns the unsaved draft on the new-form base.
        // A second window takes the saved record's draft slot before the first can move its edits.
        int saved = confirmed.record().ref().id();
        AnswerPatch other = new AnswerPatch(values("edgeLeft", "9"), Map.of());
        site.lifecycle.draft(site.user, site.session, open(saved).token(), other);
        assertThat(count("native_form_draft")).isEqualTo(2);

        AnswerPatch replacement = new AnswerPatch(values("edgeLeft", "8"), Map.of());
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class,
                () -> site.lifecycle.draft(site.user, site.session, confirmed.token(), replacement));
        assertThat(refusal.code()).isEqualTo(Code.CONFLICT);
        assertThat(open(0).draft().patch()).isEqualTo(pending);
        assertThat(open(saved).draft().patch()).isEqualTo(other);
        assertThat(count("native_form_draft")).isEqualTo(2);
    }

    /** The transaction of the caller has the isolation that the engine needs, so without a guard everything would work, until the caller rolls it back. */
    @ParameterizedTest
    @ValueSource(strings = {"save", "draft", "command"})
    void shouldNotAnswerAsDone_insideATransactionOfTheCaller(String what) throws Exception {
        String token = order().token();
        Edit edit = edit(token).set("edgeLeft", "7").complete();
        ThrowingCallable request = () -> {
            switch (what) {
                case "save" -> site.save(edit);
                case "command" -> site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of(), edit.receipt);
                default -> site.lifecycle.draft(site.user, site.session, token, edit.request().patch());
            }
        };
        Object before = everything();

        assertThat(site.refusalInside(request)).isNotNull().returns(Code.UNAVAILABLE, FormRefusal::code).message().contains("Nothing was saved now.");

        assertThat(everything()).isEqualTo(before);
        assertThatCode(request).doesNotThrowAnyException();
        assertThat(everything()).isNotEqualTo(before);
    }

    @Test
    void shouldSaveOnce_whenTheSameSubmissionArrivesAgain() throws Exception {
        Edit submission = start().set("edgeTop", "3").complete();
        // A double click: both requests are on their way at the same moment.
        List<String> clicks = together(List.of(() -> outcome(submission), () -> outcome(submission)));
        assertThat(clicks).containsExactlyInAnyOrder("saved", "replayed");

        // The reply was lost and the browser sends it again.
        SaveOutcome retried = site.save(submission);

        assertThat(retried.replayed()).isTrue();
        assertThat(List.of(count(RECORDS), count("native_form_ledger"), count(CHART))).containsExactly(1, 1, 1);
        assertThat(database.rows("SELECT record_id, receipt, type, content FROM " + CHART)).containsExactly(Map.of("record_id", Integer.toString(retried.record().ref().id()),
                "receipt", submission.receipt, "type", "FAKELEN", "content", "3"));
        assertThat(site.save(edit(retried.token()).set("shapeSize", "2")).record().answers().values()).containsEntry("edgeTop", Answer.of("3")).containsEntry("shapeSize", Answer.of("2"));
    }

    /** After a new sign-in the server does not know the editor any more. Whether the save was carried out is in the ledger. */
    @Test
    void shouldSayWhatHappened_whenTheEditorIsGone() throws Exception {
        Edit stored = start().set("edgeTop", "3");
        Edit lost = start().set("edgeTop", "4");
        site.save(stored);
        Object before = everything();

        for (var expected : Map.of(stored, "refusal.alreadySaved", lost, "refusal.editorExpired").entrySet()) {
            FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(site.user, new MockHttpSession(), expected.getKey().request()));
            assertThat(refusal).as(expected.getValue()).isNotNull();
            assertThat(refusal.getMessage()).isEqualTo(new MessageComposer().engine("en", expected.getValue()));
        }
        assertThat(everything()).isEqualTo(before);
    }

    /** What was typed before the first save of a window still belongs into the chart when the window is finished. */
    @Test
    void shouldMakeTheChartEntry_whenSaveIsFollowedBySaveAndExit() throws Exception {
        SaveOutcome saved = site.save(start().set("edgeTop", "3"));
        assertThat(saved.effects()).extracting(EffectState::id, EffectState::state, EffectState::on, EffectState::items).containsExactly(tuple("recordLength", "waiting", Set.of("saveExit"), List.of("edgeTop")));
        assertThat(count(CHART)).isZero();

        SaveOutcome left = site.save(edit(saved.token()).complete());

        assertThat(left.effects()).extracting(EffectState::id, EffectState::state).containsExactly(tuple("recordLength", "done"));
        assertThat(database.rows("SELECT record_id, type, content FROM " + CHART)).containsExactly(Map.of("record_id", Integer.toString(left.record().ref().id()),
                "type", "FAKELEN", "content", "3"));
        assertThat(changedColumns(saved.record().ref().id(), left.record().ref().id())).isSubsetOf("ID", "formEdited");
        assertThat(site.save(edit(left.token()).set("shapeSize", "2").complete()).effects()).isEmpty();
        assertThat(count(CHART)).isEqualTo(1);
    }

    @Test
    void shouldRefuseOtherContent_forAUsedReceiptOrEditor() throws Exception {
        Edit submission = start().set("edgeTop", "3");
        site.save(submission);

        assertThat(site.refused(edit(submission.request().token()).set("edgeTop", "4").receipt(submission.receipt)).code()).isEqualTo(Code.CONFLICT);
        assertThat(site.refused(edit(submission.request().token()).set("edgeTop", "4")).code()).isEqualTo(Code.STALE);
        assertThat(count(RECORDS)).isEqualTo(1);
    }

    // 3. Two editors on one record

    private String outcome(Edit edit) throws Exception {
        try {
            return site.save(edit).replayed() ? "replayed" : "saved";
        } catch (FormRefusal refusal) {
            return refusal.code().toString();
        }
    }

    private static List<String> together(List<Callable<String>> requests) throws Exception {
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(requests.size())) {
            var running = requests.stream().map(request -> threads.submit(() -> {
                start.await();
                return request.call();
            })).toList();
            start.countDown();
            var results = new ArrayList<String>();
            for (var each : running) results.add(each.get());
            return results;
        }
    }

    @Test
    void shouldRefuseTheSecondSave_andKeepItsUnsavedWork() throws Exception {
        int id = order().record().ref().id();
        var other = FakeClinic.user("202", 22);
        var otherSession = new MockHttpSession();
        String mine = open(id).token();
        String theirs = site.lifecycle.open(other, otherSession, request(Integer.toString(id))).token();
        site.lifecycle.draft(other, otherSession, theirs, new AnswerPatch(values("edgeLeft", "7"), Map.of()));
        site.save(edit(mine).set("shapeSize", "2"));

        Object before = everything();
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(other, otherSession, edit(theirs).set("edgeLeft", "7").request()));
        assertThat(refusal.code()).isEqualTo(Code.STALE);
        assertThat(everything()).isEqualTo(before);

        // The newest record offers the work again, and saving it loses neither change.
        OpenedForm newest = site.lifecycle.open(other, otherSession, request("latest"));
        assertThat(newest.record().ref().id()).isGreaterThan(id);
        assertThat(newest.draft().patch().values()).isEqualTo(values("edgeLeft", "7"));
        assertThat(newest.draft().notice()).startsWith("You have unsaved work from ").contains("was started from another version of this record or form");
        assertThat(newest.notices()).as("the sentence goes with the offer").isEmpty();
        SaveOutcome merged = site.lifecycle.save(other, otherSession, edit(newest.token()).set("edgeLeft", "7").request());
        assertThat(merged.record().answers().values()).containsEntry("shapeSize", Answer.of("2")).containsEntry("edgeLeft", Answer.of("7")).containsEntry("edgeTop", Answer.of("3"));
        assertThat(count("native_form_draft")).isZero();
    }

    /** The records of the source stay as they are. What is saved now is found by its number and from the chart. */
    @Test
    void shouldFindTheSavedRecord_whenTheFormContinuesAFrozenSource() throws Exception {
        int old = legacy();
        Map<String, String> original = database.only(RECORDS, "ID = " + old);
        freeze();
        assertThat(site.open(FORM, "latest").record().ref().id()).isEqualTo(old);

        StoredRecord fresh = site.save(edit(open(0).token()).set("edgeTop", "3").page("map")).record();

        assertThat(site.open(FORM, "latest").record().ref()).isEqualTo(fresh.ref());
        assertThat(open(fresh.ref().id()).record().answers()).isEqualTo(fresh.answers());

        StoredRecord next = site.save(edit(open(old).token()).set("remark", "FAKE later")).record();

        assertThat(site.open(FORM, "latest").record().ref()).isEqualTo(next.ref());
        assertThat(open(old).token()).isNull();
        assertThat(database.only(RECORDS, "ID = " + old)).isEqualTo(original);
        assertThat(count(RECORDS)).isEqualTo(1);
    }

    private void freeze() throws Exception {
        var inventory = new ObjectMapper().readTree(getClass().getResourceAsStream("/native-forms/samples/inventory.json"));
        ((ObjectNode) inventory.at("/sources/0")).put("write", "frozen");
        database.grant(inventory);
        FormPlan continued = compile(SamplePackage.of(FORM).continued(), "continued");
        site.forms.granted.put(continued.manifest(), Set.of("fakeShapes"));
    }

    /**
     * The structured forms of earlier CARLOS releases wrote complete rows, and ledger rows that name their own packages. This engine has never
     * saved with those and nobody can install them, but the rows open and are continued like all others of the source.
     */
    @ParameterizedTest
    @ValueSource(strings = {"append", "frozen"})
    void shouldOpenListAndContinueRecord_ofAPackageThatNobodyHas(String write) throws Exception {
        int first = legacy();
        int second = legacy();
        for (int[] record : new int[][] {{first, 0}, {second, first}}) {
            database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                    + "VALUES (?, ?, ?, 'shape-map', 'first', UNHEX(REPEAT('7f', 32)), 'MOUNTED', 11, '101', ?, ?, UNHEX(REPEAT('ab', 32)), '101')", RECORDS, PATIENT, record[0], UUID.randomUUID().toString(), record[1]);
        }
        if (write.equals("frozen")) freeze();
        var before = List.of(database.bytes(RECORDS, "ID <= " + second + " ORDER BY ID"), database.bytes(MARKS, "shape_id <= " + second + " ORDER BY id"),
                database.bytes(CELLS, "shape_id <= " + second + " ORDER BY id"), database.bytes("native_form_ledger", "record_id = " + first + " OR record_id = " + second));

        assertThat(chart()).containsExactly(second + " true", first + " false");
        assertThat(site.open(FORM, "latest").record().ref().id()).isEqualTo(second);
        assertThat(open(first).record().answers()).isEqualTo(open(second).record().answers());
        OpenedForm opened = open(second);
        StoredRecord saved = site.save(edit(opened.token()).set("remark", "FAKE \u20AC")).record();

        var expected = new LinkedHashMap<>(opened.record().answers().values());
        expected.put("remark", Answer.of("FAKE \u20AC"));
        assertThat(saved.answers().values()).isEqualTo(expected);
        assertThat(open(saved.ref().id()).record().answers()).isEqualTo(saved.answers());
        assertThat(chart()).containsExactly(saved.ref().id() + " true", second + " false", first + " false");
        assertThat(List.of(database.bytes(RECORDS, "ID <= " + second + " ORDER BY ID"), database.bytes(MARKS, "shape_id <= " + second + " ORDER BY id"),
                database.bytes(CELLS, "shape_id <= " + second + " ORDER BY id"), database.bytes("native_form_ledger", "record_id = " + first + " OR record_id = " + second))).isEqualTo(before);
    }

    /** The kept answers were given to the words of the earlier program. An edit of another answer must not put them under the words of today. */
    @Test
    void shouldKeepTheWordsOfTheFirstRevision_afterEachEdit() throws Exception {
        FormPlan plan = site.forms.active.get(FORM);
        String earlier = "FAKE words of the earlier program";
        FormPlan alternate = new FormPlan(plan.id(), plan.edition(), plan.release(), plan.specification(), earlier, plan.language(), plan.region(), plan.manifest(), plan.questions(), plan.groups(),
                plan.pages(), plan.layout(), plan.layoutExpressions(), plan.registration(), plan.behaviour(), plan.storage(), plan.reports(), plan.locales(), Map.of(), plan.operations(), plan.assets());
        site.install(EditorAccessUnitTest.with(plan, alternate, "unknown"));

        int record = legacy();
        for (String remark : List.of("FAKE one", "FAKE two")) {
            OpenedForm opened = open(record);
            assertThat(opened.plan().title()).isEqualTo(earlier);
            record = site.save(edit(opened.token()).set("remark", remark)).record().ref().id();
        }
        assertThat(open(record).plan().title()).isEqualTo(earlier);
        // A new record has the words of today, and keeps them.
        assertThat(open(0).plan().title()).isEqualTo(plan.title()).isNotEqualTo(earlier);
        assertThat(open(order().record().ref().id()).plan().title()).isEqualTo(plan.title());
    }

    /**
     * The form has a table of its own and also opens what an even earlier program left in another one. The records there can be
     * read, but the database or the site does not take a new one.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALTER TABLE formFakeOldShapes ENGINE=MyISAM | append | true | ENGINE Relation formFakeOldShapes cannot take part in a transaction",
            "ALTER TABLE formFakeOldShapes ADD x_day date NOT NULL | append | true | COLUMN_TYPE Column x_day of formFakeOldShapes needs a value that the package does not set",
            "DROP TABLE formFakeOldShapeMarks | append | true | RELATION_MISSING The granted relation for marks does not exist",
            "DO 0 | none | false | Source fakeOldShapes does not accept new records"})
    void shouldOnlyShowARecord_whenTheDatabaseCannotSaveItsPresentation(String change, String write, boolean attention, String reason) throws Exception {
        var file = (ObjectNode) new ObjectMapper().readTree(getClass().getResourceAsStream("/native-forms/samples/inventory.json").readAllBytes());
        var source = (ObjectNode) file.at("/sources/0");
        source.put("key", "fakeOldShapes").put("write", write).putArray("names").add("FakeOldShapes");
        for (String role : List.of("record", "marks", "cells")) {
            var relation = (ObjectNode) source.at("/relations/" + role);
            String table = relation.get("table").textValue();
            relation.put("table", table.replace("Shape", "OldShape"));
            database.table("CREATE TABLE " + relation.get("table").textValue() + " LIKE " + table);
        }
        database.grant(file);
        database.alter(change);
        FormPlan today = site.forms.active.get(FORM);
        FormPlan older = compile(SamplePackage.of(FORM).set("registration", "/history/sources", "['fakeOldShapes']").set("storage", "/source", "'fakeOldShapes'")
                .set("storage", "/children/marks/optional", "true"), "older");
        FormPlan plan = site.install(EditorAccessUnitTest.with(today, older, "unknown"));
        site.forms.granted.put(plan.manifest(), Set.of("fakeShapes", "fakeOldShapes"));
        int id = database.sql("INSERT INTO formFakeOldShapes (demographic_no, provider_no, formCreated, formEdited, remark, x_required) VALUES (?, '101', '2015-01-02', '2015-01-02 10:00:00', 'FAKE old', '')", PATIENT);
        var known = new OpenRequest(FORM, PATIENT, Integer.toString(id), "fakeOldShapes", null, null, null, Map.of(), false);
        var availability = new FormAvailability(site.forms, database.backends());
        assertThat(availability.toRead("fakeOldShapes", null).problem()).isNull();

        OpenedForm opened = site.lifecycle.open(site.user, site.session, known);
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, PATIENT, Integer.toString(id), "fakeOldShapes", null, null, "map", null));

        assertThat(opened.token()).isNull();
        assertThat(opened.notices()).extracting(Notice::text).contains("This record can only be read here. CARLOS cannot save changes to it, because the place where it is stored does not allow that."
                + " If it has to be corrected, please ask your administrator.");
        assertThat(opened.record().answers().values()).containsEntry("remark", Answer.of("FAKE old"));
        assertThat(site.printed.getLast().answers().values()).containsEntry("remark", Answer.of("FAKE old"));
        assertThat(site.forms.history(availability, database.directory()).chart(site.user, PATIENT).records()).filteredOn(entry -> entry.ref().source().equals("fakeOldShapes"))
                .singleElement().satisfies(entry -> assertThat(entry.problem()).isNull());
        assertThat(availability.olderPresentations(plan)).singleElement().extracting(HandlerProblem::state, HandlerProblem::detail)
                .containsExactly(attention ? HandlerState.STORAGE_MISMATCH : HandlerState.AVAILABLE, "the records of the presentation \"earlier\" can be read, new versions cannot be saved: " + reason);
        // The form itself goes on.
        assertThat(open(order().record().ref().id()).token()).isNotNull();
        assertThat(database.one("SELECT COUNT(*) FROM formFakeOldShapes")).isEqualTo("1");
    }

    /** Number of each record that the chart can open, and whether it is the latest. */
    private List<String> chart() {
        return site.forms.history(new FormAvailability(site.forms, database.backends()), database.directory()).chart(site.user, PATIENT).records().stream()
                .filter(entry -> entry.problem() == null).map(entry -> entry.ref().id() + " " + entry.latest()).toList();
    }

    /** As on two servers: two sessions share nothing but the database. */
    @Test
    void shouldSaveOne_whenTwoSessionsSaveAtTheSameMoment() throws Exception {
        int id = order().record().ref().id();
        var requests = new ArrayList<Callable<String>>();
        for (int account = 21; account <= 24; account++) {
            var user = FakeClinic.user("20" + account % 10, account);
            var session = new MockHttpSession();
            Edit edit = edit(site.lifecycle.open(user, session, request(Integer.toString(id))).token()).set("edgeLeft", Integer.toString(account));
            requests.add(() -> {
                try {
                    site.lifecycle.save(user, session, edit.request());
                    return "saved";
                } catch (FormRefusal refusal) {
                    return refusal.code().toString();
                }
            });
        }

        assertThat(together(requests)).containsExactlyInAnyOrder("saved", "STALE", "STALE", "STALE");
        assertThat(count(RECORDS)).isEqualTo(2);
        assertThat(count("native_form_ledger")).isEqualTo(2);
    }

    /** Whoever saves second finds what the first one has opened, because the patient is locked before anything is read or written. */
    @Test
    void shouldOpenOneEntry_whenTwoWindowsNeedOneAtTheSameMoment() throws Exception {
        var chart = JdbcClient.create(database.dataSource());
        FakeOperation advance = site.writes("episode.advance@1", Map.of("type", new FormOperation.Port(ValueType.TEXT, true, true))).gives(Map.of("id", ValueType.TEXT));
        advance.behaviour = (context, input) -> {
            var open = chart.sql("SELECT id FROM " + CHART + " WHERE demographic_no = ? AND type = ?").params(context.demographicNo(), input.get("type"));
            if (open.query(Integer.class).list().isEmpty()) {
                chart.sql("INSERT INTO " + CHART + " (demographic_no, record_id, receipt, type, content) VALUES (?, ?, ?, ?, '')")
                        .params(context.demographicNo(), context.record() == null ? null : context.record().id(), context.receipt(), input.get("type")).update();
            }
            return one("id", open.query(Integer.class).single().toString());
        };
        FormPlan plan = compile(SamplePackage.of(FORM)
                .set("manifest.json", "/requires/operations", "['episode.advance@1', 'measurement.append@1', 'measurement.history@1']")
                .edit(SamplePackage.QUESTIONNAIRE, root -> ((ObjectNode) root.at("/item/0/item/8")).put("readOnly", true))
                .set("storage", "/columns/layout_version", "{'set': 'revision', 'value': {'slice': [{'text': {'item': 'area'}}, 0, 5]}, 'codec': 'text'}")
                .set("behaviour", "/effects/-", "{'id': 'openEntry', 'operation': 'episode.advance@1', 'on': ['save'], 'input': {'type': 'FAKE'},"
                        + " 'assign': {'area': {'number': {'var': 'row', 'field': 'id'}}}}"), "episode");
        site.forms.granted.put(plan.manifest(), Set.of("fakeShapes"));
        var asked = new AtomicInteger();
        var requests = new ArrayList<Callable<String>>();
        for (int account = 21; account <= 22; account++) {
            var user = FakeClinic.user("20" + account % 10, account);
            var session = new MockHttpSession();
            Edit edit = edit(site.lifecycle.open(user, session, request("new")).token()).set("edgeLeft", Integer.toString(account));
            requests.add(() -> {
                try {
                    return site.lifecycle.save(user, session, edit.request()).assigned().get("area").text();
                } catch (FormRefusal refusal) {
                    assertThat(refusal.issues()).singleElement().matches(issue -> issue.confirmable() && issue.check().startsWith("newer:"));
                    asked.incrementAndGet();
                    return site.lifecycle.save(user, session, edit.accept(refusal.issues().getFirst().check()).request()).assigned().get("area").text();
                }
            });
        }

        List<String> numbers = together(requests);

        // Whoever comes second is asked about the other new record, however close they are.
        assertThat(asked).hasValue(1);
        String only = database.one("SELECT id FROM " + CHART + " WHERE record_id IS NULL AND type = 'FAKE' AND demographic_no = ?", PATIENT);
        assertThat(numbers).containsExactly(only, only);
        // The answer, and the column that another program reads.
        assertThat(database.rows("SELECT CAST(area AS CHAR) AS area, layout_version FROM " + RECORDS)).hasSize(2)
                .allSatisfy(row -> assertThat(row).isEqualTo(Map.of("area", only, "layout_version", only)));
        // The replies were lost.
        assertThat(together(requests)).isEqualTo(numbers);
        assertThat(asked).hasValue(1);
        assertThat(count(RECORDS)).isEqualTo(2);
        assertThat(count(CHART)).isEqualTo(1);
    }

    /** In a table of the earlier program nobody can tell whether a row corrects another one or is about another day. */
    @Test
    void shouldAsk_beforeAnOlderRowBecomesTheNewest() throws Exception {
        int older = order().record().ref().id();
        int newer = site.save(start().set("edgeTop", "9")).record().ref().id();

        OpenedForm opened = open(older);
        assertThat(opened.notices()).singleElement().satisfies(notice -> {
            assertThat(notice.text()).isEqualTo("A newer record of this form from 2026-03-10 by FAKE Dr 101 exists. This one does not contain it.");
            assertThat(notice.url()).contains(Integer.toString(newer));
        });
        Edit edit = edit(opened.token()).set("shapeSize", "3");
        assertThat(site.refused(edit).issues()).extracting(Issue::check, Issue::confirmable).containsExactly(tuple("newer:" + newer, true));

        // While the question was on the screen somebody saved another one, so the answer is about something else.
        String slow = open(older).token();
        SaveOutcome accepted = site.save(edit.accept("newer:" + newer));
        assertThat(changedColumns(older, accepted.record().ref().id())).isSubsetOf("ID", "formEdited", "shape_size");
        assertThat(site.refused(edit(slow).set("shapeSize", "2").accept("newer:" + newer)).code()).isEqualTo(Code.STALE);
        assertThat(open(accepted.record().ref().id()).notices()).isEmpty();
    }

    private static OpenRequest request(String record) {
        return new OpenRequest(FORM, PATIENT, record, null, null, null, null, Map.of(), false);
    }

    // 4. A saved order keeps its clinician

    @Test
    void shouldKeepTheClinician_whenAnotherUserOpensPrintsOrEdits() throws Exception {
        int id = order().record().ref().id();
        site.user = FakeClinic.user("202", 22);
        orderer.calls.clear();

        OpenedForm opened = open(id);
        site.lifecycle.open(site.user, site.session, new OpenRequest(FORM, PATIENT, Integer.toString(id), null, null, null, null, Map.of(), true));
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, PATIENT, Integer.toString(id), null, null, null, "map", null));
        site.lifecycle.invoke(site.user, site.session, opened.token(), "orderer", Map.of(), null);
        int edited = site.save(edit(opened.token()).set("shapeSize", "3").complete()).record().ref().id();

        assertThat(orderer.calls).hasSize(4).allMatch(call -> call.record() != null);
        assertThat(opened.record().answers().values()).containsEntry("remark", Answer.of("FAKE Dr 101"));
        assertThat(opened.initial()).doesNotContainKey("remark");
        assertThat(site.printed).singleElement().satisfies(printed -> assertThat(printed.answers().values()).containsEntry("remark", Answer.of("FAKE Dr 101")));
        assertThat(database.rows("SELECT remark, provider_no FROM " + RECORDS + " ORDER BY ID")).containsExactly(Map.of("remark", "FAKE Dr 101", "provider_no", "101"),
                Map.of("remark", "FAKE Dr 101", "provider_no", "202"));
        assertThat(changedColumns(id, edited)).isSubsetOf("ID", "formEdited", "provider_no", "shape_size");
    }

    // 5. Chart data that cannot be read

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldAskBeforeKeepingAResult_whenItsOperationHasNoAnswer(boolean denied) throws Exception {
        int id = order().record().ref().id();
        if (denied) site.forms.grants.remove("_fakeRate:r");
        else rate.behaviour = (_, _) -> {
            throw new OperationFailure("failed");
        };

        OpenedForm opened = open(id);
        assertThat(opened.results().get("rate").state()).isEqualTo(denied ? State.DENIED : State.FAILED);
        int unrelated = site.save(edit(opened.token()).set("shapeSize", "3")).record().ref().id();
        assertThat(changedColumns(id, unrelated)).doesNotContain("area");

        Edit edit = edit(open(unrelated).token()).set("edgeTop", "4");
        assertThat(site.refused(edit).issues()).extracting(Issue::item, Issue::check, Issue::confirmable)
                .containsExactly(tuple("area", "calculation:area", true));
        int accepted = site.save(edit.accept("calculation:area")).record().ref().id();
        assertThat(database.one("SELECT area FROM " + RECORDS + " WHERE ID = ?", accepted)).isEqualTo("6");
        assertThat(database.rows("SELECT record_id, provider_no, result, delivery_state FROM native_form_delivery WHERE receipt_id = ?", edit.receipt)).containsExactly(
                Map.of("record_id", Integer.toString(accepted), "provider_no", "101", "result", "[{\"check\":\"calculation:area\"},{\"outdated\":\"area\",\"state\":\""
                        + (denied ? "DENIED" : "FAILED") + "\"}]", "delivery_state", "ACKNOWLEDGED"));
        assertThat(open(accepted).outdated()).containsExactly(new OpenedForm.Outdated("area", null));

        if (denied) site.forms.grants.add("_fakeRate:r");
        else rate.behaviour = (_, _) -> one("value", new BigDecimal("2"));
        // Now it can be calculated again, and the clinician sees that before anything is replaced.
        OpenedForm suggested = open(accepted);
        assertThat(suggested.initial()).containsEntry("area", Answer.of("8"));
        assertThat(suggested.waiting()).containsEntry("area", "");
        int calculated = site.save(edit(suggested.token()).set("edgeTop", "5")).record().ref().id();
        assertThat(database.one("SELECT area FROM " + RECORDS + " WHERE ID = ?", calculated)).isEqualTo("10");
    }

    // 6. A release that can only be read

    @Test
    void shouldReadAndPrintOnly_whenTheReleaseHasAProblem() throws Exception {
        SaveOutcome saved = order();
        String token = saved.token();
        String fresh = open(0).token();
        site.forms.releaseProblems.put(saved.record().manifest(), HandlerProblem.of(HandlerState.REVOKED, FORM, "FAKE", "FAKE reason"));
        Object before = everything();

        for (Edit edit : List.of(edit(token).set("shapeSize", "2"), edit(fresh).set("shapeSize", "2").complete())) assertThat(site.refused(edit).code()).isEqualTo(Code.UNAVAILABLE);
        for (String each : List.of(token, fresh)) {
            assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.draft(site.user, site.session, each, new AnswerPatch(values("edgeTop", "9"), Map.of()))).code())
                    .isEqualTo(Code.UNAVAILABLE);
            for (String operation : List.of("rate", "measureNow")) {
                assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, site.session, each, operation, Map.of(), UUID.randomUUID().toString())).code())
                        .as(operation).isEqualTo(Code.UNAVAILABLE);
            }
        }
        OpenedForm opened = open(saved.record().ref().id());
        site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, PATIENT, Integer.toString(saved.record().ref().id()), null, null, null, "map", null));

        assertThat(opened.token()).isNull();
        assertThat(opened.record().answers()).isEqualTo(saved.record().answers());
        assertThat(opened.notices()).isNotEmpty();
        assertThat(site.printed).hasSize(1);
        assertThat(everything()).isEqualTo(before);
    }

    // 7. All or nothing

    @ParameterizedTest
    @ValueSource(strings = {"refused", "denied", "broken", "database"})
    void shouldRollBackEverything_whenTheChartEntryFails(String how) throws Exception {
        String token = order().token();
        site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("edgeTop", "8"), Map.of()));
        FakeClinic.Behaviour writes = measure.behaviour;
        measure.behaviour = (context, input) -> {
            writes.run(context, input);
            assertThat(JdbcClient.create(database.dataSource()).sql("SELECT COUNT(*) FROM " + CHART).query(Integer.class).single()).isEqualTo(1);
            return switch (how) {
                case "refused" -> throw new OperationFailure("entry.closed");
                case "denied" -> throw new SecurityException("missing required sec object (_measurement)");
                case "broken" -> throw new IllegalStateException("FAKE");
                default -> {
                    JdbcClient.create(database.dataSource()).sql("INSERT INTO formFakeNowhere VALUES (1)").update();
                    yield null;
                }
            };
        };
        Edit edit = edit(token).set("edgeTop", "8").complete();
        Object before = everything();

        Exception failure = catchThrowableOfType(Exception.class, () -> site.save(edit));

        assertThat(failure).isNotNull();
        assertThat(failure).isInstanceOf(FormRefusal.class);
        FormRefusal refusal = (FormRefusal) failure;
        if (how.equals("refused") || how.equals("denied")) {
            // Not DENIED: the user may save the form, and the page leads to the answers that the entry is made of.
            assertThat(refusal.code()).isEqualTo(Code.CHECK);
            assertThat(refusal.issues()).extracting(Issue::item, Issue::check, Issue::confirmable)
                    .containsExactly(tuple("edgeTop", "effect:recordLength", false), tuple("measuredOn", "effect:recordLength", false));
            assertThat(refusal.getMessage()).contains(how.equals("refused") ? "This entry in the chart was closed in the meantime." : "You are not allowed to make an entry in the chart");
        } else assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(everything()).isEqualTo(before);
        assertThat(count("native_form_draft")).isEqualTo(1);

        // The same request succeeds when the chart accepts the entry again.
        measure.behaviour = writes;
        assertThat(site.save(edit).replayed()).isFalse();
        assertThat(List.of(count(RECORDS), count("native_form_ledger"), count(CHART), count("native_form_draft"))).containsExactly(2, 2, 1, 0);
    }

    /**
     * What an entry has changed is read again in the transaction of the save. An operation that refuses leaves the save as it is.
     * After an error of the database, also one that somebody has caught, the commit would fail, so the save fails before.
     */
    @ParameterizedTest
    @CsvSource({"works, OK", "refused, FAILED", "denied, DENIED", "database,", "caught,"})
    void shouldKeepOrLoseTheWholeSave_whenItsEntryIsReadAgain(String how, State expected) throws Exception {
        var transaction = new TransactionTemplate(database.transactions());
        FakeClinic.Behaviour works = (_, _) -> OperationResult.ok(JdbcClient.create(database.dataSource()).sql("SELECT content FROM " + CHART + " WHERE demographic_no = ?").param(PATIENT)
                .query(String.class).list().stream().map(content -> Map.<String, Object>of("value", content)).toList());
        FakeOperation history = site.reads("measurement.history@1", works, Map.of("types", new FormOperation.Port(ValueType.TEXTS, true, true),
                "instructions", new FormOperation.Port(ValueType.TEXTS, true, true), "limit", new FormOperation.Port(ValueType.DECIMAL, false, true)),
                new FormOperation.Privilege("_fakeHistory", "r")).lists(Map.of("date", ValueType.DATE, "value", ValueType.TEXT));
        measure.changing("measurement.history@1");
        site.forms.grants.add("_fakeHistory:r");
        compile(SamplePackage.of(FORM).set("behaviour", "/effects/0/on", "['save']")
                .set("behaviour", "/effects/0/when", "{'and': [{'answered': {'item': 'edgeTop'}}, {'eq': [{'countRows': {'result': 'earlierLengths'}}, 0]}]}"), "again");
        Edit edit = start().set("edgeTop", "3");
        Object before = everything();
        switch (how) {
            case "refused" -> history.behaviour = (_, _) -> {
                throw new OperationFailure("failed");
            };
            case "denied" -> site.forms.grants.remove("_fakeHistory:r");
            case "database", "caught" -> history.behaviour = (_, _) -> {
                // As a DAO with a transaction of its own rules, which takes part in the one of the save.
                try {
                    return transaction.execute(_ -> OperationResult.ok(List.of(Map.of("value", JdbcClient.create(database.dataSource()).sql("SELECT x FROM formFakeNowhere").query(String.class).single()))));
                } catch (DataAccessException failure) {
                    if (how.equals("database")) throw failure;
                    throw new OperationFailure("failed");
                }
            };
            default -> { }
        }

        if (expected == null) {
            assertThat(site.refused(edit)).returns(Code.UNAVAILABLE, FormRefusal::code).message().contains("Nothing was saved now.");
            assertThat(everything()).isEqualTo(before);
            history.behaviour = works;
        }
        SaveOutcome saved = site.save(edit);

        assertThat(saved.replayed()).isFalse();
        assertThat(saved.results().get("earlierLengths")).returns(expected == null ? State.OK : expected, OperationResult::state)
                .returns(expected == null || expected == State.OK ? List.of(Map.of("value", "3")) : List.of(), OperationResult::rows);
        assertThat(List.of(count(RECORDS), count("native_form_ledger"), count(CHART))).containsExactly(1, 1, 1);
        assertThat(database.one("SELECT content FROM " + CHART)).isEqualTo("3");
    }

    @Test
    void shouldWriteAConfirmedEntryOnce_andRecordItsResult() throws Exception {
        String token = order().token();
        String receipt = UUID.randomUUID().toString();

        site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of(), receipt);
        site.lifecycle.invoke(site.user, site.session, token, "measureNow", Map.of(), receipt);

        assertThat(database.rows("SELECT type, content FROM " + CHART)).containsExactly(Map.of("type", "FAKENOW", "content", "FAKE Dr 101"));
        assertThat(count("native_form_delivery")).isEqualTo(1);
    }

    // The engine's own tables

    @Test
    void shouldKeepRowsAndAnswers_inTheGenericStore() throws Exception {
        site.facts.putAll(Map.of("patient.formattedName", "FAKE-Smith, FAKE-Ann", "patient.birthDate", LocalDate.of(1980, 1, 1)));
        compile(SamplePackage.of("visit-check"), "visit");
        OpenedForm opened = site.open("visit-check", "new");
        String group = opened.plan().groups().keySet().iterator().next();
        String item = opened.plan().groups().get(group).items().getFirst();
        Edit first = edit(opened.token()).set("comfortScore", "7").set("mobilityScore", "5").rows(group, row("new-1", item, "FAKE \u4E2D \uD83D\uDE00"), row("new-2", item, "FAKE two"));
        StoredRecord saved = site.save(first).record();
        assertThat(saved.answers().values()).containsEntry("totalScore", Answer.of("12"));

        OpenedForm reopened = site.open("visit-check", Integer.toString(saved.ref().id()));
        assertThat(reopened.record().answers()).isEqualTo(saved.answers());
        var keys = saved.answers().rows().get(group).stream().map(row -> row.key()).toList();
        assertThat(keys).hasSize(2).doesNotHaveDuplicates().noneMatch(key -> key.startsWith("new-"));
        StoredRecord edited = site.save(edit(reopened.token()).rows(group, row(keys.get(1)), row(keys.get(0)))).record();

        assertThat(edited.answers().values()).isEqualTo(saved.answers().values());
        assertThat(edited.answers().rows().get(group)).isEqualTo(saved.answers().rows().get(group).reversed());
        assertThat(site.save(first).replayed()).isTrue();
        assertThat(site.refused(edit(reopened.token()).set("comfortScore", "1")).code()).isEqualTo(Code.STALE);
        assertThat(count("native_form_revision")).isEqualTo(2);
    }
}
