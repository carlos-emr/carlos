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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal.Issue;
import io.github.carlos_emr.carlos.form.engine.lifecycle.FakeClinic.Edit;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.TransactionDefinition;

/** The sample form through the use cases of the engine: scores, repeating rows, retries, two tabs and failures. */
@Tag("unit")
class VisitCheckJourneyUnitTest {
    private static final String FORM = "visit-check";
    private final FakeClinic site = new FakeClinic();

    @BeforeEach
    void install() {
        site.install(SamplePackage.plan(FORM));
        site.facts.put("patient.formattedName", "FAKE-Smith, Anna");
        site.facts.put("patient.birthDate", FakeClinic.date("1980-05-17"));
    }

    private Edit start() throws FormRefusal {
        return edit(site.open(FORM, "new").token());
    }

    private static String text(StoredRecord record, String item) {
        Answer answer = record.answers().values().get(item);
        return answer == null ? null : answer.text();
    }

    // Opening

    @Test
    void shouldShowPrefilledAnswers_withoutStoringThem() throws FormRefusal {
        OpenedForm opened = site.open(FORM, "new");

        assertThat(opened.record()).isNull();
        assertThat(opened.initial()).containsOnly(Map.entry("patientName", Answer.of("FAKE-Smith, Anna")), Map.entry("birthDate", Answer.of("1980-05-17")),
                Map.entry("visitDate", Answer.of("2026-03-10")));
        assertThat(opened.token()).isNotBlank();
        assertThat(opened.notices()).isEmpty();
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldSayThatTheChartHasNoBirthDate_whenItIsMissing() throws FormRefusal {
        site.facts.remove("patient.birthDate");

        assertThat(site.open(FORM, "new").notices()).containsExactly(new OpenedForm.Notice("warning", "The chart has no date of birth."));
    }

    // Scores. The expected totals are worked out by hand.

    @ParameterizedTest
    @CsvSource({"7,5,12", "5,5,10", "4,5,9", "0,0,0", "7.5,2.5,10", "0.1,0.2,0.3"})
    void shouldStoreTheTotal_forTwoScores(String comfort, String mobility, String total) throws FormRefusal {
        StoredRecord saved = site.save(start().set("comfortScore", comfort).set("mobilityScore", mobility)).record();

        assertThat(text(saved, "totalScore")).isEqualTo(total);
    }

    @Test
    void shouldLeaveTheTotalUnanswered_whenOneScoreIsMissing() throws FormRefusal {
        StoredRecord saved = site.save(start().set("comfortScore", "7")).record();

        assertThat(AnswerValues.isRecorded(saved.answers().values().get("totalScore"))).isFalse();
    }

    @Test
    void shouldClearTheTotal_whenAScoreIsCleared() throws FormRefusal {
        SaveOutcome first = site.save(start().set("comfortScore", "7").set("mobilityScore", "5"));

        StoredRecord second = site.save(edit(first.token()).set("mobilityScore", null)).record();

        assertThat(second.answers().values().get("totalScore")).isEqualTo(Answer.NULL);
        assertThat(text(second, "comfortScore")).isEqualTo("7");
    }

    @ParameterizedTest
    @CsvSource({"abc,is not a valid number.", "11,has to be 10 or less.", "-1,has to be 0 or more.", "2.25,: too many digits after the decimal point. The limit is 1."})
    void shouldRefuseTheScore_whenItIsNotAllowed(String score, String reason) throws FormRefusal {
        FormRefusal refusal = site.refused(start().set("comfortScore", score).set("mobilityScore", "5"));

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).containsExactly(new Issue("comfortScore", null, "Comfort (0 to 10)" + (reason.startsWith(":") ? "" : " ") + reason, false));
        assertThat(refusal.getMessage()).doesNotContain(score);
    }

    @Test
    void shouldRefuseAFabricatedTotal_whenItDiffersFromTheCalculation() throws FormRefusal {
        FormRefusal refusal = site.refused(start().set("comfortScore", "7").set("mobilityScore", "5").set("totalScore", "20"));

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).extracting(Issue::item).containsExactly("totalScore");
    }

    @Test
    void shouldAcceptTheTotalOfTheBrowser_whenItIsTheSameNumber() throws FormRefusal {
        StoredRecord saved = site.save(start().set("comfortScore", "7").set("mobilityScore", "5").set("totalScore", "12.0")).record();

        assertThat(text(saved, "totalScore")).isEqualTo("12");
    }

    @Test
    void shouldRefuseATotalOnItsOwn_whenNoScoreWasChanged() throws FormRefusal {
        SaveOutcome first = site.save(start().set("comfortScore", "7").set("mobilityScore", "5"));

        assertThat(site.refused(edit(first.token()).set("totalScore", "11")).issues()).extracting(Issue::item).containsExactly("totalScore");
    }

    // Conditions, yes and no

    @Test
    void shouldAskForTheNote_onlyWhenAMedicineHasChanged() throws FormRefusal {
        FormRefusal refusal = site.refused(start().set("medicineChanged", "true").complete());
        assertThat(refusal.issues()).containsExactly(new Issue("changeNote", null, "Describe what has changed.", false));

        assertThat(text(site.save(start().set("medicineChanged", "false").complete()).record(), "medicineChanged")).isEqualTo("false");
        assertThat(text(site.save(start().complete()).record(), "medicineChanged")).isNull();
        assertThat(text(site.save(start().set("medicineChanged", "true").set("changeNote", "FAKE new dose").complete()).record(), "changeNote"))
                .isEqualTo("FAKE new dose");
    }

    @Test
    void shouldKeepUntouchedYesNoAndCleared_apart() throws FormRefusal {
        SaveOutcome first = site.save(start().set("medicineChanged", "false").set("tobaccoNever", "true"));
        SaveOutcome second = site.save(edit(first.token()).set("tobaccoNever", null));

        assertThat(second.record().answers().values()).containsEntry("medicineChanged", Answer.NO).containsEntry("tobaccoNever", Answer.NULL)
                .doesNotContainKey("tobaccoFormer");
    }

    @Test
    void shouldRefuseTwoExclusiveAnswers_whenOneOfThemIsEdited() throws FormRefusal {
        FormRefusal refusal = site.refused(start().set("tobaccoNever", "true").set("tobaccoCurrent", "true"));

        assertThat(refusal.issues()).extracting(Issue::item).containsExactly("tobaccoNever", "tobaccoCurrent");
        assertThat(refusal.issues().getFirst().message()).isEqualTo("Only one of these can be chosen: Never used tobacco, Uses tobacco now.");
    }

    /** Nobody can tell which of two old answers is right, so the engine neither repairs nor refuses them. */
    @Test
    void shouldKeepAStoredContradiction_untilTheClinicianDecides() throws FormRefusal {
        site.existing(SamplePackage.plan(FORM), values("visitDate", "2026-03-01", "tobaccoNever", "true", "tobaccoCurrent", "true"), Map.of());
        OpenedForm opened = site.open(FORM, "1");
        assertThat(opened.notices()).extracting(OpenedForm.Notice::text).containsExactly("This record holds answers that exclude each other: "
                + "Never used tobacco, Uses tobacco now. They are shown as they were recorded. Please check which one is right.");

        SaveOutcome other = site.save(edit(opened.token()).set("comments", "FAKE"));
        assertThat(other.record().answers().values()).containsEntry("tobaccoNever", Answer.YES).containsEntry("tobaccoCurrent", Answer.YES);

        StoredRecord decided = site.save(edit(other.token()).set("tobaccoNever", "false")).record();
        assertThat(decided.answers().values()).containsEntry("tobaccoNever", Answer.NO).containsEntry("tobaccoCurrent", Answer.YES);
        assertThat(site.open(FORM, "3").notices()).isEmpty();
    }

    @Test
    void shouldWriteNothing_whenTheFormHasNoSuchWayToSave() throws FormRefusal {
        assertThat(site.refused(start().set("comments", "FAKE").submission("saveAndSend")).code()).isEqualTo(Code.INVALID);
        assertThat(site.records()).isEmpty();
    }

    /** The first answer said that everything is saved. A second one must not say that of a record that is not there. */
    @Test
    void shouldRefuseTheRepeatedRequest_whenItsRecordIsGone() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");
        site.save(edit);
        site.lose(1);

        assertThat(site.refused(edit).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldRefuseAVisitTomorrow_butNotTheOpeningDayAfterMidnight() throws FormRefusal {
        assertThat(site.refused(start().set("visitDate", "2026-03-11")).issues())
                .containsExactly(new Issue("visitDate", "visitNotAfterToday", "The date of the visit is after today.", false));

        Edit late = start().set("comments", "FAKE late visit");
        site.day("2026-03-11");
        SaveOutcome saved = site.save(late);
        assertThat(text(saved.record(), "visitDate")).isEqualTo("2026-03-10");
        // The new day has begun for the clinician as well.
        assertThat(text(site.save(edit(saved.token()).set("visitDate", "2026-03-11")).record(), "visitDate")).isEqualTo("2026-03-11");
    }

    @Test
    void shouldAskOnce_whenThereAreTenMedicines() throws FormRefusal {
        Answers.Row[] ten = new Answers.Row[10];
        for (int i = 0; i < 10; i++) ten[i] = row("new-" + i, "medicineName", "FAKE medicine " + i);
        Edit edit = start().rows("medicines", ten).complete();

        FormRefusal refusal = site.refused(edit);
        assertThat(refusal.issues()).containsExactly(new Issue(null, "manyMedicines", "There are ten or more medicines. Save the form?", true));

        assertThat(site.save(edit.accept("manyMedicines")).record().answers().rows().get("medicines")).hasSize(10);
    }

    @Test
    void shouldRefuseAConfirmation_whenItsQuestionIsNotAskedNow() throws FormRefusal {
        FormRefusal refusal = site.refused(start().set("comments", "FAKE").complete().accept("manyMedicines"));

        assertThat(refusal.code()).isEqualTo(Code.CHECK);
        assertThat(refusal.issues()).isEmpty();
    }

    // Rows

    @Test
    void shouldKeepTheIdentityOfRows_throughAddingMovingAndRemoving() throws FormRefusal {
        SaveOutcome first = site.save(start().set("comfortScore", "7").set("mobilityScore", "5")
                .rows("medicines", row("new-1", "medicineName", "FAKE A", "medicineDose", "5 mg"), row("new-2", "medicineName", "FAKE B", "medicineDaily", "true")));
        assertThat(first.record().answers().rows().get("medicines")).extracting(Answers.Row::key).containsExactly("1", "2");

        SaveOutcome second = site.save(edit(first.token()).rows("medicines", row("2"), row("1", "medicineDose", null), row("new-1", "medicineName", "FAKE C")));
        List<Answers.Row> moved = second.record().answers().rows().get("medicines");
        assertThat(moved).extracting(Answers.Row::key).containsExactly("2", "1", "3");
        assertThat(moved.get(0).values()).containsEntry("medicineName", Answer.of("FAKE B")).containsEntry("medicineDaily", Answer.YES);
        assertThat(moved.get(1).values()).containsEntry("medicineName", Answer.of("FAKE A")).containsEntry("medicineDose", Answer.NULL);

        SaveOutcome third = site.save(edit(second.token()).rows("medicines", row("1"), row("3")));
        assertThat(third.record().answers().rows().get("medicines")).extracting(Answers.Row::key).containsExactly("1", "3");
        assertThat(text(third.record(), "totalScore")).isEqualTo("12");
        assertThat(site.records()).hasSize(3);
        assertThat(site.receipts()).hasSize(3);
    }

    @Test
    void shouldRefuseUnknownAndRepeatedRows_fromTheBrowser() throws FormRefusal {
        SaveOutcome first = site.save(start().rows("medicines", row("new-1", "medicineName", "FAKE A")));

        assertThat(site.refused(edit(first.token()).rows("medicines", row("9"))).code()).isEqualTo(Code.INVALID);
        assertThat(site.refused(edit(first.token()).rows("medicines", row("1"), row("1"))).code()).isEqualTo(Code.INVALID);
        assertThat(site.refused(edit(first.token()).rows("medicines", row("1", "comments", "FAKE"))).code()).isEqualTo(Code.INVALID);
        assertThat(site.refused(edit(first.token()).set("medicineName", "FAKE")).code()).isEqualTo(Code.INVALID);
        assertThat(site.refused(edit(first.token()).set("unknown", "FAKE")).code()).isEqualTo(Code.INVALID);
    }

    @Test
    void shouldNameTheRow_whenARequiredAnswerIsMissing() throws FormRefusal {
        FormRefusal refusal = site.refused(start().rows("medicines", row("new-1", "medicineName", "FAKE A"), row("new-2", "medicineDose", "5 mg")).complete());

        assertThat(refusal.issues()).containsExactly(new Issue("medicineName", "new-2", null, "Name (row 2) has to be answered.", false));
    }

    // Reopening

    @Test
    void shouldShowTheSameAnswers_whenReopenedByNumberAndAsLatest() throws FormRefusal {
        SaveOutcome first = site.save(start().set("comfortScore", "7").set("mobilityScore", "5"));
        site.save(edit(first.token()).set("comments", "FAKE second"));
        site.day("2026-04-01");
        site.facts.put("patient.formattedName", "FAKE-Changed, Anna");

        OpenedForm one = site.open(FORM, "1");
        OpenedForm latest = site.open(FORM, "latest");

        assertThat(one.record().answers()).isEqualTo(first.record().answers());
        assertThat(one.initial()).isEmpty();
        assertThat(one.notices()).extracting(OpenedForm.Notice::text)
                .containsExactly("This is an earlier version of the record and can only be read. The newest version is from 2026-03-10 by FAKE Dr 101.");
        assertThat(latest.record().ref().id()).isEqualTo(2);
        assertThat(latest.initial()).isEmpty();
        assertThat(latest.notices()).isEmpty();
        assertThat(text(latest.record(), "patientName")).isEqualTo("FAKE-Smith, Anna");
    }

    // Retries, tabs and failures

    @Test
    void shouldSaveOnce_whenTheSameRequestIsSentAgain() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");

        SaveOutcome first = site.save(edit);
        SaveOutcome again = site.save(edit);

        assertThat(again.replayed()).isTrue();
        assertThat(again.record()).isEqualTo(first.record());
        assertThat(again.token()).isEqualTo(first.token());
        assertThat(site.records()).hasSize(1);
        assertThat(site.receipts()).hasSize(1);
        site.save(edit(again.token()).set("comments", "FAKE more"));
        assertThat(site.records()).hasSize(2);
    }

    @Test
    void shouldRefuseTheSameReceipt_whenTheContentIsDifferent() throws FormRefusal {
        Edit first = start().set("comments", "FAKE");
        site.save(first);

        Edit changed = edit(first.request().token()).receipt(first.receipt).set("comments", "FAKE changed");

        assertThat(site.refused(changed).code()).isEqualTo(Code.CONFLICT);
    }

    @Test
    void shouldRefuseTheOldEditor_whenItWasSavedAlready() throws FormRefusal {
        Edit first = start().set("comments", "FAKE");
        site.save(first);

        assertThat(site.refused(edit(first.request().token()).set("comments", "FAKE late")).code()).isEqualTo(Code.STALE);
    }

    @Test
    void shouldRefuseTheSecondTab_whenTheFirstWasSaved() throws FormRefusal {
        site.save(start().set("comments", "FAKE"));
        OpenedForm one = site.open(FORM, "1");
        OpenedForm two = site.open(FORM, "1");
        site.save(edit(one.token()).set("comments", "FAKE one"));

        FormRefusal refusal = site.refused(edit(two.token()).set("comments", "FAKE two"));

        assertThat(refusal.code()).isEqualTo(Code.STALE);
        assertThat(text(site.records().getLast(), "comments")).isEqualTo("FAKE one");
    }

    @Test
    void shouldLeaveNothingBehind_whenSomethingFailsAfterTheAppend() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");
        site.failAfterAppend = new IllegalStateException("FAKE comment text in a database message");
        FormRefusal storage = site.refused(edit);
        site.failAfterAppend = null;
        site.failOnReceipt = new IllegalStateException("FAKE");
        FormRefusal receipt = site.refused(edit);
        site.failOnReceipt = null;

        assertThat(storage.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(storage.getMessage()).doesNotContain("comment text");
        assertThat(receipt.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(site.isolation).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // The same attempt can be repeated with the same receipt.
        assertThat(site.save(edit).replayed()).isFalse();
        assertThat(site.records()).hasSize(1);
    }

    // Access

    @Test
    void shouldRefuseTheSave_whenTheRightWasTakenAwaySinceOpening() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");
        site.forms.grants.remove("_form:w");

        assertThatThrownBy(() -> site.save(edit)).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldRefuseTheSave_whenThePatientWasLockedSinceOpening() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");
        site.forms.locked.add(FakeClinic.PATIENT);

        assertThatThrownBy(() -> site.save(edit)).isInstanceOf(SecurityException.class);
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldNotFindTheRecord_ofAnotherPatient() throws FormRefusal {
        site.save(start().set("comments", "FAKE"));

        assertThatThrownBy(() -> site.lifecycle.open(site.user, site.session,
                new OpenRequest(FORM, FakeClinic.OTHER_PATIENT, "1", null, null, null, null, Map.of(), false)))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.NOT_FOUND));
    }

    @Test
    void shouldRefuseAToken_ofAnotherSessionOrUser() throws FormRefusal {
        Edit edit = start().set("comments", "FAKE");

        assertThatThrownBy(() -> site.lifecycle.save(site.user, new MockHttpSession(), edit.request()))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
        assertThatThrownBy(() -> site.lifecycle.save(FakeClinic.user("102", 12), site.session, edit.request()))
                .isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.INVALID));
        assertThat(site.records()).isEmpty();
    }

    @Test
    void shouldOpenWithoutAnEditor_forAReader() throws FormRefusal {
        site.save(start().set("comments", "FAKE"));
        site.forms.grants.remove("_form:w");

        assertThat(site.open(FORM, "1").token()).isNull();
        assertThatThrownBy(() -> site.open(FORM, "new")).isInstanceOfSatisfying(FormRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.DENIED));
    }
}
