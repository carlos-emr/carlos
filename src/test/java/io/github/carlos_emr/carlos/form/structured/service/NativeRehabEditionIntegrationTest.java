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
package io.github.carlos_emr.carlos.form.structured.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyAssessment;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormLabels;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** Package-to-entity round trips using the actual legacy questionnaire column readers and writers. */
@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeRehabEditionIntegrationTest {
    private static FormBindings bindings(String path) throws IOException {
        try (var input = Files.newInputStream(Path.of(System.getProperty("carlos.forms.test.root")).resolve(path))) {
            return new FormBindingParser().load(input);
        }
    }

    private static Properties headers() {
        var props = new Properties();
        props.setProperty("demographic_no", "12");
        props.setProperty("formCreated", "2026/03/01");
        props.setProperty("studyID", "T001");
        return props;
    }

    private static Map<String, String> post(RehabSnapshot source) {
        var inputs = new HashMap<String, String>();
        source.values().columns().forEach((key, value) -> inputs.put(key, value == null ? "" : value));
        source.values().flags().forEach((key, value) -> {
            if (Boolean.TRUE.equals(value)) inputs.put(key, "on");
        });
        inputs.put("studyID", source.studyId());
        inputs.put("formCreated", source.created());
        inputs.put("confirmedIncomplete", "");
        return inputs;
    }

    private static <E extends RehabStudyAssessment> RehabSnapshot roundTrip(RehabStudyFormType<E> type,
            RehabSnapshot source, LegacyFormValues values, int id) {
        E row = source.version(type, values);
        assertThat(row.getId()).isNull();
        row.setDemographicNo(source.patient());
        ReflectionTestUtils.setField(row, "id", id);
        return RehabSnapshot.saved(type, source.patient(), id, id, row);
    }

    @Test
    void continuedOscarAssessmentPreservesOriginalAnswersAndUsesTheSameCompletionContract() throws IOException {
        var type = RehabStudyForms.forView("form2minwalk").orElseThrow();
        var current = bindings("2minwalk/form.json");
        var oscar = bindings("2minwalk/assets/history-5036.json");
        assertThat(oscar.actions()).containsExactly(FormBindings.Action.SAVE, FormBindings.Action.SAVE_EXIT,
                FormBindings.Action.EXIT, FormBindings.Action.BROWSER_PRINT);
        assertThat(oscar.completion()).isEqualTo(current.completion());
        assertThat(oscar.groups()).isEqualTo(current.groups());
        var blank = RehabSnapshot.initial(type, 12, 0, headers());
        var input = post(blank);
        input.put("distance", "35.5");
        input.put("Q1tried", "on");
        input.put("Q3Unable", "on");
        input.put("Q1Cmt", "A comment cannot replace a measured time");
        input.put("Q2time1", "12");
        assertThatThrownBy(() -> new RehabSubmission(blank.fingerprint(), input).validate(blank, oscar))
                .isInstanceOf(FormSubmissionValidator.Rejected.class);
        input.put("Q2time2", "13");
        var answers = new RehabSubmission(blank.fingerprint(), input).validate(blank, oscar);
        var history = roundTrip(type, blank, answers, 20);
        assertThat(history.values()).isEqualTo(answers);
        var update = post(history);
        update.put("Q2time2", "14");
        var edited = new RehabSubmission(history.fingerprint(), update).validate(history, oscar);
        var continued = roundTrip(type, history, edited, 21);
        assertThat(continued.values()).isEqualTo(edited);
        assertThat(continued.values().columns()).containsEntry("Q2time2", "14");
        assertThat(history.values().columns()).containsEntry("Q2time2", "13");
        assertThat(continued.values().flags()).isEqualTo(history.values().flags());
    }

    @Test
    void historicalDemographicCopiesAreImmutableAndOnlySaveExitRequiresCompletion() throws IOException {
        var type = RehabStudyForms.forView("formselfadministered").orElseThrow();
        var config = bindings("risk-assessment/form.json");
        var defaults = headers();
        defaults.setProperty("dob", "1952/02/29");
        defaults.setProperty("sex", "F");
        var blank = RehabSnapshot.initial(type, 12, 0, defaults);
        var inputs = post(blank);
        inputs.put("healthG", "on");
        var submission = new RehabSubmission(blank.fingerprint(), inputs);
        assertThatThrownBy(() -> submission.validate(blank, config, true))
                .isInstanceOf(FormSubmissionValidator.Rejected.class);
        var answers = submission.validate(blank, config, false);
        var history = roundTrip(type, blank, answers, 21);
        defaults.setProperty("dob", "1960/01/01");
        defaults.setProperty("sex", "M");
        var refreshed = RehabSnapshot.initial(type, 12, 0, defaults);
        assertThatThrownBy(() -> submission.validate(refreshed, config, false)).isInstanceOf(RehabSubmission.Stale.class);
        for (String key : new String[]{"sex", "dob"}) {
            var changed = post(history);
            changed.put(key, defaults.getProperty(key));
            assertThatThrownBy(() -> new RehabSubmission(history.fingerprint(), changed)
                    .validate(history, config, false)).isInstanceOf(FormSubmissionValidator.Rejected.class);
        }
        var edit = post(history);
        edit.put("relativeTakeCareN", "on");
        var next = new RehabSubmission(history.fingerprint(), edit).validate(history, config, false);
        var continued = roundTrip(type, history, next, 22);
        assertThat(continued.values().columns()).containsEntry("dob", "1952/02/29").containsEntry("sex", "F");
        assertThat(continued.values().flags()).containsEntry("healthG", true).containsEntry("relativeTakeCareN", true);
        assertThat(history.values().flags()).containsEntry("relativeTakeCareN", false);
    }

    @Test
    void nullBirthDateIsPreservedAndInvalidCalendarDaysNeverRollOver() throws IOException {
        var type = RehabStudyForms.forView("formselfadministered").orElseThrow();
        var defaults = headers();
        var blank = RehabSnapshot.initial(type, 12, 0, defaults);
        var history = roundTrip(type, blank, blank.values(), 22);
        assertThat(history.values().columns()).containsEntry("dob", null);
        var continued = new RehabSubmission(history.fingerprint(), post(history))
                .validate(history, bindings("risk-assessment/form.json"), false);
        assertThat(roundTrip(type, history, continued, 23).values().columns()).containsEntry("dob", null);
        assertThat(RehabSnapshot.birthDate("1952", "2", "29")).isEqualTo("1952/02/29");
        assertThat(RehabSnapshot.birthDate("1952", "", "29")).isEmpty();
        assertThatThrownBy(() -> RehabSnapshot.birthDate("1953", "2", "29"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("1953");
        defaults.setProperty("dob", "1953/02/29");
        assertThatThrownBy(() -> RehabSnapshot.initial(type, 12, 0, defaults))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("1953");
    }

    @ParameterizedTest
    @CsvSource({"sf36,formSF36", "caregiver-sf36,formSF36caregiver"})
    void untouchedImportedMultilineTextRetainsItsOriginalLineEndings(String id, String view) throws IOException {
        var type = RehabStudyForms.forView(view).orElseThrow();
        var config = bindings(id + "/form.json");
        var defaults = headers();
        defaults.setProperty("Q3aCmt", "A\rB\nC\r\nD");
        var blank = RehabSnapshot.initial(type, 12, 0, defaults);
        var history = roundTrip(type, blank, blank.values(), 91);
        var fields = post(history);
        fields.put("Q3aCmt", "A\r\nB\r\nC\r\nD");
        var same = new RehabSubmission(history.fingerprint(), fields).validate(history, config, false);
        assertThat(same.columns()).containsEntry("Q3aCmt", "A\rB\nC\r\nD");
        fields.put("Q3aCmt", "New\r\nanswer");
        var edit = new RehabSubmission(history.fingerprint(), fields).validate(history, config, false);
        assertThat(roundTrip(type, history, edit, 92).values().columns()).containsEntry("Q3aCmt", "New\nanswer");
        fields.put("Q1Cmt", "Single-line\r\nanswer");
        var invalid = new RehabSubmission(history.fingerprint(), fields);
        assertThatThrownBy(() -> invalid.validate(history, config, false)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"2minwalk,form2minwalk", "internet-access,formInternetAccess",
            "treatment-preference,formtreatmentpref", "falls-history,formfalls",
            "risk-assessment,formselfadministered", "satisfaction-scale,formSatisfactionScale",
            "home-fast,formhomefalls", "cesd,formCESD", "sf36,formSF36", "caregiver-sf36,formSF36caregiver"})
    void everyDisplayKeyAndColumnIsDeclaredOnTheMountedEdition(String id, String view) throws IOException {
        var dir = Path.of(System.getProperty("carlos.forms.test.root")).resolve(id);
        var type = RehabStudyForms.forView(view).orElseThrow();
        var config = bindings(id + "/form.json");
        RehabAdapter.verifyColumns(type, config);
        var source = (ObjectNode) FormBindingParser.parse(Files.readAllBytes(dir.resolve("form.json")));
        var display = FormBindingParser.parse(Files.readAllBytes(dir.resolve("assets/presentation.json")));
        NativeFormLabels.validate(source, display);
        assertThat(config.fields()).hasSize(type.columns().size());
    }

    @Test
    void everyPositiveItemReversesAndTamperedTotalsAreRejectedWithoutChangingHistory() throws IOException {
        var dir = Path.of(System.getProperty("carlos.forms.test.root"), "cesd");
        var type = RehabStudyForms.forView("formCESD").orElseThrow();
        var config = bindings("cesd/form.json");
        var scoring = (ObjectNode) FormBindingParser.parse(Files.readAllBytes(dir.resolve("assets/scoring.json")));
        var score = NativeFormScore.compile(scoring, config);
        var blank = RehabSnapshot.initial(type, 12, 0, headers());
        assertThat(score.calculate(blank.values())).isZero();
        var flags = new HashMap<>(blank.values().flags());
        var suffixes = new String[]{"Rare", "Some", "Occ", "Most"};
        for (int question = 1; question <= 20; question++) {
            boolean reverse = question == 4 || question == 8 || question == 12 || question == 16;
            for (int answer = 0; answer < 4; answer++) {
                String key = "Q" + question + suffixes[answer];
                var single = new HashMap<>(blank.values().flags());
                single.put(key, true);
                assertThat(score.calculate(new LegacyFormValues(Map.of(), single, Map.of())))
                        .as(key).isEqualTo(reverse ? 3 - answer : answer);
            }
            flags.put("Q" + question + (reverse ? "Rare" : "Most"), true);
        }
        var maximum = new LegacyFormValues(Map.of("score", "60"), flags, Map.of());
        score.validate(blank, maximum);
        assertThat(score.calculate(maximum)).isEqualTo(60);
        var legacy = new LegacyFormValues(Map.of("score", "59"), flags, Map.of());
        assertThatThrownBy(() -> score.validate(blank, legacy)).isInstanceOf(IllegalArgumentException.class);
        var history = roundTrip(type, blank, legacy, 32);
        score.validate(history, history.values());
        score.validate(history, maximum);
        var unrecognized = new RehabSnapshot(12, 32, 32, history.created(), history.studyId(),
                history.values(), Map.of("Q1Rare", (byte) 7));
        score.validate(unrecognized, history.values());
        var reviewed = new LegacyFormValues(history.values().columns(), history.values().flags(), Map.of("Q1Rare", "off"));
        assertThatThrownBy(() -> score.validate(unrecognized, reviewed)).isInstanceOf(IllegalArgumentException.class);
        flags.put("Q1Most", false);
        var incomplete = new LegacyFormValues(legacy.columns(), flags, Map.of());
        assertThatThrownBy(() -> score.validate(history, incomplete))
                .isInstanceOf(IllegalArgumentException.class);
        flags.put("Q1Rare", true);
        flags.put("Q1Most", true);
        var conflicting = new LegacyFormValues(Map.of(), flags, Map.of());
        assertThatThrownBy(() -> score.calculate(conflicting))
                .isInstanceOf(IllegalArgumentException.class);
        var invalid = scoring.deepCopy();
        invalid.withArray("weights").set(1, invalid.numberNode(1001));
        assertThatThrownBy(() -> NativeFormScore.compile(invalid, config)).isInstanceOf(IllegalArgumentException.class);
        var partial = scoring.deepCopy();
        partial.withArray("weights").remove(0);
        partial.withArray("inputs").remove(0);
        assertThatThrownBy(() -> NativeFormScore.compile(partial, config)).isInstanceOf(IllegalArgumentException.class);
    }
}
