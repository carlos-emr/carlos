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
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.row;
import static io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.TransactionSystemException;

/** The connection breaks while the database commits. Nobody knows then what it did, so nobody may say that nothing was saved. */
@Tag("unit")
class UncertainSaveUnitTest {
    private static final String FORM = "fake-uncertain";
    /** Another person, another account of the same provider, and the same account after it was given to another provider. */
    private static final List<LoggedInInfo> OTHERS = List.of(FakeClinic.user("202", 22), FakeClinic.user("101", 22), FakeClinic.user("202", 11));
    private static final String FORM_WITH = """
            {"id": "%s", "pages": [{"items": [{"id": "note", "type": "text", "text": "FAKE note"}, {"id": "remark", "type": "text", "text": "FAKE remark"},
                {"id": "drugs", "type": "group", "text": "FAKE drugs", "items": [{"id": "drug", "type": "string", "text": "FAKE drug"}]}]}],
             "behaviour": {"chartRefresh": {"mode": "offer", "items": [{"item": "note", "value": {"fact": "patient.name"}}]}, "operations": {"tell": {"operation": "fake.tell@1", "load": "demand", "input": {}}},
               "effects": [{"id": "told", "operation": "fake.tell@1", "on": ["saveExit"], "input": {}}]}}
            """;
    private final FakeClinic site = new FakeClinic();

    @BeforeEach
    void install() {
        site.writes("fake.tell@1", Map.of());
        site.install(FORM_WITH.formatted(FORM));
    }

    private FormRefusal lost(Edit edit, boolean committed) {
        site.commitFailure = new TransactionSystemException("FAKE connection lost");
        site.committedAnyway = committed;
        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.save(edit));
        assertThat(refusal).isNotNull();
        return refusal;
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSaveOnce_whenTheBrowserRepeatsTheReceipt(boolean committed) throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE").complete();

        FormRefusal refusal = lost(edit, committed);
        assertThat(refusal.code()).isEqualTo(Code.UNCERTAIN);
        assertThat(refusal.code().status()).isEqualTo(500);
        assertThat(refusal.getMessage()).startsWith("CARLOS lost the connection to its database while it was saving. It is not certain");
        SaveOutcome repeated = site.save(edit);

        assertThat(repeated.replayed()).isEqualTo(committed);
        assertThat(repeated.effects()).containsExactly(new SaveOutcome.EffectState("told", "an entry without a name in this form", "done"));
        assertThat(site.records()).hasSize(1);
        assertThat(site.chart()).hasSize(1);
        // The window goes on as after any other save.
        assertThat(site.save(edit(repeated.token()).set("note", "FAKE two")).record().ref().id()).isEqualTo(2);
    }

    /** While nobody knows whether the save was carried out, the page keeps the answers as a draft. They would come back as unsaved work. */
    @Test
    void shouldRemoveTheDraft_whenTheRepeatFindsItsAnswersSaved() throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");
        lost(edit, true);
        site.lifecycle.draft(site.user, site.session, edit.request().token(), edit.request().patch());
        assertThat(site.drafts()).hasSize(1);

        assertThat(site.save(edit)).returns(true, SaveOutcome::replayed).returns(false, SaveOutcome::hasDraft);

        assertThat(site.drafts()).isEmpty();
        assertThat(site.open(FORM, "new").draft()).isNull();
    }

    /** The clinician went on while the save was uncertain. What was entered then is in no record, so the draft is the only copy of it. */
    @ParameterizedTest
    @ValueSource(strings = {"an answer", "another answer to the same question", "a row"})
    void shouldLeaveTheDraft_whenItHoldsMoreThanTheConfirmedSave(String more) throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE").rows("drugs", row("new-1", "drug", "FAKE one"));
        lost(edit, true);
        AnswerPatch sent = edit.request().patch();
        AnswerPatch later = switch (more) {
            case "an answer" -> new AnswerPatch(values("note", "FAKE", "remark", "FAKE later"), sent.rows());
            case "a row" -> new AnswerPatch(sent.values(), Map.of("drugs", List.of(row("new-1", "drug", "FAKE one"), row("new-2", "drug", "FAKE later"))));
            default -> new AnswerPatch(values("note", "FAKE later"), sent.rows());
        };
        site.lifecycle.draft(site.user, site.session, edit.request().token(), later);

        SaveOutcome repeated = site.save(edit);

        assertThat(repeated).returns(true, SaveOutcome::replayed).returns(true, SaveOutcome::hasDraft);
        assertThat(site.open(FORM, "new").draft().patch()).isEqualTo(later);
        // It is a draft of the window that goes on, so the save of the later answers removes it.
        assertThat(site.save(edit(repeated.token()).set("remark", "FAKE later")).hasDraft()).isFalse();
        assertThat(site.drafts()).isEmpty();
    }

    /** What the page does then. The draft that was left has answers that are saved by now, and a new form would offer them again. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldNotOfferTheLeftDraftInANewForm_whenThePageHasSettledIt(boolean isUnsaved) throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");
        lost(edit, true);
        site.lifecycle.draft(site.user, site.session, edit.request().token(), new AnswerPatch(values("note", "FAKE", "remark", "FAKE taken back"), Map.of()));
        SaveOutcome repeated = site.save(edit);
        AnswerPatch unsaved = isUnsaved ? new AnswerPatch(values("remark", "FAKE later"), Map.of()) : AnswerPatch.NONE;

        site.lifecycle.draft(site.user, site.session, repeated.token(), unsaved);

        assertThat(site.open(FORM, "new").draft()).isNull();
        assertThat(site.drafts()).hasSize(isUnsaved ? 1 : 0);
        if (isUnsaved) assertThat(site.open(FORM, "1").draft()).returns(unsaved, OpenedForm.OfferedDraft::patch).returns(false, OpenedForm.OfferedDraft::isOlder);
    }

    /** The page has no editor any more with which it could remove the draft. It shows what was entered after the save. */
    @Test
    void shouldLeaveNoDraft_whenTheConfirmedSaveHasClosedTheRecord() throws FormRefusal {
        site.install(FORM_WITH.formatted("fake-signed").replace("\"behaviour\": {", "\"behaviour\": {\"lifecycle\": {\"submissions\": {\"sign\": {\"readOnlyAfter\": true}}}, "));
        Edit edit = edit(site.open("fake-signed", "new").token()).set("note", "FAKE").submission("sign");
        lost(edit, true);
        site.lifecycle.draft(site.user, site.session, edit.request().token(), new AnswerPatch(values("note", "FAKE", "remark", "FAKE later"), Map.of()));

        assertThat(site.save(edit)).returns(true, SaveOutcome::replayed).returns(null, SaveOutcome::token).returns(false, SaveOutcome::hasDraft);

        assertThat(site.drafts()).isEmpty();
    }

    /** The page sends the name of a chart value that was taken over, and keeps the value itself in the draft. */
    @Test
    void shouldRemoveTheDraft_whenItHoldsATakenChartValue() throws FormRefusal {
        site.facts.put("patient.name", "FAKE Name");
        site.save(edit(site.open(FORM, "new").token()).set("note", "FAKE"));
        Edit edit = edit(site.open(FORM, "1").token()).refresh("note").set("remark", "FAKE");
        lost(edit, true);
        site.lifecycle.draft(site.user, site.session, edit.request().token(), new AnswerPatch(values("note", "FAKE Name", "remark", "FAKE"), Map.of()));
        assertThat(site.drafts()).hasSize(1);

        assertThat(site.save(edit).replayed()).isTrue();

        assertThat(site.drafts()).isEmpty();
    }

    @Test
    void shouldLeaveAnOfferedDraft_whenTheClinicianHasNotDecided() throws FormRefusal {
        site.lifecycle.draft(site.user, site.session, site.open(FORM, "new").token(), new AnswerPatch(values("note", "FAKE yesterday"), Map.of()));
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE").keepDraft();
        lost(edit, true);

        assertThat(site.save(edit)).returns(true, SaveOutcome::replayed).returns(true, SaveOutcome::hasDraft);

        assertThat(site.open(FORM, "new").draft().patch().values()).isEqualTo(values("note", "FAKE yesterday"));
    }

    @Test
    void shouldNotClaimUncertainty_whenTheFailureWasBeforeTheCommit() throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");
        site.failAfterAppend = new DataAccessResourceFailureException("FAKE connection lost");
        assertThat(site.refused(edit).code()).isEqualTo(Code.UNAVAILABLE);
    }

    /** Nothing would be committed yet, and the caller could still take back what the clinician was told is saved. */
    @ParameterizedTest
    @ValueSource(strings = {"save", "draft", "no draft", "command"})
    void shouldNotAnswerAsDone_insideATransactionOfTheCaller(String what) throws FormRefusal {
        String token = site.open(FORM, "new").token();
        site.lifecycle.draft(site.user, site.session, token, new AnswerPatch(values("note", "FAKE"), Map.of()));
        var before = Map.copyOf(site.drafts());
        Edit edit = edit(token).set("note", "FAKE two").complete();
        ThrowingCallable request = () -> {
            switch (what) {
                case "save" -> site.save(edit);
                case "command" -> site.lifecycle.invoke(site.user, site.session, token, "tell", Map.of(), "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b13");
                default -> site.lifecycle.draft(site.user, site.session, token, what.equals("draft") ? edit.request().patch() : AnswerPatch.NONE);
            }
        };

        assertThat(site.refusalInside(request)).isNotNull().returns(Code.UNAVAILABLE, FormRefusal::code).message().contains("Nothing was saved now.");

        assertThat(site.drafts()).isEqualTo(before);
        assertThat(site.records()).isEmpty();
        assertThat(site.chart()).isEmpty();
        // The window is what it was, so the same request works on its own.
        assertThatCode(request).doesNotThrowAnyException();
    }

    @Test
    void shouldTellThatTheRecordExists_whenTheEditorIsGone() throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE");
        lost(edit, true);
        // The clinician signed in again, and the page that is still open repeats its request.
        var again = new MockHttpSession();

        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(site.user, again, edit.request()));
        assertThat(refusal.code()).isEqualTo(Code.CONFLICT);
        assertThat(refusal.getMessage()).startsWith("This was already saved by an earlier attempt.");
        // Somebody else learns nothing, also when only the account or only the provider is another one, and neither does a request that was never saved.
        for (var other : OTHERS) {
            assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(other, again, edit.request())).code()).isEqualTo(Code.INVALID);
        }
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.save(site.user, again, edit(edit.request().token()).set("note", "FAKE").request())).code())
                .isEqualTo(Code.INVALID);
    }

    /** The reply to a repeated save shows the record. Who may not see or change it any more gets nothing. */
    @ParameterizedTest
    @ValueSource(strings = {"_form:w", "_form:r", "patient"})
    void shouldNotAnswerARepeatedSave_whenTheRightIsGone(String lost) throws FormRefusal {
        Edit edit = edit(site.open(FORM, "new").token()).set("note", "FAKE").complete();
        site.save(edit);
        if (lost.equals("patient")) site.forms.locked.add(FakeClinic.PATIENT);
        else site.forms.grants.remove(lost);

        assertThatThrownBy(() -> site.save(edit)).isInstanceOf(SecurityException.class).hasMessageStartingWith("missing required sec object (");

        assertThat(site.records()).hasSize(1);
        assertThat(site.chart()).hasSize(1);
    }

    /** "Save" must not count as the reply to "Save and exit": the chart entry of that one would never be made, and nobody would know. */
    @Test
    void shouldRefuseAUsedReceipt_forAnythingElseThanTheSameSave() throws FormRefusal {
        String receipt = "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b12";
        String token = site.open(FORM, "new").token();
        site.save(edit(token).receipt(receipt).set("note", "FAKE"));
        String record = site.open(FORM, "1").token();
        site.patient = FakeClinic.OTHER_PATIENT;
        String patient = site.open(FORM, "new").token();
        site.patient = FakeClinic.PATIENT;
        site.install(FORM_WITH.formatted("fake-other"));
        String form = site.open("fake-other", "new").token();
        site.install(FORM_WITH.formatted(FORM).replace("FAKE note", "FAKE later note"));
        String release = site.open(FORM, "new").token();

        for (Edit other : List.of(edit(token).complete(), edit(token).page("page-1"), edit(record), edit(form), edit(release))) {
            assertThat(site.refused(other.receipt(receipt).set("note", "FAKE")).code()).isEqualTo(Code.CONFLICT);
        }
        assertThatThrownBy(() -> site.save(edit(patient).receipt(receipt).set("note", "FAKE"))).isInstanceOf(SecurityException.class);
        assertThat(site.records()).hasSize(1);
        assertThat(site.chart()).isEmpty();
        assertThat(site.save(edit(token).receipt(receipt).set("note", "FAKE")).replayed()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldMakeAConfirmedEntryOnce_whenItsCommitIsUncertain(boolean committed) throws FormRefusal {
        String token = site.open(FORM, "new").token();
        String receipt = "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b11";
        site.commitFailure = new TransactionSystemException("FAKE connection lost");
        site.committedAnyway = committed;
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, site.session, token, "tell", Map.of(), receipt)).code())
                .isEqualTo(Code.UNCERTAIN);

        site.lifecycle.invoke(site.user, site.session, token, "tell", Map.of(), receipt);

        assertThat(site.chart()).hasSize(1);
    }

    @Test
    void shouldTellThatTheEntryIsInTheChart_whenTheEditorIsGone() throws FormRefusal {
        String token = site.open(FORM, "new").token();
        String receipt = "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b11";
        site.lifecycle.invoke(site.user, site.session, token, "tell", Map.of(), receipt);
        var again = new MockHttpSession();

        FormRefusal refusal = catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, again, token, "tell", Map.of(), receipt));

        assertThat(refusal.code()).isEqualTo(Code.CONFLICT);
        assertThat(refusal.getMessage()).startsWith("This step was already carried out by an earlier attempt.");
        assertThat(site.chart()).hasSize(1);
        // Somebody else learns nothing, and neither does a request that was never carried out.
        for (var other : OTHERS) {
            assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(other, again, token, "tell", Map.of(), receipt)).code()).isEqualTo(Code.INVALID);
        }
        assertThat(catchThrowableOfType(FormRefusal.class, () -> site.lifecycle.invoke(site.user, again, token, "tell", Map.of(), "7b0f8f3e-2f0e-4c61-9f3a-0d3c1f0a9b12")).code())
                .isEqualTo(Code.INVALID);
    }
}
