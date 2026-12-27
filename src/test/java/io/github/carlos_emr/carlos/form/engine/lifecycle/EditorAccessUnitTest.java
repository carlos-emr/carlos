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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.State;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpSession;

/** Who may use an open form, how long it stays open, and what a refusal and the log tell. */
@Tag("unit")
class EditorAccessUnitTest {
    private static final String FORM = "fake-access";
    private final FakeClinic site = new FakeClinic();

    private FormPlan install(String access) {
        site.reads("fake.rate@1", (_, _) -> one("value", new BigDecimal("2")), Map.of()).gives(Map.of("value", ValueType.DECIMAL));
        site.writes("fake.tell@1", Map.of());
        return site.install("""
                {"id": "fake-access", "pages": [{"items": [{"id": "count", "type": "decimal", "text": "FAKE count"}, {"id": "result", "type": "decimal", "text": "FAKE result"},
                   {"id": "note", "type": "text", "text": "FAKE note"}]}],
                 "registration": {"access": ACCESS},
                 "behaviour": {"lifecycle": {"autosave": {"mode": "draft"}}, "calculations": [{"item": "result", "value": {"mul": [{"item": "count"}, {"result": "rate", "field": "value"}]}}],
                   "operations": {"rate": {"operation": "fake.rate@1", "load": "open"}},
                   "effects": [{"id": "tell", "operation": "fake.tell@1", "on": ["saveExit"], "input": {}}]},
                 "reports": {"reports": {"print": {}}}}
                """.replace("ACCESS", access));
    }

    private void install() {
        install("{}");
    }

    private static FormRefusal refusal(ThrowingCallable request) {
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, request);
        assertThat(refusal).as("refusal").isNotNull();
        return refusal;
    }

    // Open editors

    @Test
    void shouldSayWhyAnEditorIsClosed_whenTooManyFormsAreOpen() throws FormRefusal {
        install();
        String first = site.open(FORM, "new").token();
        String second = site.open(FORM, "new").token();
        for (int i = 0; i < Editors.WINDOWS - 2; i++) site.open(FORM, "new");
        // Using a form keeps it open.
        site.save(edit(first).set("note", "FAKE"));
        site.open(FORM, "new");

        assertThat(site.refused(edit(second).set("note", "FAKE")).getMessage()).contains("64").isNotEqualTo(site.refused(edit("unknown")).getMessage());
        assertThat(site.refused(edit(null)).code()).isEqualTo(Code.INVALID);
        assertThat(site.save(edit(first).set("note", "FAKE").receipt(site.receipts().getFirst().id().toString())).replayed()).isTrue();
    }

    @Test
    void shouldWriteNoAnswerToDisk_whenTheServerKeepsItsSessions() throws Exception {
        install();
        String token = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE secret")).token();
        var written = new ByteArrayOutputStream();
        try (var out = new ObjectOutputStream(written)) {
            out.writeObject(site.session.serializeState());
        }
        assertThat(written.toString(StandardCharsets.ISO_8859_1)).contains(Editors.class.getName()).doesNotContain("secret").doesNotContain(token);

        try (var in = new ObjectInputStream(new ByteArrayInputStream(written.toByteArray()))) {
            site.session.deserializeState((Serializable) in.readObject());
        }
        assertThat(site.refused(edit(token).set("note", "FAKE more"))).hasMessage(site.refused(edit("unknown")).getMessage());
        assertThat(site.save(edit(site.open(FORM, "1").token()).set("note", "FAKE more")).record().answers().values())
                .containsEntry("note", Answer.of("FAKE more"));
    }

    @Test
    void shouldKeepALookup_thatFinishesDuringASave() throws FormRefusal {
        install();
        OpenedForm opened = site.open(FORM, "new");
        site.operations.get("fake.tell@1").behaviour = (_, _) -> {
            site.operations.get("fake.rate@1").behaviour = (_, _) -> one("value", new BigDecimal("3"));
            try {
                return site.lifecycle.invoke(site.user, site.session, opened.token(), "rate", Map.of(), null).result();
            } catch (FormRefusal refusal) {
                throw new IllegalStateException(refusal);
            }
        };
        SaveOutcome first = site.save(edit(opened.token()).set("count", "5").complete());
        assertThat(first.record().answers().values()).containsEntry("result", Answer.of("10"));

        assertThat(site.save(edit(first.token()).set("count", "6")).record().answers().values()).containsEntry("result", Answer.of("18"));
    }

    @Test
    void shouldSaveOnce_whenTwoRequestsArriveTogether() throws Exception {
        install();
        String token = site.open(FORM, "new").token();
        var start = new CountDownLatch(1);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var requests = List.of("FAKE one", "FAKE two").stream().map(note -> threads.submit(() -> {
                start.await();
                try {
                    site.save(edit(token).set("note", note));
                    return "saved";
                } catch (FormRefusal refusal) {
                    return refusal.code().toString();
                }
            })).toList();
            start.countDown();

            assertThat(List.of(requests.get(0).get(), requests.get(1).get())).containsExactlyInAnyOrder("saved", Code.STALE.toString());
        }
        assertThat(site.records()).hasSize(1);
        assertThat(site.receipts()).hasSize(1);
    }

    // Access

    @Test
    void shouldOpenForReading_withoutTheRightToWrite() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.save(edit(token).set("note", "FAKE"));
        site.forms.grants.remove("_form:w");

        OpenedForm opened = site.open(FORM, "1");

        assertThat(opened.token()).isNull();
        assertThat(opened.draft()).isNull();
        assertThat(opened.record().answers().values()).containsEntry("note", Answer.of("FAKE"));
        assertThat(refusal(() -> site.open(FORM, "new")).code()).isEqualTo(Code.DENIED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_form:r", "_demographic:r"})
    void shouldRefuseEverything_withoutTheHostsRights(String right) throws FormRefusal {
        install();
        String token = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();
        site.forms.grants.remove(right);

        List<ThrowingCallable> requests = List.of(() -> site.open(FORM, "1"), () -> site.save(edit(token).set("note", "FAKE more")),
                () -> site.lifecycle.draft(site.user, site.session, token, AnswerPatch.NONE),
                () -> site.lifecycle.invoke(site.user, site.session, token, "rate", Map.of(), null),
                () -> site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, "1", null, null, null, "print", null)),
                () -> site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, token, null, "print", null)));
        assertThat(requests).hasSize(6).allSatisfy(request -> assertThat(catchThrowableOfType(SecurityException.class, request))
                .hasMessage("missing required sec object (_" + right.replaceAll("_|:r", "") + ")"));
        assertThat(site.records()).hasSize(1);
    }

    /** Who does the billing need not see the other forms of a chart, and the other way round. */
    @Test
    void shouldAskForTheRightOfTheForm_inEveryRequest() throws FormRefusal {
        install();
        String usual = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();
        String form = "fake-claim";
        site.install("""
                {"id": "fake-claim", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}]}], "registration": {"right": "_billing"},
                 "behaviour": {"lifecycle": {"autosave": {"mode": "draft"}}, "operations": {"rate": {"operation": "fake.rate@1", "load": "open"}},
                   "effects": [{"id": "tell", "operation": "fake.tell@1", "on": ["saveExit"], "input": {}}]},
                 "reports": {"reports": {"print": {}}}}
                """);
        site.forms.grants.addAll(Set.of("_billing:r", "_billing:w"));
        SaveOutcome saved = site.save(edit(site.open(form, "new").token()).set("note", "FAKE claim"));
        site.forms.grants.removeAll(Set.of("_billing:r", "_billing:w"));
        assertThat(requests(form, saved.token(), Integer.toString(saved.record().ref().id()))).allSatisfy(request -> assertThat(catchThrowableOfType(SecurityException.class, request))
                .hasMessage("missing required sec object (_billing)"));
        site.forms.grants.removeAll(Set.of("_form:r", "_form:w"));
        site.forms.grants.addAll(Set.of("_billing:r", "_billing:w"));
        var rights = new HashSet<String>();
        site.operations.get("fake.rate@1").behaviour = (call, _) -> {
            rights.add(call.right());
            return one("value", new BigDecimal("2"));
        };
        site.operations.get("fake.tell@1").behaviour = (call, _) -> {
            rights.add(call.right());
            return one();
        };

        StoredRecord record = site.save(edit(saved.token()).set("note", "FAKE more of the claim").complete()).record();
        String id = Integer.toString(record.ref().id());
        assertThat(site.open(form, "latest").record().answers().values()).containsEntry("note", Answer.of("FAKE more of the claim"));
        String token = site.open(form, id).token();
        for (ThrowingCallable request : requests(form, token, id)) assertThat(catchThrowable(request)).isNull();
        assertThat(rights).containsExactly("_billing");
        assertThat(site.printed).hasSize(2);

        assertThat(requests(FORM, usual, "1")).allSatisfy(request -> assertThat(catchThrowableOfType(SecurityException.class, request))
                .hasMessage("missing required sec object (_form)"));

        // As for every form, the right to read alone opens it for reading.
        site.forms.grants.remove("_billing:w");
        assertThat(site.open(form, id).token()).isNull();
        assertThat(refusal(() -> site.open(form, "new")).code()).isEqualTo(Code.DENIED);
        assertThat(catchThrowableOfType(SecurityException.class, () -> site.save(edit(token)))).hasMessage("missing required sec object (_billing)");
    }

    /** Everything that can be asked of a form with a saved record and an open editor. The save comes last, because it replaces the token. */
    private List<ThrowingCallable> requests(String form, String token, String id) {
        var draft = new AnswerPatch(values("note", "FAKE draft"), Map.of());
        return List.of(() -> site.open(form, "new"), () -> site.open(form, id), () -> site.open(form, "latest"),
                () -> site.lifecycle.report(site.user, site.session, new ReportCommand(form, FakeClinic.PATIENT, id, null, null, null, "print", null)),
                () -> site.lifecycle.report(site.user, site.session, new ReportCommand(form, FakeClinic.PATIENT, null, null, token, null, "print", null)),
                () -> site.lifecycle.invoke(site.user, site.session, token, "rate", Map.of(), null),
                () -> site.lifecycle.draft(site.user, site.session, token, draft),
                () -> site.save(edit(token).set("note", "FAKE more")));
    }

    @Test
    void shouldAlsoNeedTheRights_thatThePackageAsksFor() throws FormRefusal {
        install("{\"require\": [{\"object\": \"_fakeCare\", \"read\": true, \"write\": true}]}");
        assertHidden(refusal(() -> site.open(FORM, "new")));

        site.forms.grants.addAll(Set.of("_fakeCare:r", "_fakeCare:w"));
        String token = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();
        site.forms.grants.remove("_fakeCare:w");
        assertThat(site.refused(edit(token).set("note", "FAKE more")).code()).isEqualTo(Code.DENIED);
        assertThat(site.open(FORM, "1").token()).isNull();

        site.forms.grants.remove("_fakeCare:r");
        assertHidden(refusal(() -> site.open(FORM, "1")));
    }

    /** Nobody learns from the answer that there is something to hide. Only the audit gets to know it. */
    private void assertHidden(FormRefusal refusal) {
        assertHidden(refusal, refusal(() -> site.open(FORM, "987")));
    }

    private static void assertHidden(FormRefusal refusal, FormRefusal unknown) {
        assertThat(unknown.isHidden()).isFalse();
        assertThat(refusal.isHidden()).isTrue();
        assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND).isEqualTo(unknown.code());
        assertThat(refusal).hasMessage(unknown.getMessage());
        assertThat(refusal.issues()).isEmpty();
    }

    @Test
    void shouldCompareTheAddress_withTheEditor() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();

        site.lifecycle.requireSame(site.user, site.session, token, FORM, FakeClinic.PATIENT);
        assertThat(refusal(() -> site.lifecycle.requireSame(site.user, site.session, token, "fake-other", FakeClinic.PATIENT)).code()).isEqualTo(Code.NOT_FOUND);
        assertThat(refusal(() -> site.lifecycle.requireSame(site.user, site.session, token, FORM, FakeClinic.PATIENT + 1)).code()).isEqualTo(Code.NOT_FOUND);
        // The request itself says what is wrong with a token that nobody knows.
        site.lifecycle.requireSame(site.user, site.session, "FAKE", FORM, FakeClinic.PATIENT);
    }

    @Test
    void shouldRefuseUnsavedReport_whenAddressDoesNotMatchOrEditorIsReadOnly() throws FormRefusal {
        install();
        String editable = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();

        assertThat(refusal(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand("fake-other", FakeClinic.PATIENT, null, null, editable, null, "print", null))).code()).isEqualTo(Code.NOT_FOUND);
        assertThat(refusal(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand(FORM, FakeClinic.OTHER_PATIENT, null, null, editable, null, "print", null))).code()).isEqualTo(Code.NOT_FOUND);

        OpenedForm readOnly = site.lifecycle.open(site.user, site.session,
                new OpenRequest(FORM, FakeClinic.PATIENT, "1", null, null, null, null, Map.of(), true));
        assertThat(readOnly.token()).isNull();
        assertThat(readOnly.readingToken()).isNotNull();
        assertThat(refusal(() -> site.lifecycle.report(site.user, site.session,
                new ReportCommand(FORM, FakeClinic.PATIENT, null, null, readOnly.readingToken(), null, "print", null))).code()).isEqualTo(Code.DENIED);
        assertThat(site.printed).isEmpty();
    }

    /** A right can be withdrawn while a window is open. */
    @Test
    void shouldAskForTheRightsAgain_withEveryRequestOfAnEditor() throws FormRefusal {
        install("{\"require\": [{\"object\": \"_fakeSecret\", \"read\": true, \"write\": true}]}");
        site.forms.grants.addAll(Set.of("_fakeSecret:r", "_fakeSecret:w"));
        String token = site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE")).token();
        site.forms.grants.removeAll(Set.of("_fakeSecret:r", "_fakeSecret:w"));

        assertHidden(refusal(() -> site.open(FORM, "1")));
        for (ThrowingCallable request : List.<ThrowingCallable>of(
                () -> site.lifecycle.report(site.user, site.session, new ReportCommand(FORM, FakeClinic.PATIENT, null, null, token, null, "print", null)),
                () -> site.lifecycle.invoke(site.user, site.session, token, "rate", Map.of(), null),
                () -> site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("note", "FAKE two"), Map.of())))) {
            assertThat(refusal(request).code()).isEqualTo(Code.DENIED);
        }
        assertThat(site.refused(edit(token).set("note", "FAKE two")).code()).isEqualTo(Code.DENIED);
        assertThat(site.printed).isEmpty();
        assertThat(site.drafts()).isEmpty();
    }

    /** The site restricts the source of a form, whatever its package says. */
    @Test
    void shouldFollowTheRuleOfTheSite_alsoForANewRecord() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        FormRefusal unknown = refusal(() -> site.open(FORM, "987"));
        site.forms.describe(FORM, new HistorySource.Access(List.of("_fakeSecret"), Set.of(), false), HistorySource.Listing.LISTED);

        // The whole form is closed to this user now, so the audit names every request for it, also one for a record that does not exist.
        assertHidden(refusal(() -> site.open(FORM, "new")), unknown);
        assertHidden(refusal(() -> site.open(FORM, "987")), unknown);
        assertThat(site.refused(edit(token).set("note", "FAKE")).code()).isEqualTo(Code.DENIED);
        site.forms.grants.add("_fakeSecret:r");
        assertThat(site.save(edit(token).set("note", "FAKE")).record()).isNotNull();
        assertThat(site.open(FORM, "1").token()).isNotNull();
    }

    @Test
    void shouldLetOnlyTheAuthorIn_whenThePackageSaysSo() throws FormRefusal {
        install("{\"authorOnly\": true}");
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE"));
        assertThat(site.open(FORM, "1").token()).isNotNull();

        site.user = FakeClinic.user("202", 22);
        assertHidden(refusal(() -> site.open(FORM, "1")));
        assertThat(site.open(FORM, "new").token()).isNotNull();
    }

    /** Otherwise nobody could tell later who saved the record. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none,11", "'',11", "' ',11", "101,0"})
    void shouldRefuseEditor_whenTheUserHasNoProviderOrNoAccount(String provider, int account) throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.user = FakeClinic.user(provider, account);

        assertThat(catchThrowableOfType(SecurityException.class, () -> site.open(FORM, "new"))).hasMessage("missing required sec object (_form)");
        assertThat(catchThrowableOfType(SecurityException.class, () -> site.save(edit(token).set("note", "FAKE")))).isNotNull();
        assertThat(site.receipts()).isEmpty();
    }

    @Test
    void shouldPresentAnAlternate_onlyForItsOrigin() throws FormRefusal {
        FormPlan plan = install("{}");
        FormPlan alternate = site.compile("{\"id\": \"fake-access\", \"pages\": [{\"items\": [{\"id\": \"note\", \"type\": \"text\", \"text\": \"FAKE earlier note\"}]}]}");
        site.existing(site.install(with(plan, alternate, "carlos")), values("note", "FAKE"), Map.of());
        assertThat(site.open(FORM, "1").plan().questions()).containsOnlyKeys("note");

        site.install(with(plan, alternate, "oscar19"));
        assertThat(site.open(FORM, "1").plan().questions()).containsKey("count");
    }

    static FormPlan with(FormPlan plan, FormPlan alternate, String origin) { return with(plan, alternate, origin, null); }

    /** @param when what the stored answers have to say for this alternate, null for every record of that origin */
    static FormPlan with(FormPlan plan, FormPlan alternate, String origin, Expression when) {
        Registration from = plan.registration();
        var registration = new Registration(from.names(), from.entries(), from.aliasNames(), from.aliasClasses(), from.aliasPaths(), from.parameters(),
                from.access(), from.longitudinal(), List.of(new Registration.Presentation("earlier", Set.of(origin), when)),
                alternate.storage().source() == null ? from.historySources() : Set.of(alternate.storage().source()),
                from.badgeOperation(), from.attachableReport());
        return copy(plan, plan, registration, Map.of("earlier", copy(alternate, plan, alternate.registration(), alternate.alternates())));
    }

    /** Both presentations belong to one release, so they have one manifest. */
    private static FormPlan copy(FormPlan plan, FormPlan release, Registration registration, Map<String, FormPlan> alternates) {
        return new FormPlan(plan.id(), plan.edition(), release.release(), plan.specification(), plan.title(), plan.language(), plan.region(), release.manifest(),
                plan.questions(), plan.groups(), plan.pages(), plan.layout(), plan.layoutExpressions(), registration, plan.behaviour(), plan.storage(), plan.reports(),
                plan.locales(), alternates, plan.operations(), plan.assets());
    }

    // What a failure tells

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"FAKE one,FAKE two", "FAKE one,none", "none,FAKE two"})
    void shouldUndoTheSave_whenAnAnswerIsReadBackDifferently(String sent, String stored) throws FormRefusal {
        install();
        site.readBack = record -> new StoredRecord(record.ref(), record.demographicNo(), record.author(), record.created(), record.edited(), record.manifest(),
                record.origin(), new Answers(stored == null ? Map.of() : values("note", stored), Map.of()), record.undisplayed(), record.fingerprint(),
                record.latest(), record.readOnly(), record.complete());
        FakeClinic.Edit edit = edit(site.open(FORM, "new").token());

        FormRefusal refusal = site.refused(sent == null ? edit : edit.set("note", sent));

        assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(refusal.getMessage()).doesNotContain("FAKE");
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldNotRepeatAnswers_inTheLogOrTheRefusal() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.failAfterAppend = new IllegalStateException("FAKE-SECRET answer in a driver message");
        try (LogCapture log = LogCapture.forLogger(FormLifecycleService.class)) {
            FormRefusal refusal = site.refused(edit(token).set("note", "FAKE-SECRET answer"));

            assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(refusal.getMessage()).doesNotContain("SECRET");
            assertThat(refusal.getCause()).isNull();
            assertThat(log.messages()).singleElement().asString().contains("IllegalStateException").doesNotContain("SECRET");
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    /** A column that the package fills cannot take what it is given. Nobody can change that on the page, so the log has to name the column. */
    @Test
    void shouldKeepAnswersAndDraft_whenTheStorageCannotTakeTheRecord() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("note", "FAKE-SECRET"), Map.of()));
        site.failAfterAppend = new StoreRefusal(StoreRefusal.Code.UNAVAILABLE, "COLUMN_TYPE: column fakeName cannot hold the value that the package sets");
        try (LogCapture log = LogCapture.forLogger(FormLifecycleService.class)) {
            FormRefusal refusal = site.refused(edit(token).set("note", "FAKE-SECRET"));

            assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(refusal).hasMessage("Form records cannot be read or saved just now. Nothing was saved. Please try again, and tell your administrator if this continues.");
            assertThat(log.messages()).singleElement().asString().contains("column fakeName").doesNotContain("SECRET");
        }
        assertThat(site.records()).isEmpty();
        assertThat(site.open(FORM, "new").draft().patch().values()).isEqualTo(values("note", "FAKE-SECRET"));
        // The window is still open, with everything that was typed.
        site.failAfterAppend = null;
        assertThat(site.save(edit(token).set("note", "FAKE-SECRET")).record().answers().values()).containsEntry("note", Answer.of("FAKE-SECRET"));
    }

    /** The limit of a column can be one of bytes. Without the numbers a clinician cannot tell how much has to go. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            false | FAKE note is too long to be saved. It has 11 characters, and this record can hold 10.
            true  | FAKE note is too long to be saved. It takes 11 bytes, and this record can hold 10. Accented letters and symbols take more than one byte.
            """, quoteCharacter = '`')
    void shouldNameTheLimit_forAnAnswerThatIsTooLong(boolean inBytes, String expected) throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.failAfterAppend = new StoreRefusal(StoreRefusal.Code.NOT_STORABLE, "1 answer does not fit",
                List.of(new StoreRefusal.Item("note", null, StoreRefusal.Reason.TOO_LONG, new StoreRefusal.Size(11, 10, inBytes))));

        assertThat(site.refused(edit(token).set("note", "FAKE")).issues()).containsExactly(new FormRefusal.Issue("note", null, expected, false));
        assertThat(site.records()).isEmpty();
    }

    /** For example 1:2:3 in a column for a time. */
    @Test
    void shouldNameTheQuestion_forAnAnswerOfAnotherKind() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.failAfterAppend = new StoreRefusal(StoreRefusal.Code.NOT_STORABLE, "1 answer does not fit", List.of(new StoreRefusal.Item("note", null, StoreRefusal.Reason.WRONG_TYPE)));

        assertThat(site.refused(edit(token).set("note", "FAKE")).issues()).containsExactly(new FormRefusal.Issue("note", null, "FAKE note has a kind of value that cannot be saved here.", false));
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldNotRepeatTheFailure_ofALookup() throws FormRefusal {
        install();
        site.operations.get("fake.rate@1").behaviour = (_, _) -> {
            throw new IllegalStateException("FAKE-SECRET answer in a driver message");
        };
        try (LogCapture log = LogCapture.forLogger(OperationRunner.class)) {
            OpenedForm opened = site.open(FORM, "new");

            assertThat(opened.results().get("rate").state()).isEqualTo(State.FAILED);
            assertThat(opened.results().get("rate").message()).doesNotContain("SECRET");
            assertThat(log.messages()).isNotEmpty().noneMatch(line -> line.contains("SECRET"));
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    /** Every sentence of the engine in every language of CARLOS, with the same arguments. */
    @ParameterizedTest
    @ValueSource(strings = {"fr", "es", "pl", "pt_BR"})
    void shouldHaveEveryMessage_inEachLanguage(String language) throws Exception {
        Map<String, String> english = engineMessages("en");
        Map<String, String> other = engineMessages(language);

        assertThat(english).hasSizeGreaterThan(60);
        assertThat(other).containsOnlyKeys(english.keySet());
        english.forEach((key, text) -> {
            assertThat(arguments(other.get(key))).as(key).isEqualTo(arguments(text));
            // "No" is a word of more than one language.
            if (text.contains(" ") && text.matches(".*[a-z]{3}.*")) assertThat(other.get(key)).as(key).isNotEqualTo(text);
        });
    }

    @Test
    void shouldAnswerInTheLanguageOfTheUser_whenItIsInstalled() throws FormRefusal {
        install();
        String token = site.open(FORM, "new").token();
        site.user.setLocale(Locale.CANADA_FRENCH);

        assertThat(refusal(() -> site.open(FORM, "77")).getMessage()).isEqualTo(message("fr", "refusal.notFound")).isNotEqualTo(message("en", "refusal.notFound"));
        assertThat(refusal(() -> site.lifecycle.invoke(site.user, site.session, token, "none", Map.of(), UUID.randomUUID().toString())).getMessage()).isNotBlank();
        assertThat(refusal(() -> site.lifecycle.save(site.user, new MockHttpSession(), edit(token).request())).getMessage())
                .isEqualTo(message("fr", "refusal.editorExpired"));
    }

    @Test
    void shouldExportSavedRecord_withoutCreatingSessionEditorOrRunningOpenOperations() throws Exception {
        install();
        OpenedForm opened = site.open(FORM, "new");
        SaveOutcome saved = site.save(edit(opened.token()).set("count", "3").set("result", "6").set("note", "FAKE exported"));
        int callsBefore = site.operations.get("fake.rate@1").calls.size();

        ExportedForm exported = site.lifecycle.export(site.user, FORM, FakeClinic.PATIENT, saved.record().ref().id(), null);

        assertThat(exported.plan().id()).isEqualTo(FORM);
        assertThat(exported.record().ref()).isEqualTo(saved.record().ref());
        assertThat(exported.record().answers().values().get("note")).isEqualTo(Answer.of("FAKE exported"));
        assertThat(exported.zone()).isNotNull();
        assertThat(site.operations.get("fake.rate@1").calls).hasSize(callsBefore);
    }

    @Test
    void shouldKeepLockedWindow_whenSessionWindowLimitIsReached() throws Exception {
        install();
        String lockedToken = site.open(FORM, "new").token();
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        site.operations.get("fake.tell@1").behaviour = (_, _) -> {
            entered.countDown();
            try {
                assertThat(release.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            return io.github.carlos_emr.carlos.form.engine.operation.OperationResult.ok(List.of());
        };
        try (var pool = Executors.newSingleThreadExecutor()) {
            var saving = pool.submit(() -> site.save(edit(lockedToken).set("note", "FAKE locked").complete()));
            assertThat(entered.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            for (int i = 0; i < 64; i++) {
                site.open(FORM, "new");
            }
            release.countDown();
            SaveOutcome outcome = saving.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(outcome.record().answers().values()).containsEntry("note", Answer.of("FAKE locked"));
            site.lifecycle.requireSame(site.user, site.session, outcome.token(), FORM, FakeClinic.PATIENT);
        }
    }

    @Test
    void shouldReturnNotFound_whenOpeningNewRecordOfMissingForm() {
        assertThat(refusal(() -> site.open("no-such-form", "new")).code()).isEqualTo(Code.NOT_FOUND);
    }

    @Test
    void shouldRefuseDraft_whenTokenIsSuperseded() throws FormRefusal {
        install();
        String first = site.open(FORM, "new").token();
        site.save(edit(first).set("note", "FAKE saved"));

        assertThat(refusal(() -> site.lifecycle.draft(site.user, site.session, first, new AnswerPatch(values("note", "FAKE stale"), Map.of()))).code())
                .isEqualTo(Code.STALE);
    }

    private static String message(String language, String key) {
        return new MessageComposer().engine(language, key);
    }

    private static List<String> arguments(String text) {
        return Pattern.compile("\\{\\d}").matcher(text).results().map(MatchResult::group).sorted().toList();
    }

    private static Map<String, String> engineMessages(String language) throws Exception {
        var bundle = new Properties();
        try (var reader = Files.newBufferedReader(Path.of(EditorAccessUnitTest.class.getResource("/oscarResources_" + language + ".properties").toURI()), StandardCharsets.UTF_8)) {
            bundle.load(reader);
        }
        var found = new TreeMap<String, String>();
        for (String key : bundle.stringPropertyNames()) {
            if (key.matches("form\\.engine\\.(refusal|rule|value|storage|question|operation|notice)\\..*")) found.put(key, bundle.getProperty(key));
        }
        return found;
    }
}
